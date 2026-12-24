#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod bookos_activity;
mod youtube;
mod vinculo;
mod audio_output;
mod programa;
mod updater;
#[cfg(windows)]
mod windows_medios;
#[cfg(windows)]
mod discord;

use std::fs;
use std::path::PathBuf;
use std::sync::OnceLock;
use base64::{engine::general_purpose, Engine as _};
use lofty::prelude::*;
use lofty::file::FileType;
use lofty::probe::Probe;
use lofty::tag::ItemKey;
use walkdir::WalkDir;
use serde::{Deserialize, Serialize};

// Tauri usa `log::error!` internamente (por ejemplo el protocolo asset://
// cuando un archivo da 403/404) pero sin un logger instalado esos mensajes
// se pierden en silencio — nunca aparecían en la terminal de
// `cargo tauri dev`, así que un fallo de asset:// quedaba invisible.
struct StderrLogger;
impl log::Log for StderrLogger {
    fn enabled(&self, _metadata: &log::Metadata) -> bool { true }
    fn log(&self, record: &log::Record) {
        eprintln!("[{}] {}", record.level(), record.args());
        // En Windows la app no tiene consola: sin el fichero, los errores de
        // las herramientas externas no se ven en ningún sitio.
        static ARCHIVO: OnceLock<Option<std::sync::Mutex<fs::File>>> = OnceLock::new();
        let archivo = ARCHIVO.get_or_init(|| {
            fs::OpenOptions::new()
                .create(true)
                .append(true)
                .open(config_path().with_file_name("bookos-player.log"))
                .ok()
                .map(std::sync::Mutex::new)
        });
        if let Some(Ok(mut archivo)) = archivo.as_ref().map(|a| a.lock()) {
            let _ = writeln!(archivo, "[{}] {}", record.level(), record.args());
        }
    }
    fn flush(&self) {}
}
static LOGGER: StderrLogger = StderrLogger;

fn config_path() -> PathBuf {
    let mut p = dirs::config_dir().unwrap_or_else(|| PathBuf::from("."));
    p.push("bookos-player");
    let _ = fs::create_dir_all(&p);
    p.push("state.json");
    p
}

#[tauri::command]
fn load_state() -> serde_json::Value {
    let p = config_path();
    if let Ok(s) = fs::read_to_string(&p) {
        if let Ok(v) = serde_json::from_str::<serde_json::Value>(&s) {
            return v;
        }
    }
    serde_json::json!({
        "theme": "auto",
        "playlists": [],
        "music_folders": [],
        "volume": 1.0,
        "queue": [],
        "current_index": -1,
        "shuffle": false,
        "repeat": "none"
    })
}

/// `async` para no ocupar el hilo principal: los comandos síncronos corren ahí
/// y congelan la ventana mientras escriben.
///
/// Se escribe a un temporal y se renombra: con `fs::write` directo, cerrar la
/// app a mitad dejaba el JSON cortado, `load_state` no lo podía leer y se
/// volvía al estado de fábrica, sin listas ni carpetas.
#[tauri::command]
async fn save_state(state: serde_json::Value) -> Result<(), String> {
    escribir_json(config_path(), state).await
}

async fn escribir_json(p: PathBuf, valor: serde_json::Value) -> Result<(), String> {
    // Dos guardados seguidos escribirían el mismo temporal a la vez.
    static GUARDANDO: std::sync::Mutex<()> = std::sync::Mutex::new(());
    tauri::async_runtime::spawn_blocking(move || {
        let _turno = GUARDANDO.lock().map_err(|e| e.to_string())?;
        let tmp = p.with_extension("json.tmp");
        let s = serde_json::to_string(&valor).map_err(|e| e.to_string())?;
        fs::write(&tmp, s).map_err(|e| e.to_string())?;
        fs::rename(&tmp, &p).map_err(|e| e.to_string())
    })
    .await
    .map_err(|e| e.to_string())?
}

// Las estadísticas van en su propio archivo: crecen con cada mes de escucha y
// state.json se reescribe varias veces por cambio de pista (ver
// estado-sin-caratulas: a 157 MB cada guardado costaba 0,6 s).
fn stats_path() -> PathBuf {
    config_path().with_file_name("stats.json")
}

/// `null` si aún no hay estadísticas. Un archivo ilegible es un error y no un
/// `null`: el frontend empezaría de cero y al guardar borraría lo que hubiera.
#[tauri::command]
fn load_stats() -> Result<serde_json::Value, String> {
    match fs::read_to_string(stats_path()) {
        Ok(s) => serde_json::from_str(&s).map_err(|e| e.to_string()),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(serde_json::Value::Null),
        Err(e) => Err(e.to_string()),
    }
}

#[derive(Deserialize)]
struct PistaM3u {
    path: String,
    title: Option<String>,
    artist: Option<String>,
    duration: Option<f64>,
}

/// M3U8 (UTF-8) con rutas absolutas: las relativas solo valen si la lista se
/// guarda junto a la música, y aquí va donde diga el usuario.
#[tauri::command]
async fn exportar_m3u(ruta: String, pistas: Vec<PistaM3u>) -> Result<(), String> {
    let mut texto = String::from("#EXTM3U\n");
    for pista in &pistas {
        let nombre = std::path::Path::new(&pista.path)
            .file_stem()
            .map(|n| n.to_string_lossy());
        let titulo = match (&pista.artist, &pista.title) {
            (Some(artista), Some(titulo)) => format!("{artista} - {titulo}"),
            (None, Some(titulo)) => titulo.to_owned(),
            _ => nombre.unwrap_or_default().into_owned(),
        };
        let segundos = pista.duration.map_or(-1, |d| d.round() as i64);
        texto += &format!(
            "#EXTINF:{segundos},{}\n{}\n",
            titulo.replace('\n', " "),
            pista.path
        );
    }
    tauri::async_runtime::spawn_blocking(move || fs::write(&ruta, texto))
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[derive(Serialize)]
struct ListaM3u {
    nombre: String,
    pistas: Vec<String>,
    perdidas: usize,
}

/// Devuelve solo las pistas que existen; el resto se cuentan para avisar.
#[tauri::command]
async fn importar_m3u(ruta: String) -> Result<ListaM3u, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let ruta = PathBuf::from(ruta);
        let bytes = fs::read(&ruta).map_err(|e| e.to_string())?;
        // Una .m3u en Latin-1 con tildes da rutas que no existen y cuentan
        // como perdidas; las .m3u8 son UTF-8 por definición.
        let texto = String::from_utf8_lossy(&bytes);
        let base = ruta.parent().unwrap_or(std::path::Path::new(""));
        let mut pistas = Vec::new();
        let mut perdidas = 0;
        for linea in texto
            .lines()
            .map(|l| l.trim_start_matches('\u{feff}').trim())
        {
            if linea.is_empty() || linea.starts_with('#') {
                continue;
            }
            let linea = match linea.strip_prefix("file://") {
                Some(resto) => decode_component(resto),
                None if linea.contains("://") => {
                    perdidas += 1;
                    continue;
                }
                None => linea.to_owned(),
            };
            // file:///C:/… deja una barra delante de la letra de unidad.
            let linea = match linea.strip_prefix('/') {
                Some(resto) if cfg!(windows) && resto.as_bytes().get(1) == Some(&b':') => {
                    resto.to_owned()
                }
                _ => linea,
            };
            // join con una ruta absoluta la toma tal cual; con una relativa
            // la resuelve desde la carpeta de la lista.
            let pista = base.join(&linea);
            if pista.is_file() && es_archivo_audio(&pista) {
                pistas.push(normalizar_ruta_local(&pista));
            } else {
                perdidas += 1;
            }
        }
        let nombre = ruta
            .file_stem()
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_default();
        Ok(ListaM3u {
            nombre,
            pistas,
            perdidas,
        })
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
async fn save_stats(stats: serde_json::Value) -> Result<(), String> {
    escribir_json(stats_path(), stats).await
}

#[derive(Serialize, Deserialize, Clone)]
struct TrackMeta {
    path: String,
    title: Option<String>,
    artist: Option<String>,
    album: Option<String>,
    album_artist: Option<String>,
    year: Option<u32>,
    track_number: Option<u32>,
    duration: Option<f64>,
    cover: Option<String>,
    genre: Option<String>,
    replay_gain: Option<f64>,
    replay_peak: Option<f64>,
    album_gain: Option<f64>,
    album_peak: Option<f64>,
}

#[derive(Default, Serialize)]
struct Silencios {
    intro: Option<f64>,
    final_desde: Option<f64>,
}

fn bordes_silenciosos(informe: &str, duracion: f64) -> Silencios {
    let mut resultado = Silencios::default();
    let mut inicio = None;
    for linea in informe.lines() {
        if let Some((_, valor)) = linea.split_once("silence_start: ") {
            inicio = valor.trim().parse::<f64>().ok();
        }
        if let (Some(desde), Some((_, datos))) = (inicio, linea.split_once("silence_end: ")) {
            inicio = None;
            let Some(hasta) = datos
                .split_whitespace()
                .next()
                .and_then(|v| v.parse::<f64>().ok())
            else {
                continue;
            };
            if desde <= 0.05 && hasta < duracion - 0.1 {
                resultado.intro = Some(hasta);
            }
            if desde > 0.05 && hasta >= duracion - 0.1 {
                resultado.final_desde = Some(desde);
            }
        }
    }
    resultado
}

#[tauri::command]
async fn detectar_silencios(ruta: String, duracion: f64) -> Result<Silencios, String> {
    tauri::async_runtime::spawn_blocking(move || {
        if !duracion.is_finite() || duracion < 2.0 || !std::path::Path::new(&ruta).is_file() {
            return Ok(Silencios::default());
        }
        // Leer solo los bordes evita decodificar la canción entera al empezar.
        // Una pausa interior o un tramo completamente mudo se conserva.
        let analizar = |inicio: f64, longitud: f64| {
            let salida = programa::orden("ffmpeg")
                .args([
                    "-hide_banner",
                    "-nostats",
                    "-nostdin",
                    "-protocol_whitelist",
                    "file",
                    "-ss",
                ])
                .arg(inicio.to_string())
                .arg("-i")
                .arg(&ruta)
                .arg("-t")
                .arg(longitud.to_string())
                .args([
                    "-vn",
                    "-af",
                    "silencedetect=n=-55dB:d=0.35",
                    "-f",
                    "null",
                    "-",
                ])
                .output()
                .map_err(|error| error.to_string())?;
            if !salida.status.success() {
                return Err("FFmpeg no pudo analizar los silencios".to_owned());
            }
            Ok(bordes_silenciosos(
                &String::from_utf8_lossy(&salida.stderr),
                longitud,
            ))
        };
        let ventana = duracion.min(10.0);
        let primero = analizar(0.0, ventana)?;
        if duracion <= ventana {
            return Ok(primero);
        }
        let comienzo = duracion - ventana;
        let ultimo = analizar(comienzo, ventana)?;
        Ok(Silencios {
            intro: primero.intro,
            final_desde: ultimo.final_desde.map(|punto| punto + comienzo),
        })
    })
    .await
    .map_err(|error| error.to_string())?
}

#[derive(Deserialize)]
struct EditableMeta {
    path: String,
    title: Option<String>,
    artist: Option<String>,
    album: Option<String>,
    album_artist: Option<String>,
    year: Option<u32>,
    track_number: Option<u32>,
    genre: Option<String>,
}

fn save_track_meta_inner(meta: EditableMeta) -> Result<TrackMeta, String> {
    let ruta = PathBuf::from(&meta.path);
    if !ruta.is_file() {
        return Err("El archivo de audio no existe".into());
    }
    let mut tagged = Probe::open(&ruta)
        .map_err(|e| e.to_string())?
        .read()
        .map_err(|e| e.to_string())?;
    let tipo = tagged.file_type();
    if tagged.primary_tag_mut().is_none() {
        tagged.insert_tag(lofty::tag::Tag::new(tipo.primary_tag_type()));
    }
    let tag = tagged
        .primary_tag_mut()
        .ok_or_else(|| "Este formato no admite etiquetas".to_string())?;

    for (valor, clave) in [
        (meta.title.as_deref(), ItemKey::TrackTitle),
        (meta.artist.as_deref(), ItemKey::TrackArtist),
        (meta.album.as_deref(), ItemKey::AlbumTitle),
        (meta.album_artist.as_deref(), ItemKey::AlbumArtist),
        (meta.genre.as_deref(), ItemKey::Genre),
    ] {
        match valor.map(str::trim).filter(|s| !s.is_empty()) {
            Some(texto) => {
                tag.insert_text(clave, texto.to_string());
            }
            None => {
                tag.remove_key(&clave);
            }
        }
    }
    match meta.year {
        Some(y) if y > 0 => tag.set_year(y),
        _ => tag.remove_year(),
    }
    match meta.track_number {
        Some(n) if n > 0 => tag.set_track(n),
        _ => tag.remove_track(),
    }

    tagged
        .save_to_path(&ruta, lofty::config::WriteOptions::default())
        .map_err(|e| e.to_string())?;
    Ok(read_track_meta_inner(meta.path, false))
}

#[tauri::command]
fn read_track_meta(path: String) -> TrackMeta {
    read_track_meta_inner(path, true)
}

#[tauri::command]
async fn save_track_meta(meta: EditableMeta) -> Result<TrackMeta, String> {
    tauri::async_runtime::spawn_blocking(move || save_track_meta_inner(meta))
        .await
        .map_err(|e| e.to_string())?
}

#[tauri::command]
async fn read_audio_quality(path: String) -> Result<serde_json::Value, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let calidad = calidad_de(&path);
        serde_json::json!({
            "codec": calidad.codec,
            "sample_rate": calidad.sample_rate,
            "bit_depth": calidad.bit_depth,
            "bitrate": calidad.bitrate,
        })
    })
    .await
    .map_err(|error| error.to_string())
}

/// El códec del fichero por su contenido, no por la extensión: un `.m4a` puede
/// ser AAC o ALAC, y eso es justo lo que separa «con pérdida» de «sin pérdida».
fn codec_de(path: &std::path::Path) -> Option<&'static str> {
    {
        use lofty::iff::wav::{WavFile, WavFormat};
        use lofty::mp4::{Mp4Codec, Mp4File};
        use lofty::mpeg::{Layer, MpegFile};
        let probe = Probe::open(path).ok()?.guess_file_type().ok()?;
        let tipo = probe.file_type()?;
        let opciones = lofty::config::ParseOptions::new().read_tags(false);
        let mut archivo = probe.into_inner();
        Some(match tipo {
            FileType::Aac => "AAC",
            FileType::Flac => "FLAC",
            FileType::Opus => "Opus",
            FileType::Vorbis => "Vorbis",
            FileType::Speex => "Speex",
            FileType::Ape => "Monkey’s Audio",
            FileType::Mpc => "Musepack",
            FileType::WavPack => "WavPack",
            FileType::Mpeg => match MpegFile::read_from(&mut archivo, opciones).ok()?.properties().layer() {
                Layer::Layer1 => "MP1",
                Layer::Layer2 => "MP2",
                Layer::Layer3 => "MP3",
            },
            FileType::Mp4 => match Mp4File::read_from(&mut archivo, opciones).ok()?.properties().codec() {
                Mp4Codec::AAC => "AAC",
                Mp4Codec::ALAC => "ALAC",
                Mp4Codec::FLAC => "FLAC",
                Mp4Codec::MP3 => "MP3",
                _ => return None,
            },
            FileType::Wav => match WavFile::read_from(&mut archivo, opciones).ok()?.properties().format() {
                WavFormat::PCM => "PCM",
                WavFormat::IEEE_FLOAT => "PCM Float",
                WavFormat::Other(_) => return None,
            },
            _ => return None,
        })
    }
}

#[derive(Clone, Debug, Default, PartialEq)]
struct Calidad {
    codec: String,
    /// Hz.
    sample_rate: u32,
    bit_depth: u8,
    /// kbps.
    bitrate: u32,
}

/// Lo que el centro de control de BookOS enseña como calidad: códec, frecuencia,
/// bits y tasa. Se lee solo de la pista actual y se recuerda por ruta: el front
/// publica en cada cambio de estado y releer el fichero cada vez sería tirar
/// disco.
fn calidad_de(path: &str) -> Calidad {
    type FirmaArchivo = (u64, std::time::SystemTime);
    type Cache = std::collections::HashMap<String, (FirmaArchivo, Calidad)>;
    static CACHE: OnceLock<std::sync::Mutex<Cache>> = OnceLock::new();
    let ruta = std::path::Path::new(path.strip_prefix("file://").unwrap_or(path));
    let firma = fs::metadata(ruta)
        .ok()
        .and_then(|meta| Some((meta.len(), meta.modified().ok()?)));
    let cache = CACHE.get_or_init(Default::default);
    if let Some((guardada, calidad)) = cache.lock().ok().and_then(|c| c.get(path).cloned()) {
        if Some(guardada) == firma {
            return calidad;
        }
    }
    let opciones = lofty::config::ParseOptions::new().read_tags(false);
    let props = Probe::open(ruta)
        .ok()
        .map(|p| p.options(opciones))
        .and_then(|p| p.read().ok())
        .map(|f| f.properties().clone());
    let calidad = Calidad {
        codec: codec_de(ruta).unwrap_or_default().to_string(),
        sample_rate: props.as_ref().and_then(|p| p.sample_rate()).unwrap_or(0),
        bit_depth: props.as_ref().and_then(|p| p.bit_depth()).unwrap_or(0),
        bitrate: props.as_ref().and_then(|p| p.audio_bitrate()).unwrap_or(0),
    };
    if let (Some(firma), Ok(mut c)) = (firma, cache.lock()) {
        c.insert(path.to_string(), (firma, calidad.clone()));
    }
    calidad
}

#[tauri::command]
async fn read_local_lyrics(path: PathBuf) -> Result<Option<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        use std::io::{ErrorKind, Read};
        match fs::File::open(path.with_extension("lrc")) {
            Ok(archivo) => {
                let mut letra = String::new();
                archivo
                    .take(1024 * 1024)
                    .read_to_string(&mut letra)
                    .map_err(|error| error.to_string())?;
                if !letra.trim().is_empty() {
                    return Ok(Some(letra));
                }
            }
            Err(error) if error.kind() == ErrorKind::NotFound => {}
            Err(error) => return Err(error.to_string()),
        }
        // Si no hay .lrc aparte, aprovechamos la letra incrustada (USLT / LYRICS) si existe.
        if let Ok(tagged) = Probe::open(&path).and_then(|p| p.read()) {
            let embebida = tagged.tags().iter().find_map(|tag| {
                tag.get_string(&ItemKey::Lyrics)
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_string)
            });
            if embebida.is_some() {
                return Ok(embebida);
            }
        }
        Ok(None)
    })
    .await
    .map_err(|error| error.to_string())?
}

#[tauri::command]
async fn descargar_letra(
    path: PathBuf,
    titulo: String,
    artista: String,
    album: Option<String>,
    duracion: Option<f64>,
) -> Result<Option<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        use std::io::{ErrorKind, Write};
        let ruta = path.with_extension("lrc");
        if !path.is_file() || titulo.trim().is_empty() || artista.trim().is_empty() {
            return Err("Faltan datos de la pista para buscar la letra".into());
        }
        if ruta.exists() {
            return fs::read_to_string(ruta)
                .map(Some)
                .map_err(|error| error.to_string());
        }
        let salida = programa::orden("python3")
            .args(["-c", include_str!("descargar_letra.py"), &titulo, &artista])
            .arg(album.unwrap_or_default())
            .arg(
                duracion
                    .filter(|segundos| (1.0..=3600.0).contains(segundos))
                    .map(|segundos| segundos.round().to_string())
                    .unwrap_or_default(),
            )
            .output()
            .map_err(|error| error.to_string())?;
        if !salida.status.success() {
            return Err(String::from_utf8_lossy(&salida.stderr).trim().to_owned());
        }
        if salida.stdout.is_empty() {
            return Ok(None);
        }
        let letra = String::from_utf8(salida.stdout).map_err(|error| error.to_string())?;
        match fs::OpenOptions::new().write(true).create_new(true).open(&ruta) {
            Ok(mut archivo) => {
                if let Err(error) = archivo.write_all(letra.as_bytes()) {
                    if let Err(limpieza) = fs::remove_file(&ruta) {
                        log::warn!("No se pudo retirar la letra incompleta: {limpieza}");
                    }
                    return Err(error.to_string());
                }
                Ok(Some(letra))
            }
            Err(error) if error.kind() == ErrorKind::AlreadyExists => fs::read_to_string(ruta)
                .map(Some)
                .map_err(|error| error.to_string()),
            Err(error) => Err(error.to_string()),
        }
    })
    .await
    .map_err(|error| error.to_string())?
}

/// Lee los metadatos de una pista. `with_cover` decide si además se decodifica
/// la carátula embebida a base64, que es con diferencia la parte cara: una
/// portada ronda cientos de KB y se convierte a texto. Escanear la biblioteca
/// entera con carátulas es lo que dejaba la ventana invisible varios minutos.
fn read_track_meta_inner(path: String, with_cover: bool) -> TrackMeta {
    let mut meta = TrackMeta {
        path: path.clone(),
        title: None,
        artist: None,
        album: None,
        album_artist: None,
        year: None,
        track_number: None,
        duration: None,
        cover: None,
        genre: None,
        replay_gain: None,
        replay_peak: None,
        album_gain: None,
        album_peak: None,
    };

    // Filename fallback for title
    let filename_title = std::path::Path::new(&path)
        .file_stem()
        .and_then(|s| s.to_str())
        .map(|s| s.to_string());

    if let Ok(tagged) = Probe::open(&path).and_then(|p| p.read()) {
        // Duration
        let props = tagged.properties();
        meta.duration = Some(props.duration().as_secs_f64());

        let valor = |clave| {
            tagged.tags().iter().find_map(|tag| {
                tag.get_string(&clave)?
                    .split_whitespace()
                    .next()?
                    .parse::<f64>()
                    .ok()
                    .filter(|n| n.is_finite())
            })
        };
        meta.replay_gain = valor(ItemKey::ReplayGainTrackGain);
        meta.replay_peak = valor(ItemKey::ReplayGainTrackPeak);
        meta.album_gain = valor(ItemKey::ReplayGainAlbumGain);
        meta.album_peak = valor(ItemKey::ReplayGainAlbumPeak);

        if let Some(tag) = tagged.primary_tag() {
            meta.title = tag.get_string(&ItemKey::TrackTitle).map(str::to_string);
            meta.artist = tag.get_string(&ItemKey::TrackArtist).map(str::to_string);
            meta.album = tag.get_string(&ItemKey::AlbumTitle).map(str::to_string);
            meta.album_artist = tag.get_string(&ItemKey::AlbumArtist).map(str::to_string);
            meta.genre = tag.get_string(&ItemKey::Genre).map(str::to_string);
            meta.year = tag.year();
            meta.track_number = tag.track();

            // Cover art
            if with_cover {
            if let Some(pic) = tag.pictures().first() {
                let data: &[u8] = pic.data();
                let b64 = general_purpose::STANDARD.encode(data);
                let mime = pic.mime_type()
                    .map(|m| m.as_str().to_string())
                    .unwrap_or_else(|| "image/jpeg".to_string());
                meta.cover = Some(format!("data:{};base64,{}", mime, b64));
            }
            }
        }
    }

    if with_cover {
        meta.cover = youtube::portada_local(std::path::Path::new(&path)).or(meta.cover);
    }

    if meta.title.is_none() {
        meta.title = filename_title;
    }

    meta
}

const AUDIO_EXTS: [&str; 10] = ["mp3", "flac", "ogg", "opus", "m4a", "aac", "wav", "wv", "ape", "mpc"];

fn es_archivo_audio(path: &std::path::Path) -> bool {
    path.extension()
        .and_then(|e| e.to_str())
        .map(|e| AUDIO_EXTS.contains(&e.to_lowercase().as_str()))
        .unwrap_or(false)
}

#[derive(Serialize, Clone, Debug, PartialEq, Eq)]
struct RutaInicial {
    path: String,
    is_dir: bool,
}

// Solo quita `.` y `..` sobre el texto: scan_folder guarda las rutas tal cual
// salen de WalkDir, y canonicalize resolvía enlaces simbólicos y unidades de
// red (`Z:\` → `\\?\UNC\…`), así que una pista abierta desde el explorador
// dejaba de coincidir con la de la biblioteca y se duplicaba como importada.
fn normalizar_ruta_local(ruta: &std::path::Path) -> String {
    use std::path::Component;
    let mut limpia = PathBuf::new();
    for parte in ruta.components() {
        match parte {
            Component::CurDir => {}
            Component::ParentDir => {
                limpia.pop();
            }
            otra => limpia.push(otra),
        }
    }
    limpia.to_string_lossy().into_owned()
}

fn decodificar_file_uri(arg: &str) -> String {
    let Some(resto) = arg.strip_prefix("file://") else {
        return arg.to_string();
    };
    let sin_host = resto.strip_prefix("localhost").unwrap_or(resto);
    let limpio = decode_component(sin_host);
    match limpio.strip_prefix('/') {
        Some(win) if cfg!(windows) && win.as_bytes().get(1) == Some(&b':') => win.to_owned(),
        _ => limpio,
    }
}

fn filtrar_rutas_audio(args: impl IntoIterator<Item = std::ffi::OsString>) -> Vec<RutaInicial> {
    let mut vistas = std::collections::HashSet::new();
    let mut salida = Vec::new();
    let base = std::env::current_dir().ok();
    for raw in args {
        let Some(texto) = raw.to_str() else { continue };
        if texto.is_empty() || texto.starts_with('-') {
            continue;
        }
        let limpio = decodificar_file_uri(texto);
        let mut ruta = PathBuf::from(&limpio);
        if ruta.is_relative() {
            if let Some(ref dir) = base {
                ruta = dir.join(&ruta);
            }
        }
        let is_dir = ruta.is_dir();
        if !is_dir && !(ruta.is_file() && es_archivo_audio(&ruta)) {
            continue;
        }
        let clave = normalizar_ruta_local(&ruta);
        if vistas.insert(clave.clone()) {
            salida.push(RutaInicial { path: clave, is_dir });
        }
    }
    salida
}

#[tauri::command]
fn clasificar_rutas(paths: Vec<String>) -> Vec<RutaInicial> {
    filtrar_rutas_audio(paths.into_iter().map(std::ffi::OsString::from))
}

/// Abrir un archivo con la app ya abierta lanzaba un segundo reproductor:
/// sonaban los dos y cada uno guardaba su estado y sus estadísticas encima
/// del otro. El plugin cierra la segunda instancia y entrega aquí sus
/// argumentos; las rutas relativas se resuelven contra la carpeta de esa
/// segunda instancia, no contra la de esta.
fn abrir_en_instancia_existente(app: &tauri::AppHandle, args: Vec<String>, cwd: String) {
    use tauri::{Emitter, Manager};
    let base = std::path::Path::new(&cwd);
    let rutas = filtrar_rutas_audio(args.into_iter().skip(1).map(|arg| {
        if arg.starts_with("file://") || arg.starts_with('-') {
            arg.into()
        } else {
            base.join(arg).into_os_string()
        }
    }));
    if let Some(ventana) = app.get_webview_window("main") {
        let _ = ventana.unminimize();
        let _ = ventana.show();
        let _ = ventana.set_focus();
    }
    if !rutas.is_empty() {
        let _ = app.emit("bookos://abrir-rutas", rutas);
    }
}

#[tauri::command]
fn rutas_iniciales() -> Vec<RutaInicial> {
    use std::sync::atomic::{AtomicBool, Ordering};
    // Solo se consume al arrancar: recargar el WebView en desarrollo no debe relanzar pistas.
    static DESPACHADAS: AtomicBool = AtomicBool::new(false);
    if DESPACHADAS.swap(true, Ordering::SeqCst) {
        return Vec::new();
    }
    filtrar_rutas_audio(std::env::args_os().skip(1))
}

/// Escanea una carpeta y devuelve las pistas **sin carátula**.
///
/// `async` + `spawn_blocking`: recorrer el disco y leer etiquetas es trabajo
/// bloqueante, y hacerlo en el hilo del IPC congelaba la ventana entera. Las
/// carátulas se piden después con `read_covers`, para que la lista aparezca
/// enseguida en vez de esperar a decodificar la biblioteca completa a base64.
#[tauri::command]
async fn scan_folder(folder: String) -> Result<Vec<TrackMeta>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        // Comprobamos antes la raíz para distinguir una carpeta ausente/sin permiso de una vacía.
        fs::read_dir(&folder).map_err(|error| error.to_string())?;
        let mut tracks = Vec::new();

        for entry in WalkDir::new(&folder).follow_links(true).into_iter().filter_map(|e| e.ok()) {
            if !entry.file_type().is_file() { continue; }
            let path = entry.path();
            if es_archivo_audio(path) {
                tracks.push(read_track_meta_inner(path.to_string_lossy().to_string(), false));
            }
        }

        tracks.sort_by(|a, b| {
            let ta = a.title.as_deref().unwrap_or("");
            let tb = b.title.as_deref().unwrap_or("");
            ta.cmp(tb)
        });

        Ok(tracks)
    })
    .await
    .map_err(|error| error.to_string())?
}

/// Carátulas de un lote de pistas, en base64. Se llama por trozos desde el
/// frontend una vez la lista ya está a la vista.
#[tauri::command]
async fn read_covers(paths: Vec<String>) -> Vec<(String, Option<String>)> {
    tauri::async_runtime::spawn_blocking(move || {
        paths
            .into_iter()
            .map(|p| {
                let cover = read_track_meta_inner(p.clone(), true).cover;
                (p, cover)
            })
            .collect()
    })
    .await
    .unwrap_or_default()
}

/// Lee una imagen arbitraria (portada de lista) y la devuelve como data URL
/// para guardarla directo en el estado — mismo patrón que las carátulas de
/// pista, que ya viajan como `data:` en vez de un path a un archivo que
/// podría moverse o borrarse.
#[tauri::command]
async fn read_image_as_data_url(path: String) -> Result<String, String> {
    // Leer + codificar a base64 en el hilo del IPC congelaba la ventana
    // unos segundos con imágenes grandes — mismo motivo por el que
    // scan_folder/read_covers ya usan spawn_blocking.
    tauri::async_runtime::spawn_blocking(move || {
        let bytes = fs::read(&path).map_err(|e| e.to_string())?;
        let extension = std::path::Path::new(&path)
            .extension()
            .and_then(|ext| ext.to_str())
            .unwrap_or_default();
        Ok(imagen_data_url(extension, &bytes))
    })
    .await
    .map_err(|e| e.to_string())?
}

fn imagen_data_url(extension: &str, datos: &[u8]) -> String {
    let mime = mime_guess::from_ext(extension).first_or_octet_stream();
    format!("data:{mime};base64,{}", general_purpose::STANDARD.encode(datos))
}

/// `AppsUseLightTheme` es lo que cambia el interruptor «Modo de aplicación»
/// de Windows. Se pregunta con `reg.exe`, que viene en todo Windows, para no
/// añadir una dependencia solo por leer un DWORD.
#[tauri::command]
fn detect_system_theme() -> String {
    let claro = programa::orden("reg")
        .args([
            "query",
            r"HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
            "/v",
            "AppsUseLightTheme",
        ])
        .output()
        .is_ok_and(|salida| String::from_utf8_lossy(&salida.stdout).contains("0x1"));
    if claro { "light" } else { "dark" }.to_string()
}


use std::io::{BufRead, BufReader, Read, Seek, SeekFrom, Write};
use std::sync::atomic::{AtomicU16, Ordering};

static SERVER_PORT: AtomicU16 = AtomicU16::new(0);

#[tauri::command]
fn get_server_port() -> u16 {
    SERVER_PORT.load(Ordering::Relaxed)
}

fn decode_component(s: &str) -> String {
    // Decodifica lo mismo que `encodeURIComponent` del lado JS produce —
    // ahí un '+' literal en un nombre de archivo se manda como %2B, no
    // como '+' suelto, así que un '+' que llegue acá es literal (no un
    // espacio "application/x-www-form-urlencoded" como en un <form>).
    let mut bytes = Vec::new();
    let mut chars = s.bytes();
    while let Some(b) = chars.next() {
        if b == b'%' {
            if let (Some(h1), Some(h2)) = (chars.next(), chars.next()) {
                if let Ok(val) = u8::from_str_radix(std::str::from_utf8(&[h1, h2]).unwrap_or(""), 16) {
                    bytes.push(val);
                    continue;
                }
            }
        }
        bytes.push(b);
    }
    String::from_utf8_lossy(&bytes).to_string()
}

fn handle_http_connection(socket: &mut std::net::TcpStream) -> std::io::Result<()> {
    let mut reader = BufReader::new(socket.try_clone()?);
    let mut request_line = String::new();
    if reader.read_line(&mut request_line)? == 0 {
        return Ok(());
    }

    let mut range_header: Option<String> = None;
    loop {
        let mut line = String::new();
        let bytes_read = reader.read_line(&mut line)?;
        if bytes_read == 0 || line == "\r\n" || line == "\n" {
            break;
        }
        if line.to_lowercase().starts_with("range:") {
            range_header = Some(line.trim().to_string());
        }
    }

    let parts: Vec<&str> = request_line.split_whitespace().collect();
    if parts.len() < 2 || parts[0] != "GET" {
        let resp = "HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\n\r\n";
        socket.write_all(resp.as_bytes())?;
        return Ok(());
    }

    let uri = parts[1];
    let file_path_str = if let Some(idx) = uri.find("path=") {
        let raw_path = &uri[idx + 5..];
        let raw_path = raw_path.split('&').next().unwrap_or(raw_path);
        decode_component(raw_path)
    } else {
        let resp = "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n";
        socket.write_all(resp.as_bytes())?;
        return Ok(());
    };

    let path = std::path::Path::new(&file_path_str);
    let mut file = match std::fs::File::open(path) {
        Ok(f) => f,
        Err(_) => {
            let resp = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n";
            socket.write_all(resp.as_bytes())?;
            return Ok(());
        }
    };

    let file_size = file.metadata()?.len();
    if file_size == 0 {
        let resp = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n";
        socket.write_all(resp.as_bytes())?;
        return Ok(());
    }

    let mime = mime_guess::from_path(path).first_or_octet_stream().to_string();

    let mut range_start: Option<u64> = None;
    let mut range_end: Option<u64> = None;

    if let Some(ref r_hdr) = range_header {
        if let Some(bytes_spec) = r_hdr.split('=').nth(1) {
            let parts: Vec<&str> = bytes_spec.trim().split('-').collect();
            if parts.len() >= 2 && parts[0].is_empty() && !parts[1].is_empty() {
                // Rango de sufijo: "bytes=-500" = "los últimos 500 bytes".
                // GStreamer/WebKit lo usan para leer metadata de cola sin
                // bajar el archivo entero (más notorio en FLAC, mucho más
                // pesado que mp3) — sin este caso, caía al `else` de abajo
                // y devolvía el archivo COMPLETO con 200 en vez de la cola
                // con 206, lo cual confundía al demuxer a mitad de stream.
                if let Ok(suffix_len) = parts[1].parse::<u64>() {
                    let start = file_size.saturating_sub(suffix_len);
                    range_start = Some(start);
                    range_end = Some(file_size - 1);
                }
            } else if !parts.is_empty() {
                if let Ok(s) = parts[0].parse::<u64>() {
                    range_start = Some(s);
                }
                if parts.len() > 1 && !parts[1].is_empty() {
                    if let Ok(e) = parts[1].parse::<u64>() {
                        range_end = Some(e);
                    }
                }
            }
        }
    }

    if let Some(start) = range_start {
        let start = start.min(file_size - 1);
        let end = range_end.unwrap_or(file_size - 1).min(file_size - 1);
        if start > end {
            let resp = format!("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{}\r\n\r\n", file_size);
            socket.write_all(resp.as_bytes())?;
            return Ok(());
        }
        let content_length = end - start + 1;
        file.seek(SeekFrom::Start(start))?;

        let header = format!(
            "HTTP/1.1 206 Partial Content\r\n\
             Content-Type: {}\r\n\
             Content-Length: {}\r\n\
             Content-Range: bytes {}-{}/{}\r\n\
             Accept-Ranges: bytes\r\n\
             Access-Control-Allow-Origin: *\r\n\
             Connection: close\r\n\r\n",
            mime, content_length, start, end, file_size
        );
        socket.write_all(header.as_bytes())?;

        let mut buffer = [0u8; 65536];
        let mut remaining = content_length;
        while remaining > 0 {
            let to_read = (remaining as usize).min(buffer.len());
            let n = file.read(&mut buffer[..to_read])?;
            if n == 0 { break; }
            if socket.write_all(&buffer[..n]).is_err() { break; }
            remaining -= n as u64;
        }
    } else {
        let header = format!(
            "HTTP/1.1 200 OK\r\n\
             Content-Type: {}\r\n\
             Content-Length: {}\r\n\
             Accept-Ranges: bytes\r\n\
             Access-Control-Allow-Origin: *\r\n\
             Connection: close\r\n\r\n",
            mime, file_size
        );
        socket.write_all(header.as_bytes())?;

        let mut buffer = [0u8; 65536];
        let mut remaining = file_size;
        while remaining > 0 {
            let to_read = (remaining as usize).min(buffer.len());
            let n = file.read(&mut buffer[..to_read])?;
            if n == 0 { break; }
            if socket.write_all(&buffer[..n]).is_err() { break; }
            remaining -= n as u64;
        }
    }

    Ok(())
}

/// Respaldo si el servidor local falla: lee el archivo entero y lo manda por IPC para armar un Blob en el frontend.
#[tauri::command]
fn read_audio_bytes(path: String) -> Result<tauri::ipc::Response, String> {
    let bytes = fs::read(&path).map_err(|e| e.to_string())?;
    Ok(tauri::ipc::Response::new(bytes))
}

// Mismo comando que en Linux, pero en vez de un servidor MPRIS alimenta el
// panel multimedia de Windows (windows_medios.rs).
#[tauri::command]
fn mpris_publish(app: tauri::AppHandle, state: serde_json::Value) {
    #[cfg(windows)]
    {
        if let Ok(actividad) = serde_json::from_value(state.clone()) {
            discord::publicar(&app, &actividad);
        }
        windows_medios::publicar(state);
    }
    #[cfg(not(windows))]
    let _ = (app, state);
}

// El panel de Windows no tiene «me gusta»: el comando existe porque el front
// lo llama igual que en Linux.
#[tauri::command]
fn mpris_favorite(path: String, value: bool) {
    let _ = (path, value);
}

/// Quita el zoom de página que WebKitGTK hace con el pellizco del touchpad.
///
/// No hay ajuste para eso ni en WebKit ni en Tauri, y la página no se entera:
/// el pellizco lo consume un `GtkGestureZoom` de la propia vista y llega como
/// `setMagnification`, no como `wheel` ni `touch*`, así que ningún
/// `preventDefault` lo frena. Se apaga ese gesto y ningún otro: con fase `None`
/// GTK deja de pasarle eventos (gtkeventcontroller.c, 3.24). Va en
/// `on_page_load` para cubrir también las ventanas que se abran después.
fn desactivar_zoom_por_pellizco<R: tauri::Runtime>(
    _webview: &tauri::Webview<R>,
    _: &tauri::webview::PageLoadPayload<'_>,
) {
    #[cfg(target_os = "linux")]
    let _ = _webview.with_webview(|webview| {
        use gtk::glib::translate::from_glib_none;
        use gtk::prelude::*;

        // WebKitGTK guarda ahí el gesto (WebKitWebViewBase.cpp, 2.52.5). No es
        // API pública: si la clave cambia, no se encuentra y el zoom vuelve.
        // Lo guardado es un puntero C a un GObject, no un tipo de Rust.
        let Some(gesto) = (unsafe { webview.inner().data::<gtk::ffi::GtkGesture>("wk-view-zoom-gesture") }) else {
            return;
        };
        let gesto: gtk::Gesture = unsafe { from_glib_none(gesto.as_ptr()) };
        gesto.set_propagation_phase(gtk::PropagationPhase::None);
    });
}

/// Qué quiere elegir el frontend. Cada campo es una bandera `--pick-*` de
/// `bookos-explorer`.
#[allow(dead_code)]
#[derive(serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct Eleccion {
    modo: ModoEleccion,
    #[serde(default)]
    multiple: bool,
    #[serde(default)]
    patrones: Vec<String>,
    nombre_filtro: Option<String>,
    titulo: Option<String>,
    nombre: Option<String>,
    inicio: Option<String>,
}

#[derive(serde::Deserialize)]
#[serde(rename_all = "lowercase")]
enum ModoEleccion {
    Open,
    Save,
    Folder,
}

/// Selector de archivos del sistema: `bookos-explorer` en modo portal
/// (AI-DESIGN-SYSTEM §9), nunca el diálogo de GTK. `None` es que el usuario
/// canceló. Sin el explorador instalado devuelve el error `sin-explorador` y
/// el frontend cae al diálogo de Tauri.
#[tauri::command]
async fn elegir_ruta(eleccion: Eleccion) -> Result<Option<Vec<String>>, String> {
    #[cfg(windows)]
    {
        let _ = eleccion;
        return Err("sin-explorador".into());
    }
    #[cfg(not(windows))]
    {
        let salida = std::env::temp_dir().join(format!(
            "{}-pick-{}-{}.txt",
            env!("CARGO_PKG_NAME"),
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map_err(|e| e.to_string())?
                .as_nanos()
        ));
        let mut orden = std::process::Command::new("bookos-explorer");
        orden.arg("--bookos-portal").arg(&salida).arg("--pick-mode").arg(match eleccion.modo {
            ModoEleccion::Open => "open",
            ModoEleccion::Save => "save",
            ModoEleccion::Folder => "folder",
        });
        if eleccion.multiple {
            orden.arg("--pick-multiple");
        }
        for patron in &eleccion.patrones {
            orden.arg("--pick-pattern").arg(patron);
        }
        for (bandera, valor) in [
            ("--pick-filter-name", &eleccion.nombre_filtro),
            ("--pick-title", &eleccion.titulo),
            ("--pick-name", &eleccion.nombre),
            ("--pick-start", &eleccion.inicio),
        ] {
            if let Some(valor) = valor {
                orden.arg(bandera).arg(valor);
            }
        }
        let mut hijo = match orden.spawn() {
            Ok(hijo) => hijo,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Err("sin-explorador".into()),
            Err(e) => return Err(e.to_string()),
        };
        // Se espera a que el explorador salga y solo entonces se lee: escribe el
        // fichero justo antes de `exit`, y leerlo en cuanto aparece (lo que hace
        // el Viewer) puede pillarlo vacío y tomarlo por una cancelación. Es lo
        // mismo que hace el portal del compositor.
        tauri::async_runtime::spawn_blocking(move || {
            let fin = hijo.wait();
            let texto = std::fs::read_to_string(&salida);
            // Sin fichero es que se canceló: no hay nada que borrar.
            let _ = std::fs::remove_file(&salida);
            fin.map_err(|e| e.to_string())?;
            let rutas: Vec<String> = texto.unwrap_or_default().lines().map(str::to_owned).collect();
            Ok((!rutas.is_empty()).then_some(rutas))
        })
        .await
        .map_err(|e| e.to_string())?
    }
}

#[tauri::command]
fn bookos_language() -> Option<String> {
    #[cfg(windows)]
    {
        // El idioma primario 0x0A corresponde al español (LANG_SPANISH) en Win32.
        let primario =
            unsafe { windows::Win32::Globalization::GetUserDefaultUILanguage() } & 0x03ff;
        return Some(if primario == 0x0a { "es" } else { "en" }.into());
    }
    #[cfg(not(windows))]
    {
        let locale = std::env::var("LANG")
            .or_else(|_| std::env::var("LC_ALL"))
            .ok();
        locale.map(|l| if l.to_lowercase().starts_with("es") { "es" } else { "en" }.into())
    }
}

fn main() {
    log::set_logger(&LOGGER).ok();
    log::set_max_level(log::LevelFilter::Debug);
    #[cfg(windows)]
    windows_medios::declarar_identidad();

    if let Ok(listener) = std::net::TcpListener::bind("127.0.0.1:0") {
        if let Ok(addr) = listener.local_addr() {
            SERVER_PORT.store(addr.port(), Ordering::Relaxed);
            std::thread::spawn(move || {
                for stream in listener.incoming() {
                    if let Ok(mut socket) = stream {
                        std::thread::spawn(move || {
                            let _ = handle_http_connection(&mut socket);
                        });
                    }
                }
            });
        }
    }

    let builder = tauri::Builder::default()
        // El primero de todos: si hay otra instancia, esta sale aquí antes de
        // abrir ventanas ni tocar el estado.
        .plugin(tauri_plugin_single_instance::init(abrir_en_instancia_existente))
        .manage(updater::EstadoActualizacion::default())
        .on_page_load(desactivar_zoom_por_pellizco)
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_fs::init());
    #[cfg(windows)]
    let builder = builder.plugin(tauri_plugin_updater::Builder::new().build());
    builder
        .invoke_handler(tauri::generate_handler![
            elegir_ruta,
            bookos_palette_css,
            load_state,
            save_state,
            load_stats,
            save_stats,
            exportar_m3u,
            importar_m3u,
            read_track_meta,
            save_track_meta,
            read_audio_quality,
            detectar_silencios,
            audio_output::read_audio_output,
            read_local_lyrics,
            descargar_letra,
            youtube::leer_lista_youtube,
            youtube::tiene_sesion_youtube,
            youtube::guardar_sesion_youtube,
            youtube::importar_sesion_navegador,
            youtube::iniciar_sesion_youtube,
            youtube::cerrar_sesion_youtube,
            youtube::leer_biblioteca_youtube,
            youtube::anadir_a_youtube,
            youtube::buscar_youtube_music,
            youtube::fuente_audio_youtube,
            youtube::foto_artista_youtube,
            youtube::descargar_pista_youtube,
            youtube::cancelar_descarga_youtube,
            youtube::recuperar_portada_youtube,
            youtube::preparar_video_inmersivo,
            youtube::leer_almacenamiento,
            youtube::borrar_almacenamiento,
            vinculo::vinculo_movil,
            vinculo::renovar_vinculo_movil,
            scan_folder,
            clasificar_rutas,
            rutas_iniciales,
            read_covers,
            bookos_language,
            detect_system_theme,
            read_audio_bytes,
            get_server_port,
            read_image_as_data_url,
            mpris_publish,
            mpris_favorite,
            bookos_activity::bookos_activity_publish,
            bookos_activity::bookos_activity_close,
            updater::version_app,
            updater::buscar_actualizacion,
            updater::instalar_actualizacion,
            #[cfg(windows)]
            windows_medios::mostrar_snap_layouts,
            #[cfg(windows)]
            windows_medios::progreso_barra_tareas,
            #[cfg(windows)]
            windows_medios::avisar_cambio_de_cancion,
        ])
        .setup(|app| {
            vinculo::iniciar_si_vinculado();
            bookos_activity::listen(app.handle().clone(), "com.bookos.player");
            // Sin panel multimedia la app sigue sirviendo: se apunta y se sigue.
            #[cfg(windows)]
            if let Err(e) = windows_medios::iniciar(app.handle()) {
                log::error!("no se pudo conectar con el panel multimedia de Windows: {e}");
            }
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}

// ── Color de acento ──────────────────────────────────────────────────────
// En Windows no hay BookOS Settings que genere paleta: el acento es el del
// sistema. Se entrega con el mismo contrato que la paleta de BookOS (una hoja
// con --blue que bookos-palette.js mete al final de <head>), así el frontend
// no distingue de dónde viene. Sin la clave (Windows Server, perfiles
// restringidos) la hoja va vacía y winui.css usa el azul de fábrica.
#[tauri::command]
fn bookos_palette_css() -> String {
    acento_del_sistema().unwrap_or_default()
}

/// `AccentPalette` son ocho colores RGBA de claro a oscuro. WinUI pinta con
/// AccentLight2 (el 1) sobre fondo oscuro y con AccentDark1 (el 4) sobre
/// claro: el acento base no llega a 4.5:1 de contraste en ninguno de los dos.
fn acento_del_sistema() -> Option<String> {
    let salida = programa::orden("reg")
        .args([
            "query",
            r"HKCU\Software\Microsoft\Windows\CurrentVersion\Explorer\Accent",
            "/v",
            "AccentPalette",
        ])
        .output()
        .ok()?;
    let texto = String::from_utf8_lossy(&salida.stdout);
    let hex = texto.split_whitespace().skip_while(|t| *t != "REG_BINARY").nth(1)?;
    let color = |i: usize| hex.get(i * 8..i * 8 + 6);
    Some(format!(
        ":root{{--blue:#{}}}:root.dark-mode{{--blue:#{}}}",
        color(4)?,
        color(1)?
    ))
}

#[cfg(test)]
mod pruebas_silencios {
    use super::bordes_silenciosos;

    #[test]
    fn salta_los_bordes_y_respeta_las_pausas_interiores() {
        let informe = "silence_start: 0\nsilence_end: 1.5 | silence_duration: 1.5\n\
            silence_start: 4\nsilence_end: 5 | silence_duration: 1\n\
            silence_start: 8.5\nsilence_end: 10 | silence_duration: 1.5";
        let silencios = bordes_silenciosos(informe, 10.0);
        assert_eq!(silencios.intro, Some(1.5));
        assert_eq!(silencios.final_desde, Some(8.5));

        let solo_silencio = bordes_silenciosos("silence_start: 0\nsilence_end: 10", 10.0);
        assert_eq!(solo_silencio.intro, None);
        assert_eq!(solo_silencio.final_desde, None);
    }
}
