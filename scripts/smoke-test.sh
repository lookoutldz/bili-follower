#!/usr/bin/env bash
# Smoke test for a packaged app: checks that the package ships a complete JCEF (Chromium) bundle for the app window,
# then starts the launcher given as the only argument on a temporary data directory and checks that it serves the
# page and the API (the window is switched off with --bili-follower.ui=none), that a second
# launch on the same data directory asks the running instance to show itself and then exits on its own, and that
# "quit" stops it. Used by the release workflow on every OS; also runs locally, e.g.
#   scripts/smoke-test.sh build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower
set -euo pipefail

launcher=${1:?usage: smoke-test.sh <path to the packaged launcher>}
port=${SMOKE_PORT:-18089}
data_dir=$(mktemp -d)
app_data_dir=$data_dir
# Git Bash on Windows: hand the native launcher a Windows path.
command -v cygpath >/dev/null && app_data_dir=$(cygpath -m "$data_dir")
base="http://127.0.0.1:$port"
app_pid=""

fail() {
	echo "SMOKE TEST FAILED: $*" >&2
	if [[ -f "$data_dir/logs/bili-follower.log" ]]; then
		echo "---- last log lines ----" >&2
		tail -n 60 "$data_dir/logs/bili-follower.log" >&2
	fi
	[[ -n "$app_pid" ]] && kill "$app_pid" 2>/dev/null
	exit 1
}

# Waits up to $2 seconds for the command in $1 to succeed.
wait_for() {
	local deadline=$((SECONDS + $2))
	until eval "$1"; do
		((SECONDS < deadline)) || return 1
		sleep 1
	done
}

start() {
	"$launcher" --server.port="$1" --bili-follower.ui=none --bili-follower.data-dir="$app_data_dir" \
		>/dev/null 2>&1 &
	echo $!
}

# The bundle sits next to the app's jar: Contents/app/jcef (macOS), app/jcef (Windows), lib/app/jcef (Linux). Look
# from the launcher's directory up to 4 levels above it; the nearest one counts.
jcef_dir=""
dir=$(dirname "$launcher")
for _ in 1 2 3 4 5; do
	lock=$(find "$dir" -maxdepth 3 -path '*/jcef/install.lock' -print -quit 2>/dev/null || true)
	if [[ -n "$lock" ]]; then
		jcef_dir=$(dirname "$lock")
		break
	fi
	dir=$(dirname "$dir")
done
[[ -n "$jcef_dir" && -f "$jcef_dir/build_meta.json" ]] || fail "the package has no complete JCEF bundle"
echo "OK jcef bundle"

echo "Starting $launcher on port $port with data in $data_dir"
app_pid=$(start "$port")
wait_for "curl -fsS -o /dev/null $base/ 2>/dev/null" 90 || fail "the page did not come up within 90 s"
echo "OK page"

status=$(curl -sS -o /dev/null -w '%{http_code}' -H 'X-Bili-Follower: 1' "$base/api/auth/me")
[[ "$status" == 401 ]] || fail "GET /api/auth/me returned $status, expected 401 (not logged in)"
echo "OK api"

second_pid=$(start $((port + 1)))
wait_for "! kill -0 $second_pid 2>/dev/null" 60 || fail "a second launch on the same data directory kept running"
curl -fsS -o /dev/null "http://127.0.0.1:$((port + 1))/" 2>/dev/null && fail "a second launch started its own server"
curl -fsS -o /dev/null "$base/" || fail "the first instance stopped after a second launch"
grep -q "Show requested by another launch" "$data_dir/logs/bili-follower.log" \
	|| fail "a second launch did not ask the running instance to show itself"
echo "OK single instance"

status=$(curl -sS -o /dev/null -w '%{http_code}' -X POST -H 'X-Bili-Follower: 1' "$base/api/app:quit")
[[ "$status" == 202 ]] || fail "POST /api/app:quit returned $status, expected 202"
wait_for "! curl -fsS -o /dev/null $base/ 2>/dev/null" 60 || fail "the app was still serving 60 s after quit"
wait_for "! kill -0 $app_pid 2>/dev/null" 30 || fail "the process was still running 30 s after quit"
app_pid=""
echo "OK quit"

[[ -f "$data_dir/bili-follower.db" ]] || fail "no database in the data directory"
rm -rf "$data_dir"
echo "Smoke test passed"
