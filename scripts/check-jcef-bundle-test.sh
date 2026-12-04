#!/usr/bin/env bash
# Tests scripts/check-jcef-bundle.sh against fake app images laid out as jpackage builds them on each OS.
set -euo pipefail

check="$(cd "$(dirname "$0")" && pwd)/check-jcef-bundle.sh"
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
failures=0

# Creates an app image under $root/$1 with the launcher at $2 and, unless $3 is empty, a complete bundle at $3.
image() {
	local base="$root/$1"
	mkdir -p "$(dirname "$base/$2")"
	printf '#!/bin/sh\n' >"$base/$2"
	if [[ -n "$3" ]]; then
		mkdir -p "$base/$3"
		touch "$base/$3/install.lock" "$base/$3/build_meta.json"
	fi
}

expect() {
	local name=$1 want=$2 launcher=$3
	if "$check" "$launcher" >/dev/null 2>&1; then got=found; else got=missing; fi
	if [[ "$got" == "$want" ]]; then
		echo "ok   $name"
	else
		echo "FAIL $name: expected $want, got $got"
		failures=$((failures + 1))
	fi
}

image mac BiliFollower.app/Contents/MacOS/BiliFollower BiliFollower.app/Contents/app/jcef
expect "macOS image" found "$root/mac/BiliFollower.app/Contents/MacOS/BiliFollower"

image win BiliFollower/BiliFollower.exe BiliFollower/app/jcef
expect "Windows image" found "$root/win/BiliFollower/BiliFollower.exe"

image linux BiliFollower/bin/BiliFollower BiliFollower/lib/app/jcef
expect "Linux image" found "$root/linux/BiliFollower/bin/BiliFollower"

# The build directory holds a bundle next to the image (jpackage input); it must not count for the image.
image build/jpackage/image BiliFollower/bin/BiliFollower ""
mkdir -p "$root/build/jpackage/input/jcef"
touch "$root/build/jpackage/input/jcef/install.lock" "$root/build/jpackage/input/jcef/build_meta.json"
expect "image without bundle beside one that has it" missing "$root/build/jpackage/image/BiliFollower/bin/BiliFollower"

image partial BiliFollower/bin/BiliFollower ""
mkdir -p "$root/partial/BiliFollower/lib/app/jcef"
touch "$root/partial/BiliFollower/lib/app/jcef/install.lock"
expect "bundle without build_meta.json" missing "$root/partial/BiliFollower/bin/BiliFollower"

((failures == 0)) || { echo "$failures failed"; exit 1; }
echo "all passed"
