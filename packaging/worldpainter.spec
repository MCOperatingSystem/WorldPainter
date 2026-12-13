# RPM of WorldPainter (MCOS build), wrapped from out/stage made by packaging/stage.sh.
# Build: rpmbuild -bb --define "wp_version X" --define "stage_dir /path/to/out/stage" packaging/worldpainter.spec
Name:           worldpainter
Version:        %{wp_version}
Release:        1
Summary:        Minecraft world painter, maintained for Linux
License:        GPL-3.0-or-later
URL:            https://github.com/MCOperatingSystem/WorldPainter
BuildArch:      noarch
Requires:       (java-21-openjdk or java-17-openjdk or java-latest-openjdk or jre-21 or jre-17)
Recommends:     shared-mime-info

%global debug_package %{nil}
%global __jar_repack %{nil}
%global __requires_exclude ^osgi\\(|^mvn\\(

%description
WorldPainter lets you paint Minecraft worlds: terrain, biomes, caves, trees and
more. This is the MCOS build of Pepijn Schmitz's WorldPainter, fully open
source and packaged for Linux.

%install
cp -a %{stage_dir}/. %{buildroot}/

%files
%license /usr/share/licenses/worldpainter/LICENSE
%doc /usr/share/doc/worldpainter/README.md
/usr/bin/worldpainter
/usr/bin/wpscript
/usr/share/worldpainter
/usr/share/applications/worldpainter.desktop
/usr/share/mime/packages/worldpainter.xml
/usr/share/icons/hicolor/*/apps/worldpainter.png
