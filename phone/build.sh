#!/usr/bin/env bash
# Puts WorldPainter's engine for the phone app in phone/build/jars: WPCore, what it needs, and Painter (phone/java).
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/jars
root=$PWD/..
(cd "$root/WorldPainter" && mvn -B -q -pl WPCore -am -DskipTests install && cd WPCore &&
  mvn -B -q dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory="$root/phone/build/jars")
cp "$root"/WorldPainter/WPCore/target/WPCore-*.jar build/jars/
rm -f build/jars/WPCore-*-{sources,javadoc,tests}.jar
rm -rf build/classes; mkdir -p build/classes
javac --release 17 -nowarn -d build/classes -cp "build/jars/*" $(find java -name '*.java')
jar cf build/jars/painter.jar -C build/classes .
python3 -I quickfma.py build/jars
ls build/jars
