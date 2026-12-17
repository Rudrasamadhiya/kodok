#!/bin/sh
# Builds the macOS installer package for the kodok CLI (run by .github/workflows/release.yml on macOS):
#   node installer/make-art.mjs macos
#   installer/macos/build-pkg.sh <version> <installDist folder> <arm64|x64> <output folder>
# The package puts kodok, with its own Java, in /usr/local/lib/kodok and links
# /usr/local/bin/kodok, which is on the PATH of every macOS terminal.
# Its pages (welcome, finish) and the panel under the list of steps carry the Kodok icon, as on Windows.
set -eu

version=$1
source=$2
arch=$3
out=$4
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

case "$arch" in
  arm64) host=arm64 ;;
  x64) host=x86_64 ;;
  *) echo "build-pkg.sh: arch is arm64 or x64" >&2; exit 1 ;;
esac
[ -f "$here/build/background.png" ] || { echo "build-pkg.sh: run node installer/make-art.mjs macos first" >&2; exit 1; }

mkdir -p "$work/root/usr/local/lib/kodok" "$work/resources" "$out"
cp -R "$source/." "$work/root/usr/local/lib/kodok/"
chmod +x "$work/root/usr/local/lib/kodok/bin/kodok"

pkgbuild \
  --root "$work/root" \
  --identifier dev.kodok.cli \
  --version "$version" \
  --scripts "$here/scripts" \
  --install-location / \
  "$work/kodok.pkg"

cp "$here/build/"*.png "$here/resources/style.css" "$work/resources/"
for page in welcome conclusion; do
  sed "s/@VERSION@/$version/g" "$here/resources/$page.html" > "$work/resources/$page.html"
done

# Only Macs with this processor and macOS 12 or newer can install it; the user picks no options.
cat > "$work/distribution.xml" <<EOF
<?xml version="1.0" encoding="utf-8"?>
<installer-gui-script minSpecVersion="2">
  <title>Kodok CLI</title>
  <background file="background.png" mime-type="image/png" alignment="bottomleft" scaling="none"/>
  <background-darkAqua file="background-dark.png" mime-type="image/png" alignment="bottomleft" scaling="none"/>
  <welcome file="welcome.html" mime-type="text/html"/>
  <conclusion file="conclusion.html" mime-type="text/html"/>
  <options customize="never" require-scripts="false" hostArchitectures="$host"/>
  <domains enable_localSystem="true"/>
  <allowed-os-versions><os-version min="12.0"/></allowed-os-versions>
  <choices-outline><line choice="cli"/></choices-outline>
  <choice id="cli" title="Kodok CLI"><pkg-ref id="dev.kodok.cli"/></choice>
  <pkg-ref id="dev.kodok.cli" version="$version">kodok.pkg</pkg-ref>
</installer-gui-script>
EOF

productbuild \
  --distribution "$work/distribution.xml" \
  --resources "$work/resources" \
  --package-path "$work" \
  "$out/kodok-$version-macos-$arch.pkg"
