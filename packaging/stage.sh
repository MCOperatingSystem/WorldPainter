#!/bin/bash
# Builds WorldPainter with Maven and lays out the installed file tree in out/stage, which the deb, rpm and Arch
# packaging then wrap. Usage: packaging/stage.sh VERSION   (VERSION like 2.27.1 or 2.27.1.mcos1)
set -euo pipefail
version=${1:?version}
# WorldPainter's own version must be plain numbers; the .mcosN suffix only goes on the packages
wp_version=$(sed -E 's/\.mcos[0-9]+$//' <<<"$version")
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root/WorldPainter"
mvn -B -q versions:set -DnewVersion="$wp_version" -DgenerateBackupPoms=false
mvn -B -DskipTests install
stage="$root/out/stage"
rm -rf "$stage"
lib="$stage/usr/share/worldpainter/lib"
mkdir -p "$lib"
cp WPGUI/target/WPGUI-"$wp_version".jar "$lib/"
(cd WPGUI && mvn -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory="$lib")
# The class path order matters: WorldPainter's own jars replace some Dynmap classes (org.dynmap.ColorScheme and
# others), so they must come before DynmapCore. Record Maven's order; the launcher uses it as is.
(cd WPGUI && mvn -B -q dependency:build-classpath -DincludeScope=runtime -Dmdep.outputFile="$root/out/classpath.txt")
{
    echo "WPGUI-$wp_version.jar"
    tr ':' '\n' < "$root/out/classpath.txt" | xargs -n1 basename
} > "$stage/usr/share/worldpainter/classpath"
while read -r jar; do
    [[ -f $lib/$jar ]] || { echo "missing from lib: $jar" >&2; exit 1; }
done < "$stage/usr/share/worldpainter/classpath"
# Community brush packs and tree/rock layers that ship with this build (credits in bundled/CREDITS.md)
cp -r "$root/bundled" "$stage/usr/share/worldpainter/bundled"
install -Dm755 "$root/packaging/worldpainter" "$stage/usr/bin/worldpainter"
install -Dm755 "$root/packaging/wpscript" "$stage/usr/bin/wpscript"
install -Dm644 "$root/packaging/worldpainter.desktop" "$stage/usr/share/applications/worldpainter.desktop"
install -Dm644 "$root/packaging/worldpainter.xml" "$stage/usr/share/mime/packages/worldpainter.xml"
icons=WPGUI/src/main/resources/org/pepsoft/worldpainter/icons
for size in 16 24 32 64 128; do
    install -Dm644 "$icons/shovel-icon_$size.png" "$stage/usr/share/icons/hicolor/${size}x${size}/apps/worldpainter.png"
done
install -Dm644 "$icons/shovel-icon.png" "$stage/usr/share/icons/hicolor/48x48/apps/worldpainter.png"
install -Dm644 "$root/LICENSE" "$stage/usr/share/licenses/worldpainter/LICENSE"
install -Dm644 "$root/README.md" "$stage/usr/share/doc/worldpainter/README.md"
echo "Staged WorldPainter $wp_version in $stage"
