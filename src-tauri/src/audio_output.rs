use serde::{Deserialize, Serialize};
use std::{fs, process::Command};

#[derive(Deserialize)]
struct Puerto {
    name: String,
    description: String,
}

#[derive(Deserialize)]
struct Salida {
    index: u32,
    name: String,
    description: String,
    active_port: Option<String>,
    #[serde(default)]
    ports: Vec<Puerto>,
    #[serde(default)]
    properties: serde_json::Value,
}

#[derive(Deserialize)]
struct Flujo {
    index: u32,
    sink: u32,
    corked: bool,
    #[serde(default)]
    properties: serde_json::Value,
}

#[derive(Serialize)]
pub(crate) struct Dispositivo {
    nombre: String,
    puerto: Option<String>,
    predeterminada: bool,
    ruta: Option<String>,
    /// Códec A2DP negociado (`api.bluez5.codec`): "BASC", "AAC", "SBC"…
    codec_bluetooth: Option<String>,
}

fn consultar_pulse(argumentos: &[&str]) -> Option<Vec<u8>> {
    let salida = Command::new("pactl").args(argumentos).output().ok()?;
    salida.status.success().then_some(salida.stdout)
}

fn pertenece_a_bookos(flujo: &Flujo) -> bool {
    if flujo.properties["application.id"].as_str() == Some("com.bookos.player") {
        return true;
    }
    let Some(mut pid) = flujo.properties["application.process.id"]
        .as_str()
        .and_then(|pid| pid.parse::<u32>().ok())
    else {
        return false;
    };
    // El flujo puede pertenecer al proceso multimedia de WebKitGTK.
    for _ in 0..16 {
        if pid == std::process::id() {
            return true;
        }
        let Some(padre) = fs::read_to_string(format!("/proc/{pid}/status"))
            .ok()
            .and_then(|estado| {
                estado
                    .lines()
                    .find_map(|linea| linea.strip_prefix("PPid:"))?
                    .trim()
                    .parse::<u32>()
                    .ok()
            })
            .filter(|&padre| padre > 1 && padre != pid)
        else {
            return false;
        };
        pid = padre;
    }
    false
}

fn seleccionar_salida(
    salidas: &[Salida],
    flujo: Option<u32>,
    nombre_predeterminado: Option<&str>,
) -> Option<Dispositivo> {
    let activa = flujo.and_then(|id| salidas.iter().find(|salida| salida.index == id));
    let por_defecto = nombre_predeterminado
        .and_then(|nombre| salidas.iter().find(|salida| salida.name == nombre));

    let (salida, predeterminada, ruta) = match (activa, por_defecto) {
        (Some(activa), Some(por_defecto))
            if activa.properties["node.virtual"].as_str() == Some("true")
                && activa.index != por_defecto.index =>
        {
            // Un filtro de efectos es una ruta, no identifica por sí solo
            // el hardware. Mostramos también la salida por defecto como tal.
            (por_defecto, true, Some(activa.description.clone()))
        }
        (Some(activa), _) => (activa, false, None),
        (None, Some(por_defecto)) => (por_defecto, true, None),
        (None, None) => return None,
    };
    let puerto = salida
        .active_port
        .as_deref()
        .and_then(|nombre| salida.ports.iter().find(|puerto| puerto.name == nombre));
    Some(Dispositivo {
        nombre: salida.description.clone(),
        puerto: puerto.map(|puerto| puerto.description.clone()),
        predeterminada,
        ruta,
        codec_bluetooth: salida.properties["api.bluez5.codec"]
            .as_str()
            .map(str::to_uppercase),
    })
}

#[tauri::command]
pub(crate) async fn read_audio_output() -> Option<Dispositivo> {
    tauri::async_runtime::spawn_blocking(|| {
        let salidas = consultar_pulse(&["-f", "json", "list", "sinks"])?;
        let salidas: Vec<Salida> = serde_json::from_slice(&salidas).ok()?;
        let flujo = consultar_pulse(&["-f", "json", "list", "sink-inputs"])
            .and_then(|datos| serde_json::from_slice::<Vec<Flujo>>(&datos).ok())
            .and_then(|flujos| {
                flujos
                    .into_iter()
                    .filter(pertenece_a_bookos)
                    .max_by_key(|flujo| (!flujo.corked, flujo.index))
            });
        let por_defecto = consultar_pulse(&["get-default-sink"])
            .and_then(|nombre| String::from_utf8(nombre).ok());
        seleccionar_salida(
            &salidas,
            flujo.map(|flujo| flujo.sink),
            por_defecto.as_deref().map(str::trim),
        )
    })
    .await
    .ok()
    .flatten()
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn distingue_la_salida_del_flujo_y_la_predeterminada() -> Result<(), serde_json::Error> {
        let salidas: Vec<Salida> = serde_json::from_str(
            r#"[
                {"index":1,"name":"usb","description":"DAC USB"},
                {"index":2,"name":"speaker","description":"Altavoces"},
                {"index":3,"name":"filter","description":"Efectos","properties":{"node.virtual":"true"}}
            ]"#,
        )?;
        let real = seleccionar_salida(&salidas, Some(1), Some("speaker"))
            .expect("el flujo referencia al DAC de la muestra");
        assert_eq!(real.nombre, "DAC USB");
        assert!(!real.predeterminada);
        let filtro = seleccionar_salida(&salidas, Some(3), Some("speaker"))
            .expect("la muestra tiene salida virtual y salida predeterminada");
        assert_eq!(filtro.nombre, "Altavoces");
        assert_eq!(filtro.ruta.as_deref(), Some("Efectos"));
        assert!(filtro.predeterminada);
        Ok(())
    }
}
