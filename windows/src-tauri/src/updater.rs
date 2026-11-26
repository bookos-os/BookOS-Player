//! Auto-actualizador solo para Windows mediante GitHub Releases.

use serde::Serialize;
use tauri::ipc::Channel;

#[derive(Serialize)]
pub(crate) struct InfoActualizacion {
    version: String,
    actual: String,
    notas: Option<String>,
    fecha: Option<String>,
}

#[derive(Clone, Serialize)]
#[serde(tag = "fase", rename_all = "snake_case")]
pub(crate) enum AvanceActualizacion {
    Preparando,
    Descargando { bytes: u64, total: Option<u64> },
    Instalando,
}

#[cfg(windows)]
#[derive(Default)]
pub(crate) struct EstadoActualizacion(std::sync::Mutex<Option<tauri_plugin_updater::Update>>);

#[cfg(not(windows))]
#[derive(Default)]
pub(crate) struct EstadoActualizacion;

#[tauri::command]
pub(crate) fn version_app(app: tauri::AppHandle) -> String {
    app.package_info().version.to_string()
}

#[tauri::command]
pub(crate) async fn buscar_actualizacion(
    app: tauri::AppHandle,
    estado: tauri::State<'_, EstadoActualizacion>,
) -> Result<Option<InfoActualizacion>, String> {
    #[cfg(windows)]
    {
        use tauri_plugin_updater::UpdaterExt;
        let actualizacion = app
            .updater()
            .map_err(|e| e.to_string())?
            .check()
            .await
            .map_err(|e| e.to_string())?;
        let info = actualizacion.as_ref().map(|act| InfoActualizacion {
            version: act.version.clone(),
            actual: act.current_version.clone(),
            notas: act.body.clone(),
            fecha: act.date.map(|d| d.to_string()),
        });
        let mut guardado = estado.0.lock().map_err(|e| e.to_string())?;
        *guardado = actualizacion;
        Ok(info)
    }
    #[cfg(not(windows))]
    {
        let _ = (app, estado);
        Ok(None)
    }
}

#[tauri::command]
pub(crate) async fn instalar_actualizacion(
    app: tauri::AppHandle,
    estado: tauri::State<'_, EstadoActualizacion>,
    progreso: Channel<AvanceActualizacion>,
) -> Result<(), String> {
    #[cfg(windows)]
    {
        use tauri_plugin_updater::UpdaterExt;
        let _ = progreso.send(AvanceActualizacion::Preparando);
        let pendiente = {
            let mut guardado = estado.0.lock().map_err(|e| e.to_string())?;
            guardado.take()
        };
        let actualizacion = match pendiente {
            Some(act) => act,
            None => app
                .updater()
                .map_err(|e| e.to_string())?
                .check()
                .await
                .map_err(|e| e.to_string())?
                .ok_or_else(|| "No hay ninguna actualización pendiente".to_string())?,
        };
        let progreso_chunk = progreso.clone();
        let progreso_fin = progreso;
        let mut descargados: u64 = 0;
        actualizacion
            .download_and_install(
                move |trozo, total| {
                    descargados += trozo as u64;
                    let _ = progreso_chunk.send(AvanceActualizacion::Descargando {
                        bytes: descargados,
                        total,
                    });
                },
                move || {
                    let _ = progreso_fin.send(AvanceActualizacion::Instalando);
                },
            )
            .await
            .map_err(|e| e.to_string())?;
        app.restart();
    }
    #[cfg(not(windows))]
    {
        let _ = (app, estado, progreso);
        Err("Las actualizaciones automáticas solo están disponibles en Windows".into())
    }
}
