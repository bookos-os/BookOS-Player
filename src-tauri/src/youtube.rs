use crate::{read_track_meta_inner, TrackMeta};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs;
use std::hash::{DefaultHasher, Hash, Hasher};
use std::io::{BufRead, BufReader, ErrorKind, Write};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{mpsc, Arc, LazyLock, Mutex};
use std::time::Duration;
use tauri::ipc::Channel;
use tauri::{AppHandle, Manager, Url, WebviewUrl, WebviewWindowBuilder};

#[derive(Deserialize)]
struct RespuestaLista {
    title: String,
    entries: Vec<Entrada>,
    #[serde(default)]
    thumbnails: Vec<Miniatura>,
}

#[derive(Deserialize)]
struct Miniatura {
    url: String,
    width: Option<u32>,
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "snake_case")]
enum TipoYoutube {
    Cancion,
    Video,
}

#[derive(Deserialize, Serialize)]
pub(crate) struct Entrada {
    id: String,
    title: String,
    artist: Option<String>,
    album: Option<String>,
    artwork: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    tipo_youtube: Option<TipoYoutube>,
    #[serde(default, skip_serializing_if = "std::ops::Not::not")]
    explicit: bool,
    #[serde(default, skip_serializing)]
    thumbnails: Vec<Miniatura>,
    #[serde(default, skip_serializing)]
    uploader: Option<String>,
    #[serde(skip_deserializing)]
    path: Option<String>,
}

#[derive(Serialize)]
pub(crate) struct Lista {
    id: String,
    title: String,
    artwork: Option<String>,
    entries: Vec<Entrada>,
}

#[derive(Serialize)]
#[serde(rename_all = "snake_case")]
pub(crate) enum Fallo {
    Enlace,
    Herramienta,
    Consulta,
    Descarga,
    Disco,
    Conector,
    Sesion,
    Red,
    Limite,
    Cancelada,
}

#[derive(Deserialize, Serialize)]
pub(crate) struct ListaCuenta {
    id: String,
    title: String,
    artwork: Option<String>,
    entries: Option<Vec<Entrada>>,
}

pub(crate) fn ruta_sesion() -> PathBuf {
    crate::config_path().with_file_name("youtube-session.json")
}

fn crear_archivo_privado(ruta: &Path) -> Result<fs::File, Fallo> {
    let mut opciones = fs::OpenOptions::new();
    opciones.write(true).create_new(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opciones.mode(0o600);
    }
    opciones.open(ruta).map_err(|_| Fallo::Disco)
}

fn ejecutar_conector(accion: &str, idioma: &str, entrada: &[u8]) -> Result<Vec<u8>, Fallo> {
    let python_local = carpeta_audio()?
        .with_file_name("ytmusic-venv")
        .join("bin/python");
    let python = if python_local.is_file() {
        python_local
    } else {
        "python3".into()
    };
    let mut proceso = Command::new(python)
        .args([
            "-c",
            include_str!("youtube_session.py"),
            accion,
            if idioma == "es" { "es" } else { "en" },
        ])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::null())
        .spawn()
        .map_err(|_| Fallo::Conector)?;
    let escritura = proceso
        .stdin
        .take()
        .ok_or(Fallo::Conector)?
        .write_all(entrada);
    let salida = proceso.wait_with_output().map_err(|_| Fallo::Consulta)?;
    match salida.status.code() {
        Some(10) => Err(Fallo::Conector),
        Some(11) => Err(Fallo::Sesion),
        Some(13) => Err(Fallo::Red),
        Some(14) => Err(Fallo::Limite),
        Some(0) if escritura.is_ok() => Ok(salida.stdout),
        _ => Err(Fallo::Consulta),
    }
}

#[tauri::command]
pub(crate) fn tiene_sesion_youtube() -> bool {
    ruta_sesion().is_file()
}

fn guardar_sesion(sesion: &[u8], idioma: &str) -> Result<(), Fallo> {
    let validada = ejecutar_conector("verificar", idioma, sesion)?;
    let ruta = ruta_sesion();
    let temporal = ruta.with_extension(format!("{}.tmp", std::process::id()));
    let mut archivo = crear_archivo_privado(&temporal)?;
    let resultado = archivo
        .write_all(&validada)
        .and_then(|()| archivo.sync_all())
        .and_then(|()| fs::rename(&temporal, &ruta));
    if resultado.is_err() {
        let _ = fs::remove_file(temporal);
    }
    resultado.map_err(|_| Fallo::Disco)
}

#[tauri::command]
pub(crate) async fn guardar_sesion_youtube(sesion: String, idioma: String) -> Result<(), Fallo> {
    if sesion.trim().is_empty() || sesion.len() > 128 * 1024 {
        return Err(Fallo::Sesion);
    }
    tauri::async_runtime::spawn_blocking(move || guardar_sesion(sesion.as_bytes(), &idioma))
        .await
        .map_err(|_| Fallo::Consulta)?
}

/// Como SimpMusic: se abre el inicio de sesión de Google en una ventana propia
/// y, en cuanto aparecen las cookies de music.youtube.com, se leen del propio
/// webview. El usuario no copia nada ni depende de qué navegador use.
#[tauri::command]
pub(crate) async fn iniciar_sesion_youtube(app: AppHandle, idioma: String) -> Result<(), Fallo> {
    const ETIQUETA: &str = "yt-login";
    let musica = Url::parse("https://music.youtube.com/").expect("url constante válida");
    let entrada = Url::parse(
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F",
    )
    .expect("url constante válida");
    if let Some(abierta) = app.get_webview_window(ETIQUETA) {
        let _ = abierta.set_focus();
        return Err(Fallo::Sesion);
    }
    // Google rechaza el inicio de sesión en webviews que se anuncian como
    // WebKitGTK embebido; con un UA de Firefox de escritorio lo admite.
    let ventana = WebviewWindowBuilder::new(&app, ETIQUETA, WebviewUrl::External(entrada))
        .title("YouTube Music")
        .inner_size(520.0, 720.0)
        .user_agent("Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0")
        .build()
        .map_err(|_| Fallo::Conector)?;
    tauri::async_runtime::spawn_blocking(move || {
        for _ in 0..600 {
            std::thread::sleep(std::time::Duration::from_secs(1));
            if app.get_webview_window(ETIQUETA).is_none() {
                return Err(Fallo::Sesion);
            }
            let cookies = ventana
                .cookies_for_url(musica.clone())
                .map_err(|_| Fallo::Sesion)?;
            if cookies.iter().any(|c| c.name() == "__Secure-3PAPISID") {
                let cookie = cookies
                    .iter()
                    .map(|c| format!("{}={}", c.name(), c.value()))
                    .collect::<Vec<_>>()
                    .join("; ");
                let _ = ventana.close();
                let sesion = serde_json::json!({ "cookie": cookie }).to_string();
                return guardar_sesion(sesion.as_bytes(), &idioma);
            }
        }
        let _ = ventana.close();
        Err(Fallo::Sesion)
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

/// Cookie de YouTube/Google del navegador elegido, leída con yt-dlp (ya es
/// dependencia de las descargas y sabe descifrar el almacén de cada navegador).
fn cookie_del_navegador(navegador: &str) -> Result<String, Fallo> {
    let carpeta = ruta_sesion().with_extension(format!("{}.importar", std::process::id()));
    let mut constructor = fs::DirBuilder::new();
    #[cfg(unix)]
    {
        use std::os::unix::fs::DirBuilderExt;
        constructor.mode(0o700);
    }
    constructor.create(&carpeta).map_err(|_| Fallo::Disco)?;
    let volcado = carpeta.join("cookies.txt");
    let salida = Command::new("yt-dlp")
        .args(["--cookies-from-browser", navegador, "--cookies"])
        .arg(&volcado)
        .args(["--skip-download", "--playlist-items", "0", "--no-warnings"])
        .arg("https://music.youtube.com/")
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map_err(|_| Fallo::Herramienta);
    let texto = fs::read_to_string(&volcado);
    let _ = fs::remove_dir_all(&carpeta);
    salida?;
    let texto = texto.map_err(|_| Fallo::Sesion)?;
    let cookie = texto
        .lines()
        .filter_map(|linea| {
            let campos: Vec<&str> = linea.split('\t').collect();
            let dominio = campos.first()?.trim_start_matches("#HttpOnly_");
            let propio = [".youtube.com", ".google.com", "music.youtube.com"]
                .iter()
                .any(|d| dominio.ends_with(d));
            (campos.len() == 7 && propio).then(|| format!("{}={}", campos[5], campos[6]))
        })
        .collect::<Vec<_>>()
        .join("; ");
    Ok(cookie)
}

#[tauri::command]
pub(crate) async fn importar_sesion_navegador(
    navegador: String,
    idioma: String,
) -> Result<(), Fallo> {
    if ![
        "firefox", "brave", "chrome", "chromium", "vivaldi", "edge", "opera",
    ]
    .contains(&navegador.as_str())
    {
        return Err(Fallo::Sesion);
    }
    tauri::async_runtime::spawn_blocking(move || {
        let cookie = cookie_del_navegador(&navegador)?;
        let sesion = serde_json::json!({ "cookie": cookie }).to_string();
        guardar_sesion(sesion.as_bytes(), &idioma)
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

#[tauri::command]
pub(crate) fn cerrar_sesion_youtube() -> Result<(), Fallo> {
    match fs::remove_file(ruta_sesion()) {
        Ok(()) => Ok(()),
        Err(error) if error.kind() == ErrorKind::NotFound => Ok(()),
        Err(_) => Err(Fallo::Disco),
    }
}

#[tauri::command]
pub(crate) async fn buscar_youtube_music(
    consulta: String,
    idioma: String,
) -> Result<Vec<Entrada>, Fallo> {
    let consulta = consulta.trim().to_owned();
    if consulta.is_empty() || consulta.chars().count() > 200 {
        return Err(Fallo::Consulta);
    }
    tauri::async_runtime::spawn_blocking(move || {
        let salida = ejecutar_conector("buscar", &idioma, consulta.as_bytes())?;
        let mut pistas: Vec<Entrada> =
            serde_json::from_slice(&salida).map_err(|_| Fallo::Consulta)?;
        completar_rutas(&mut pistas)?;
        Ok(pistas)
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

#[tauri::command]
pub(crate) async fn fuente_audio_youtube(id: String, ahorrar_datos: bool) -> Result<String, Fallo> {
    if id.len() != 11 || !caracteres_id(&id) {
        return Err(Fallo::Enlace);
    }
    let formato = if ahorrar_datos && conexion_medida().await {
        "bestaudio[tbr<=80][protocol=https]/worstaudio[protocol=https]"
    } else {
        "bestaudio[ext=m4a][protocol=https]/bestaudio[ext=webm][protocol=https]"
    };
    tauri::async_runtime::spawn_blocking(move || {
        // WebKit necesita una URL de audio con rangos. Una lista DASH o HLS
        // requeriría su propio reproductor y no sirve como fuente del fundido.
        let salida = yt_dlp()
            .args(["--no-playlist", "--format", formato, "--get-url"])
            .arg(format!("https://www.youtube.com/watch?v={id}"))
            .output()
            .map_err(|_| Fallo::Herramienta)?;
        if !salida.status.success() {
            return Err(Fallo::Descarga);
        }
        let texto = String::from_utf8(salida.stdout).map_err(|_| Fallo::Consulta)?;
        let url = Url::parse(texto.trim()).map_err(|_| Fallo::Consulta)?;
        if url.scheme() != "https"
            || !url
                .host_str()
                .is_some_and(|host| host.ends_with(".googlevideo.com"))
        {
            return Err(Fallo::Consulta);
        }
        Ok(url.into())
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

#[cfg(target_os = "linux")]
async fn conexion_medida() -> bool {
    let Ok(conexion) = zbus::Connection::system().await else {
        return false;
    };
    let Ok(proxy) = zbus::Proxy::new(
        &conexion,
        "org.freedesktop.NetworkManager",
        "/org/freedesktop/NetworkManager",
        "org.freedesktop.NetworkManager",
    )
    .await
    else {
        return false;
    };
    matches!(proxy.get_property::<u32>("Metered").await, Ok(1 | 3))
}

#[cfg(not(target_os = "linux"))]
async fn conexion_medida() -> bool {
    false
}

#[tauri::command]
pub(crate) async fn anadir_a_youtube(lista: String, videos: Vec<String>) -> Result<(), Fallo> {
    tauri::async_runtime::spawn_blocking(move || {
        let sesion = fs::read_to_string(ruta_sesion()).map_err(|_| Fallo::Sesion)?;
        let pedido = serde_json::json!({"sesion": sesion, "lista": lista, "videos": videos});
        let salida = ejecutar_conector("anadir", "es", pedido.to_string().as_bytes())?;
        match serde_json::from_slice::<bool>(&salida) {
            Ok(true) => Ok(()),
            _ => Err(Fallo::Consulta),
        }
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

#[tauri::command]
pub(crate) async fn leer_biblioteca_youtube(idioma: String) -> Result<Vec<ListaCuenta>, Fallo> {
    tauri::async_runtime::spawn_blocking(move || {
        let sesion = fs::read(ruta_sesion()).map_err(|error| {
            if error.kind() == ErrorKind::NotFound {
                Fallo::Sesion
            } else {
                Fallo::Disco
            }
        })?;
        let salida = ejecutar_conector("biblioteca", &idioma, &sesion)?;
        let mut listas: Vec<ListaCuenta> =
            serde_json::from_slice(&salida).map_err(|_| Fallo::Consulta)?;
        for lista in &mut listas {
            lista.artwork = lista.artwork.take().filter(|url| url_imagen_youtube(url));
            if lista
                .entries
                .as_mut()
                .is_some_and(|pistas| completar_rutas(pistas).is_err())
            {
                lista.entries = None;
            }
        }
        Ok(listas)
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

#[tauri::command]
pub(crate) async fn foto_artista_youtube(
    nombre: String,
    idioma: String,
    url_previa: Option<String>,
    consultar_red: bool,
) -> Result<Option<String>, Fallo> {
    tauri::async_runtime::spawn_blocking(move || foto_artista(&nombre, &idioma, url_previa, consultar_red))
        .await
        .map_err(|_| Fallo::Consulta)?
}

/// Cuerpo bloqueante de la foto de artista: también lo usa el servidor del
/// móvil, que corre en su propio hilo y no pasa por Tauri.
pub(crate) fn foto_artista(
    nombre: &str,
    idioma: &str,
    url_previa: Option<String>,
    consultar_red: bool,
) -> Result<Option<String>, Fallo> {
    if nombre.trim().is_empty() || nombre.len() > 300 {
        return Ok(None);
    }
    let mut clave = DefaultHasher::new();
    nombre.hash(&mut clave);
    let carpeta = dirs::cache_dir()
        .ok_or(Fallo::Disco)?
        .join("bookos-player/artist-art");
    let destino = carpeta.join(format!("{:016x}", clave.finish()));
    if let Some(ruta) = archivo_de_portada(&destino) {
        return Ok(Some(ruta.to_string_lossy().into_owned()));
    }
    if !consultar_red {
        return Ok(None);
    }
    let foto = match url_previa.filter(|url| url_imagen_youtube(url)) {
        Some(url) => Some(url),
        None => {
            let salida = ejecutar_conector("artista", idioma, nombre.as_bytes())?;
            serde_json::from_slice::<Option<String>>(&salida)
                .map_err(|_| Fallo::Consulta)?
                .filter(|url| url_imagen_youtube(url))
        }
    };
    let Some(foto) = foto else {
        return Ok(None);
    };
    let temporal = temporal_youtube(&carpeta, "artista")?;
    let base = temporal.join("foto");
    let resultado = Command::new("python3")
        .args(["-c", include_str!("descargar_portada.py"), &foto])
        .arg(&base)
        .output();
    if resultado.is_ok_and(|salida| salida.status.success()) {
        publicar_portada(&base, &destino);
    }
    limpiar_temporal(&temporal);
    archivo_de_portada(&destino)
        .map(|ruta| Some(ruta.to_string_lossy().into_owned()))
        .ok_or(Fallo::Descarga)
}

fn url_imagen_youtube(texto: &str) -> bool {
    Url::parse(texto).is_ok_and(|url| {
        url.scheme() == "https"
            && url.username().is_empty()
            && url.password().is_none()
            && url.port().is_none()
            && matches!(
                url.host_str(),
                Some(
                    "i.ytimg.com"
                        | "i9.ytimg.com"
                        | "i3.ytimg.com"
                        | "lh3.googleusercontent.com"
                        | "yt3.googleusercontent.com"
                        | "yt3.ggpht.com"
                )
            )
    })
}

fn mejor_miniatura(miniaturas: Vec<Miniatura>) -> Option<String> {
    miniaturas
        .into_iter()
        .filter(|foto| url_imagen_youtube(&foto.url))
        .min_by_key(|foto| {
            let ancho = foto.width.unwrap_or_default();
            (ancho < 256, ancho.abs_diff(256))
        })
        .map(|foto| foto.url)
}

fn caracteres_id(id: &str) -> bool {
    id.bytes()
        .all(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'_')
}

fn completar_rutas(pistas: &mut [Entrada]) -> Result<(), Fallo> {
    if pistas
        .iter()
        .any(|pista| pista.id.len() != 11 || !caracteres_id(&pista.id))
    {
        return Err(Fallo::Consulta);
    }
    let carpeta = carpeta_audio()?;
    for pista in pistas {
        pista.artist = pista.artist.take().or_else(|| pista.uploader.take());
        pista.artwork = pista
            .artwork
            .take()
            .filter(|url| url_imagen_youtube(url))
            .or_else(|| mejor_miniatura(std::mem::take(&mut pista.thumbnails)));
        pista.path = archivo_publicado(&carpeta.join(&pista.id))
            .map(|archivo| archivo.to_string_lossy().into_owned());
    }
    Ok(())
}

fn id_lista(enlace: &str) -> Result<String, Fallo> {
    let url = Url::parse(enlace.trim()).map_err(|_| Fallo::Enlace)?;
    if url.scheme() != "https"
        || !matches!(
            url.host_str(),
            Some("music.youtube.com" | "www.youtube.com" | "youtube.com")
        )
        || !matches!(url.path(), "/playlist" | "/watch")
    {
        return Err(Fallo::Enlace);
    }
    url.query_pairs()
        .find(|(clave, _)| clave == "list")
        .map(|(_, id)| id.into_owned())
        .filter(|id| (2..=128).contains(&id.len()) && caracteres_id(id))
        .ok_or(Fallo::Enlace)
}

fn yt_dlp() -> Command {
    // El yt-dlp de Fedora no trae yt-dlp-ejs: sin él no resuelve los retos JS
    // de YouTube y con sesión solo ofrecía miniaturas («Requested format is
    // not available»), así que las canciones con límite de edad no bajaban
    // aunque la cuenta tuviera la edad verificada. El del venv sí lo trae.
    let local = carpeta_audio()
        .map(|carpeta| carpeta.with_file_name("ytmusic-venv").join("bin/yt-dlp"))
        .ok()
        .filter(|ruta| ruta.is_file());
    let mut cmd = Command::new(local.as_deref().unwrap_or(Path::new("yt-dlp")));
    cmd.args([
        "--ignore-config",
        "--no-progress",
        "--socket-timeout",
        "15",
        "--retries",
        "1",
        "--extractor-retries",
        "1",
        "--js-runtimes",
        "node",
        // Recién instalado no hay venv: así el de Fedora baja de su propio
        // proyecto el resolutor que no empaqueta (comprueba el hash él mismo).
        "--remote-components",
        "ejs:github",
    ]);
    cmd
}

#[tauri::command]
pub(crate) async fn leer_lista_youtube(enlace: String) -> Result<Lista, Fallo> {
    let id = id_lista(&enlace)?;
    tauri::async_runtime::spawn_blocking(move || {
        let salida = yt_dlp()
            .args([
                "--flat-playlist",
                "--dump-single-json",
                "--abort-on-error",
                "--skip-download",
            ])
            .arg(format!("https://www.youtube.com/playlist?list={id}"))
            .output()
            .map_err(|_| Fallo::Herramienta)?;
        if !salida.status.success() {
            log::warn!(
                "Consulta de YouTube fallida: {}",
                String::from_utf8_lossy(&salida.stderr)
            );
            return Err(Fallo::Consulta);
        }
        let mut lista: RespuestaLista =
            serde_json::from_slice(&salida.stdout).map_err(|_| Fallo::Consulta)?;
        completar_rutas(&mut lista.entries)?;
        Ok(Lista {
            id,
            title: lista.title,
            artwork: mejor_miniatura(lista.thumbnails),
            entries: lista.entries,
        })
    })
    .await
    .map_err(|_| Fallo::Consulta)?
}

const FORMATOS: [&str; 2] = ["m4a", "opus"];

fn archivo_publicado(base: &std::path::Path) -> Option<PathBuf> {
    FORMATOS
        .iter()
        .map(|ext| base.with_extension(ext))
        .find(|archivo| {
            archivo
                .metadata()
                .is_ok_and(|meta| meta.is_file() && meta.len() > 0)
        })
}

pub(crate) fn carpeta_audio() -> Result<PathBuf, Fallo> {
    dirs::data_local_dir()
        .map(|p| p.join("bookos-player").join("youtube"))
        .ok_or(Fallo::Disco)
}

#[derive(Default, Serialize)]
pub(crate) struct Almacenamiento {
    audio: u64,
    video: u64,
    portadas: u64,
    letras: u64,
    otros: u64,
    fotos_artistas: u64,
}

fn medir_archivos(carpeta: &Path, mut sumar: impl FnMut(&Path, u64)) -> std::io::Result<()> {
    let entradas = match fs::read_dir(carpeta) {
        Ok(entradas) => entradas,
        Err(error) if error.kind() == ErrorKind::NotFound => return Ok(()),
        Err(error) => return Err(error),
    };
    for entrada in entradas {
        let entrada = entrada?;
        // Ignora parciales y enlaces a archivos gestionados fuera de la app.
        if entrada.file_type()?.is_file() {
            sumar(&entrada.path(), entrada.metadata()?.len());
        }
    }
    Ok(())
}

#[tauri::command]
pub(crate) async fn leer_almacenamiento() -> Result<Almacenamiento, Fallo> {
    tauri::async_runtime::spawn_blocking(|| {
        let mut uso = Almacenamiento::default();
        medir_archivos(&carpeta_audio()?, |ruta, bytes| {
            let destino = match ruta.extension().and_then(|ext| ext.to_str()) {
                Some("m4a" | "opus") => &mut uso.audio,
                Some("mp4" | "webm") => &mut uso.video,
                Some("jpg" | "webp" | "png") => &mut uso.portadas,
                Some("lrc") => &mut uso.letras,
                _ => &mut uso.otros,
            };
            *destino += bytes;
        })
        .map_err(|_| Fallo::Disco)?;
        if let Some(cache) = dirs::cache_dir() {
            medir_archivos(&cache.join("bookos-player/artist-art"), |_, bytes| {
                uso.fotos_artistas += bytes;
            })
            .map_err(|_| Fallo::Disco)?;
        }
        Ok(uso)
    })
    .await
    .map_err(|_| Fallo::Disco)?
}

#[derive(Deserialize)]
#[serde(rename_all = "snake_case")]
pub(crate) enum Borrable {
    Video,
    Letras,
    FotosArtistas,
}

// Solo lo que se puede volver a obtener: los vídeos y las letras se descargan
// otra vez al pedirlos, y las fotos de artistas son caché. Canciones y
// carátulas no entran porque la biblioteca apunta a esos archivos.
#[tauri::command]
pub(crate) async fn borrar_almacenamiento(categoria: Borrable) -> Result<(), Fallo> {
    tauri::async_runtime::spawn_blocking(move || {
        let (carpeta, extensiones): (PathBuf, &[&str]) = match categoria {
            Borrable::Video => (carpeta_audio()?, &["mp4", "webm"]),
            Borrable::Letras => (carpeta_audio()?, &["lrc"]),
            Borrable::FotosArtistas => (
                dirs::cache_dir().ok_or(Fallo::Disco)?.join("bookos-player/artist-art"),
                &[],
            ),
        };
        let mut rutas = Vec::new();
        medir_archivos(&carpeta, |ruta, _| {
            let ext = ruta.extension().and_then(|ext| ext.to_str());
            if extensiones.is_empty() || ext.is_some_and(|ext| extensiones.contains(&ext)) {
                rutas.push(ruta.to_path_buf());
            }
        })
        .map_err(|_| Fallo::Disco)?;
        for ruta in rutas {
            match fs::remove_file(&ruta) {
                Err(error) if error.kind() != ErrorKind::NotFound => return Err(Fallo::Disco),
                _ => {}
            }
        }
        Ok(())
    })
    .await
    .map_err(|_| Fallo::Disco)?
}

#[tauri::command]
pub(crate) async fn preparar_video_inmersivo(
    path: PathBuf,
    descargar: bool,
    contraparte: bool,
    calidad: Option<u16>,
) -> Result<Option<VideoInmersivo>, Fallo> {
    tauri::async_runtime::spawn_blocking(move || {
        let maximo = calidad.unwrap_or(720);
        if ![480, 720, 1080, 2160].contains(&maximo) {
            return Err(Fallo::Consulta);
        }
        let extensiones = ["mp4", "webm"];
        let carpeta = carpeta_audio().ok();
        let id = path.file_stem().and_then(|id| id.to_str()).filter(|id| {
            carpeta.as_deref() == path.parent() && id.len() == 11 && caracteres_id(id)
                && archivo_publicado(&path) == Some(path.clone())
        });
        // El archivo histórico, sin sufijo de calidad, ya se descargaba hasta 720p.
        let destino = |ext: &str| {
            if id.is_some() && maximo != 720 {
                path.with_extension(format!("video-{maximo}.{ext}"))
            } else {
                path.with_extension(ext)
            }
        };
        let video = extensiones.iter().map(|ext| destino(ext)).find(|ruta| {
            ruta != &path && ruta.metadata().is_ok_and(|meta| meta.is_file() && meta.len() > 0)
        });
        // El mapa no depende de la calidad: es el mismo audio del videoclip.
        let mapa = path.with_extension("videoclip.json");
        let con_mapa = |ruta: PathBuf| VideoInmersivo {
            ruta,
            tramos: fs::read(&mapa)
                .ok()
                .and_then(|datos| serde_json::from_slice(&datos).ok())
                .unwrap_or_default(),
        };
        let falta_mapa = contraparte && !mapa.is_file();
        let Some(id) = id.filter(|_| descargar && (video.is_none() || falta_mapa)) else {
            return Ok(video.map(con_mapa));
        };
        let id_video = if contraparte {
            let salida = ejecutar_conector("video", "en", id.as_bytes())?;
            let Some(video_oficial) = serde_json::from_slice::<Option<String>>(&salida)
                .map_err(|_| Fallo::Consulta)?
                .filter(|video| video.len() == 11 && caracteres_id(video))
            else {
                return Ok(video.map(con_mapa));
            };
            video_oficial
        } else {
            id.to_owned()
        };

        let temporal = temporal_youtube(path.parent().ok_or(Fallo::Disco)?, id)?;
        let formato_video = format!(
            "bestvideo[height<={maximo}][ext~='^(mp4|webm)$'][vcodec~='^(avc1|vp0?9|vp8)']/best[height<={maximo}][ext=mp4][vcodec^=avc1]"
        );
        // Vídeo y audio de referencia en una sola llamada: cada llamada a
        // yt-dlp repite la extracción y los retos JS. En serie eran 7,1 s el
        // audio más 11,4 s el vídeo; juntos y por fragmentos, 8,8 s.
        let formato = match (video.is_none(), falta_mapa) {
            (true, true) => format!("({formato_video}),worstaudio"),
            (true, false) => formato_video,
            (false, _) => "worstaudio".to_owned(),
        };
        let resultado = (|| {
            let (descargado, referencia) = bajar_de_youtube(&id_video, &formato, &temporal)?;
            if falta_mapa {
                // Sin mapa el vídeo se sigue viendo, solo que alineado desde cero.
                match referencia.ok_or(Fallo::Descarga).and_then(|referencia| mapa_videoclip(&path, &referencia)) {
                    Ok(tramos) => {
                        let datos = serde_json::to_vec(&tramos).expect("los tramos son números finitos");
                        fs::write(&mapa, datos).map_err(|_| Fallo::Disco)?;
                    }
                    Err(_) => log::warn!("No se pudo alinear el videoclip {id_video} con {id}"),
                }
            }
            if let Some(ruta) = video {
                return Ok(Some(con_mapa(ruta)));
            }
            let archivo = descargado.ok_or(Fallo::Descarga)?;
            let extension = extensiones
                .into_iter()
                .find(|ext| archivo.extension().is_some_and(|e| e == *ext))
                .ok_or(Fallo::Descarga)?;
            let destino = destino(extension);
            fs::rename(archivo, &destino).map_err(|_| Fallo::Disco)?;
            Ok(Some(con_mapa(destino)))
        })();
        limpiar_temporal(&temporal);
        resultado
    })
    .await
    .map_err(|_| Fallo::Descarga)?
}

/// Devuelve lo bajado como (vídeo, audio solo).
fn bajar_de_youtube(id_video: &str, formato: &str, temporal: &Path) -> Result<(Option<PathBuf>, Option<PathBuf>), Fallo> {
    let hilos = std::thread::available_parallelism().map_or(4, |n| n.get());
    let salida = yt_dlp()
        .args([
            "--no-playlist",
            // YouTube sirve cada formato como un archivo único y lo frena;
            // «dashy» lo parte en rangos que -N baja a la vez.
            "--extractor-args",
            "youtube:formats=dashy",
            "--concurrent-fragments",
            &hilos.to_string(),
            "--format",
            formato,
            "--print",
            "after_move:%(vcodec)s\t%(filepath)s",
            "--output",
        ])
        .arg(temporal.join("%(format_id)s.%(ext)s"))
        .arg(format!("https://www.youtube.com/watch?v={id_video}"))
        .stderr(Stdio::null())
        .output()
        .map_err(|_| Fallo::Herramienta)?;
    if !salida.status.success() {
        return Err(Fallo::Descarga);
    }
    let (mut video, mut audio) = (None, None);
    for (codec, ruta) in String::from_utf8_lossy(&salida.stdout).lines().filter_map(|linea| linea.split_once('\t')) {
        let destino = if codec == "none" { &mut audio } else { &mut video };
        *destino = Some(PathBuf::from(ruta));
    }
    Ok((video, audio))
}

#[derive(Serialize)]
pub(crate) struct VideoInmersivo {
    ruta: PathBuf,
    /// [segundo de la canción, desfase del vídeo desde ahí]. El videoclip
    /// oficial suele llevar intro y sketches que el audio de YouTube Music no
    /// tiene: de 20 vídeos guardados, 6 duraban entre 7 y 58 s más que su
    /// canción, y en uno el desfase pasaba de 8,7 s a 25,6 s a mitad de tema.
    tramos: Vec<[f64; 2]>,
}

const MUESTRAS_POR_SEGUNDO: usize = 50;

/// Fuerza de los ataques (subidas de energía en escala logarítmica) a 50 Hz:
/// es lo que coincide entre la mezcla del disco y la del videoclip aunque
/// cambien el volumen o la ecualización. A 50 Hz el error queda en 20 ms,
/// por debajo de lo que se nota entre imagen y sonido.
fn ataques(ruta: &Path) -> Result<Vec<f32>, Fallo> {
    const FRECUENCIA: usize = 8000;
    let salida = Command::new("ffmpeg")
        .args(["-nostdin", "-loglevel", "error", "-i"])
        .arg(ruta)
        .args(["-ac", "1", "-ar", "8000", "-f", "s16le", "-"])
        .output()
        .map_err(|_| Fallo::Herramienta)?;
    if !salida.status.success() {
        return Err(Fallo::Descarga);
    }
    let energia: Vec<f32> = salida
        .stdout
        .as_chunks::<{ 2 * FRECUENCIA / MUESTRAS_POR_SEGUNDO }>()
        .0
        .iter()
        .map(|trozo| {
            let suma: f32 = trozo
                .as_chunks::<2>()
                .0
                .iter()
                .map(|&par| f32::from(i16::from_le_bytes(par)).powi(2))
                .sum();
            ((suma / (trozo.len() / 2) as f32).sqrt() + 1.0).ln()
        })
        .collect();
    Ok(energia.windows(2).map(|par| (par[1] - par[0]).max(0.0)).collect())
}

/// Busca cada ventana de 10 s de la canción en todo el videoclip por
/// correlación normalizada y apunta un tramo cada vez que cambia el desfase.
fn alinear(cancion: &[f32], video: &[f32]) -> Vec<[f64; 2]> {
    const VENTANA: usize = 10 * MUESTRAS_POR_SEGUNDO;
    const PASO: usize = 5 * MUESTRAS_POR_SEGUNDO;
    if video.len() < VENTANA {
        return Vec::new();
    }
    // Sumas acumuladas para sacar media y energía de cada ventana del vídeo en O(1).
    let mut suma = vec![0.0f64; video.len() + 1];
    let mut cuadrados = vec![0.0f64; video.len() + 1];
    for (i, &v) in video.iter().enumerate() {
        suma[i + 1] = suma[i] + f64::from(v);
        cuadrados[i + 1] = cuadrados[i] + f64::from(v).powi(2);
    }
    let n = VENTANA as f64;
    let sobrante = video.len().saturating_sub(cancion.len()) as f64 / MUESTRAS_POR_SEGUNDO as f64;
    // El desfase solo crece (con 1 s de holgura) y como mucho lo que el vídeo
    // dura de más. Sin esta cota los estribillos repetidos casaban con otro
    // estribillo (desfases de -108 s a +113 s en una canción que iba alineada).
    let menor = -(MUESTRAS_POR_SEGUNDO as isize);
    let mayor = ((sobrante + 1.0) * MUESTRAS_POR_SEGUNDO as f64) as isize;
    let ventanas = (0..cancion.len().saturating_sub(VENTANA)).step_by(PASO).filter_map(|inicio| {
        let trozo = &cancion[inicio..inicio + VENTANA];
        let media = trozo.iter().sum::<f32>() / VENTANA as f32;
        let centrado: Vec<f32> = trozo.iter().map(|x| x - media).collect();
        let norma = f64::from(centrado.iter().map(|x| x * x).sum::<f32>()).sqrt();
        if norma == 0.0 {
            return None;
        }
        // Con la ventana centrada, el producto con el vídeo sin centrar ya es
        // la covarianza: la media del vídeo se cancela.
        let fila: Vec<f32> = (menor..=mayor)
            .map(|desfase| {
                let posicion = inicio as isize + desfase;
                if posicion < 0 || posicion as usize > video.len() - VENTANA {
                    return -1.0;
                }
                let posicion = posicion as usize;
                let v = &video[posicion..posicion + VENTANA];
                let producto: f32 = centrado.iter().zip(v).map(|(a, b)| a * b).sum();
                let s = suma[posicion + VENTANA] - suma[posicion];
                let varianza = cuadrados[posicion + VENTANA] - cuadrados[posicion] - s * s / n;
                if varianza > 0.0 {
                    (f64::from(producto) / (varianza.sqrt() * norma)) as f32
                } else {
                    0.0
                }
            })
            .collect();
        // Con el audio correcto salió 0,6–0,9; con un desfase equivocado, < 0,3.
        fila.iter().any(|&c| c >= 0.45).then_some((inicio, fila))
    });
    elegir_tramos(ventanas.collect(), menor)
}

/// Elige a la vez el desfase de todas las ventanas: el que más correlación suma
/// pagando `COSTE_SALTO` cada vez que cambia. Quedarse con el mejor de cada una
/// saltaba entre pulsos vecinos (0,32, 0,78 y −0,58 s en un tema alineado) y el
/// vídeo daba tirones. La app de Android hace lo mismo en AlinearVideo.kt.
fn elegir_tramos(ventanas: Vec<(usize, Vec<f32>)>, menor: isize) -> Vec<[f64; 2]> {
    const HOLGURA: usize = 5;
    const COSTE_SALTO: f32 = 0.5;
    let Some((_, primera)) = ventanas.first() else { return Vec::new() };
    let mut total = primera.clone();
    let ancho = total.len();
    let mejor = |valores: &[f32], a: usize, b: usize| if valores[b] > valores[a] { b } else { a };
    let mut vienede = vec![Vec::new()];
    for (_, fila) in &ventanas[1..] {
        let mut salto = 0;
        let mut visto = 0;
        let (elegidos, nuevo): (Vec<usize>, Vec<f32>) = fila
            .iter()
            .enumerate()
            .map(|(k, &correlacion)| {
                // El desfase puede retroceder 1 s como mucho.
                while visto < ancho.min(k + MUESTRAS_POR_SEGUNDO + 1) {
                    salto = mejor(&total, salto, visto);
                    visto += 1;
                }
                let seguido = (k.saturating_sub(HOLGURA)..ancho.min(k + HOLGURA + 1))
                    .fold(k, |a, b| mejor(&total, a, b));
                if total[salto] - COSTE_SALTO > total[seguido] {
                    (salto, correlacion + total[salto] - COSTE_SALTO)
                } else {
                    (seguido, correlacion + total[seguido])
                }
            })
            .unzip();
        total = nuevo;
        vienede.push(elegidos);
    }
    let mut camino = vec![0; ventanas.len()];
    let mut k = (0..ancho).fold(0, |a, b| mejor(&total, a, b));
    for v in (0..ventanas.len()).rev() {
        camino[v] = k;
        if v > 0 {
            k = vienede[v][k];
        }
    }

    let mut tramos: Vec<[f64; 2]> = Vec::new();
    for ((inicio, _), k) in ventanas.iter().zip(camino) {
        let desfase = (k as isize + menor) as f64 / MUESTRAS_POR_SEGUNDO as f64;
        if tramos.last().is_some_and(|tramo| (tramo[1] - desfase).abs() <= 0.1) {
            continue;
        }
        // El primer tramo vale desde el principio, aunque arranque en silencio.
        let desde = if tramos.is_empty() { 0.0 } else { *inicio as f64 / MUESTRAS_POR_SEGUNDO as f64 };
        tramos.push([desde, desfase]);
    }
    tramos
}

/// `referencia` es el audio del videoclip (~1 MB), bajado solo para compararlo.
fn mapa_videoclip(cancion: &Path, referencia: &Path) -> Result<Vec<[f64; 2]>, Fallo> {
    // Dos ffmpeg de ~1 s cada uno, independientes.
    let (cancion, referencia) = std::thread::scope(|hilos| {
        let otro = hilos.spawn(|| ataques(referencia));
        (ataques(cancion), otro.join().expect("ataques no entra en pánico"))
    });
    Ok(alinear(&cancion?, &referencia?))
}

const EXTENSIONES_PORTADA: [&str; 3] = ["jpg", "webp", "png"];

pub(crate) fn archivo_de_portada(base: &Path) -> Option<PathBuf> {
    EXTENSIONES_PORTADA
        .iter()
        .map(|ext| base.with_extension(ext))
        .find(|ruta| {
            ruta.metadata()
                .is_ok_and(|meta| meta.is_file() && meta.len() > 0)
        })
}

pub(crate) fn portada_local(audio: &Path) -> Option<String> {
    let carpeta = carpeta_audio().ok()?;
    if audio.parent()? != carpeta {
        return None;
    }
    EXTENSIONES_PORTADA.iter().find_map(|ext| {
        let datos = fs::read(audio.with_extension(ext)).ok()?;
        (!datos.is_empty()).then(|| crate::imagen_data_url(ext, &datos))
    })
}

fn publicar_portada(base: &Path, destino: &Path) {
    if let Some(archivo) = archivo_de_portada(base) {
        let extension = archivo.extension().expect("las portadas tienen extensión");
        if let Err(error) = fs::rename(&archivo, destino.with_extension(extension)) {
            log::warn!("No se pudo guardar la imagen de YouTube: {error}");
        }
    }
}

#[tauri::command]
pub(crate) async fn recuperar_portada_youtube(
    path: PathBuf,
    portada: Option<String>,
) -> Option<String> {
    tauri::async_runtime::spawn_blocking(move || {
        let carpeta = carpeta_audio().ok()?;
        let id = path.file_stem()?.to_str()?;
        if path.parent()? != carpeta || id.len() != 11 || !caracteres_id(id) {
            return None;
        }
        if let Some(portada) = portada_local(&path) {
            return Some(portada);
        }
        if archivo_publicado(&path) != Some(path.clone()) {
            return None;
        }
        let temporal = temporal_youtube(&carpeta, id).ok()?;
        let base = temporal.join("audio");
        if !descargar_portada_musical(portada.as_deref(), &base) {
            if let Err(error) = yt_dlp()
                .args([
                    "--no-playlist",
                    "--skip-download",
                    "--write-thumbnail",
                    "--output",
                ])
                .arg(temporal.join("audio.%(ext)s"))
                .arg(format!("https://www.youtube.com/watch?v={id}"))
                .output()
            {
                log::warn!("No se pudo consultar la carátula de YouTube: {error}");
            }
        }
        publicar_portada(&base, &path);
        limpiar_temporal(&temporal);
        portada_local(&path)
    })
    .await
    .ok()
    .flatten()
}

fn portada_musical_grande(portada: &str) -> Option<Url> {
    let mut url = Url::parse(portada).ok()?;
    if !url_imagen_youtube(portada)
        || !matches!(
            url.host_str(),
            Some("lh3.googleusercontent.com" | "yt3.googleusercontent.com")
        )
    {
        return None;
    }
    let (imagen, tamano) = url.path().rsplit_once('=')?;
    let alto = tamano.strip_prefix('w')?.split_once("-h")?.1;
    if !alto.starts_with(|c: char| c.is_ascii_digit()) {
        return None;
    }
    url.set_path(&format!("{imagen}=w1200-h1200-l90-rj"));
    Some(url)
}

fn descargar_portada_musical(portada: Option<&str>, base: &Path) -> bool {
    let Some(url) = portada.and_then(portada_musical_grande) else {
        return false;
    };
    let archivo = base.with_extension("musica.jpg");
    let salida = Command::new("python3")
        .args(["-c", include_str!("descargar_portada.py"), url.as_str()])
        .arg(&archivo)
        .output();
    if !salida.is_ok_and(|salida| salida.status.success()) {
        return false;
    }
    if let Err(error) = fs::rename(archivo, base.with_extension("jpg")) {
        log::warn!("No se pudo preparar la carátula de YouTube Music: {error}");
        return false;
    }
    true
}

fn temporal_youtube(carpeta: &Path, id: &str) -> Result<PathBuf, Fallo> {
    static TURNO: AtomicU64 = AtomicU64::new(0);
    let temporales = carpeta.join(".pendientes");
    fs::create_dir_all(&temporales).map_err(|_| Fallo::Disco)?;
    let temporal = temporales.join(format!(
        "{id}-{}-{}",
        std::process::id(),
        TURNO.fetch_add(1, Ordering::Relaxed)
    ));
    fs::create_dir(&temporal).map_err(|_| Fallo::Disco)?;
    Ok(temporal)
}

fn limpiar_temporal(temporal: &Path) {
    if let Err(error) = fs::remove_dir_all(temporal) {
        log::warn!("No se pudo limpiar el directorio temporal de YouTube: {error}");
    }
}

#[derive(Serialize)]
#[serde(tag = "fase", rename_all = "snake_case")]
pub(crate) enum AvanceDescarga {
    Preparando,
    Transfiriendo { bytes: u64, total: Option<u64> },
    Procesando,
}

fn notificar(canal: Option<&Channel<AvanceDescarga>>, avance: AvanceDescarga) {
    if let Some(canal) = canal {
        let _ = canal.send(avance);
    }
}

fn avance_transferencia(linea: &str) -> Option<AvanceDescarga> {
    let (bytes, total) = linea.strip_prefix("avance\t")?.split_once('\t')?;
    Some(AvanceDescarga::Transfiriendo {
        bytes: bytes.parse().ok()?,
        total: total.parse().ok().filter(|&total| total > 0),
    })
}

static DESCARGAS: LazyLock<Mutex<HashMap<String, Arc<AtomicBool>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

#[tauri::command]
pub(crate) fn cancelar_descarga_youtube(id: String) -> Result<bool, Fallo> {
    let descargas = DESCARGAS.lock().map_err(|_| Fallo::Descarga)?;
    if let Some(cancelada) = descargas.get(&id) {
        cancelada.store(true, Ordering::Relaxed);
        Ok(true)
    } else {
        Ok(false)
    }
}

fn comprobar_cancelacion(cancelada: &AtomicBool) -> Result<(), Fallo> {
    if cancelada.load(Ordering::Relaxed) {
        Err(Fallo::Cancelada)
    } else {
        Ok(())
    }
}

#[tauri::command]
pub(crate) async fn descargar_pista_youtube(
    id: String,
    portada: Option<String>,
    calidad: Option<CalidadDescarga>,
    usar_sesion: Option<bool>,
    titulo: Option<String>,
    artista: Option<String>,
    progreso: Channel<AvanceDescarga>,
) -> Result<TrackMeta, Fallo> {
    if id.len() != 11 || !caracteres_id(&id) {
        return Err(Fallo::Enlace);
    }
    let cancelada = Arc::new(AtomicBool::new(false));
    {
        let mut descargas = DESCARGAS.lock().map_err(|_| Fallo::Descarga)?;
        if descargas.contains_key(&id) {
            return Err(Fallo::Descarga);
        }
        descargas.insert(id.clone(), Arc::clone(&cancelada));
    }
    let activa = id.clone();
    let resultado = tauri::async_runtime::spawn_blocking(move || {
        let carpeta = carpeta_audio()?;
        let destino = carpeta.join(&id);
        if let Some(archivo) = archivo_publicado(&destino) {
            let pista = read_track_meta_inner(archivo.to_string_lossy().into_owned(), false);
            if pista.duration.is_some_and(|duracion| duracion > 0.0) {
                return Ok(pista);
            }
        }

        // Cada proceso usa sus propios parciales y cookies. Solo el audio
        // validado llega al catálogo mediante un renombrado en el mismo disco.
        let calidad = calidad.unwrap_or_default();
        let intentar = |origen: &str| {
            comprobar_cancelacion(&cancelada)?;
            let temporal = temporal_youtube(&carpeta, &id)?;
            let resultado = preparar_audio(
                origen,
                &temporal,
                &destino,
                portada.as_deref(),
                calidad,
                usar_sesion == Some(true),
                Some(&progreso),
                &cancelada,
            );
            limpiar_temporal(&temporal);
            resultado
        };
        let error = match intentar(&id) {
            Err(error @ (Fallo::Descarga | Fallo::Sesion)) => error,
            resultado => return resultado,
        };
        // Retirada o con límite de edad: se prueba la misma canción en otra
        // subida, pero se guarda con el id de la lista para que la encuentre.
        comprobar_cancelacion(&cancelada)?;
        let Some(titulo) = titulo else {
            return Err(error);
        };
        let pedido = serde_json::json!({ "id": id, "titulo": titulo, "artista": artista });
        let salida = ejecutar_conector("alternativas", "en", pedido.to_string().as_bytes())?;
        let alternativas: Vec<String> =
            serde_json::from_slice(&salida).map_err(|_| Fallo::Consulta)?;
        for alternativa in alternativas
            .iter()
            .filter(|alternativa| alternativa.len() == 11 && caracteres_id(alternativa))
        {
            match intentar(alternativa) {
                Err(Fallo::Descarga | Fallo::Sesion) => continue,
                resultado => return resultado,
            }
        }
        Err(error)
    })
    .await;
    DESCARGAS
        .lock()
        .map_err(|_| Fallo::Descarga)?
        .remove(&activa);
    resultado.map_err(|_| Fallo::Descarga)?
}

fn preparar_audio(
    id: &str,
    temporal: &Path,
    destino: &Path,
    portada: Option<&str>,
    calidad: CalidadDescarga,
    usar_sesion: bool,
    canal: Option<&Channel<AvanceDescarga>>,
    cancelada: &AtomicBool,
) -> Result<TrackMeta, Fallo> {
    let extension = match descargar_audio(id, temporal, None, canal, cancelada)? {
        Some(extension) => extension,
        None if usar_sesion => {
            let cookies = cookies_de_youtube()?.ok_or(Fallo::Sesion)?;
            let ruta = temporal.join("sesion.cookies");
            crear_archivo_privado(&ruta)?
                .write_all(cookies.as_bytes())
                .map_err(|_| Fallo::Disco)?;
            let descarga = descargar_audio(id, temporal, Some(&ruta), canal, cancelada);
            fs::remove_file(ruta).map_err(|_| Fallo::Disco)?;
            descarga?.ok_or(Fallo::Sesion)?
        }
        None => return Err(Fallo::Sesion),
    };
    notificar(canal, AvanceDescarga::Procesando);
    let fuente = temporal.join("audio").with_extension(extension);
    let (archivo, extension) = match calidad {
        CalidadDescarga::Original => (fuente, extension),
        CalidadDescarga::Equilibrada => reducir_audio(fuente, "aac", "128k", "m4a")?,
        CalidadDescarga::Ahorro => reducir_audio(fuente, "libopus", "64k", "opus")?,
    };
    let mut pista = read_track_meta_inner(archivo.to_string_lossy().into_owned(), false);
    if !pista.duration.is_some_and(|duracion| duracion > 0.0) {
        return Err(Fallo::Descarga);
    }
    let destino = destino.with_extension(extension);
    let base = temporal.join("audio");
    descargar_portada_musical(portada, &base);
    comprobar_cancelacion(cancelada)?;
    fs::rename(archivo, &destino).map_err(|_| Fallo::Disco)?;
    publicar_portada(&base, &destino);
    pista.path = destino.to_string_lossy().into_owned();
    Ok(pista)
}

fn descargar_audio(
    id: &str,
    temporal: &Path,
    cookies: Option<&Path>,
    canal: Option<&Channel<AvanceDescarga>>,
    cancelada: &AtomicBool,
) -> Result<Option<&'static str>, Fallo> {
    comprobar_cancelacion(cancelada)?;
    notificar(canal, AvanceDescarga::Preparando);
    let mut proceso = yt_dlp();
    if let Some(ruta) = cookies {
        proceso.arg("--cookies").arg(ruta);
    }
    let ruta_error = temporal.join(if cookies.is_some() {
        "error-sesion"
    } else {
        "error-publico"
    });
    let registro = crear_archivo_privado(&ruta_error)?;
    let mut hijo = proceso
        .args([
            "--no-playlist",
            "--abort-on-error",
            "--force-overwrites",
            "--extract-audio",
            "--audio-format",
            "best",
            "--embed-metadata",
            "--write-thumbnail",
            "--format",
            "bestaudio[acodec~='^(mp4a|opus)']",
            "--concurrent-fragments",
            "3",
            "--fragment-retries",
            "1",
            "--progress",
            "--newline",
            "--progress-delta",
            "0.35",
            "--progress-template",
            "download:avance\t%(progress.downloaded_bytes)s\t%(progress.total_bytes,progress.total_bytes_estimate)s",
            "--print",
            "after_move:ext",
            "--output",
        ])
        .arg(temporal.join("audio.%(ext)s"))
        .arg(format!("https://www.youtube.com/watch?v={id}"))
        .stdout(Stdio::piped())
        .stderr(Stdio::from(registro))
        .spawn()
        .map_err(|_| Fallo::Herramienta)?;
    let stdout = hijo
        .stdout
        .take()
        .expect("stdout está configurado como tubería");
    let mut extension = None;
    // El extractor pasa varios segundos sin escribir, así que la cancelación
    // tiene su propio plazo y no depende de que llegue la siguiente línea.
    let (enviar, recibir) = mpsc::channel();
    let lector = std::thread::spawn(move || {
        for linea in BufReader::new(stdout).lines().map_while(Result::ok) {
            if enviar.send(linea).is_err() {
                break;
            }
        }
    });
    loop {
        if comprobar_cancelacion(cancelada).is_err() {
            let _ = hijo.kill();
            let _ = hijo.wait();
            return Err(Fallo::Cancelada);
        }
        let linea = match recibir.recv_timeout(Duration::from_millis(150)) {
            Ok(linea) => linea,
            Err(mpsc::RecvTimeoutError::Timeout) => continue,
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
        };
        if let Some(avance) = avance_transferencia(&linea) {
            notificar(canal, avance);
        } else if let Some(&formato) = FORMATOS.iter().find(|&&ext| ext == linea.trim()) {
            extension = Some(formato);
        }
    }
    lector.join().map_err(|_| Fallo::Descarga)?;
    if hijo.wait().map_err(|_| Fallo::Descarga)?.success() {
        return extension.map(Some).ok_or(Fallo::Descarga);
    }
    let error = fs::read_to_string(ruta_error)
        .map_err(|_| Fallo::Descarga)?
        .to_ascii_lowercase();
    if [
        "sign in",
        "log in",
        "private video",
        "age-restricted",
        "members-only",
    ]
    .iter()
    .any(|mensaje| error.contains(mensaje))
    {
        Ok(None)
    } else {
        Err(Fallo::Descarga)
    }
}

fn cookies_de_youtube() -> Result<Option<String>, Fallo> {
    let datos = match fs::read(ruta_sesion()) {
        Ok(datos) => datos,
        Err(error) if error.kind() == ErrorKind::NotFound => return Ok(None),
        Err(_) => return Err(Fallo::Disco),
    };
    let sesion: serde_json::Value = serde_json::from_slice(&datos).map_err(|_| Fallo::Sesion)?;
    let cookie = sesion["cookie"].as_str().ok_or(Fallo::Sesion)?;
    let mut formato = String::from("# Netscape HTTP Cookie File\n");
    for (nombre, valor) in cookie
        .split(';')
        .filter_map(|par| par.trim().split_once('='))
    {
        if nombre.is_empty() || nombre.chars().chain(valor.chars()).any(char::is_control) {
            return Err(Fallo::Sesion);
        }
        use std::fmt::Write as _;
        let _ = writeln!(formato, ".youtube.com\tTRUE\t/\tTRUE\t0\t{nombre}\t{valor}");
    }
    Ok(Some(formato))
}

#[derive(Default, Deserialize, Clone, Copy)]
#[serde(rename_all = "snake_case")]
pub(crate) enum CalidadDescarga {
    #[default]
    Original,
    Equilibrada,
    Ahorro,
}

fn reducir_audio(
    fuente: PathBuf,
    codec: &str,
    tasa: &str,
    extension: &'static str,
) -> Result<(PathBuf, &'static str), Fallo> {
    let destino = fuente.with_extension(format!("reducido.{extension}"));
    let salida = Command::new("ffmpeg")
        .args(["-nostdin", "-loglevel", "error", "-y", "-i"])
        .arg(&fuente)
        .args([
            "-map",
            "0:a:0",
            "-map_metadata",
            "0",
            "-c:a",
            codec,
            "-b:a",
            tasa,
        ])
        .arg(&destino)
        .output()
        .map_err(|_| Fallo::Herramienta)?;
    if !salida.status.success() {
        return Err(Fallo::Descarga);
    }
    fs::remove_file(fuente).map_err(|_| Fallo::Disco)?;
    Ok((destino, extension))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn detecta_la_intro_y_la_escena_a_mitad_del_videoclip() {
        let mut semilla = 1_u32;
        let mut ruido = |segundos: usize| -> Vec<f32> {
            (0..segundos * MUESTRAS_POR_SEGUNDO)
                .map(|_| {
                    semilla ^= semilla << 13;
                    semilla ^= semilla >> 17;
                    semilla ^= semilla << 5;
                    (semilla % 1000) as f32 / 1000.0
                })
                .collect()
        };
        let cancion = ruido(60);
        let medio = 30 * MUESTRAS_POR_SEGUNDO;
        let video = [ruido(8), cancion[..medio].to_vec(), ruido(12), cancion[medio..].to_vec()].concat();
        let tramos = alinear(&cancion, &video);
        assert_eq!(tramos.iter().map(|t| t[1]).collect::<Vec<_>>(), [8.0, 20.0]);
    }

    #[test]
    fn acepta_progreso_con_y_sin_tamano_de_descarga() {
        assert!(matches!(
            avance_transferencia("avance\t1024\t2048"),
            Some(AvanceDescarga::Transfiriendo {
                bytes: 1024,
                total: Some(2048)
            })
        ));
        assert!(matches!(
            avance_transferencia("avance\t1024\tNA"),
            Some(AvanceDescarga::Transfiriendo {
                bytes: 1024,
                total: None
            })
        ));
        assert!(avance_transferencia("opus").is_none());
    }

    #[test]
    fn limita_las_portadas_a_los_dominios_de_imagenes_de_youtube() {
        assert!(url_imagen_youtube("https://lh3.googleusercontent.com/foto"));
        assert!(!url_imagen_youtube("https://i.ytimg.com.ejemplo.com/foto"));
        assert!(!url_imagen_youtube("https://i.ytimg.com@ejemplo.com/foto"));
        assert!(!url_imagen_youtube("http://i.ytimg.com/foto"));
    }

    #[test]
    fn recupera_la_misma_portada_cuadrada_con_mayor_resolucion() {
        let url = "https://yt3.googleusercontent.com/foto=w120-h120-s-l90-rj";
        assert_eq!(
            portada_musical_grande(url).as_ref().map(Url::as_str),
            Some("https://yt3.googleusercontent.com/foto=w1200-h1200-l90-rj")
        );
        assert!(portada_musical_grande("https://i.ytimg.com/vi/id/hqdefault.jpg").is_none());
    }

    #[test]
    fn conserva_el_id_al_pegar_un_enlace_desde_la_reproduccion() {
        let id = id_lista("https://music.youtube.com/watch?v=ABCDEFGHIJK&list=PLAb_-12&index=3");
        assert_eq!(id.ok().as_deref(), Some("PLAb_-12"));
    }

    #[test]
    fn rechaza_enlaces_ajenos_y_argumentos_incrustados() {
        for enlace in [
            "https://music.youtube.com.ejemplo.org/playlist?list=PLabc",
            "https://music.youtube.com/playlist?list=PLabc%20--output",
            "https://music.youtube.com/watch?v=ABCDEFGHIJK",
            "http://music.youtube.com/playlist?list=PLabc",
        ] {
            assert!(matches!(id_lista(enlace), Err(Fallo::Enlace)));
        }
    }
}
