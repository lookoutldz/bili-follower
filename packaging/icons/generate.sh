#!/usr/bin/env bash
# Regenerates the jpackage app icons in this folder from frontend/public/favicon.svg.
# macOS only: needs Google Chrome (renders the SVG), sips, iconutil and python3.
#
#   BiliFollower.icns  macOS (artwork in Apple's 824/1024 icon grid)
#   BiliFollower.ico   Windows (16–256 px, PNG-compressed entries)
#   BiliFollower.png   Linux (256 px)
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
svg="$here/../../frontend/public/favicon.svg"
chrome="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Renders the SVG centered on a transparent 1024×1024 canvas, fitted inside size×size.
render() {
	local size="$1" out="$2"
	cat > "$work/page.html" <<EOF
<!doctype html>
<html><body style="margin:0;width:1024px;height:1024px;display:flex;align-items:center;justify-content:center;background:transparent">
<img src="file://$svg" style="width:${size}px;height:${size}px;object-fit:contain">
</body></html>
EOF
	"$chrome" --headless --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
		--default-background-color=00000000 --window-size=1024,1024 \
		--user-data-dir="$work/chrome" --screenshot="$out" "file://$work/page.html" 2>/dev/null
	[[ -s "$out" ]] || { echo "Chrome did not render $out" >&2; exit 1; }
}

render 824 "$work/mac.png"
render 960 "$work/flat.png"

# macOS
mkdir "$work/BiliFollower.iconset"
for size in 16 32 128 256 512; do
	sips -z $size $size "$work/mac.png" --out "$work/BiliFollower.iconset/icon_${size}x${size}.png" >/dev/null
	sips -z $((size * 2)) $((size * 2)) "$work/mac.png" --out "$work/BiliFollower.iconset/icon_${size}x${size}@2x.png" >/dev/null
done
iconutil -c icns "$work/BiliFollower.iconset" -o "$here/BiliFollower.icns"

# Linux
sips -z 256 256 "$work/flat.png" --out "$here/BiliFollower.png" >/dev/null

# Windows: an ICO whose entries are PNG files (supported since Windows Vista).
ico_sizes=(16 24 32 48 64 128 256)
for size in "${ico_sizes[@]}"; do
	sips -z $size $size "$work/flat.png" --out "$work/ico-$size.png" >/dev/null
done
python3 -I - "$here/BiliFollower.ico" "${ico_sizes[@]/#/$work/ico-}" <<'EOF'
import struct, sys
out, pngs = sys.argv[1], [p + ".png" for p in sys.argv[2:]]
images = [open(p, "rb").read() for p in pngs]
offset = 6 + 16 * len(images)
header = struct.pack("<HHH", 0, 1, len(images))
entries = b""
for data in images:
	width, height = struct.unpack(">II", data[16:24])
	entries += struct.pack("<BBBBHHII", width % 256, height % 256, 0, 0, 1, 32, len(data), offset)
	offset += len(data)
open(out, "wb").write(header + entries + b"".join(images))
EOF

echo "Wrote $(cd "$here" && ls BiliFollower.*)"
