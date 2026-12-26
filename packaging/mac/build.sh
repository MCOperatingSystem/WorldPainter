#!/bin/bash
# Builds dist/WorldPainter.app from out/stage (packaging/stage.sh) with its own Java inside, like
# packaging/windows/build.ps1. Needs a JDK 17 or newer in JAVA_HOME. The Mac kit (MCOS-store/mac-kit)
# signs it, tries it and packs it.
set -euo pipefail
version=$1
cd "$(dirname "$0")/../.."
share=out/stage/usr/share/worldpainter
jars=()
while IFS= read -r jar; do [[ -n $jar ]] && jars+=("$jar"); done < "$share/classpath"
rm -rf dist build-mac
mkdir -p build-mac/icon.iconset

art=WorldPainter/WPGUI/src/main/resources/org/pepsoft/worldpainter/icons
cp "$art/shovel-icon_16.png" build-mac/icon.iconset/icon_16x16.png
cp "$art/shovel-icon_32.png" build-mac/icon.iconset/icon_32x32.png
cp "$art/shovel-icon_128.png" build-mac/icon.iconset/icon_128x128.png
iconutil -c icns -o build-mac/worldpainter.icns build-mac/icon.iconset

# wpscript: runs scripts from the command line
bundled='-Dorg.pepsoft.worldpainter.bundledDir=$APPDIR/bundled'
printf '%s\n' "main-jar=${jars[0]}" main-class=org.pepsoft.worldpainter.tools.ScriptingTool > build-mac/wpscript.properties
"$JAVA_HOME/bin/jpackage" --type app-image --name WorldPainter --dest dist \
  --app-version "$(grep -oE '^[0-9]+\.[0-9]+\.[0-9]+' <<<"$version")" --vendor "MC OS" \
  --mac-package-identifier io.github.mcoperatingsystem.worldpainter \
  --input "$share/lib" --main-jar "${jars[0]}" --main-class org.pepsoft.worldpainter.Main \
  --java-options "$bundled" --java-options "-Dapple.awt.application.name=WorldPainter" --icon build-mac/worldpainter.icns \
  --add-modules ALL-MODULE-PATH --jlink-options "--strip-debug --no-header-files --no-man-pages" \
  --add-launcher wpscript=build-mac/wpscript.properties

# The class path in the order WorldPainter was built with: its own jars replace some of DynmapCore's classes
app=dist/WorldPainter.app/Contents/app
for cfg in "$app"/*.cfg; do
  {
    while IFS= read -r line; do
      case $line in
        app.classpath=* | app.mainjar=*) ;;
        "[Application]") echo "$line"; printf 'app.classpath=$APPDIR/%s\n' "${jars[@]}" ;;
        *) echo "$line" ;;
      esac
    done < "$cfg"
  } > build-mac/cfg
  grep -qxF -- "java-options=$bundled" build-mac/cfg || echo "java-options=$bundled" >> build-mac/cfg  # [JavaOptions] comes last
  cat build-mac/cfg > "$cfg"
  echo "== $cfg"; grep -v classpath "$cfg"
done
cp -R "$share/bundled" "$app/bundled"

# a script that opens nothing, but needs Java, the class path and the script engine
echo 'print("scripts work " + (1 + 1));' > build-mac/hello.js
said=$(dist/WorldPainter.app/Contents/MacOS/wpscript build-mac/hello.js 2>&1) || true
echo "$said"
grep -q "scripts work 2" <<<"$said"
