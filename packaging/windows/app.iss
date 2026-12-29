; Inno Setup: the Windows installer of WorldPainter (built by build.ps1 in CI).
; Installs for the person who runs it, so Windows doesn't ask for an administrator.
#ifndef AppVersion
  #define AppVersion "0.0.0"
#endif

#ifdef Arm64
  #define Arch "arm64"
  #define Suffix "-windows-arm64-setup"
#else
  #define Arch "x64compatible"
  #define Suffix "-windows-setup"
#endif

[Setup]
AppId={{66B87169-4014-57E4-8A82-51C0F4BC7C80}
AppName=WorldPainter
AppVersion={#AppVersion}
AppPublisher=MC OS
AppPublisherURL=https://github.com/MCOperatingSystem/WorldPainter
DefaultDirName={autopf}\WorldPainter
DisableProgramGroupPage=yes
DisableDirPage=auto
OutputDir=..\..\out
OutputBaseFilename=worldpainter-{#AppVersion}{#Suffix}
Compression=lzma2/max
SolidCompression=yes
ArchitecturesAllowed={#Arch}
ArchitecturesInstallIn64BitMode={#Arch}
PrivilegesRequired=lowest
WizardStyle=modern
UninstallDisplayName=WorldPainter
CloseApplications=force
RestartApplications=no
#ifdef Sign
SignTool=mcos
#endif

[Tasks]
Name: "desktopicon"; Description: "Put WorldPainter on the desktop"; Flags: unchecked

[InstallDelete]
; an update must not leave the older version's files behind
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "..\..\dist\WorldPainter\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion

[Icons]
Name: "{autoprograms}\WorldPainter"; Filename: "{app}\WorldPainter.exe"
Name: "{autodesktop}\WorldPainter"; Filename: "{app}\WorldPainter.exe"; Tasks: desktopicon

[Registry]
; .world files open with it (a double-click)
Root: HKA; Subkey: "Software\Classes\.world\OpenWithProgids"; ValueType: string; ValueName: "WorldPainter.world"; ValueData: ""; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\WorldPainter.world"; ValueType: string; ValueName: ""; ValueData: "WorldPainter world"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\WorldPainter.world\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\WorldPainter.exe"" ""%1"""

[Run]
Filename: "{app}\WorldPainter.exe"; Description: "Open WorldPainter"; Flags: nowait postinstall skipifsilent
