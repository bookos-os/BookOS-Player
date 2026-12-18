//! Rich Presence por el socket local de Discord. El protocolo son cuatro bytes
//! de operación, cuatro de longitud y un JSON: no merece una dependencia.

use serde_json::{json, Value};
use std::io::{self, Read, Write};
use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::sync::mpsc::{self, RecvTimeoutError, Sender};
use std::sync::OnceLock;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const SALUDO: u32 = 0;
const ORDEN: u32 = 1;
const CIERRE: u32 = 2;

struct Pedido {
    app_id: String,
    /// `Null` quita la actividad.
    actividad: Value,
}

/// No bloquea: el socket lo atiende un hilo propio.
pub(crate) fn publicar(estado: &crate::mpris::PlayerState) {
    static CANAL: OnceLock<Sender<Pedido>> = OnceLock::new();
    // Sin identificador nunca se arranca el hilo; después sí hay que avisarle
    // de que se ha borrado.
    if estado.discord_app_id.is_empty() && CANAL.get().is_none() {
        return;
    }
    let canal = CANAL.get_or_init(|| {
        let (envio, recibo) = mpsc::channel::<Pedido>();
        std::thread::spawn(move || atender(recibo));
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

fn actividad(estado: &crate::mpris::PlayerState, ahora_ms: i64) -> Value {
    let pista = usize::try_from(estado.index).ok().and_then(|i| estado.queue.get(i));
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
    actividad
}

/// El inicio se recalcula en cada latido y baila unos milisegundos; solo un
/// salto de verdad (buscar en la canción) merece otro envío.
fn equivalentes(a: &Value, b: &Value) -> bool {
    let inicio = |v: &Value| v["timestamps"]["start"].as_i64().unwrap_or(0);
    (inicio(a) - inicio(b)).abs() < 2000
        && ["details", "state", "assets"].iter().all(|k| a[k] == b[k])
        && a.is_null() == b.is_null()
}

fn atender(recibo: mpsc::Receiver<Pedido>) {
    let mut conexion: Option<(String, UnixStream)> = None;
    let mut enviado = Value::Null;
    let mut pedido = Pedido { app_id: String::new(), actividad: Value::Null };
    loop {
        // El plazo sirve para reintentar si Discord se abre a mitad de canción.
        match recibo.recv_timeout(Duration::from_secs(15)) {
            Ok(nuevo) => pedido = nuevo,
            Err(RecvTimeoutError::Timeout) => {}
            Err(RecvTimeoutError::Disconnected) => return,
        }
        while let Ok(nuevo) = recibo.try_recv() {
            pedido = nuevo;
        }
        if conexion.as_ref().is_some_and(|(id, _)| *id != pedido.app_id) {
            // Al cerrar el socket Discord retira la actividad.
            conexion = None;
            enviado = Value::Null;
        }
        if pedido.app_id.is_empty() || equivalentes(&enviado, &pedido.actividad) {
            continue;
        }
        if conexion.is_none() {
            conexion = conectar(&pedido.app_id).ok().map(|s| (pedido.app_id.clone(), s));
        }
        let Some((_, socket)) = conexion.as_mut() else { continue };
        let orden = json!({
            "cmd": "SET_ACTIVITY",
            "args": { "pid": std::process::id(), "activity": pedido.actividad },
            "nonce": "bookos",
        });
        match intercambiar(socket, ORDEN, &orden) {
            Ok(()) => {
                enviado = pedido.actividad.clone();
                // Discord admite 5 cambios cada 20 s; lo que llegue entretanto
                // se junta y sale solo lo último.
                std::thread::sleep(Duration::from_secs(4));
            }
            Err(e) => {
                log::warn!("Discord: {e}");
                conexion = None;
                enviado = Value::Null;
            }
        }
    }
}

fn conectar(app_id: &str) -> io::Result<UnixStream> {
    let base = std::env::var_os("XDG_RUNTIME_DIR").map_or_else(std::env::temp_dir, PathBuf::from);
    // Paquete normal, Flatpak, Snap y Vesktop dejan el socket en sitios distintos.
    let carpetas = ["", "app/com.discordapp.Discord", "snap.discord", ".flatpak/dev.vencord.Vesktop/xdg-run"];
    let mut socket = carpetas
        .iter()
        .flat_map(|carpeta| (0..10).map(move |n| (carpeta, n)))
        .find_map(|(carpeta, n)| UnixStream::connect(base.join(carpeta).join(format!("discord-ipc-{n}"))).ok())
        .ok_or(io::ErrorKind::NotFound)?;
    socket.set_read_timeout(Some(Duration::from_secs(3)))?;
    socket.set_write_timeout(Some(Duration::from_secs(3)))?;
    intercambiar(&mut socket, SALUDO, &json!({ "v": 1, "client_id": app_id }))?;
    Ok(socket)
}

/// Envía y consume la respuesta: sin leerlas, el búfer acabaría lleno.
fn intercambiar(socket: &mut UnixStream, operacion: u32, cuerpo: &Value) -> io::Result<()> {
    let datos = cuerpo.to_string().into_bytes();
    let mut trama = Vec::with_capacity(8 + datos.len());
    trama.extend(operacion.to_le_bytes());
    trama.extend((datos.len() as u32).to_le_bytes());
    trama.extend(datos);
    socket.write_all(&trama)?;

    let mut cabecera = [0; 8];
    socket.read_exact(&mut cabecera)?;
    let [a, b, c, d, e, f, g, h] = cabecera;
    let largo = u32::from_le_bytes([e, f, g, h]).min(64 * 1024);
    let mut respuesta = vec![0; largo as usize];
    socket.read_exact(&mut respuesta)?;
    let respuesta = String::from_utf8_lossy(&respuesta);
    if u32::from_le_bytes([a, b, c, d]) == CIERRE || respuesta.contains("\"evt\":\"ERROR\"") {
        return Err(io::Error::other(respuesta.into_owned()));
    }
    Ok(())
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
}
