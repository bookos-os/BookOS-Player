//! Lo que en Linux hacen MPRIS y la isla del escritorio, en Windows:
//!
//! - el panel multimedia del sistema (SystemMediaTransportControls): título,
//!   artista, portada, línea de tiempo y las teclas multimedia del teclado;
//! - los botones anterior/reproducir/siguiente en la miniatura de la barra de
//!   tareas y el progreso de las descargas en el icono;
//! - Snap Layouts al dejar el ratón sobre maximizar.
//!
//! El front no cambia: sigue llamando a `mpris_publish` con el mismo estado y
//! escuchando `mpris://command`, igual que en Linux.
//!
//! WebView2 metía por su cuenta `navigator.mediaSession` en el panel, con el
//! nombre del ejecutable y sin portada ni controles fiables. Se apaga con
//! `HardwareMediaKeyHandling` en `additionalBrowserArgs` (tauri.conf.json); esa
//! opción sustituye a la de wry, por eso repite sus tres `msWebOOUI…`.

use std::cell::RefCell;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc;
use std::sync::OnceLock;

use base64::{engine::general_purpose, Engine as _};
use serde_json::Value;
use tauri::{AppHandle, Emitter, Manager};
use windows::core::HSTRING;
use windows::Data::Xml::Dom::XmlDocument;
use windows::Foundation::{TimeSpan, TypedEventHandler};
use windows::Media::{
    MediaPlaybackStatus, MediaPlaybackType, PlaybackPositionChangeRequestedEventArgs, SystemMediaTransportControls,
    SystemMediaTransportControlsButton, SystemMediaTransportControlsButtonPressedEventArgs,
    SystemMediaTransportControlsTimelineProperties,
};
use windows::Security::Cryptography::CryptographicBuffer;
use windows::Storage::Streams::{InMemoryRandomAccessStream, RandomAccessStreamReference};
use windows::Win32::Foundation::{HWND, LPARAM, LRESULT, WPARAM};
use windows::Win32::Globalization::GetUserDefaultUILanguage;
use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CLSCTX_INPROC_SERVER, COINIT_MULTITHREADED};
use windows::Win32::System::Registry::{RegGetValueW, HKEY_CURRENT_USER, RRF_RT_REG_DWORD};
use windows::Win32::System::WinRT::ISystemMediaTransportControlsInterop;
use windows::Win32::UI::HiDpi::{GetDpiForWindow, GetSystemMetricsForDpi};
use windows::Win32::UI::Input::KeyboardAndMouse::{
    SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP, VIRTUAL_KEY, VK_LWIN,
};
use windows::Win32::UI::Shell::{
    DefSubclassProc, ITaskbarList3, SetCurrentProcessExplicitAppUserModelID, SetWindowSubclass, TaskbarList,
    TBPF_NOPROGRESS, TBPF_NORMAL, THBF_ENABLED, THBN_CLICKED, THB_FLAGS, THB_ICON, THB_TOOLTIP, THUMBBUTTON,
};
use windows::Win32::UI::WindowsAndMessaging::{CreateIcon, RegisterWindowMessageW, HICON, SM_CXSMICON, WM_COMMAND};
use windows::UI::Notifications::{ToastNotification, ToastNotificationManager};

/// El panel multimedia de Windows busca nombre e icono por el AppUserModelID
/// del proceso. El instalador de Tauri se lo pone al acceso directo del menú
/// Inicio (`com.bookos.player`, el identificador), pero nadie lo declaraba en
/// el proceso: Windows no casaba la sesión con el acceso directo y la llamaba
/// «Aplicación desconocida». Tiene que ir antes de crear la primera ventana.
pub fn declarar_identidad() {
    if let Err(e) = unsafe { SetCurrentProcessExplicitAppUserModelID(windows::core::w!("com.bookos.player")) } {
        log::error!("no se pudo declarar el AppUserModelID: {e}");
    }
}

/// Cola hacia el hilo del SMTC. Ver `iniciar`.
static ESTADOS: OnceLock<mpsc::Sender<Value>> = OnceLock::new();
static APP: OnceLock<AppHandle> = OnceLock::new();

fn mandar_orden(action: &str, arg: String) {
    if let Some(app) = APP.get() {
        let _ = app.emit("mpris://command", serde_json::json!({ "action": action, "arg": arg }));
    }
}

/// Se llama en `setup`, en el hilo principal: es el dueño de la ventana, y
/// tanto `GetForWindow` como la barra de tareas quieren el hilo de la ventana.
pub fn iniciar(app: &AppHandle) -> windows::core::Result<()> {
    let _ = APP.set(app.clone());
    let ventana = app
        .get_webview_window("main")
        .expect("ventana principal declarada en tauri.conf.json");
    let hwnd = HWND(ventana.hwnd().map_err(|_| windows::core::Error::empty())?.0);

    let interop = windows::core::factory::<SystemMediaTransportControls, ISystemMediaTransportControlsInterop>()?;
    let smtc: SystemMediaTransportControls = unsafe { interop.GetForWindow(hwnd)? };
    smtc.SetIsEnabled(true)?;
    smtc.SetIsPlayEnabled(true)?;
    smtc.SetIsPauseEnabled(true)?;
    smtc.SetIsNextEnabled(true)?;
    smtc.SetIsPreviousEnabled(true)?;
    smtc.SetIsStopEnabled(true)?;
    smtc.DisplayUpdater()?.SetType(MediaPlaybackType::Music)?;

    smtc.ButtonPressed(&TypedEventHandler::<
        SystemMediaTransportControls,
        SystemMediaTransportControlsButtonPressedEventArgs,
    >::new(|_, args| {
        let Some(args) = args.as_ref() else { return Ok(()) };
        let accion = match args.Button()? {
            SystemMediaTransportControlsButton::Play => "play",
            SystemMediaTransportControlsButton::Pause => "pause",
            SystemMediaTransportControlsButton::Next => "next",
            SystemMediaTransportControlsButton::Previous => "previous",
            SystemMediaTransportControlsButton::Stop => "stop",
            _ => return Ok(()),
        };
        mandar_orden(accion, String::new());
        Ok(())
    }))?;
    smtc.PlaybackPositionChangeRequested(&TypedEventHandler::<
        SystemMediaTransportControls,
        PlaybackPositionChangeRequestedEventArgs,
    >::new(|_, args| {
        let Some(args) = args.as_ref() else { return Ok(()) };
        // TimeSpan va en unidades de 100 ns; el front espera microsegundos, como MPRIS.
        let micros = args.RequestedPlaybackPosition()?.Duration / 10;
        mandar_orden("seek", micros.to_string());
        Ok(())
    }))?;

    // El SMTC es ágil (Send + Sync en windows-rs), así que se puede usar desde
    // otro hilo. Ese hilo existe porque escribir la portada es asíncrono en
    // WinRT y esperarla en el hilo de la ventana congelaría la interfaz.
    let (tx, rx) = mpsc::channel::<Value>();
    let _ = ESTADOS.set(tx);
    let app_hilo = app.clone();
    std::thread::spawn(move || {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
        let mut ultima_pista = String::new();
        let mut ultimo_estado = String::new();
        let mut ultima_avisada = None;
        while let Ok(mut estado) = rx.recv() {
            // Si llegan varios seguidos solo importa el último.
            while let Ok(nuevo) = rx.try_recv() {
                estado = nuevo;
            }
            if let Err(e) = aplicar(&smtc, &estado, &mut ultima_pista) {
                log::error!("panel multimedia de Windows: {e}");
            }
            if let Err(e) = avisar(&app_hilo, &estado, &mut ultima_avisada) {
                log::error!("notificación de canción: {e}");
            }
            let reproduciendo = estado["status"].as_str() == Some("Playing");
            let clave = estado["status"].as_str().unwrap_or_default().to_string();
            if clave != ultimo_estado {
                ultimo_estado = clave;
                let _ = app_hilo.run_on_main_thread(move || barra::marcar_reproduciendo(reproduciendo));
            }
        }
    });

    barra::instalar(hwnd);
    Ok(())
}

pub fn publicar(estado: Value) {
    if let Some(tx) = ESTADOS.get() {
        let _ = tx.send(estado);
    }
}

fn aplicar(
    smtc: &SystemMediaTransportControls,
    estado: &Value,
    ultima_pista: &mut String,
) -> windows::core::Result<()> {
    let estado_reproduccion = match estado["status"].as_str() {
        Some("Playing") => MediaPlaybackStatus::Playing,
        Some("Paused") => MediaPlaybackStatus::Paused,
        _ => MediaPlaybackStatus::Stopped,
    };
    smtc.SetPlaybackStatus(estado_reproduccion)?;

    let Some(pista) = pista_actual(estado) else {
        *ultima_pista = String::new();
        return smtc.DisplayUpdater()?.ClearAll();
    };
    let texto = |clave: &str| pista[clave].as_str().unwrap_or_default();
    let portada = texto("art_url");

    // La portada pesa (data: URL de cientos de KB) y el front publica cada
    // segundo: solo se vuelve a mandar cuando cambia la pista o llega su carátula.
    let clave = format!(
        "{}|{}|{}|{}|{}",
        texto("path"),
        texto("title"),
        texto("artist"),
        texto("album"),
        portada.len()
    );
    if clave != *ultima_pista {
        *ultima_pista = clave;
        let pantalla = smtc.DisplayUpdater()?;
        pantalla.SetType(MediaPlaybackType::Music)?;
        let musica = pantalla.MusicProperties()?;
        musica.SetTitle(&HSTRING::from(texto("title")))?;
        musica.SetArtist(&HSTRING::from(texto("artist")))?;
        musica.SetAlbumTitle(&HSTRING::from(texto("album")))?;
        // Sin portada se manda `None`: si no, se quedaría la de la pista anterior.
        let miniatura = match bytes_de_portada(portada) {
            Some(bytes) => Some(flujo_de_bytes(&bytes)?),
            None => None,
        };
        pantalla.SetThumbnail(miniatura.as_ref())?;
        pantalla.Update()?;
    }

    let duracion = pista["length"].as_i64().unwrap_or(0) * 10;
    if duracion > 0 {
        let posicion = (estado["position"].as_i64().unwrap_or(0) * 10).clamp(0, duracion);
        let linea = SystemMediaTransportControlsTimelineProperties::new()?;
        linea.SetStartTime(TimeSpan { Duration: 0 })?;
        linea.SetMinSeekTime(TimeSpan { Duration: 0 })?;
        linea.SetEndTime(TimeSpan { Duration: duracion })?;
        linea.SetMaxSeekTime(TimeSpan { Duration: duracion })?;
        linea.SetPosition(TimeSpan { Duration: posicion })?;
        smtc.UpdateTimelineProperties(&linea)?;
    }
    Ok(())
}

fn pista_actual(estado: &Value) -> Option<&Value> {
    let indice = estado["index"].as_i64().unwrap_or(-1);
    usize::try_from(indice).ok().and_then(|i| estado["queue"].get(i))
}

/// Ajuste «Avisar al cambiar de canción», apagado de serie: lo fija el front
/// al cargar y al cambiarlo.
static AVISAR_CANCION: AtomicBool = AtomicBool::new(false);

#[tauri::command]
pub fn avisar_cambio_de_cancion(activo: bool) {
    AVISAR_CANCION.store(activo, Ordering::Relaxed);
}

/// Notificación de Windows con la canción nueva, solo si suena y la ventana
/// no está delante (si se ve, el aviso sobra). Sale sin sonido, que pisaría
/// la música, y con la misma etiqueta siempre, así que cada una sustituye a
/// la anterior en el centro de notificaciones en vez de apilar la cola
/// entera. La primera pista tras arrancar no se avisa: es la restaurada.
fn avisar(app: &AppHandle, estado: &Value, ultima: &mut Option<String>) -> windows::core::Result<()> {
    let Some(pista) = pista_actual(estado) else {
        return Ok(());
    };
    let texto = |clave: &str| pista[clave].as_str().unwrap_or_default();
    if ultima.as_deref() == Some(texto("path")) {
        return Ok(());
    }
    let primera = ultima.replace(texto("path").to_string()).is_none();
    if primera || !AVISAR_CANCION.load(Ordering::Relaxed) || estado["status"].as_str() != Some("Playing") {
        return Ok(());
    }
    let ventana = app
        .get_webview_window("main")
        .expect("ventana principal declarada en tauri.conf.json");
    if ventana.is_focused().unwrap_or(false) && !ventana.is_minimized().unwrap_or(false) {
        return Ok(());
    }

    // El XML de la notificación solo acepta rutas o http(s), no `data:`: la
    // portada se escribe en temporales. El nombre cambia con cada pista
    // porque Windows guarda en caché la imagen por URI y repetiría la primera.
    let imagen = match portada_en_archivo(texto("art_url"), texto("path")) {
        Some(ruta) => format!(
            r#"<image placement="appLogoOverride" src="{}"/>"#,
            xml(&format!("file:///{}", ruta.display()))
        ),
        None => String::new(),
    };
    let documento = XmlDocument::new()?;
    documento.LoadXml(&HSTRING::from(format!(
        r#"<toast duration="short"><visual><binding template="ToastGeneric"><text>{}</text><text>{}</text>{imagen}</binding></visual><audio silent="true"/></toast>"#,
        xml(texto("title")),
        xml(texto("artist")),
    )))?;
    let aviso = ToastNotification::CreateToastNotification(&documento)?;
    aviso.SetTag(&HSTRING::from("cancion"))?;
    aviso.SetGroup(&HSTRING::from("reproduccion"))?;
    ToastNotificationManager::CreateToastNotifierWithId(&HSTRING::from("com.bookos.player"))?.Show(&aviso)
}

fn portada_en_archivo(url: &str, ruta_pista: &str) -> Option<std::path::PathBuf> {
    use std::hash::{Hash, Hasher};
    let extension = match url.strip_prefix("data:image/")?.split(';').next()? {
        "png" => "png",
        "gif" => "gif",
        _ => "jpg",
    };
    let mut huella = std::collections::hash_map::DefaultHasher::new();
    ruta_pista.hash(&mut huella);
    let carpeta = std::env::temp_dir().join("bookos-player-avisos");
    // Solo hace falta la última: las anteriores ya se mostraron.
    let _ = std::fs::remove_dir_all(&carpeta);
    std::fs::create_dir_all(&carpeta).ok()?;
    let ruta = carpeta.join(format!("{:016x}.{extension}", huella.finish()));
    std::fs::write(&ruta, bytes_de_portada(url)?).ok()?;
    Some(ruta)
}

fn xml(texto: &str) -> String {
    texto
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
}

/// Las portadas llegan siempre como `data:` (las locales salen de `makeThumb`
/// y las remotas las convierte mpris-bridge.js); cualquier otra cosa no se
/// puede leer desde aquí y se queda sin portada.
fn bytes_de_portada(url: &str) -> Option<Vec<u8>> {
    let (cabecera, datos) = url.strip_prefix("data:")?.split_once(',')?;
    cabecera
        .ends_with(";base64")
        .then(|| general_purpose::STANDARD.decode(datos).ok())
        .flatten()
}

fn flujo_de_bytes(bytes: &[u8]) -> windows::core::Result<RandomAccessStreamReference> {
    let flujo = InMemoryRandomAccessStream::new()?;
    flujo
        .WriteAsync(&CryptographicBuffer::CreateFromByteArray(bytes)?)?
        .get()?;
    flujo.FlushAsync()?.get()?;
    // El SMTC lee desde la posición actual: sin volver al principio, vacío.
    flujo.Seek(0)?;
    RandomAccessStreamReference::CreateFromStream(&flujo)
}

/// Abre Snap Layouts como si se dejara el ratón sobre el maximizar nativo.
/// Con la barra de título dibujada dentro de WebView2, Windows no ve ningún
/// botón de maximizar (la página tapa el área no cliente), así que el único
/// camino es su atajo, Win+Z. El front solo lo pide si la ventana tiene el foco:
/// Win+Z actúa sobre la ventana en primer plano.
#[tauri::command]
pub fn mostrar_snap_layouts() {
    let tecla = |vk: VIRTUAL_KEY, soltar: bool| INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 {
            ki: KEYBDINPUT {
                wVk: vk,
                dwFlags: if soltar { KEYEVENTF_KEYUP } else { Default::default() },
                ..Default::default()
            },
        },
    };
    let z = VIRTUAL_KEY(u16::from(b'Z'));
    let entradas = [
        tecla(VK_LWIN, false),
        tecla(z, false),
        tecla(z, true),
        tecla(VK_LWIN, true),
    ];
    unsafe { SendInput(&entradas, std::mem::size_of::<INPUT>() as i32) };
}

/// Progreso de las descargas en el icono de la barra de tareas; `None` lo quita.
#[tauri::command]
pub fn progreso_barra_tareas(app: AppHandle, porcentaje: Option<u8>) {
    let _ = app.run_on_main_thread(move || barra::progreso(porcentaje));
}

/// La miniatura de la barra de tareas. Todo aquí corre en el hilo principal:
/// `ITaskbarList3` es un objeto STA y los mensajes llegan por la ventana.
mod barra {
    use super::*;

    const ANTERIOR: u32 = 1;
    const REPRODUCIR: u32 = 2;
    const SIGUIENTE: u32 = 3;

    struct Barra {
        lista: ITaskbarList3,
        hwnd: HWND,
        iconos: Iconos,
    }

    struct Iconos {
        anterior: HICON,
        reproducir: HICON,
        pausa: HICON,
        siguiente: HICON,
    }

    thread_local! {
        static BARRA: RefCell<Option<Barra>> = const { RefCell::new(None) };
        static BOTON_CREADO: RefCell<u32> = const { RefCell::new(0) };
        // Aparte de BARRA: el primer estado puede llegar antes de que Windows
        // deje crear los botones, y no se debe perder.
        static REPRODUCIENDO: RefCell<bool> = const { RefCell::new(false) };
    }

    pub fn instalar(hwnd: HWND) {
        // Los botones solo se pueden añadir cuando el botón de la barra de
        // tareas ya existe; Windows lo avisa con este mensaje (y lo repite si
        // Explorer se reinicia, que borra los botones).
        let mensaje = unsafe { RegisterWindowMessageW(windows::core::w!("TaskbarButtonCreated")) };
        BOTON_CREADO.with(|m| *m.borrow_mut() = mensaje);
        unsafe {
            let _ = SetWindowSubclass(hwnd, Some(subclase), 0x424f_4f4b, 0);
        }
    }

    unsafe extern "system" fn subclase(
        hwnd: HWND,
        msg: u32,
        wparam: WPARAM,
        lparam: LPARAM,
        _id: usize,
        _datos: usize,
    ) -> LRESULT {
        if msg == BOTON_CREADO.with(|m| *m.borrow()) {
            if let Err(e) = crear(hwnd) {
                log::error!("botones de la barra de tareas: {e}");
            }
        } else if msg == WM_COMMAND && (wparam.0 >> 16) as u32 & 0xffff == THBN_CLICKED {
            match (wparam.0 & 0xffff) as u32 {
                ANTERIOR => mandar_orden("previous", String::new()),
                REPRODUCIR => mandar_orden("playpause", String::new()),
                SIGUIENTE => mandar_orden("next", String::new()),
                _ => {}
            }
            return LRESULT(0);
        }
        unsafe { DefSubclassProc(hwnd, msg, wparam, lparam) }
    }

    fn crear(hwnd: HWND) -> windows::core::Result<()> {
        let lista: ITaskbarList3 = unsafe { CoCreateInstance(&TaskbarList, None, CLSCTX_INPROC_SERVER)? };
        unsafe { lista.HrInit()? };
        // El tamaño es el del icono pequeño a los ppp de la ventana: 16 px al
        // 100 %, 32 al 200 %. Uno fijo se vería borroso o diminuto.
        let lado = unsafe { GetSystemMetricsForDpi(SM_CXSMICON, GetDpiForWindow(hwnd)) }.max(16);
        let tinta = if barra_de_tareas_clara() {
            [0x1c, 0x1c, 0x1c]
        } else {
            [0xff, 0xff, 0xff]
        };
        let iconos = Iconos {
            anterior: icono(lado, tinta, Glifo::Anterior)?,
            reproducir: icono(lado, tinta, Glifo::Reproducir)?,
            pausa: icono(lado, tinta, Glifo::Pausa)?,
            siguiente: icono(lado, tinta, Glifo::Siguiente)?,
        };
        let botones = botones(&iconos, REPRODUCIENDO.with(|r| *r.borrow()));
        unsafe { lista.ThumbBarAddButtons(hwnd, &botones)? };
        BARRA.with(|b| *b.borrow_mut() = Some(Barra { lista, hwnd, iconos }));
        Ok(())
    }

    fn botones(iconos: &Iconos, reproduciendo: bool) -> [THUMBBUTTON; 3] {
        let es = unsafe { GetUserDefaultUILanguage() } & 0x3ff == 0x0a;
        let (anterior, reproducir, pausa, siguiente) = if es {
            ("Anterior", "Reproducir", "Pausa", "Siguiente")
        } else {
            ("Previous", "Play", "Pause", "Next")
        };
        let boton = |id, icono, texto: &str| {
            let mut consejo = [0u16; 260];
            for (hueco, c) in consejo.iter_mut().zip(texto.encode_utf16()) {
                *hueco = c;
            }
            THUMBBUTTON {
                dwMask: THB_ICON | THB_TOOLTIP | THB_FLAGS,
                iId: id,
                iBitmap: 0,
                hIcon: icono,
                szTip: consejo,
                dwFlags: THBF_ENABLED,
            }
        };
        [
            boton(ANTERIOR, iconos.anterior, anterior),
            if reproduciendo {
                boton(REPRODUCIR, iconos.pausa, pausa)
            } else {
                boton(REPRODUCIR, iconos.reproducir, reproducir)
            },
            boton(SIGUIENTE, iconos.siguiente, siguiente),
        ]
    }

    pub fn marcar_reproduciendo(reproduciendo: bool) {
        REPRODUCIENDO.with(|r| *r.borrow_mut() = reproduciendo);
        BARRA.with(|b| {
            let b = b.borrow();
            let Some(barra) = b.as_ref() else { return };
            let botones = botones(&barra.iconos, reproduciendo);
            unsafe {
                let _ = barra.lista.ThumbBarUpdateButtons(barra.hwnd, &botones[1..2]);
            }
        });
    }

    pub fn progreso(porcentaje: Option<u8>) {
        BARRA.with(|b| {
            let b = b.borrow();
            let Some(barra) = b.as_ref() else { return };
            unsafe {
                let _ = match porcentaje {
                    Some(p) => barra
                        .lista
                        .SetProgressState(barra.hwnd, TBPF_NORMAL)
                        .and_then(|_| barra.lista.SetProgressValue(barra.hwnd, u64::from(p.min(100)), 100)),
                    None => barra.lista.SetProgressState(barra.hwnd, TBPF_NOPROGRESS),
                };
            }
        });
    }

    /// La barra de tareas sigue «Modo de Windows», no «Modo de aplicación»:
    /// con barra clara, un glifo blanco desaparecía sobre la miniatura.
    fn barra_de_tareas_clara() -> bool {
        let mut valor = 0u32;
        let mut tam = std::mem::size_of::<u32>() as u32;
        let leido = unsafe {
            RegGetValueW(
                HKEY_CURRENT_USER,
                windows::core::w!(r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize"),
                windows::core::w!("SystemUsesLightTheme"),
                RRF_RT_REG_DWORD,
                None,
                Some((&mut valor as *mut u32).cast()),
                Some(&mut tam),
            )
        };
        leido.is_ok() && valor == 1
    }

    #[derive(Clone, Copy)]
    enum Glifo {
        Anterior,
        Reproducir,
        Pausa,
        Siguiente,
    }

    /// Los glifos se dibujan aquí en vez de llevar .ico: así salen nítidos a
    /// cualquier escala y del color que pida la barra. Cuatro formas sencillas
    /// (triángulos y barras) con 4×4 muestras por píxel para el antialias.
    fn icono(lado: i32, tinta: [u8; 3], glifo: Glifo) -> windows::core::Result<HICON> {
        let n = lado as usize;
        let mut color = vec![0u8; n * n * 4];
        for (y, fila) in color.chunks_exact_mut(n * 4).enumerate() {
            for (x, px) in fila.as_chunks_mut::<4>().0.iter_mut().enumerate() {
                let cubierto = (0..16)
                    .filter(|m| {
                        let u = (x as f32 + (m % 4) as f32 / 4.0 + 0.125) / lado as f32;
                        let v = (y as f32 + (m / 4) as f32 / 4.0 + 0.125) / lado as f32;
                        dentro(glifo, u, v)
                    })
                    .count();
                let alfa = (cubierto * 255 / 16) as u8;
                // BGRA premultiplicado no: CreateIcon con 32 bpp usa alfa recto.
                px.copy_from_slice(&[tinta[2], tinta[1], tinta[0], alfa]);
            }
        }
        // Máscara AND vacía: con 32 bpp manda el canal alfa. Cada fila va
        // alineada a 16 bits.
        let mascara = vec![0u8; n.div_ceil(16) * 2 * n];
        unsafe { CreateIcon(None, lado, lado, 1, 32, mascara.as_ptr(), color.as_ptr()) }
    }

    /// Coordenadas normalizadas 0–1 sobre el cuadrado del icono, con margen
    /// óptico como los glifos de Segoe Fluent Icons.
    fn dentro(glifo: Glifo, u: f32, v: f32) -> bool {
        let triangulo_der = |x0: f32, x1: f32| u >= x0 && u <= x1 && (v - 0.5).abs() <= 0.32 * (x1 - u) / (x1 - x0);
        let triangulo_izq = |x0: f32, x1: f32| u >= x0 && u <= x1 && (v - 0.5).abs() <= 0.32 * (u - x0) / (x1 - x0);
        let barra = |x0: f32, x1: f32| u >= x0 && u <= x1 && (0.18..=0.82).contains(&v);
        match glifo {
            Glifo::Reproducir => triangulo_der(0.26, 0.82),
            Glifo::Pausa => barra(0.24, 0.40) || barra(0.60, 0.76),
            Glifo::Siguiente => triangulo_der(0.16, 0.68) || barra(0.70, 0.82),
            Glifo::Anterior => barra(0.18, 0.30) || triangulo_izq(0.32, 0.84),
        }
    }
}
