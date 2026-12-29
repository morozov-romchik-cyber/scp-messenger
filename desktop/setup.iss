[Setup]
AppId=SCPMessengerDesktop
AppName=SCP Messenger
AppVersion=0.4.0
DefaultDirName={localappdata}\Programs\SCP Messenger
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=..\ready
OutputBaseFilename=SCP-Messenger-Setup
UninstallDisplayIcon={app}\SCP-Messenger.exe
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no
[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "ru"; MessagesFile: "compiler:Languages\Russian.isl"
Name: "de"; MessagesFile: "compiler:Languages\German.isl"
Name: "fr"; MessagesFile: "compiler:Languages\French.isl"
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"
[Files]
Source: "..\dist\SCP-Messenger\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion createallsubdirs
[Icons]
Name: "{autoprograms}\SCP Messenger"; Filename: "{app}\SCP-Messenger.exe"
Name: "{autodesktop}\SCP Messenger"; Filename: "{app}\SCP-Messenger.exe"
[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: none; ValueName: "SCP Messenger"; Flags: uninsdeletevalue
[Run]
Filename: "{app}\SCP-Messenger.exe"; Description: "SCP Messenger"; Flags: postinstall nowait skipifsilent
