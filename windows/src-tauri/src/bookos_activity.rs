//! La isla de actividades es del escritorio BookOS, que solo existe en Linux.
//! Los comandos se quedan para que el front no tenga que saber dónde corre;
//! `false` es lo mismo que contesta la versión Linux cuando no hay escritorio.

#[tauri::command]
pub fn bookos_activity_publish(app_id: String, kind: String, state: serde_json::Value) -> bool {
    let _ = (app_id, kind, state);
    false
}

#[tauri::command]
pub fn bookos_activity_close(app_id: String) -> bool {
    let _ = app_id;
    false
}

pub fn listen(_app: tauri::AppHandle, _app_id: &'static str) {}
