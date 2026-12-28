; CDCsvParser-setup.exe: puts the packaged folder under the user's own programs. No administrator, nothing outside the user's account.
;   makensis -DSOURCE=<the packaged folder> -DOUT=<setup.exe> -DNAME="<build name>" installer.nsi
; The data (%LOCALAPPDATA%\CDCsvParser) is another folder: neither an update nor an uninstall touches it.
Unicode true
!include MUI2.nsh
!include FileFunc.nsh
!include LogicLib.nsh

!define KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\CDCsvParser"
Name "CDCsvParser"
OutFile "${OUT}"
RequestExecutionLevel user
SetCompressor /SOLID lzma
InstallDir "$LOCALAPPDATA\Programs\CDCsvParser"
!define MUI_ICON "${__FILEDIR__}/../icons/icon.ico"
!define MUI_UNICON "${__FILEDIR__}/../icons/icon.ico"
!define MUI_FINISHPAGE_RUN "$INSTDIR\CDCsvParser.exe"
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "German"
LangString RUNNING ${LANG_ENGLISH} "CDCsvParser is still open. Close it, then choose Retry."
LangString RUNNING ${LANG_GERMAN} "CDCsvParser ist noch offen. Schließen Sie es und wählen Sie dann Wiederholen."

; Windows opens no program for writing while it runs: asked before anything is deleted. A silent run gives up (exit code 2).
!macro WAIT_CLOSED
  !define ID ${__COUNTER__}
  ${Do}
    IfFileExists "$INSTDIR\runtime\bin\javaw.exe" 0 closed_${ID}
    ClearErrors
    FileOpen $0 "$INSTDIR\runtime\bin\javaw.exe" a
    ${IfNot} ${Errors}
      FileClose $0
      ${Break}
    ${EndIf}
    MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "$(RUNNING)" /SD IDCANCEL IDRETRY again_${ID}
    SetErrorLevel 2
    Quit
    again_${ID}:
  ${Loop}
  closed_${ID}:
  !undef ID
!macroend

; Only what the package brings: a file someone else put there stays, and so does the folder then.
!macro DROP_FILES
  RMDir /r "$INSTDIR\app"
  RMDir /r "$INSTDIR\runtime"
  Delete "$INSTDIR\CDCsvParser.exe"
!macroend

Section
  !insertmacro WAIT_CLOSED
  ; The jars carry their hash in the name: the old ones would stay on the class path.
  !insertmacro DROP_FILES
  SetOutPath "$INSTDIR"
  File /r "${SOURCE}/*"
  WriteUninstaller "$INSTDIR\uninstall.exe"
  CreateShortcut "$SMPROGRAMS\CDCsvParser.lnk" "$INSTDIR\CDCsvParser.exe"
  WriteRegStr HKCU "${KEY}" "DisplayName" "CDCsvParser"
  WriteRegStr HKCU "${KEY}" "DisplayVersion" "${NAME}"
  WriteRegStr HKCU "${KEY}" "DisplayIcon" "$INSTDIR\CDCsvParser.exe"
  WriteRegStr HKCU "${KEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${KEY}" "UninstallString" '"$INSTDIR\uninstall.exe"'
  WriteRegStr HKCU "${KEY}" "QuietUninstallString" '"$INSTDIR\uninstall.exe" /S'
  WriteRegDWORD HKCU "${KEY}" "NoModify" 1
  WriteRegDWORD HKCU "${KEY}" "NoRepair" 1
  ${GetSize} "$INSTDIR" "/S=0K" $0 $1 $2
  WriteRegDWORD HKCU "${KEY}" "EstimatedSize" $0
SectionEnd

Section "Uninstall"
  !insertmacro WAIT_CLOSED
  !insertmacro DROP_FILES
  Delete "$INSTDIR\uninstall.exe"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\CDCsvParser.lnk"
  DeleteRegKey HKCU "${KEY}"
SectionEnd
