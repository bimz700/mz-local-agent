; MzLocalAgent-Uninstaller.exe — uninstaller mandiri Mz Local Agent (Windows).
; Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI). Lisensi MIT.
; Build: makensis build/uninstaller.nsi   (output: dist/MzLocalAgent-Uninstaller.exe)
; Perilaku:
;   - Mematikan proses Mz Local Agent + llama-server yang nyangkut.
;   - Menghapus folder instalasi + shortcut Desktop/Start Menu.
;   - Membersihkan entri registry uninstall (HKCU + HKLM).
;   - Data di %APPDATA%\mz-local-agent HANYA dihapus bila user menjawab Ya
;     secara eksplisit (default: Tidak; mode silent tidak menghapus data).
Unicode True
RequestExecutionLevel user
SetCompressor /SOLID lzma

!include "MUI2.nsh"
!include "LogicLib.nsh"

!ifndef OUTFILE
  !define OUTFILE "..\dist\MzLocalAgent-Uninstaller.exe"
!endif

Name "Mz Local Agent — Uninstaller"
OutFile "${OUTFILE}"
InstallDir "$LOCALAPPDATA\Programs\Mz Local Agent"
BrandingText "Mz Local Agent · Bima Aldyansyah bersama Muse (Meta AI)"
VIProductVersion "1.7.1.0"
VIAddVersionKey "ProductName" "Mz Local Agent Uninstaller"
VIAddVersionKey "CompanyName" "Bima Aldyansyah"
VIAddVersionKey "FileDescription" "Uninstaller mandiri Mz Local Agent"
VIAddVersionKey "FileVersion" "1.7.1"

!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_LANGUAGE "Indonesian"
!insertmacro MUI_LANGUAGE "English"

Var InstallDirFound

; Hapus folder instalasi hanya bila benar folder Mz Local Agent.
Function DeleteInstallDir
  Exch $0
  ${If} $0 == ""
    Goto done
  ${EndIf}
  ${If} ${FileExists} "$0\Mz Local Agent.exe"
  ${OrIf} ${FileExists} "$0\resources\app.asar"
    DetailPrint "Menghapus folder instalasi: $0"
    RMDir /r "$0"
  ${Else}
    DetailPrint "Lewati folder tidak dikenal: $0"
  ${EndIf}
  done:
  Pop $0
FunctionEnd

; Cari + bersihkan entri registry uninstall berdasarkan DisplayName.
; $1 = root key (HKCU/HKLM tidak bisa variabel; dua fungsi terpisah di bawah).
Function CleanRegistryHKCU
  StrCpy $2 0
  loop:
    EnumRegKey $3 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall" $2
    StrCmp $3 "" done
    ReadRegStr $4 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3" "DisplayName"
    StrCmp $4 "Mz Local Agent" 0 next
      ReadRegStr $5 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3" "InstallLocation"
      ${If} $5 != ""
        StrCpy $InstallDirFound $5
      ${EndIf}
      DetailPrint "Menghapus entri registry HKCU: $3"
      DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3"
      Goto loop ; indeks sama, kunci berikutnya bergeser
    next:
    IntOp $2 $2 + 1
    Goto loop
  done:
FunctionEnd

Function CleanRegistryHKLM
  StrCpy $2 0
  loop:
    EnumRegKey $3 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall" $2
    StrCmp $3 "" done
    ReadRegStr $4 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3" "DisplayName"
    StrCmp $4 "Mz Local Agent" 0 next
      ReadRegStr $5 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3" "InstallLocation"
      ${If} $5 != ""
        StrCpy $InstallDirFound $5
      ${EndIf}
      DetailPrint "Menghapus entri registry HKLM: $3"
      DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\$3"
      Goto loop
    next:
    IntOp $2 $2 + 1
    Goto loop
  done:
FunctionEnd

Section "Uninstall Mz Local Agent" SecMain
  SetOutPath "$TEMP"

  DetailPrint "Mematikan proses Mz Local Agent dan llama-server..."
  nsExec::ExecToLog 'taskkill /IM "Mz Local Agent.exe" /T /F'
  nsExec::ExecToLog 'taskkill /IM "llama-server.exe" /T /F'
  Sleep 800

  StrCpy $InstallDirFound ""
  Call CleanRegistryHKCU
  Call CleanRegistryHKLM

  ; Folder dari registry + lokasi bawaan electron-builder NSIS.
  Push $InstallDirFound
  Call DeleteInstallDir
  Push "$LOCALAPPDATA\Programs\Mz Local Agent"
  Call DeleteInstallDir
  Push "$PROGRAMFILES64\Mz Local Agent"
  Call DeleteInstallDir
  Push "$PROGRAMFILES\Mz Local Agent"
  Call DeleteInstallDir

  DetailPrint "Menghapus shortcut..."
  Delete "$DESKTOP\Mz Local Agent.lnk"
  Delete "$SMPROGRAMS\Mz Local Agent.lnk"
  RMDir /r "$SMPROGRAMS\Mz Local Agent"
  Delete "$APPDATA\Microsoft\Windows\Start Menu\Programs\Mz Local Agent.lnk"
  RMDir /r "$APPDATA\Microsoft\Windows\Start Menu\Programs\Mz Local Agent"

  ; Sisa registry aplikasi (bukan data user).
  DeleteRegKey HKCU "Software\com.mz.agent.desktop"
  DeleteRegKey HKCU "Software\Mz Local Agent"

  ; Data user: tanya eksplisit, default TIDAK. Silent = tidak hapus.
  ${IfNot} ${Silent}
    MessageBox MB_YESNO|MB_DEFBUTTON2|MB_ICONQUESTION \
      "Hapus juga data Mz Local Agent di %APPDATA%\mz-local-agent?$\n$\nData berisi percakapan, pengaturan, model local terdownload, dan galeri. Pilih Tidak untuk menyimpannya (bisa dipakai lagi bila install ulang)." \
      IDYES deleteData IDNO keepData
    deleteData:
      DetailPrint "Menghapus data user atas konfirmasi eksplisit..."
      RMDir /r "$APPDATA\mz-local-agent"
      RMDir /r "$APPDATA\Mz Local Agent"
      Goto dataDone
    keepData:
      DetailPrint "Data user disimpan di %APPDATA%\mz-local-agent"
    dataDone:
  ${Else}
    DetailPrint "Mode silent: data user tidak dihapus."
  ${EndIf}

  DetailPrint "Mz Local Agent selesai di-uninstall."
SectionEnd
