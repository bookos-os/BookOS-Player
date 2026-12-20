//! Rich Presence por el socket local de Discord. El protocolo son cuatro bytes
//! de operación, cuatro de longitud y un JSON: no merece una dependencia.

use serde_json::{json, Value};
use std::fs::{File, OpenOptions};
use std::io::{self, Read, Write};
use std::os::windows::io::AsRawHandle;
use std::sync::mpsc::{self, RecvTimeoutError, Sender};
use std::sync::OnceLock;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tauri::{AppHandle, Emitter};
use windows::Win32::{Foundation::HANDLE, System::Pipes::PeekNamedPipe};

const SALUDO: u32 = 0;
const ORDEN: u32 = 1;
const CIERRE: u32 = 2;
const PING: u32 = 3;
const PONG: u32 = 4;

#[derive(Clone, Copy, PartialEq, serde::Serialize)]
#[serde(rename_all = "snake_case")]
enum Estado {
    Desactivado,
    SinCliente,
    Rechazado,
    Conectado,
    Publicando,
}

#[derive(Default, serde::Deserialize)]
pub(crate) struct PlayerState {
    status: String,
    position: i64,
    index: i32,
    queue: Vec<Track>,
    discord_app_id: String,
    discord_art: String,
    discord_video_id: String,
}

#[derive(Default, serde::Deserialize)]
struct Track {
    title: String,
    artist: String,
    album: String,
    length: i64,
}

struct Pedido {
    app_id: String,
    /// `Null` quita la actividad.
    actividad: Value,
}

/// No bloquea: el socket lo atiende un hilo propio.
pub(crate) fn publicar(app: &AppHandle, estado: &PlayerState) {
    static CANAL: OnceLock<Sender<Pedido>> = OnceLock::new();
    // Sin identificador nunca se arranca el hilo; después sí hay que avisarle
    // de que se ha borrado.
    if estado.discord_app_id.is_empty() && CANAL.get().is_none() {
        return;
    }
    let canal = CANAL.get_or_init(|| {
        let (envio, recibo) = mpsc::channel::<Pedido>();
        let app = app.clone();
        std::thread::spawn(move || atender(recibo, &app));
        envio
    });
    let ahora = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as i64);
    let _ = canal.send(Pedido {
        app_id: estado.discord_app_id.clone(),
        actividad: actividad(estado, ahora),
    });
}

/// Discord rechaza textos de menos de 2 o más de 128 caracteres.
fn texto(t: &str) -> String {
    let mut corto: String = t.chars().take(128).collect();
    while corto.chars().count() < 2 {
        corto.push('\u{2800}');
    }
    corto
}

fn actividad(estado: &PlayerState, ahora_ms: i64) -> Value {
    let pista = usize::try_from(estado.index)
        .ok()
        .and_then(|i| estado.queue.get(i));
    let Some(pista) = pista.filter(|_| estado.status == "Playing") else {
        return Value::Null;
    };
    // MPRIS va en microsegundos y Discord en milisegundos.
    let inicio = ahora_ms - estado.position / 1000;
    let mut actividad = json!({
        // 2 = «Escuchando».
        "type": 2,
        "details": texto(&pista.title),
        "timestamps": { "start": inicio },
    });
    if !pista.artist.is_empty() {
        actividad["state"] = texto(&pista.artist).into();
    }
    if pista.length > 0 {
        actividad["timestamps"]["end"] = (inicio + pista.length / 1000).into();
    }
    if estado.discord_art.starts_with("https://") && estado.discord_art.len() <= 256 {
        actividad["assets"] = json!({ "large_image": estado.discord_art });
        if !pista.album.is_empty() {
            actividad["assets"]["large_text"] = texto(&pista.album).into();
        }
    }
    let video = &estado.discord_video_id;
    if video.len() == 11
        && video
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'_')
    {
        actividad["details_url"] = format!("https://music.youtube.com/watch?v={video}").into();
    }
    actividad
}

/// El inicio se recalcula en cada latido y baila unos milisegundos; solo un
/// salto de verdad (buscar en la canción) merece otro envío.
fn equivalentes(a: &Value, b: &Value) -> bool {
    let inicio = |v: &Value| v["timestamps"]["start"].as_i64().unwrap_or(0);
    let duracion = |v: &Value| v["timestamps"]["end"].as_i64().map(|fin| fin - inicio(v));
    (inicio(a) - inicio(b)).abs() < 2000
        && duracion(a) == duracion(b)
        && ["details", "state", "assets", "details_url"]
            .iter()
            .all(|k| a[k] == b[k])
        && a.is_null() == b.is_null()
}

fn atender(recibo: mpsc::Receiver<Pedido>, app: &AppHandle) {
    let mut conexion = None;
    let mut app_id = String::new();
    let mut enviado = Value::Null;
    let mut pedido = Pedido {
        app_id: String::new(),
        actividad: Value::Null,
    };
    let mut proxima_conexion = Instant::now();
    let mut proximo_envio = Instant::now();
    let mut proximo_ping = Instant::now();
    let mut nonce = 0u64;
    let mut ultimo_estado = None;
    let mut informar = |id: &str, estado| {
        if ultimo_estado
            .as_ref()
            .is_some_and(|(anterior, valor)| anterior == id && *valor == estado)
        {
            return;
        }
        ultimo_estado = Some((id.to_owned(), estado));
        if let Err(error) = app.emit("discord://estado", json!({ "id": id, "estado": estado })) {
            log::warn!("No se pudo actualizar el estado de Discord: {error}");
        }
    };
    loop {
        match recibo.recv_timeout(Duration::from_secs(1)) {
            Ok(nuevo) => pedido = nuevo,
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
        while let Ok(nuevo) = recibo.try_recv() {
            pedido = nuevo;
        }
        let ahora = Instant::now();
        if app_id != pedido.app_id {
            // Al cerrar el socket Discord retira la actividad.
            conexion = None;
            enviado = Value::Null;
            app_id.clone_from(&pedido.app_id);
            proxima_conexion = ahora;
            proximo_envio = ahora;
        }
        if app_id.is_empty() {
            informar(&app_id, Estado::Desactivado);
            continue;
        }
        if !app_id.parse::<u64>().is_ok_and(|id| id > 0) {
            informar(&app_id, Estado::Rechazado);
            continue;
        }
        if conexion.is_none() {
            if ahora < proxima_conexion {
                continue;
            }
            proxima_conexion = ahora + Duration::from_secs(10);
            match conectar(&app_id) {
                Ok(socket) => {
                    conexion = Some(socket);
                    proximo_ping = ahora + Duration::from_secs(10);
                    informar(&app_id, Estado::Conectado);
                }
                Err(error) => {
                    informar(&app_id, estado_error(&error));
                    continue;
                }
            }
        }
        let Some(socket) = conexion.as_mut() else {
            continue;
        };
        let resultado = if ahora >= proximo_envio && !equivalentes(&enviado, &pedido.actividad) {
            nonce += 1;
            let orden = json!({
                "cmd": "SET_ACTIVITY",
                "args": { "pid": std::process::id(), "activity": pedido.actividad },
                "nonce": nonce.to_string(),
            });
            let resultado = intercambiar(socket, ORDEN, &orden);
            if resultado.is_ok() {
                enviado = pedido.actividad.clone();
                informar(
                    &app_id,
                    if enviado.is_null() {
                        Estado::Conectado
                    } else {
                        Estado::Publicando
                    },
                );
            }
            // Discord admite 5 cambios por 20 s. Mientras tanto queda el último pedido.
            proximo_envio = ahora + Duration::from_secs(4);
            resultado
        } else if ahora >= proximo_ping {
            // Si el cliente reinicia con la misma canción, la deduplicación
            // seguiría comparando contra lo que recibió el socket anterior.
            proximo_ping = ahora + Duration::from_secs(10);
            intercambiar(socket, PING, &json!({}))
        } else {
            continue;
        };
        if let Err(error) = resultado {
            informar(&app_id, estado_error(&error));
            log::warn!("Se interrumpió el Rich Presence de Discord: {error}");
            conexion = None;
            enviado = Value::Null;
        }
    }
}

fn estado_error(error: &io::Error) -> Estado {
    if error.kind() == io::ErrorKind::PermissionDenied {
        Estado::Rechazado
    } else {
        Estado::SinCliente
    }
}

fn conectar(app_id: &str) -> io::Result<File> {
    let mut ultimo_error = io::Error::from(io::ErrorKind::NotFound);
    for indice in 0..10 {
        let ruta = format!(r"\\.\pipe\discord-ipc-{indice}");
        if let Ok(mut canal) = OpenOptions::new().read(true).write(true).open(ruta) {
            match intercambiar(&mut canal, SALUDO, &json!({ "v": 1, "client_id": app_id })) {
                Ok(()) => return Ok(canal),
                Err(error) => ultimo_error = error,
            }
        }
    }
    Err(ultimo_error)
}

fn leer_con_plazo(canal: &mut File, datos: &mut [u8]) -> io::Result<()> {
    let vence = Instant::now() + Duration::from_secs(3);
    let mut leidos = 0;
    while leidos < datos.len() {
        let mut disponibles = 0;
        // La lectura síncrona de una tubería no tiene plazo propio.
        unsafe {
            PeekNamedPipe(
                HANDLE(canal.as_raw_handle()),
                None,
                0,
                None,
                Some(&mut disponibles),
                None,
            )
        }
        .map_err(io::Error::other)?;
        if disponibles != 0 {
            let fin = datos.len().min(leidos + disponibles as usize);
            canal.read_exact(&mut datos[leidos..fin])?;
            leidos = fin;
        } else if Instant::now() >= vence {
            return Err(io::ErrorKind::TimedOut.into());
        } else {
            std::thread::sleep(Duration::from_millis(15));
        }
    }
    Ok(())
}

/// Envía y consume la respuesta: sin leerlas, el búfer acabaría lleno.
fn intercambiar(socket: &mut File, operacion: u32, cuerpo: &Value) -> io::Result<()> {
    escribir_trama(socket, operacion, cuerpo.to_string().as_bytes())?;
    for _ in 0..16 {
        let (tipo, datos) = leer_trama(socket)?;
        if tipo == PING {
            escribir_trama(socket, PONG, &datos)?;
            continue;
        }
        if tipo == PONG && operacion == PING {
            return Ok(());
        }
        let respuesta: Value = serde_json::from_slice(&datos)?;
        if tipo == CIERRE || respuesta["evt"] == "ERROR" {
            return Err(io::Error::new(
                io::ErrorKind::PermissionDenied,
                respuesta["data"]["message"]
                    .as_str()
                    .unwrap_or("Discord rechazó la petición"),
            ));
        }
        if tipo == ORDEN
            && (operacion == SALUDO && respuesta["evt"] == "READY"
                || operacion == ORDEN && respuesta["nonce"] == cuerpo["nonce"])
        {
            return Ok(());
        }
    }
    Err(io::Error::new(
        io::ErrorKind::InvalidData,
        "Discord no confirmó la petición",
    ))
}

fn escribir_trama(socket: &mut File, operacion: u32, datos: &[u8]) -> io::Result<()> {
    let mut trama = Vec::with_capacity(8 + datos.len());
    trama.extend(operacion.to_le_bytes());
    trama.extend((datos.len() as u32).to_le_bytes());
    trama.extend_from_slice(datos);
    socket.write_all(&trama)
}

fn leer_trama(socket: &mut File) -> io::Result<(u32, Vec<u8>)> {
    let mut cabecera = [0; 8];
    leer_con_plazo(socket, &mut cabecera)?;
    let [a, b, c, d, e, f, g, h] = cabecera;
    let largo = u32::from_le_bytes([e, f, g, h]);
    if largo > 64 * 1024 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "Respuesta de Discord demasiado grande",
        ));
    }
    let mut respuesta = vec![0; largo as usize];
    leer_con_plazo(socket, &mut respuesta)?;
    Ok((u32::from_le_bytes([a, b, c, d]), respuesta))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn solo_un_salto_de_verdad_reenvia() {
        let a = json!({ "details": "x", "timestamps": { "start": 10_000 } });
        let cerca = json!({ "details": "x", "timestamps": { "start": 10_900 } });
        let lejos = json!({ "details": "x", "timestamps": { "start": 40_000 } });
        assert!(equivalentes(&a, &cerca));
        assert!(!equivalentes(&a, &lejos));
        assert!(!equivalentes(&a, &Value::Null));
    }

    #[test]
    fn publica_la_escucha_y_la_retira_al_pausar() {
        let mut estado = PlayerState {
            status: "Playing".into(),
            position: 15_000_000,
            discord_video_id: "FGBhQbmPwH8".into(),
            queue: vec![Track {
                title: "Canción".into(),
                artist: "Artista".into(),
                length: 60_000_000,
                ..Default::default()
            }],
            ..Default::default()
        };
        let publicada = actividad(&estado, 100_000);
        assert_eq!(publicada["type"], 2);
        assert_eq!(publicada["details"], "Canción");
        assert_eq!(publicada["state"], "Artista");
        assert_eq!(
            publicada["details_url"],
            "https://music.youtube.com/watch?v=FGBhQbmPwH8"
        );
        assert_eq!(
            publicada["timestamps"],
            json!({ "start": 85_000, "end": 145_000 })
        );
        estado.status = "Paused".into();
        assert_eq!(actividad(&estado, 100_000), Value::Null);
    }
}
