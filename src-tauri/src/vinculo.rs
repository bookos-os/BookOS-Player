//! Vínculo con BookOS Player para Android por la red local.
//!
//! El ordenador enseña un código de 16 caracteres (y un QR que lo lleva). De
//! él salen las dos cosas: la clave AES-256-GCM con que van cifradas las
//! peticiones y respuestas, y la prueba de que el móvil es de quien está
//! delante de la pantalla. 80 bits bastan: aunque alguien grabe el tráfico de
//! la red, probar 2⁸⁰ códigos no es factible, y a cambio se puede teclear.
//!
//! Lo que viaja cifrado es lo que importa (la cookie de YouTube y la lista de
//! canciones). El audio va en claro: no es secreto, y cifrar archivos de
//! varios MB obligaría al móvil a tenerlos enteros en memoria.

use std::fs;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream, UdpSocket};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use aes_gcm::aead::{Aead, Generate, KeyInit, Payload};
use aes_gcm::{Aes256Gcm, Nonce};
use serde::Serialize;
use serde_json::{json, Value};
use sha2::{Digest, Sha256};

/// Fijo para que el QR y el código tecleado no dependan de qué puerto quedó
/// libre. Fedora Workstation deja abiertos 1025–65535 en su zona por defecto.
const PUERTO: u16 = 47833;
const ALFABETO: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const BYTES_CODIGO: usize = 10;
const SALUDO: &[u8] = b"BOOKOS1?";
/// Margen para relojes desajustados entre móvil y ordenador. Solo limita
/// cuánto tiempo sirve una petición grabada; no protege nada más.
const MARGEN_MS: u64 = 10 * 60 * 1000;
const CUERPO_MAXIMO: usize = 64 * 1024;

static CIFRA: Mutex<Option<Aes256Gcm>> = Mutex::new(None);
static SERVIDOR: OnceLock<Result<(), String>> = OnceLock::new();

fn ruta() -> PathBuf {
    crate::config_path().with_file_name("vinculo.json")
}

fn codigo_nuevo() -> String {
    // Una clave AES recién generada es la fuente de azar que ya trae aes-gcm.
    let azar = aes_gcm::Key::<Aes256Gcm>::generate();
    codificar(&azar[..BYTES_CODIGO])
}

fn codificar(bytes: &[u8]) -> String {
    let mut bits = 0u32;
    let mut cuantos = 0;
    let mut salida = String::with_capacity(16);
    for &byte in bytes {
        bits = (bits << 8) | u32::from(byte);
        cuantos += 8;
        while cuantos >= 5 {
            cuantos -= 5;
            salida.push(ALFABETO[((bits >> cuantos) & 31) as usize] as char);
        }
    }
    salida
}

/// Base32 de Crockford: admite minúsculas, guiones y espacios, y lee I/L como
/// 1 y O como 0, que es lo que la gente teclea al copiar de la pantalla.
fn decodificar(codigo: &str) -> Option<[u8; BYTES_CODIGO]> {
    let mut bits = 0u32;
    let mut cuantos = 0;
    let mut salida = Vec::with_capacity(BYTES_CODIGO);
    for c in codigo.chars().filter(|c| !matches!(c, '-' | ' ')) {
        let c = match c.to_ascii_uppercase() {
            'I' | 'L' => '1',
            'O' => '0',
            otro => otro,
        };
        let valor = ALFABETO.iter().position(|&a| a as char == c)? as u32;
        bits = (bits << 5) | valor;
        cuantos += 5;
        if cuantos >= 8 {
            cuantos -= 8;
            salida.push((bits >> cuantos) as u8);
        }
    }
    salida.try_into().ok()
}

fn cifra_de(codigo: &str) -> Option<Aes256Gcm> {
    let bytes = decodificar(codigo)?;
    let clave = Sha256::new()
        .chain_update(b"BookOS Player vinculo 1")
        .chain_update(bytes)
        .finalize();
    Some(Aes256Gcm::new_from_slice(&clave).expect("SHA-256 da los 32 bytes de AES-256"))
}

fn cifrar(cifra: &Aes256Gcm, contexto: &[u8], datos: &[u8]) -> Vec<u8> {
    let nonce = Nonce::generate();
    let mut salida = nonce.to_vec();
    salida.extend(
        cifra
            .encrypt(&nonce, Payload { msg: datos, aad: contexto })
            .expect("AES-GCM no falla al cifrar en memoria"),
    );
    salida
}

fn descifrar(cifra: &Aes256Gcm, contexto: &[u8], datos: &[u8]) -> Option<Vec<u8>> {
    let (nonce, resto) = datos.split_at_checked(12)?;
    let nonce = Nonce::try_from(nonce).ok()?;
    cifra.decrypt(&nonce, Payload { msg: resto, aad: contexto }).ok()
}

fn ahora_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as u64)
}

fn leer_codigo() -> Option<String> {
    let texto = fs::read_to_string(ruta()).ok()?;
    let valor: Value = serde_json::from_str(&texto).ok()?;
    let codigo = valor.get("codigo")?.as_str()?.to_owned();
    decodificar(&codigo).map(|_| codigo)
}

fn guardar_codigo(codigo: &str) -> Result<(), String> {
    let ruta = ruta();
    let temporal = ruta.with_extension("json.tmp");
    let mut opciones = fs::OpenOptions::new();
    opciones.write(true).create(true).truncate(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opciones.mode(0o600);
    }
    let mut archivo = opciones.open(&temporal).map_err(|e| e.to_string())?;
    archivo
        .write_all(json!({ "codigo": codigo }).to_string().as_bytes())
        .and_then(|()| archivo.sync_all())
        .and_then(|()| fs::rename(&temporal, &ruta))
        .map_err(|e| e.to_string())
}

/// Arranca el servidor si ya hubo un vínculo: así el móvil sincroniza sin que
/// haya que abrir el QR cada vez.
pub(crate) fn iniciar_si_vinculado() {
    if let Some(codigo) = leer_codigo() {
        *CIFRA.lock().expect("cerrojo del vínculo") = cifra_de(&codigo);
        if let Err(error) = arrancar() {
            log::warn!("Vínculo con el móvil sin servidor: {error}");
        }
    }
}

fn arrancar() -> Result<(), String> {
    SERVIDOR
        .get_or_init(|| {
            let tcp = TcpListener::bind(("0.0.0.0", PUERTO)).map_err(|e| e.to_string())?;
            // El descubrimiento es un extra para el código tecleado: si el
            // puerto UDP está ocupado, el QR sigue funcionando.
            match UdpSocket::bind(("0.0.0.0", PUERTO)) {
                Ok(udp) => {
                    std::thread::spawn(move || responder_descubrimiento(udp));
                }
                Err(error) => log::warn!("Sin descubrimiento por UDP: {error}"),
            }
            std::thread::spawn(move || {
                for conexion in tcp.incoming().flatten() {
                    std::thread::spawn(move || {
                        if let Err(error) = atender(conexion) {
                            log::debug!("Conexión del móvil cortada: {error}");
                        }
                    });
                }
            });
            Ok(())
        })
        .clone()
}

fn responder_descubrimiento(udp: UdpSocket) {
    let mut bufer = [0u8; 64];
    while let Ok((leidos, origen)) = udp.recv_from(&mut bufer) {
        if &bufer[..leidos] == SALUDO && CIFRA.lock().expect("cerrojo del vínculo").is_some() {
            let _ = udp.send_to(format!("BOOKOS1 {PUERTO}").as_bytes(), origen);
        }
    }
}

/// La IP con la que este equipo sale a la red. `connect` en UDP no envía
/// nada: solo hace que el sistema elija la interfaz de la ruta por defecto.
fn ip_local() -> Option<String> {
    let socket = UdpSocket::bind(("0.0.0.0", 0)).ok()?;
    socket.connect(("192.0.2.1", 9)).ok()?;
    let ip = socket.local_addr().ok()?.ip();
    (!ip.is_unspecified() && !ip.is_loopback()).then(|| ip.to_string())
}

fn nombre_equipo() -> String {
    #[cfg(windows)]
    let nombre = std::env::var("COMPUTERNAME").ok();
    #[cfg(not(windows))]
    let nombre = fs::read_to_string("/etc/hostname").ok();
    nombre
        .map(|n| n.trim().to_owned())
        .filter(|n| !n.is_empty())
        .unwrap_or_else(|| "BookOS".into())
}

#[derive(Serialize)]
pub(crate) struct InfoVinculo {
    codigo: String,
    qr: String,
    direccion: Option<String>,
    puerto: u16,
    error: Option<String>,
}

fn info(codigo: &str) -> InfoVinculo {
    let error = arrancar().err();
    let direccion = ip_local();
    let mut enlace = format!(
        "bookosplayer://vincular?c={codigo}&p={PUERTO}&n={}",
        codificar_componente(&nombre_equipo())
    );
    if let Some(ip) = &direccion {
        enlace.push_str(&format!("&h={ip}"));
    }
    let qr = qrcode::QrCode::new(enlace.as_bytes())
        .map(|codigo_qr| {
            codigo_qr
                .render::<qrcode::render::svg::Color>()
                .min_dimensions(220, 220)
                .build()
        })
        .unwrap_or_default();
    let visible = codigo
        .as_bytes()
        .chunks(4)
        .map(|trozo| std::str::from_utf8(trozo).expect("el código es ASCII"))
        .collect::<Vec<_>>()
        .join("-");
    InfoVinculo { codigo: visible, qr, direccion, puerto: PUERTO, error }
}

fn codificar_componente(texto: &str) -> String {
    texto
        .bytes()
        .map(|b| match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' => (b as char).to_string(),
            otro => format!("%{otro:02X}"),
        })
        .collect()
}

fn activar(codigo: String) -> Result<InfoVinculo, String> {
    guardar_codigo(&codigo)?;
    *CIFRA.lock().expect("cerrojo del vínculo") = cifra_de(&codigo);
    Ok(info(&codigo))
}

#[tauri::command]
pub(crate) fn vinculo_movil() -> Result<InfoVinculo, String> {
    match leer_codigo() {
        Some(codigo) => {
            *CIFRA.lock().expect("cerrojo del vínculo") = cifra_de(&codigo);
            Ok(info(&codigo))
        }
        None => activar(codigo_nuevo()),
    }
}

/// Un código nuevo deja fuera a todos los móviles vinculados con el anterior.
#[tauri::command]
pub(crate) fn renovar_vinculo_movil() -> Result<InfoVinculo, String> {
    activar(codigo_nuevo())
}

// ── Servidor ─────────────────────────────────────────────────────────────

fn atender(conexion: TcpStream) -> std::io::Result<()> {
    conexion.set_read_timeout(Some(Duration::from_secs(15)))?;
    let mut lector = BufReader::new(conexion.try_clone()?);
    let mut linea = String::new();
    lector.read_line(&mut linea)?;
    let mut largo = 0usize;
    loop {
        let mut cabecera = String::new();
        if lector.read_line(&mut cabecera)? == 0 || cabecera.trim().is_empty() {
            break;
        }
        if let Some((nombre, valor)) = cabecera.split_once(':') {
            if nombre.trim().eq_ignore_ascii_case("content-length") {
                largo = valor.trim().parse().unwrap_or(usize::MAX);
            }
        }
    }
    let mut salida = conexion;
    let operacion = match linea.split_whitespace().collect::<Vec<_>>()[..] {
        ["POST", ruta, _] => ruta.strip_prefix("/v1/").map(str::to_owned),
        _ => None,
    };
    let Some(operacion) = operacion.filter(|_| largo <= CUERPO_MAXIMO) else {
        return responder(&mut salida, "400 Bad Request", &[]);
    };
    let mut cuerpo = vec![0; largo];
    lector.read_exact(&mut cuerpo)?;

    let Some(cifra) = CIFRA.lock().expect("cerrojo del vínculo").clone() else {
        return responder(&mut salida, "403 Forbidden", &[]);
    };
    let peticion = descifrar(&cifra, format!("peticion:{operacion}").as_bytes(), &cuerpo)
        .and_then(|claro| serde_json::from_slice::<Value>(&claro).ok())
        .filter(|valor| {
            valor["t"]
                .as_u64()
                .is_some_and(|t| t.abs_diff(ahora_ms()) <= MARGEN_MS)
        });
    // Mismo 403 para código equivocado y para petición caducada: quien no
    // tiene el código no aprende nada probando.
    let Some(peticion) = peticion else {
        return responder(&mut salida, "403 Forbidden", &[]);
    };

    if operacion == "archivo" {
        return enviar_archivo(&mut salida, peticion["nombre"].as_str().unwrap_or_default());
    }
    if operacion == "foto_artista" {
        return enviar_foto_artista(
            &mut salida,
            peticion["nombre"].as_str().unwrap_or_default(),
            peticion["idioma"].as_str().unwrap_or("en"),
        );
    }
    let respuesta = match operacion.as_str() {
        "hola" => json!({ "nombre": nombre_equipo(), "version": env!("CARGO_PKG_VERSION") }),
        "sesion" => sesion_youtube(),
        "listas" => listas_descargadas(),
        "actividad" => json!({ "discord": publicar_movil(&peticion) }),
        _ => return responder(&mut salida, "404 Not Found", &[]),
    };
    let cifrada = cifrar(
        &cifra,
        format!("respuesta:{operacion}").as_bytes(),
        respuesta.to_string().as_bytes(),
    );
    responder(&mut salida, "200 OK", &cifrada)
}

/// El publicador de Discord usa el socket Unix del cliente: en Windows no lo hay aquí.
fn publicar_movil(peticion: &Value) -> bool {
    #[cfg(unix)]
    return crate::discord::publicar_movil(peticion);
    #[cfg(not(unix))]
    {
        let _ = peticion;
        false
    }
}

fn responder(salida: &mut TcpStream, estado: &str, cuerpo: &[u8]) -> std::io::Result<()> {
    write!(
        salida,
        "HTTP/1.1 {estado}\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
        cuerpo.len()
    )?;
    salida.write_all(cuerpo)
}

/// Solo sirve archivos sueltos de la carpeta de descargas de YouTube: el
/// nombre no puede llevar separadores ni empezar por punto.
fn enviar_archivo(salida: &mut TcpStream, nombre: &str) -> std::io::Result<()> {
    let valido = !nombre.is_empty()
        && !nombre.starts_with('.')
        && nombre
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.'));
    let archivo = crate::youtube::carpeta_audio()
        .ok()
        .filter(|_| valido)
        .and_then(|carpeta| fs::File::open(carpeta.join(nombre)).ok());
    let Some(mut archivo) = archivo else {
        return responder(salida, "404 Not Found", &[]);
    };
    let tamano = archivo.metadata()?.len();
    write!(
        salida,
        "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: {tamano}\r\nConnection: close\r\n\r\n"
    )?;
    std::io::copy(&mut archivo, salida)?;
    Ok(())
}

/// La misma foto que pinta el escritorio, con su caché: si ya la tiene no
/// toca la red. Va sin cifrar, como el audio: es una imagen pública de YouTube.
fn enviar_foto_artista(salida: &mut TcpStream, nombre: &str, idioma: &str) -> std::io::Result<()> {
    let idioma = if idioma.len() <= 8 && idioma.bytes().all(|b| b.is_ascii_alphabetic() || b == b'-') {
        idioma
    } else {
        "en"
    };
    let foto = crate::youtube::foto_artista(nombre, idioma, None, true)
        .ok()
        .flatten()
        .and_then(|ruta| fs::read(ruta).ok());
    match foto {
        Some(datos) => responder(salida, "200 OK", &datos),
        None => responder(salida, "404 Not Found", &[]),
    }
}

/// El videoclip que el escritorio ya bajó para la vista inmersiva. Primero
/// el de 720p, que es el que se descarga por defecto; el de 1080p pesa el
/// doble y en una pantalla de móvil no se nota.
fn videoclip_de(carpeta: &Path, ruta: &Path) -> Option<(String, u64)> {
    ["mp4", "webm", "video-480.mp4", "video-480.webm", "video-1080.mp4", "video-1080.webm"]
        .iter()
        .map(|extension| ruta.with_extension(extension))
        .find_map(|video| {
            let bytes = video.metadata().ok().filter(|m| m.is_file() && m.len() > 0)?.len();
            Some((nombre_en(carpeta, &video)?, bytes))
        })
}

fn sesion_youtube() -> Value {
    let guardada = fs::read(crate::youtube::ruta_sesion())
        .ok()
        .and_then(|datos| serde_json::from_slice::<Value>(&datos).ok());
    match guardada {
        Some(cabeceras) if cabeceras["cookie"].is_string() => json!({
            "cookie": cabeceras["cookie"],
            "authuser": cabeceras["x-goog-authuser"].as_str().unwrap_or("0"),
        }),
        _ => Value::Null,
    }
}

/// Compara rutas ya resueltas: si la carpeta de datos es un enlace simbólico,
/// las rutas guardadas en el estado y la de `carpeta_audio` no coinciden.
fn nombre_en(carpeta: &Path, ruta: &Path) -> Option<String> {
    (fs::canonicalize(ruta.parent()?).ok()? == carpeta)
        .then(|| ruta.file_name()?.to_str().map(str::to_owned))?
}

/// Las listas enlazadas con YouTube, con las canciones que ya están bajadas
/// en este equipo. Se lee el state.json que guarda la interfaz: es la única
/// fuente de qué canción pertenece a qué lista.
fn listas_descargadas() -> Value {
    let Some(carpeta) = crate::youtube::carpeta_audio()
        .ok()
        .and_then(|carpeta| fs::canonicalize(carpeta).ok())
    else {
        return json!([]);
    };
    let estado = fs::read(crate::config_path())
        .ok()
        .and_then(|datos| serde_json::from_slice::<Value>(&datos).ok())
        .unwrap_or(Value::Null);
    let listas = estado["playlists"].as_array().into_iter().flatten().filter_map(|lista| {
        let entradas = lista["youtube"]["entries"].as_array()?;
        let pistas: Vec<Value> = entradas
            .iter()
            .filter_map(|entrada| {
                let ruta = PathBuf::from(entrada["path"].as_str()?);
                let archivo = nombre_en(&carpeta, &ruta)?;
                let bytes = ruta.metadata().ok().filter(|m| m.is_file())?.len();
                let portada = crate::youtube::archivo_de_portada(&ruta.with_extension(""))
                    .and_then(|p| nombre_en(&carpeta, &p));
                let letra = Some(ruta.with_extension("lrc"))
                    .filter(|p| p.is_file())
                    .and_then(|p| nombre_en(&carpeta, &p));
                let video = videoclip_de(&carpeta, &ruta);
                // [segundo de la canción, desfase]: sin él el vídeo se alinea desde cero.
                let tramos = fs::read(ruta.with_extension("videoclip.json"))
                    .ok()
                    .and_then(|datos| serde_json::from_slice::<Value>(&datos).ok());
                Some(json!({
                    "id": entrada["id"],
                    "titulo": entrada["title"],
                    "artista": entrada["artist"],
                    "album": entrada["album"],
                    "archivo": archivo,
                    "bytes": bytes,
                    "portada": portada,
                    // La mayoría de canciones no tienen carátula en disco: el
                    // escritorio pinta la miniatura de YouTube guardada en la lista.
                    "miniatura": entrada["artwork"].as_str(),
                    "letra": letra,
                    "explicita": entrada["explicit"].as_bool().unwrap_or(false),
                    "video": video.as_ref().map(|(nombre, _)| nombre),
                    "videoBytes": video.map(|(_, bytes)| bytes),
                    "tramos": tramos,
                }))
            })
            .collect();
        Some(json!({ "id": lista["id"], "nombre": lista["name"], "pistas": pistas }))
    });
    Value::Array(listas.collect())
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn codigo_ida_y_vuelta() {
        let codigo = codigo_nuevo();
        assert_eq!(codigo.len(), 16);
        let bytes = decodificar(&codigo).expect("decodifica lo que codifica");
        assert_eq!(codificar(&bytes), codigo);
    }

    #[test]
    fn codigo_tecleado_con_errores_tipicos() {
        let codigo = "0123456789ABCDEF";
        assert_eq!(decodificar("o123-4567-89ab-cdef"), decodificar(codigo));
        assert_eq!(decodificar("0L23 4567 89AB CDEF"), decodificar(codigo));
        assert!(decodificar("0123").is_none());
        assert!(decodificar("0123456789ABCDEU").is_none());
    }

    #[test]
    fn el_contexto_impide_reutilizar_un_mensaje() {
        let cifra = cifra_de("0123456789ABCDEF").expect("código válido");
        let mensaje = cifrar(&cifra, b"peticion:sesion", b"{}");
        assert_eq!(descifrar(&cifra, b"peticion:sesion", &mensaje).as_deref(), Some(&b"{}"[..]));
        assert!(descifrar(&cifra, b"peticion:listas", &mensaje).is_none());
        let otra = cifra_de("0123456789ABCDEG").expect("código válido");
        assert!(descifrar(&otra, b"peticion:sesion", &mensaje).is_none());
    }
}
