; Hasta la 0.7.2 la app se instalaba con el nombre «bookos-player». Al pasar a
; «BookOS Player», NSIS la trata como otra aplicación (otra carpeta y otra
; clave de desinstalación): sin esto quedaban las dos en «Aplicaciones» y con
; dos accesos directos, también al actualizar desde la propia app.
;
; Se ejecuta el desinstalador viejo en silencio antes de copiar la versión
; nueva. En modo silencioso no borra datos: el estado vive en
; %APPDATA%\bookos-player y ese desinstalador solo toca las carpetas del
; identificador, y solo si se marca su casilla.
!macro NSIS_HOOK_PREINSTALL
  Push $R8
  Push $R9
  ReadRegStr $R8 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\bookos-player" "InstallLocation"
  ${If} $R8 != ""
    ; Tauri guarda la ruta entre comillas.
    nsis_tauri_utils::StrReplace "$R8" '"' ''
    Pop $R8
    ${If} ${FileExists} "$R8\uninstall.exe"
      ; Con _?= espera a que acabe en vez de copiarse a %TEMP% y volver al
      ; momento; a cambio no se borra a sí mismo, así que se borra aquí.
      ExecWait '"$R8\uninstall.exe" /S _?=$R8' $R9
      Delete "$R8\uninstall.exe"
      RMDir "$R8"
    ${EndIf}
    DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\bookos-player"
  ${EndIf}
  Pop $R9
  Pop $R8
!macroend
