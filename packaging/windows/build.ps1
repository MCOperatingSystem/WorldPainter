# Builds out\worldpainter-VERSION-windows-setup.exe from out\stage (packaging/stage.sh), or
# out\worldpainter-VERSION-windows-arm64-setup.exe on a PC with an ARM processor: jpackage makes the
# program with its own Java inside, Inno Setup its installer. Needs a JDK 17 or newer in JAVA_HOME.
param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = "Stop"
$arm = [System.Runtime.InteropServices.RuntimeInformation]::OSArchitecture -eq "Arm64"
Set-Location (Resolve-Path "$PSScriptRoot\..\..")
$share = "out\stage\usr\share\worldpainter"
$jars = @(Get-Content "$share\classpath" | Where-Object { $_ })
New-Item -ItemType Directory -Force build-win | Out-Null

python -m pip install --disable-pip-version-check pillow
python -c "from PIL import Image; Image.open('WorldPainter/WPGUI/src/main/resources/org/pepsoft/worldpainter/icons/shovel-icon_128.png').save('build-win/worldpainter.ico')"
if ($LASTEXITCODE -ne 0) { throw "making the icon failed" }

# wpscript.exe: runs scripts from the command line
$bundled = '-Dorg.pepsoft.worldpainter.bundledDir=$APPDIR\bundled'
Set-Content build-win\wpscript.properties @(
  "main-jar=$($jars[0])", "main-class=org.pepsoft.worldpainter.tools.ScriptingTool", "win-console=true"
  "win-shortcut=false", "win-menu=false")
& "$env:JAVA_HOME\bin\jpackage.exe" --type app-image --name WorldPainter --dest dist `
  --app-version ($Version -replace '^(\d+\.\d+\.\d+).*', '$1') --vendor "MC OS" `
  --input "$share\lib" --main-jar $jars[0] --main-class org.pepsoft.worldpainter.Main `
  --java-options $bundled --icon build-win\worldpainter.ico `
  --add-modules ALL-MODULE-PATH --jlink-options "--strip-debug --no-header-files --no-man-pages" `
  --add-launcher wpscript=build-win\wpscript.properties
if ($LASTEXITCODE -ne 0) { throw "jpackage failed" }

# The class path in the order WorldPainter was built with: its own jars replace some of DynmapCore's classes
foreach ($cfg in Get-ChildItem dist\WorldPainter\app\*.cfg) {
  $lines = @(Get-Content $cfg | Where-Object { $_ -notmatch '^app\.(classpath|mainjar)=' })
  $at = [array]::IndexOf($lines, "[Application]")
  $lines = $lines[0..$at] + ($jars | ForEach-Object { "app.classpath=`$APPDIR\$_" }) + $lines[($at + 1)..($lines.Count - 1)]
  if ($lines -notcontains "java-options=$bundled") { $lines += "java-options=$bundled" }  # [JavaOptions] comes last
  [IO.File]::WriteAllLines($cfg.FullName, $lines)
  "== $($cfg.Name)"; $lines | Where-Object { $_ -notmatch "classpath" }
}
Copy-Item -Recurse "$share\bundled" dist\WorldPainter\app\bundled
Copy-Item LICENSE dist\WorldPainter\LICENSE.txt

if ($env:MCOS_SIGN) { & $env:MCOS_SIGN "dist\WorldPainter" }
$iscc = "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe"
if (-not (Test-Path $iscc)) { choco install innosetup -y --no-progress }
$for = if ($arm) { "/DArm64" } else { "/DX64" }
$sign = if ($env:MCOS_ISCC) { @("/DSign", $env:MCOS_ISCC) } else { @() }
& $iscc @sign /Q "/DAppVersion=$Version" $for packaging\windows\app.iss
if ($LASTEXITCODE -ne 0) { throw "Inno Setup failed" }
Get-ChildItem out\*.exe
