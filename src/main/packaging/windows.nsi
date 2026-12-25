; Per-user installer for the Windows app image. Like the jpackage installer, it
; installs to %LOCALAPPDATA%\KoLmafia and adds a desktop shortcut.
; The windowsInstaller task in build.gradle.kts defines NAME, VERSION, COPYRIGHT, APP_DIR, ICON, SIZE_KB and OUTPUT.
Unicode true
SetCompressor /SOLID lzma
SetCompressorDictSize 64
RequestExecutionLevel user

Name "${NAME}"
OutFile "${OUTPUT}"
Icon "${ICON}"
UninstallIcon "${ICON}"
InstallDir "$LOCALAPPDATA\${NAME}"

VIProductVersion "${VERSION}.0"
VIAddVersionKey ProductName "${NAME} Installer"
VIAddVersionKey ProductVersion "${VERSION}"
VIAddVersionKey FileVersion "${VERSION}"
VIAddVersionKey FileDescription "${NAME} Installer"
VIAddVersionKey OriginalFilename "${NAME}-${VERSION}.exe"
VIAddVersionKey LegalCopyright "${COPYRIGHT}"

!define UNINSTALL_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\${NAME}"
!define LAUNCHER "$INSTDIR\${NAME}.exe"
!define UNINSTALLER "$INSTDIR\uninstall.exe"

; -DuseCWDasROOT makes the install folder the data folder too, so only the installed parts are replaced or removed.
!macro RemoveAppImage
  RMDir /r "$INSTDIR\app"
  RMDir /r "$INSTDIR\runtime"
!macroend

Page instfiles
UninstPage uninstConfirm
UninstPage instfiles

Section
  !insertmacro RemoveAppImage
  SetOutPath "$INSTDIR"
  File /r "${APP_DIR}/*"
  WriteUninstaller "${UNINSTALLER}"

  SetOutPath "$INSTDIR"
  CreateShortCut "$DESKTOP\${NAME}.lnk" "${LAUNCHER}"

  WriteRegStr HKCU "${UNINSTALL_KEY}" DisplayName "${NAME}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" DisplayVersion "${VERSION}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" DisplayIcon "${LAUNCHER}"
  WriteRegStr HKCU "${UNINSTALL_KEY}" InstallLocation "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_KEY}" URLInfoAbout "https://kolmafia.us/"
  WriteRegStr HKCU "${UNINSTALL_KEY}" UninstallString '"${UNINSTALLER}"'
  WriteRegStr HKCU "${UNINSTALL_KEY}" QuietUninstallString '"${UNINSTALLER}" /S'
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" EstimatedSize ${SIZE_KB}
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" NoModify 1
  WriteRegDWORD HKCU "${UNINSTALL_KEY}" NoRepair 1
SectionEnd

Section Uninstall
  Delete "$DESKTOP\${NAME}.lnk"
  !insertmacro RemoveAppImage
  Delete "${LAUNCHER}"
  Delete "${UNINSTALLER}"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "${UNINSTALL_KEY}"
SectionEnd
