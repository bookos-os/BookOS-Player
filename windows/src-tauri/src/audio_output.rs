//! En Windows no hay PulseAudio a quien preguntar por el flujo de la app.
//! WebView2 reproduce siempre por el dispositivo por defecto del rol
//! «multimedia», así que ese es el que suena de verdad y no hace falta
//! seguir el flujo como en Linux.

use serde::Serialize;
use windows::Win32::Devices::FunctionDiscovery::PKEY_Device_FriendlyName;
use windows::Win32::Media::Audio::{eMultimedia, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
use windows::Win32::System::Com::StructuredStorage::PropVariantToString;
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CLSCTX_ALL, COINIT_MULTITHREADED, STGM_READ,
};

#[derive(Serialize)]
pub(crate) struct Dispositivo {
    nombre: String,
    puerto: Option<String>,
    predeterminada: bool,
    ruta: Option<String>,
    codec_bluetooth: Option<String>,
}

fn nombre_salida_por_defecto() -> windows::core::Result<String> {
    // El hilo de spawn_blocking no tiene COM iniciado. Si ya lo estaba en otro
    // modo devuelve RPC_E_CHANGED_MODE, que no impide crear el enumerador:
    // por eso no se mira el resultado.
    let _ = unsafe { CoInitializeEx(None, COINIT_MULTITHREADED) };
    let enumerador: IMMDeviceEnumerator =
        unsafe { CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)? };
    let dispositivo = unsafe { enumerador.GetDefaultAudioEndpoint(eRender, eMultimedia)? };
    let propiedades = unsafe { dispositivo.OpenPropertyStore(STGM_READ)? };
    let valor = unsafe { propiedades.GetValue(&PKEY_Device_FriendlyName)? };
    // 256 cubre de sobra un nombre de dispositivo; si no cabe, falla y se
    // muestra «desconocido» en vez de un nombre cortado.
    let mut texto = [0u16; 256];
    unsafe { PropVariantToString(&valor, &mut texto)? };
    let largo = texto.iter().position(|&c| c == 0).unwrap_or(texto.len());
    Ok(String::from_utf16_lossy(&texto[..largo]))
}

#[tauri::command]
pub(crate) async fn read_audio_output() -> Option<Dispositivo> {
    tauri::async_runtime::spawn_blocking(|| {
        let nombre = nombre_salida_por_defecto()
            .inspect_err(|e| log::warn!("No se pudo leer la salida de audio: {e}"))
            .ok()?;
        Some(Dispositivo {
            nombre,
            puerto: None,
            // Es la salida que suena, no un respaldo: en Linux `true` avisa de
            // que no se encontró el flujo propio y se tomó la de por defecto.
            predeterminada: false,
            ruta: None,
            codec_bluetooth: None,
        })
    })
    .await
    .ok()
    .flatten()
}
