//! Rich Presence por el socket local de Discord. El protocolo son cuatro bytes
//! de operación, cuatro de longitud y un JSON: no merece una dependencia.

use serde_json::{json, Value};
use std::io::{self, Read, Write};
use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, RecvTimeoutError, Sender};
use std::sync::OnceLock;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tauri::{AppHandle, Emitter};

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

struct Pedido {
    app_id: String,
    /// `Null` quita la actividad.
    actividad: Value,
}

enum Mensaje {
    Pc(Pedido),
    Movil(Value),
}

static CANAL: OnceLock<Sender<Mensaje>> = OnceLock::new();
/// Si el usuario tiene Discord activado aquí; el móvil lo pregunta para avisar.
static ACTIVADO: AtomicBool = AtomicBool::new(false);
/// El móvil repite cada 15 s: tres latidos perdidos significan que ya no está.
const CADUCIDAD_MOVIL: Duration = Duration::from_secs(45);

/// No bloquea: el socket lo atiende un hilo propio.
pub(crate) fn publicar(app: &AppHandle, estado: &crate::mpris::PlayerState) {
    // Sin identificador nunca se arranca el hilo; después sí hay que avisarle
    // de que se ha borrado.
    if estado.discord_app_id.is_empty() && CANAL.get().is_none() {
        return;
    }
    ACTIVADO.store(!estado.discord_app_id.is_empty(), Ordering::Relaxed);
    let canal = CANAL.get_or_init(|| {
        let (envio, recibo) = mpsc::channel::<Mensaje>();
        let app = app.clone();
        std::thread::spawn(move || atender(recibo, &app));
        envio
    });
    let _ = canal.send(Mensaje::Pc(Pedido {
        app_id: estado.discord_app_id.clone(),
        actividad: actividad(estado, epoca_ms()),
    }));
}

/// Lo que suena en el móvil vinculado. No pasa por MPRIS: las teclas
/// multimedia del PC siguen mandando en su propio reproductor.
/// Devuelve si aquí hay Discord activado.
pub(crate) fn publicar_movil(peticion: &Value) -> bool {
    if let Some(canal) = CANAL.get() {
        let _ = canal.send(Mensaje::Movil(actividad_movil(peticion, epoca_ms())));
    }
    ACTIVADO.load(Ordering::Relaxed)
}

fn epoca_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as i64)
}

/// El móvil manda la posición y no el instante de inicio, para que un reloj
/// desajustado no descoloque la barra.
fn actividad_movil(p: &Value, ahora_ms: i64) -> Value {
    let texto = |clave: &str| p[clave].as_str().unwrap_or_default().to_owned();
    // Una semana como tope: evita desbordar al pasar a microsegundos.
    let micros = |clave: &str| p[clave].as_i64().unwrap_or(0).clamp(0, 604_800_000) * 1000;
    let titulo = texto("titulo");
    if titulo.is_empty() {
        return Value::Null;
    }
    let estado = crate::mpris::PlayerState {
        status: "Playing".into(),
        position: micros("posicion"),
        discord_art: texto("portada"),
        queue: vec![crate::mpris::Track {
            title: titulo,
            artist: texto("artista"),
            album: texto("album"),
            length: micros("duracion"),
            ..Default::default()
        }],
        ..Default::default()
    };
    actividad(&estado, ahora_ms)
}

fn elegir<'a>(pc: &'a Value, movil: &'a Value, edad_movil: Duration) -> &'a Value {
    if pc.is_null() && edad_movil < CADUCIDAD_MOVIL {
        movil
    } else {
        pc
    }
}

/// Discord rechaza textos de menos de 2 o más de 128 caracteres.
fn texto(t: &str) -> String {
    let mut corto: String = t.chars().take(128).collect();
    while corto.chars().count() < 2 {
        corto.push('\u{2800}');
    }
    corto
}

fn actividad(estado: &crate::mpris::PlayerState, ahora_ms: i64) -> Value {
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

fn atender(recibo: mpsc::Receiver<Mensaje>, app: &AppHandle) {
    let mut conexion = None;
    let mut app_id = String::new();
    let mut enviado = Value::Null;
    let mut pedido = Pedido {
        app_id: String::new(),
        actividad: Value::Null,
    };
    let mut movil = Value::Null;
    let mut visto_movil = Instant::now();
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
        let primero = match recibo.recv_timeout(Duration::from_secs(1)) {
            Ok(nuevo) => Some(nuevo),
            Err(RecvTimeoutError::Timeout) => None,
            Err(RecvTimeoutError::Disconnected) => return,
        };
        for mensaje in primero.into_iter().chain(recibo.try_iter()) {
            match mensaje {
                Mensaje::Pc(nuevo) => pedido = nuevo,
                Mensaje::Movil(actividad) => {
                    movil = actividad;
                    visto_movil = Instant::now();
                }
            }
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
        let deseada = elegir(&pedido.actividad, &movil, visto_movil.elapsed());
        let resultado = if ahora >= proximo_envio && !equivalentes(&enviado, deseada) {
            nonce += 1;
            let orden = json!({
                "cmd": "SET_ACTIVITY",
                "args": { "pid": std::process::id(), "activity": deseada },
                "nonce": nonce.to_string(),
            });
            let resultado = intercambiar(socket, ORDEN, &orden);
            if resultado.is_ok() {
                enviado = deseada.clone();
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

fn conectar(app_id: &str) -> io::Result<UnixStream> {
    let bases = ["XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"]
        .into_iter()
        .filter_map(std::env::var_os)
        .filter(|ruta| !ruta.is_empty())
        .map(PathBuf::from)
        .chain([PathBuf::from("/tmp")]);
    let carpetas = [
        "",
        "app/com.discordapp.Discord",
        "app/dev.vencord.Vesktop",
        "snap.discord",
        ".flatpak/dev.vencord.Vesktop/xdg-run",
    ];
    let mut ultimo_error = io::Error::from(io::ErrorKind::NotFound);
    for base in bases {
        for carpeta in carpetas {
            for n in 0..10 {
                let ruta = base.join(carpeta).join(format!("discord-ipc-{n}"));
                if let Ok(socket) = UnixStream::connect(ruta) {
                    match saludar(socket, app_id) {
                        Ok(socket) => return Ok(socket),
                        Err(error) => ultimo_error = error,
                    }
                }
            }
        }
    }
    Err(ultimo_error)
}

fn saludar(mut socket: UnixStream, app_id: &str) -> io::Result<UnixStream> {
    socket.set_read_timeout(Some(Duration::from_secs(3)))?;
    socket.set_write_timeout(Some(Duration::from_secs(3)))?;
    intercambiar(&mut socket, SALUDO, &json!({ "v": 1, "client_id": app_id }))?;
    Ok(socket)
}

/// Envía y consume la respuesta: sin leerlas, el búfer acabaría lleno.
fn intercambiar(socket: &mut UnixStream, operacion: u32, cuerpo: &Value) -> io::Result<()> {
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

fn escribir_trama(socket: &mut UnixStream, operacion: u32, datos: &[u8]) -> io::Result<()> {
    let mut trama = Vec::with_capacity(8 + datos.len());
    trama.extend(operacion.to_le_bytes());
    trama.extend((datos.len() as u32).to_le_bytes());
    trama.extend_from_slice(datos);
    socket.write_all(&trama)
}

fn leer_trama(socket: &mut UnixStream) -> io::Result<(u32, Vec<u8>)> {
    let mut cabecera = [0; 8];
    socket.read_exact(&mut cabecera)?;
    let [a, b, c, d, e, f, g, h] = cabecera;
    let largo = u32::from_le_bytes([e, f, g, h]);
    if largo > 64 * 1024 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "Respuesta de Discord demasiado grande",
        ));
    }
    let mut respuesta = vec![0; largo as usize];
    socket.read_exact(&mut respuesta)?;
    Ok((u32::from_le_bytes([a, b, c, d]), respuesta))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn la_trama_lleva_operacion_longitud_y_json() {
        let (mut cliente, mut servidor) = UnixStream::pair().expect("par de sockets");
        let respuesta = b"{}";
        let mut trama = ORDEN.to_le_bytes().to_vec();
        trama.extend((respuesta.len() as u32).to_le_bytes());
        trama.extend(respuesta);
        servidor.write_all(&trama).expect("respuesta");
        intercambiar(&mut cliente, ORDEN, &json!({ "a": 1 })).expect("intercambio");
        let mut enviado = [0; 15];
        servidor.read_exact(&mut enviado).expect("trama enviada");
        assert_eq!(enviado[..8], [1, 0, 0, 0, 7, 0, 0, 0]);
        assert_eq!(&enviado[8..], br#"{"a":1}"#);
    }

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
    fn confirma_el_saludo_y_responde_al_ping_antes_de_publicar() {
        let (cliente, mut servidor) = UnixStream::pair().expect("par de sockets");
        let id = "123456789012345678";
        let par = std::thread::spawn(move || {
            let (tipo, datos) = leer_trama(&mut servidor).expect("saludo del cliente");
            assert_eq!(tipo, SALUDO);
            assert_eq!(
                serde_json::from_slice::<Value>(&datos).expect("saludo JSON")["client_id"],
                id
            );
            escribir_trama(&mut servidor, PING, b"{}").expect("envía el ping");
            assert_eq!(
                leer_trama(&mut servidor).expect("respuesta al ping"),
                (PONG, b"{}".to_vec())
            );
            escribir_trama(&mut servidor, ORDEN, br#"{"evt":"READY"}"#)
                .expect("confirma el saludo");
            let (_, datos) = leer_trama(&mut servidor).expect("petición de actividad");
            let peticion: Value = serde_json::from_slice(&datos).expect("petición JSON");
            assert_eq!(peticion["cmd"], "SET_ACTIVITY");
            escribir_trama(&mut servidor, ORDEN, br#"{"nonce":"anterior","evt":null}"#)
                .expect("acuse antiguo");
            escribir_trama(&mut servidor, ORDEN, br#"{"nonce":"1","evt":null}"#)
                .expect("acuse actual");
        });
        let mut cliente = saludar(cliente, id).expect("Discord confirma el saludo");
        intercambiar(
            &mut cliente,
            ORDEN,
            &json!({ "cmd": "SET_ACTIVITY", "nonce": "1" }),
        )
        .expect("Discord confirma la actividad");
        par.join().expect("el servidor completó el intercambio");
    }

    #[test]
    fn el_movil_solo_suena_si_el_pc_calla_y_no_ha_caducado() {
        let movil = actividad_movil(
            &json!({ "titulo": "Móvil", "posicion": 5_000, "duracion": 60_000 }),
            100_000,
        );
        assert_eq!(movil["timestamps"], json!({ "start": 95_000, "end": 155_000 }));
        let pc = json!({ "details": "PC" });
        assert_eq!(elegir(&pc, &movil, Duration::ZERO), &pc);
        assert_eq!(elegir(&Value::Null, &movil, Duration::ZERO), &movil);
        assert_eq!(elegir(&Value::Null, &movil, CADUCIDAD_MOVIL), &Value::Null);
        assert_eq!(actividad_movil(&json!({}), 100_000), Value::Null);
    }

    #[test]
    fn publica_la_escucha_y_la_retira_al_pausar() {
        let mut estado = crate::mpris::PlayerState {
            status: "Playing".into(),
            position: 15_000_000,
            discord_video_id: "FGBhQbmPwH8".into(),
            queue: vec![crate::mpris::Track {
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
