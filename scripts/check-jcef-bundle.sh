#!/usr/bin/env bash
# Checks that the app image around the launcher given as the only argument ships a complete JCEF (Chromium) bundle
# next to the app's jar: Contents/app/jcef (macOS), app/jcef (Windows) or lib/app/jcef (Linux), each with its
# install.lock and build_meta.json. Prints the bundle's directory and exits 0 when found; exits 1 otherwise.
set -euo pipefail

launcher=${1:?usage: check-jcef-bundle.sh <path to the packaged launcher>}
dir=$(cd "$(dirname "$launcher")" && pwd)

for candidate in "$dir/../app/jcef" "$dir/app/jcef" "$dir/../lib/app/jcef"; do
	if [[ -f "$candidate/install.lock" && -f "$candidate/build_meta.json" ]]; then
		(cd "$candidate" && pwd)
		exit 0
	fi
done
exit 1
