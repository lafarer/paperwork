#!/usr/bin/env bash
# Generates paperwork.icns (macOS) and paperwork.ico (Windows) from icon.svg.
#
# Requirements:
#   - librsvg  : brew install librsvg       (rsvg-convert)
#   - ImageMagick: brew install imagemagick  (convert, for .ico only)
#
# Run from the project root:
#   bash packaging/generate-icons.sh

set -euo pipefail
cd "$(dirname "$0")"

echo "Rendering SVG to PNG..."
rsvg-convert -w 1024 -h 1024 icon.svg -o icon_1024.png

# --- macOS .icns ---------------------------------------------------------
echo "Building .icns..."
rm -rf paperwork.iconset
mkdir paperwork.iconset

sips -z 16   16   icon_1024.png --out paperwork.iconset/icon_16x16.png
sips -z 32   32   icon_1024.png --out paperwork.iconset/icon_16x16@2x.png
sips -z 32   32   icon_1024.png --out paperwork.iconset/icon_32x32.png
sips -z 64   64   icon_1024.png --out paperwork.iconset/icon_32x32@2x.png
sips -z 128  128  icon_1024.png --out paperwork.iconset/icon_128x128.png
sips -z 256  256  icon_1024.png --out paperwork.iconset/icon_128x128@2x.png
sips -z 256  256  icon_1024.png --out paperwork.iconset/icon_256x256.png
sips -z 512  512  icon_1024.png --out paperwork.iconset/icon_256x256@2x.png
sips -z 512  512  icon_1024.png --out paperwork.iconset/icon_512x512.png
sips -z 1024 1024 icon_1024.png --out paperwork.iconset/icon_512x512@2x.png

iconutil -c icns paperwork.iconset -o paperwork.icns
rm -rf paperwork.iconset
echo "  -> paperwork.icns"

# --- Windows .ico --------------------------------------------------------
echo "Building .ico..."
convert icon_1024.png \
  \( -clone 0 -resize 256x256 \) \
  \( -clone 0 -resize 128x128 \) \
  \( -clone 0 -resize 64x64   \) \
  \( -clone 0 -resize 48x48   \) \
  \( -clone 0 -resize 32x32   \) \
  \( -clone 0 -resize 16x16   \) \
  -delete 0 paperwork.ico
echo "  -> paperwork.ico"

rm icon_1024.png
echo "Done."
