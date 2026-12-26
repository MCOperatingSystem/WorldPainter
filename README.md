# WorldPainter (MCOS build)

This is the [MCOperatingSystem](https://github.com/MCOperatingSystem) fork of [WorldPainter](https://www.worldpainter.net/) by Pepijn Schmitz ([Captain-Chaos/WorldPainter](https://github.com/Captain-Chaos/WorldPainter)), maintained for Linux. All credit for WorldPainter itself goes to its author and contributors; this fork is licensed under the same GPL version 3.

What is different from upstream:

- **Fully open source.** Upstream needs the commercial JIDE Docking Framework, so nobody but the author can build or ship it. Here the docks are provided by a small plain-Swing docking manager (`org.pepsoft.worldpainter.docking`) and the remaining JIDE controls come from the open source `jide-oss`, so anyone can build it from Maven Central plus WorldPainter's public Maven repo.
- **Linux packages.** Every release ships a `.deb`, a `.rpm` and an Arch `.pkg.tar.zst`, which install a `worldpainter` command, a `wpscript` command, a menu entry, the icon and a file type for `.world` files. MC OS installs it through the MCOS Store.
- **Windows installer.** Every release also has `worldpainter-…-windows-setup.exe`, with its own Java inside (`windows-arm64-setup.exe` for PCs with an ARM processor, like a Snapdragon laptop).
- **Mac version, not tested.** `worldpainter-…-mac-apple-silicon-untested.dmg`, or `mac-intel` for an Intel Mac, with its own Java inside. Nobody has tried it on a real Mac, so parts of it may not work. The first time, allow it in System Settings > Privacy & Security.
- **Android app.** `worldpainter-*.apk` (Android 10 and later) makes, shapes and exports maps with screens made for phones, on the same engine. It lives in `phone/`; updates come through the MCOS Updater.
- **Linux fixes.** For example, `worldpainter --safe` starts in safe mode instead of failing.

Every merge to `main` publishes a release by itself, tagged `v<upstream version>.mcos<n>` (for example `v2.27.1.mcos1`) with the upstream version taken from `packaging/VERSION`. A release published by hand on GitHub, whatever its tag, gets the packages attached too. Bugs in this build go to [this repository's issues](https://github.com/MCOperatingSystem/WorldPainter/issues), not upstream's.

### Building the packages

Install JDK 17 and Maven, configure a JDK 17 [Maven toolchain](https://maven.apache.org/guides/mini/guide-using-toolchains.html), then:

```sh
packaging/stage.sh 2.27.1               # builds WorldPainter and lays out out/stage
packaging/debian/build-deb.sh 2.27.1    # out/worldpainter_2.27.1_all.deb
```

The rpm and Arch packages are built from the same `out/stage` by `.github/workflows/build.yml`. Workspace layouts saved by the official JIDE build are not compatible; this build falls back to the default layout for them.

---

# WorldPainter

WorldPainter is an interactive map generator for Minecraft. It allows you to "paint" landscapes using similar tools as a regular paint program. Sculpt and mould the terrain, paint materials, trees, snow and ice, etc. onto it, and much more.

## Distributing

WorldPainter is open source software, licensed under the GPL version 3. This means that if you distribute it, original or in modified form, you must also distribute it (including your changes) as open source under the GPL version 3 (or later). See the [LICENSE](LICENSE) file for details.

## Building

WorldPainter is a Maven project and easy to build from the command line with Maven, or using your favourite IDE. However there are some missing dependencies which are not in Maven Central which you will have to install locally first. See the [BUILDING](BUILDING.md) file for details.