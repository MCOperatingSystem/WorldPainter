# Installs the built installer, opens the app like a person would, and removes it again.
$ErrorActionPreference = "Stop"
$setup = Get-ChildItem out\*-windows-setup.exe | Select-Object -First 1
$p = Start-Process $setup.FullName "/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /LOG=$env:RUNNER_TEMP\setup.log" -PassThru -Wait
if ($p.ExitCode -ne 0) { Get-Content "$env:RUNNER_TEMP\setup.log"; throw "the installer failed: $($p.ExitCode)" }
$app = "$env:LOCALAPPDATA\Programs\WorldPainter"
if (-not (Test-Path "$app\WorldPainter.exe")) { $app = "$env:ProgramFiles\WorldPainter" }
# a script that opens nothing, but needs Java, the class path and the script engine
Set-Content "$env:RUNNER_TEMP\hello.js" 'print("scripts work " + (1 + 1));'
$said = & "$app\wpscript.exe" "$env:RUNNER_TEMP\hello.js" 2>&1 | Out-String
$said
if ($said -notmatch "scripts work 2") { throw "wpscript doesn't work" }
$p = Start-Process "$app\WorldPainter.exe" -PassThru
$title = ""
# its launcher starts a second WorldPainter.exe, which has the window
function Title { (Get-Process WorldPainter -ErrorAction SilentlyContinue).MainWindowTitle | Where-Object { $_ } | Select-Object -First 1 }
for ($i = 0; $i -lt 60 -and -not $title; $i++) { Start-Sleep 1; $title = Title }
Start-Sleep 25
$p.Refresh()
# a look at it, in the log of pull requests (base64 of a .jpg)
if ($env:GITHUB_EVENT_NAME -eq "pull_request") {
  Add-Type -AssemblyName System.Windows.Forms, System.Drawing
  $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
  $bmp = New-Object System.Drawing.Bitmap $b.Width, $b.Height
  [System.Drawing.Graphics]::FromImage($bmp).CopyFromScreen(0, 0, 0, 0, $bmp.Size)
  $bmp.Save("$env:RUNNER_TEMP\look.jpg", [System.Drawing.Imaging.ImageFormat]::Jpeg)
  "PICTURE " + [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:RUNNER_TEMP\look.jpg"))
}
if ($p.HasExited) { throw "the app closed by itself: $($p.ExitCode)" }
$title = Title
Write-Host "Window: $title"
if ($title -notlike "*WorldPainter*") { throw "the app's window didn't open" }
taskkill /F /T /PID $p.Id
Start-Sleep 2
$p = Start-Process "$app\unins000.exe" "/VERYSILENT /SUPPRESSMSGBOXES" -PassThru -Wait
if ($p.ExitCode -ne 0) { throw "removing it failed" }
Write-Host "Installed, opened and removed."
exit 0
