#!/bin/bash
# Wraps out/stage (made by packaging/stage.sh) into out/worldpainter_VERSION_all.deb
set -euo pipefail
version=${1:?version}
root=$(cd "$(dirname "$0")/../.." && pwd)
pkg=$(mktemp -d)
cp -a "$root/out/stage/." "$pkg/"
mkdir -p "$pkg/DEBIAN" "$pkg/usr/share/doc/worldpainter"
mv "$pkg/usr/share/licenses/worldpainter/LICENSE" "$pkg/usr/share/doc/worldpainter/copyright"
rm -r "$pkg/usr/share/licenses"
size=$(du -sk "$pkg" | cut -f1)
cat > "$pkg/DEBIAN/control" <<CONTROL
Package: worldpainter
Version: $version
Architecture: all
Maintainer: MCOperatingSystem <https://github.com/MCOperatingSystem/WorldPainter>
Installed-Size: $size
Depends: openjdk-21-jre | openjdk-17-jre | java17-runtime | java21-runtime
Recommends: shared-mime-info, desktop-file-utils
Section: games
Priority: optional
Homepage: https://github.com/MCOperatingSystem/WorldPainter
Description: Minecraft world painter, maintained for Linux
 WorldPainter lets you paint Minecraft worlds: terrain, biomes, caves,
 trees and more. This is the MCOS build of Pepijn Schmitz's WorldPainter,
 fully open source and packaged for Linux.
CONTROL
cat > "$pkg/DEBIAN/postinst" <<'SCRIPT'
#!/bin/sh
set -e
command -v update-mime-database >/dev/null && update-mime-database /usr/share/mime || true
command -v update-desktop-database >/dev/null && update-desktop-database -q /usr/share/applications || true
command -v gtk-update-icon-cache >/dev/null && gtk-update-icon-cache -q -t /usr/share/icons/hicolor || true
SCRIPT
cp "$pkg/DEBIAN/postinst" "$pkg/DEBIAN/postrm"
chmod 755 "$pkg/DEBIAN/postinst" "$pkg/DEBIAN/postrm"
mkdir -p "$root/out"
dpkg-deb --root-owner-group --build "$pkg" "$root/out/worldpainter_${version}_all.deb"
rm -rf "$pkg"
