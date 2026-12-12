; The Windows installer for the kotlingo CLI, built by .github/workflows/release.yml:
;   node ../make-art.mjs windows
;   iscc /DAppVersion=0.2.0 /DSourceDir=<installDist folder> /DOutputDir=<folder> kotlingo.iss
; Per-user (no administrator rights), with Java bundled, and "Add kotlingo to PATH" ticked.
; Its pictures (icon, welcome panel, flying rocket) are made from the brand icons by make-art.mjs.

#ifndef AppVersion
  #error Pass /DAppVersion=<version>
#endif
#ifndef SourceDir
  #error Pass /DSourceDir=<folder made by gradlew :devserver:installDist -Pkotlingo.bundleJava=true>
#endif
#ifndef OutputDir
  #define OutputDir "."
#endif
#define Art "build"
#define RocketFrames 20

[Setup]
AppId={{6C1E2A8B-6F0B-4D4F-9A63-2B7C1E9D5A10}
AppName=Kotlin Go CLI
AppVersion={#AppVersion}
AppVerName=Kotlin Go CLI {#AppVersion}
AppPublisher=The Kotlin Go Authors
AppPublisherURL=https://rudrasamadhiya.github.io/kotlin-go/
AppSupportURL=https://github.com/Rudrasamadhiya/kotlin-go/issues
DefaultDirName={localappdata}\Programs\kotlingo
DisableWelcomePage=no
DisableDirPage=no
DisableProgramGroupPage=yes
DisableReadyPage=no
PrivilegesRequired=lowest
ChangesEnvironment=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDir}
OutputBaseFilename=kotlingo-{#AppVersion}-windows-x64-setup
SetupIconFile={#Art}\kotlingo.ico
UninstallDisplayIcon={app}\kotlingo.ico
UninstallDisplayName=Kotlin Go CLI
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
; The welcome and finish panel, and the corner logo, at 100% and 200% for high-DPI screens.
WizardImageFile={#Art}\wizard-large-100.bmp,{#Art}\wizard-large-200.bmp
WizardSmallImageFile={#Art}\wizard-small-100.bmp,{#Art}\wizard-small-200.bmp
WizardImageStretch=no

[Tasks]
Name: addtopath; Description: "Add kotlingo to PATH (recommended)"; \
  GroupDescription: "Environment:"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion
Source: "{#Art}\kotlingo.ico"; DestDir: "{app}"
; The flying rocket: only for the wizard, never installed.
Source: "{#Art}\rocket-*.bmp"; Flags: dontcopy

[InstallDelete]
; An update replaces the old version's libraries instead of mixing them.
Type: filesandordirs; Name: "{app}\lib"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\plugins"
Type: filesandordirs; Name: "{app}\devclient"

[Registry]
Root: HKCU; Subkey: "Environment"; ValueType: expandsz; ValueName: "Path"; ValueData: "{olddata};{app}\bin"; \
  Tasks: addtopath; Check: NeedsAddPath(ExpandConstant('{app}\bin'))

[Run]
Filename: "https://rudrasamadhiya.github.io/kotlin-go/get-started/quick-start/"; Description: "Open the Quick start guide"; \
  Flags: postinstall shellexec nowait skipifsilent
Filename: "{cmd}"; Parameters: "/k ""{app}\bin\kotlingo.bat"""; WorkingDir: "{%USERPROFILE}"; \
  Description: "Open a terminal with kotlingo"; Flags: postinstall nowait skipifsilent unchecked

[Messages]
WelcomeLabel1=Kotlin Go for your computer
WelcomeLabel2=This installs the kotlingo command, version {#AppVersion}, with its own Java: there is nothing else to install.%n%nIt runs your Android Compose app on your phone over Wi-Fi and updates it on every save.%n%nThe first time you run it, kotlingo sets up the Android SDK parts it needs, after asking you.
SelectDirDesc=Where should kotlingo be installed?
SelectDirLabel3=kotlingo installs into this folder for your user only, so no administrator rights are needed. Its own Java is in the runtime folder inside it.
SelectTasksDesc=How should kotlingo fit into your computer?
SelectTasksLabel2=Adding kotlingo to your PATH environment variable lets every new terminal run it, from any folder. Uninstalling removes it again.
ReadyLabel1=kotlingo is ready to install. Check the folder and options below.
InstallingLabel=Installing kotlingo, with its own Java. This takes less than a minute.
FinishedHeadingLabel=kotlingo is installed
FinishedLabelNoIcons=Open a new terminal in your Android project and run:%n%n    kotlingo start%n%nThen open the Kotlin Go app on your phone and pick your project.

[Code]
const
  RocketFrameCount = {#RocketFrames};
  RocketFrameMs = 110;

var
  RocketFrames: array of TBitmapImage;
  RocketFrame: Integer;
  RocketTimer: LongWord;

function SetTimer(Wnd: LongWord; IdEvent, Elapse: LongWord; TimerFunc: LongWord): LongWord;
  external 'SetTimer@user32.dll stdcall';
function KillTimer(Wnd: LongWord; IdEvent: LongWord): BOOL;
  external 'KillTimer@user32.dll stdcall';

{ The rocket the Kotlin Go app flies while a project loads, here while the files are copied. }
procedure ShowNextRocketFrame(Wnd: LongWord; Msg: LongWord; IdEvent: LongWord; Time: LongWord);
begin
  RocketFrames[RocketFrame].Visible := False;
  RocketFrame := (RocketFrame + 1) mod RocketFrameCount;
  RocketFrames[RocketFrame].Visible := True;
end;

procedure InitializeWizard;
var
  I: Integer;
  Name: string;
  Caption: TNewStaticText;
  Page: TNewNotebookPage;
begin
  Page := WizardForm.InstallingPage;
  SetArrayLength(RocketFrames, RocketFrameCount);
  for I := 0 to RocketFrameCount - 1 do
  begin
    Name := Format('rocket-%.2d.bmp', [I]);
    ExtractTemporaryFile(Name);
    RocketFrames[I] := TBitmapImage.Create(WizardForm);
    RocketFrames[I].Parent := Page;
    RocketFrames[I].Bitmap.LoadFromFile(ExpandConstant('{tmp}\') + Name);
    RocketFrames[I].Stretch := True;
    RocketFrames[I].Width := ScaleX(96);
    RocketFrames[I].Height := ScaleY(96);
    RocketFrames[I].Left := (Page.ClientWidth - RocketFrames[I].Width) div 2;
    RocketFrames[I].Top := WizardForm.ProgressGauge.Top + WizardForm.ProgressGauge.Height + ScaleY(28);
    RocketFrames[I].Visible := I = 0;
  end;

  Caption := TNewStaticText.Create(WizardForm);
  Caption.Parent := Page;
  Caption.AutoSize := True;
  Caption.Caption := 'Bringing its own Java, so you don''t have to.';
  Caption.Top := RocketFrames[0].Top + RocketFrames[0].Height + ScaleY(12);
  Caption.Left := (Page.ClientWidth - Caption.Width) div 2;
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if (CurPageID = wpInstalling) and (RocketTimer = 0) then
    RocketTimer := SetTimer(0, 0, RocketFrameMs, CreateCallback(@ShowNextRocketFrame))
  else if (CurPageID <> wpInstalling) and (RocketTimer <> 0) then
  begin
    KillTimer(0, RocketTimer);
    RocketTimer := 0;
  end;
end;

procedure DeinitializeSetup;
begin
  if RocketTimer <> 0 then KillTimer(0, RocketTimer);
end;

function NeedsAddPath(Dir: string): Boolean;
var
  Path: string;
begin
  if not RegQueryStringValue(HKEY_CURRENT_USER, 'Environment', 'Path', Path) then
  begin
    Result := True;
    exit;
  end;
  Result := Pos(';' + Lowercase(Dir) + ';', ';' + Lowercase(Path) + ';') = 0;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  Path, Dir: string;
  Start: Integer;
begin
  if CurUninstallStep <> usPostUninstall then exit;
  if not RegQueryStringValue(HKEY_CURRENT_USER, 'Environment', 'Path', Path) then exit;
  Dir := ExpandConstant('{app}\bin');
  { A leading ';' makes the first entry look like the others: ";a;dir;b" loses ";dir". }
  Path := ';' + Path;
  Start := Pos(';' + Lowercase(Dir), Lowercase(Path));
  if Start = 0 then exit;
  Delete(Path, Start, Length(Dir) + 1);
  Delete(Path, 1, 1);
  RegWriteExpandStringValue(HKEY_CURRENT_USER, 'Environment', 'Path', Path);
end;
