//! Cómo se lanzan las herramientas externas (Python, yt-dlp, ffmpeg) en Windows.

use std::path::{Path, PathBuf};
use std::process::Command;

/// Busca primero en la carpeta `bin` junto al ejecutable y luego en el PATH.
/// Ahí acaban, al instalar con NSIS, los `.exe` que se dejen en
/// `src-tauri/bin/`, así que la app trae sus propias herramientas sin tocar el PATH
/// del usuario.
pub fn orden(programa: impl AsRef<Path>) -> Command {
    let programa = programa.as_ref();
    let mut orden = if programa == Path::new("python3") {
        Command::new(python())
    } else if let Some(ruta) = junto_al_ejecutable(programa) {
        Command::new(ruta)
    } else if let (true, Some(python)) = (programa == Path::new("yt-dlp"), python_incluido()) {
        // yt-dlp viene instalado dentro del Python incluido (preparar-python.sh).
        let mut orden = Command::new(python);
        orden.args(["-m", "yt_dlp"]);
        orden
    } else {
        Command::new(programa)
    };
    // Una app con windows_subsystem = "windows" no tiene consola, y Windows
    // abre una nueva por cada proceso de consola que lanza: sin esta bandera
    // parpadea una ventana negra en cada búsqueda de letra o descarga.
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        orden.creation_flags(CREATE_NO_WINDOW);
    }
    orden
}

/// Sin Python incluido: `python3` no existe en Windows, y `python` sin Python instalado es el
/// alias de la Microsoft Store, que sale con 9009. El instalador de
/// python.org no mete `python` en el PATH salvo que se marque a mano, pero
/// sí instala el lanzador `py`: en `%SystemRoot%` para todos los usuarios o
/// en `%LOCALAPPDATA%` para uno. Se mira si está el fichero en vez de
/// ejecutarlo para no lanzar un proceso solo por preguntar.
fn python() -> PathBuf {
    if let Some(incluido) = python_incluido() {
        return incluido;
    }
    [("SystemRoot", r"py.exe"), ("LOCALAPPDATA", r"Programs\Python\Launcher\py.exe")]
        .into_iter()
        .filter_map(|(variable, resto)| Some(PathBuf::from(std::env::var_os(variable)?).join(resto)))
        .find(|ruta| ruta.is_file())
        .unwrap_or_else(|| "python".into())
}

/// El que mete el instalador, con ytmusicapi y yt-dlp ya dentro. Va primero:
/// un Python del sistema puede no tener esos paquetes.
fn python_incluido() -> Option<PathBuf> {
    let ruta = std::env::current_exe().ok()?.parent()?.join(r"python\python.exe");
    ruta.is_file().then_some(ruta)
}

fn junto_al_ejecutable(programa: &Path) -> Option<PathBuf> {
    if programa.components().count() != 1 {
        return None;
    }
    let ruta = carpeta_bin()?.join(programa).with_extension("exe");
    ruta.is_file().then_some(ruta)
}

/// La carpeta `bin` del instalador, si existe.
pub fn carpeta_bin() -> Option<PathBuf> {
    let carpeta = std::env::current_exe().ok()?.parent()?.join("bin");
    carpeta.is_dir().then_some(carpeta)
}
