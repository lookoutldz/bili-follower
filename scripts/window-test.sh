#!/usr/bin/env bash
# Window test for a packaged app on a desktop (macOS, Windows): starts the launcher given as the only argument with
# the app window on a temporary data directory and checks that the window opens instead of falling back to the
# browser and that Chromium's helper processes run, that a second launch asks it to come to the front and exits on its
# own, and that "quit" stops the app and every Chromium helper process it started. Used by the release workflow; also
# runs locally, e.g.
#   scripts/window-test.sh build/jpackage/image/BiliFollower.app/Contents/MacOS/BiliFollower
set -euo pipefail

launcher=${1:?usage: window-test.sh <path to the packaged launcher>}
port=${WINDOW_TEST_PORT:-18099}
data_dir=$(mktemp -d)
app_data_dir=$data_dir
# Git Bash on Windows: hand the native launcher a Windows path.
command -v cygpath >/dev/null && app_data_dir=$(cygpath -m "$data_dir")
base="http://127.0.0.1:$port"
log="$data_dir/logs/bili-follower.log"
app_pid=""

fail() {
	echo "WINDOW TEST FAILED: $*" >&2
	if [[ -f "$log" ]]; then
		echo "---- last log lines ----" >&2
		tail -n 60 "$log" >&2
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
	"$launcher" --server.port="$1" --bili-follower.ui=window --bili-follower.data-dir="$app_data_dir" \
		>/dev/null 2>&1 &
	echo $!
}

# Whether any Chromium helper process is still running: on macOS the helpers inside this package, on Windows any
# jcef_helper.exe (the runner has no other).
helpers_running() {
	case "$(uname -s)" in
		Darwin) pgrep -f "$(cd "$(dirname "$launcher")/.." && pwd).*jcef Helper" >/dev/null ;;
		MINGW* | MSYS* | CYGWIN*) tasklist //FI "IMAGENAME eq jcef_helper.exe" //NH | grep -qi "jcef_helper.exe" ;;
		*) return 1 ;;
	esac
}

echo "Starting $launcher with the window on port $port, data in $data_dir"
app_pid=$(start "$port")
wait_for "curl -fsS -o /dev/null $base/ 2>/dev/null" 90 || fail "the page did not come up within 90 s"
echo "OK page"

wait_for "grep -q 'App window opened' '$log' 2>/dev/null || grep -q 'falling back to the browser' '$log' 2>/dev/null" 60 \
	|| fail "no window within 60 s"
grep -q "falling back to the browser" "$log" && fail "the window could not start; the app fell back to the browser"
echo "OK window"

# A window whose Chromium never ran would leave no helper processes, so the check after quitting would pass anyway.
wait_for helpers_running 30 || fail "no Chromium helper processes are running while the window is open"
echo "OK chromium"

second_pid=$(start $((port + 1)))
wait_for "! kill -0 $second_pid 2>/dev/null" 60 || fail "a second launch on the same data directory kept running"
grep -q "Show requested by another launch" "$log" || fail "a second launch did not ask the window to come to the front"
echo "OK single instance"

status=$(curl -sS -o /dev/null -w '%{http_code}' -X POST -H 'X-Bili-Follower: 1' "$base/api/app:quit")
[[ "$status" == 202 ]] || fail "POST /api/app:quit returned $status, expected 202"
wait_for "! curl -fsS -o /dev/null $base/ 2>/dev/null" 60 || fail "the app was still serving 60 s after quit"
wait_for "! kill -0 $app_pid 2>/dev/null" 30 || fail "the process was still running 30 s after quit"
app_pid=""
wait_for "! helpers_running" 10 || fail "Chromium helper processes were still running 10 s after the app quit"
echo "OK quit"

rm -rf "$data_dir"
echo "Window test passed"
