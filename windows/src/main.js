'use strict';

// ── Tauri ─────────────────────────────────────────────────────────────────
const { invoke, convertFileSrc } = window.__TAURI__.core;
const { getCurrentWindow } = window.__TAURI__.window;
const appWindow = getCurrentWindow();

// El idioma y el tema se eligen en Ajustes de BookOS, no por ventana.
for (const id of ["theme-btn", "lang-btn"]) {
  const control = document.getElementById(id);
  if (control) control.hidden = true;
}
for (const id of ["ui-lang", "seg-theme"]) {
  const control = document.getElementById(id);
  control?.closest(".detail-item")?.remove();
}

// Selector de archivos: el explorador de BookOS (AI-DESIGN-SYSTEM §9). Toma las
// opciones de `dialog.open/save` de Tauri para que, si el explorador no está
// instalado, pasen tal cual al diálogo de siempre.
async function elegirRuta(modo, opciones = {}) {
  const filtros = opciones.filters || [];
  const exts = filtros.flatMap(f => f.extensions);
  // Un filtro «*» es «todo»; el explorador solo aplica uno, la unión del resto.
  const patrones = exts.includes('*') ? [] : exts.map(e => '*.' + e);
  const ruta = opciones.defaultPath || '';
  const corte = ruta.lastIndexOf('/');
  try {
    const rutas = await window.__TAURI__.core.invoke('elegir_ruta', { eleccion: {
      modo: opciones.directory ? 'folder' : modo,
      multiple: !!opciones.multiple,
      patrones,
      nombreFiltro: filtros.length === 1 ? filtros[0].name : undefined,
      titulo: opciones.title,
      nombre: modo === 'save' && ruta ? ruta.slice(corte + 1) : undefined,
      inicio: corte > 0 ? ruta.slice(0, corte) : undefined,
    } });
    if (!rutas) return null;
    return opciones.multiple ? rutas : rutas[0];
  } catch (e) {
    if (e !== 'sin-explorador') throw e;
    return window.__TAURI__.dialog[modo](opciones);
  }
}

// ── Block native context menu (no "inspect element") ───────────────────────
// Our custom track menu calls preventDefault + showCtx itself, so this only
// suppresses the browser default everywhere else.
document.addEventListener('contextmenu', e => {
  if (!e.target.closest('.tr')) e.preventDefault();
});

// ── Block zoom gestures (pinch / ctrl+wheel) and keyboard zoom ──────────────
document.addEventListener('wheel', e => {
  if (e.ctrlKey) e.preventDefault();
}, { passive: false });
document.addEventListener('gesturestart', e => e.preventDefault());
document.addEventListener('gesturechange', e => e.preventDefault());
document.addEventListener('keydown', e => {
  if ((e.ctrlKey || e.metaKey) && ['+', '-', '=', '0'].includes(e.key)) e.preventDefault();
}, { passive: false });

// ── i18n ───────────────────────────────────────────────────────────────────
let LANG = navigator.language.startsWith('es') ? 'es' : 'en';
const TRADUCCIONES = {
  es: {
    songs: 'Canciones', albums: 'Álbumes', artists: 'Artistas',
    playlists: 'Listas', settings: 'Ajustes', volver: 'Volver',
    linkPlaylists: 'Vincular listas', linkHelp: 'Se descargan las novedades. Al sincronizar con tu cuenta, las canciones que añadas desde ahora se enviarán a la lista editable de YT Music. Los archivos locales se buscan por título y artista.',
    linkLocal: 'Local', linkSave: 'Vincular y sincronizar', unlinkPlaylist: 'Desvincular',
    linkMissingLocal: 'Crea una lista local en Biblioteca.', linkMissingRemote: 'Sincroniza tu cuenta de YouTube Music para cargar sus listas.',
    linkSyncing: 'Sincronizando la lista local…', linkDone: nombre => `Vinculada a ${nombre}`,
    linkPending: 'Quedan canciones por descargar. Puedes volver a sincronizar.',
    linkUnavailable: 'La lista vinculada no está disponible.',
    library: 'Biblioteca', pinnedPlaylists: 'Listas fijadas', searchPlaylists: 'Buscar listas',
    emptyPlaylists: 'Todavía no tienes listas.',
    pinPlaylist: 'Fijar en el menú lateral', unpinPlaylist: 'Desfijar del menú lateral',
    playlistActions: nombre => `Acciones de ${nombre}`,
    addFolder: 'Añadir carpeta', removeFolder: ruta => `Quitar carpeta ${ruta}`, playAll: 'Reproducir todo',
    newPlaylist: 'Nueva lista', deletePlaylist: 'Eliminar lista',
    emptyTitle: 'Tu biblioteca está vacía',
    emptySub: 'Añade una carpeta con música para comenzar',
    searchPlaceholder: 'Buscar…',
    title: 'Título', artist: 'Artista', album: 'Álbum',
    noPlayback: 'Sin reproducción',
    theme: 'Tema', themeSub: 'Claro, oscuro o del sistema',
    appearance: 'Reproducción',
    replayGainMode: 'Modo de igualado', replayGainModeSub: 'Por álbum respeta las diferencias de volumen entre sus canciones',
    replayGainModes: ['Por canción', 'Por álbum'],
    replayPreamp: 'Preamplificación', replayPreampSub: 'Sube o baja todo lo igualado; útil si suena bajo',
    queueEnd: 'Al terminar la cola', queueEndSub: 'Qué hacer cuando no quedan canciones',
    queueEndModes: ['Parar', 'Seguir con canciones al azar'],
    autoplayStart: 'Reproducir al abrir', autoplayStartSub: 'Sigue sonando donde lo dejaste',
    fadePause: 'Fundido al pausar', fadePauseSub: 'Suaviza el corte al pausar y reanudar',
    themeAuto: 'Automático', themeDark: 'Oscuro', themeLight: 'Claro',
    musicFolders: 'Carpetas de música', foldersEmpty: 'Ninguna carpeta de música configurada',
    queue: 'Cola', songs_count: n => `${n} ${n !== 1 ? 'canciones' : 'canción'}`,
    albumType: 'Álbum', artistType: 'Artista',
    shuffleAll: 'Reproducir todo',
    modalNewPlaylist: 'Nueva lista', modalPlaceholder: 'Nombre de la lista…',
    cancel: 'Cancelar', create: 'Crear',
    ctxPlay: 'Reproducir', ctxPlayNow: 'Reproducir ahora', ctxPlayNext: 'Reproducir a continuación',
    ctxQueueEnd: 'Añadir al final de la cola', ctxAddTo: 'Añadir a lista', noLists: 'Sin listas locales',
    ctxMoveUp: 'Subir en la cola', ctxMoveDown: 'Bajar en la cola', ctxQueueRemove: 'Quitar de la cola',
    ctxPlaylistRemove: 'Quitar de esta lista', ctxMore: 'Acciones de la canción',
    moreActions: 'Más opciones', removeFavorite: 'Quitar de favoritos',
    ctxNextDone: 'Puesta a continuación', ctxEndDone: 'Añadida al final de la cola',
    ctxCopied: nombre => `Añadida a «${nombre}»`, ctxContains: nombre => `Ya está en «${nombre}»`,
    home: 'Inicio', favorites: 'Favoritos', like: 'Me gusta',
    resumeLabel: 'Continuar escuchando',
    historyTitle: 'Reproducido recientemente',
    historyEmptySub: 'Todavía no has escuchado nada',
    favEmptyTitle: 'Sin favoritos todavía',
    favEmptySub: 'Toca el corazón de una canción para guardarla aquí',
    albumsEmptyTitle: 'Sin álbumes todavía',
    albumsEmptySub: 'Añade una carpeta con música para ver tus álbumes',
    artistsEmptyTitle: 'Sin artistas todavía',
    artistsEmptySub: 'Añade una carpeta con música para ver tus artistas',
    folderScanError: (n, nombre) => n === 1 ? `No se pudo leer la carpeta «${nombre}»` : `No se pudieron leer ${n} carpetas de música`,
    queueTitle: 'Cola', queueNext: 'A continuación', queueMoved: 'Canción movida en la cola', queueRemoved: 'Canción quitada de la cola', lyricsFollow: 'Seguir letra', queueEmpty: 'Nada en cola',
    importFiles: 'Importar canciones',
    dropImported: n => `${n} ${n !== 1 ? 'canciones' : 'canción'} importada${n !== 1 ? 's' : ''}`,
    dropFolders: n => `${n} carpeta${n !== 1 ? 's' : ''} añadida${n !== 1 ? 's' : ''}`,
    dropNothing: 'No se encontró audio compatible en lo soltado',
    rescan: 'Actualizar biblioteca', rescanDone: n => n ? `Biblioteca actualizada: ${n} ${n !== 1 ? 'canciones' : 'canción'} nueva${n !== 1 ? 's' : ''}` : 'Biblioteca actualizada: nada nuevo',
    m3uExport: 'Exportar como M3U', m3uImport: 'Importar lista M3U', m3uExported: n => `Lista exportada con ${n} ${n !== 1 ? 'canciones' : 'canción'}`,
    m3uImported: (n, perdidas) => `${n} ${n !== 1 ? 'canciones' : 'canción'} importada${n !== 1 ? 's' : ''}` + (perdidas ? ` · ${perdidas} no encontrada${perdidas !== 1 ? 's' : ''}` : ''),
    m3uNothing: 'No se encontró ninguna canción de esa lista', m3uError: 'No se pudo leer o escribir la lista', m3uUntitled: 'Lista importada',
    filterPlaceholder: 'Filtrar…', noResults: 'Sin resultados', noResultsHelp: 'Prueba con otras palabras o quita el filtro.',
    trackFailed: 'No se pudo reproducir', noAlbum: 'Canciones sueltas', favOn: 'Añadida a Me gusta', favOff: 'Quitada de Me gusta',
    changeCover: 'Cambiar',
    editPlaylist: 'Personalizar lista', customize: 'Personalizar', save: 'Guardar',
    editTags: 'Editar etiquetas', tagAlbumArtist: 'Artista del álbum', tagYear: 'Año',
    tagTrack: 'Pista', tagGenre: 'Género', tagSaved: 'Etiquetas guardadas',
    tagSaveError: 'No se pudieron guardar las etiquetas', saving: 'Guardando…',
    fieldColor: 'Color de la lista', fieldCover: 'Portada',
    colorMain: 'Color principal', colorSecond: 'Segundo color',
    useGradient: 'Degradado', angle: 'Ángulo',
    chooseImage: 'Elegir imagen', autoMosaic: 'Mosaico automático',
    colorAuto: 'Automático', colorCustom: 'Personalizado',
    playlistPreview: 'Vista previa', playlistName: 'Nombre', playlistDescription: 'Descripción',
    coverColor: 'Usar el color de la portada', removeCover: 'Quitar portada',
    noMosaicCovers: 'Esta lista todavía no tiene carátulas para el mosaico.',
    noCoverColor: 'No se pudo extraer un color de la portada.',
    audioDetails: 'Detalles del audio', audioOutput: 'Salida de audio', audioRate: 'Frecuencia de muestreo',
    audioDepth: 'Profundidad de bits', audioBitrate: 'Tasa de audio', audioFormat: 'Códec',
    audioRouteTitle: 'Ruta del audio', audioSource: 'Pista', audioPlayback: 'Reproducción',
    audioFade: 'Fundido entre pistas', audioNoGain: 'Pista sin datos de ganancia', audioDone: 'Listo',
    audioChecking: 'Consultando la salida…', audioOutputUnknown: 'Salida no disponible',
    audioBtCodec: codec => `Bluetooth · ${codec}`,
    audioDefault: 'Salida predeterminada del sistema', audioRoute: ruta => `Ruta de BookOS: ${ruta}`,
    viewList: 'Vista de lista', viewGrid: 'Vista de cuadrícula', density: 'Densidad',
    crossfade: 'Crossfade', off: 'Desactivado',
    crossfadeSub: 'Funde el final de una canción con el principio de la siguiente',
    audioLossless: 'Sin pérdidas', youtubeLogin: 'Iniciar sesión', youtubeLoginBtn: 'Iniciar sesión con Google',
    youtubeLoginHelp: 'Abre el inicio de sesión de Google en otra ventana.',
    youtubeBrowser: 'Sesión del navegador',
    youtubeBrowserHelp: 'Inicia sesión en music.youtube.com y elige el navegador que usaste.',
    youtubeMethods: 'Otros métodos de conexión',
    youtubeToken: 'Token de sesión',
    youtubeSessionHelp: 'Pega la cookie o las cabeceras de una solicitud a YouTube Music. Se guardan en este equipo.',
    youtubeConnect: 'Conectar', youtubeConnected: 'Cuenta conectada',
    youtubeAccountHelp: 'Biblioteca, «Me gusta» y listas de tu cuenta.',
    youtubeDisconnect: 'Desconectar', youtubeDisconnected: 'Cuenta desconectada',
    youtubePreferences: 'Sincronización y descargas',
    youtubeConnectHelp: 'Conecta tu cuenta para sincronizar tu biblioteca y tus listas.',
    youtubeConnectFailed: 'No se pudo conectar la cuenta',
    youtubeSessionSaved: 'Sesión guardada', youtubeSessionRejected: 'Vuelve a conectar tu cuenta',
    youtubeSyncFailed: 'No se pudo sincronizar', youtubeSyncing: 'Sincronizando biblioteca…',
    youtubePartial: 'Sincronización parcial',
    youtubePartialHelp: (actualizadas, pendientes) => `${actualizadas} de ${actualizadas + pendientes} listas actualizadas. Las copias anteriores siguen disponibles.`,
    youtubeDownloading: 'Descargando canciones…', youtubeDownloadingHelp: 'La biblioteca ya está actualizada.',
    youtubePreparing: 'Preparando descarga…', youtubeQueued: 'En cola', youtubeProcessing: 'Preparando el audio…',
    youtubePercent: n => `Descargando · ${n} %`,
    youtubeTransfers: (activas, cola) => `${activas} en curso${cola ? ` · ${cola} en cola` : ''}`,
    downloads: 'Descargas', downloadsSubtitle: 'Tu música, lista para escuchar sin conexión.',
    downloadsClear: 'Limpiar historial', downloadsOpen: 'Ver descargas', downloadsActive: 'En curso',
    mobileLink: 'BookOS Player en el móvil', mobileLinkBtn: 'Vincular móvil',
    mobileLinkHelp: 'Escanea un código para llevarte la sesión y las canciones descargadas',
    mobileLinkSteps: 'En el móvil, abre BookOS Player › Ajustes › Ordenador y pulsa Escanear QR, o escribe el código. El móvil tiene que estar en la misma red.',
    mobileLinkQr: 'Código QR para vincular el móvil', mobileLinkRenew: 'Desvincular móviles', mobileLinkClose: 'Hecho',
    mobileLinkAddress: (ip, puerto) => `Este equipo: ${ip}:${puerto}`, mobileLinkNoNetwork: 'Sin conexión a una red local',
    mobileLinkError: 'No se pudo abrir el puerto 47833. ¿Hay otra copia de BookOS Player abierta?',
    mobileLinkRenewed: 'Código nuevo. Los móviles vinculados tendrán que escanearlo otra vez.',
    downloadsQueued: 'En cola', downloadsHistory: 'Recientes', downloadsEmpty: 'Todo al día',
    downloadsEmptyDetail: 'Las canciones que descargues aparecerán aquí.', downloadsIdle: 'Sin descargas en curso',
    downloadsDone: 'Descargada', downloadsFailed: 'No se pudo descargar',
    downloadsSummary: (activas, cola, terminadas, fallidas) => `${activas} en curso · ${cola} en cola · ${terminadas} completadas${fallidas ? ` · ${fallidas} con error` : ''}`,
    settingsPlayback: 'Reproducción', settingsLibrary: 'Biblioteca', artistPhotos: 'Fotos de artistas en línea',
    discord: 'Discord Rich Presence', discordHelp: 'Comparte lo que escuchas con la aplicación de escritorio de Discord.',
    discordPreview: 'Vista previa de Discord',
    discordEstado: {
      desactivado: 'Desactivado', buscando: 'Buscando Discord…', conectado: 'Conectado · esperando reproducción',
      publicando: 'Actividad enviada a Discord', sin_cliente: 'Abre la aplicación de escritorio de Discord',
      rechazado: 'Discord rechazó la conexión.',
    },
    explicitBadge: 'Marcar contenido explícito', explicitBadgeHelp: 'Muestra una E junto a las canciones que YouTube Music marca como explícitas.', explicit: 'Explícita',
    songNotifications: 'Avisar al cambiar de canción', songNotificationsHelp: 'Muestra una notificación de Windows con la canción nueva cuando la app no está delante.',
    settingsYoutubeHelp: 'Cuenta, sincronización y descargas', settingsPlaybackHelp: 'Volumen, fundidos y Discord',
    settingsLibraryHelp: 'Carpetas y fotos de artistas',
    storage: 'Almacenamiento', storageHelp: 'Espacio ocupado por las descargas y la caché',
    storageTotal: 'Total descargado', storageRefresh: 'Actualizar', storageAudio: 'Canciones',
    storageVideo: 'Vídeos', storageArtwork: 'Carátulas', storageLyrics: 'Letras',
    storageOther: 'Otros archivos', storageCache: 'Caché de fotos de artistas',
    storageDelete: 'Borrar', storageDeleteTitle: '¿Borrar {0}?', storageDeleteError: 'No se pudo borrar.',
    storageDeleteBody: { video: 'Se liberan {0}. Los vídeos se vuelven a descargar al abrirlos en la vista inmersiva.',
      letras: 'Se liberan {0}. Puedes volver a descargar cada letra desde el panel de letras.',
      fotos_artistas: 'Se liberan {0}. Las fotos se vuelven a buscar al abrir cada artista.' },
    storageLoading: 'Calculando el espacio ocupado…', storageError: 'No se pudo calcular el espacio ocupado.',
    artistPhotosHelp: 'Descarga las fotos de YouTube Music una vez y reutiliza la copia local.',
    youtubeAutoSync: 'Sincronización automática',
    youtubeAutoSyncHelp: 'Actualiza tu biblioteca al abrir y cada 15 minutos',
    youtubeAutoDownload: 'Descargar automáticamente las nuevas canciones',
    youtubeAutoDownloadHelp: 'Al sincronizar, guarda las pistas pendientes para escucharlas sin conexión',
    youtubeQuality: 'Calidad de descarga', youtubeQualityHelp: 'Se aplica a las próximas descargas',
    youtubeQualities: ['Original (mejor disponible)', 'Equilibrada · AAC 128 kb/s', 'Ahorro · Opus 64 kb/s'],
    youtubeSync: 'Sincronizar ahora', youtubeRetry: 'Reintentar', youtubeChecking: 'Consultando YouTube Music…',
    youtubeRemove: 'Quitar copia de la lista', youtubeDownload: 'Descargar pendientes', youtubePlay: 'Descargar y reproducir',
    youtubeRetryDownload: 'Reintentar descargas',
    youtubeWaiting: 'Pendiente de la primera sincronización', youtubeTrackPending: 'Pendiente de descarga',
    youtubeProgress: (hechas, total) => `Descargando canciones (${hechas}/${total})…`,
    youtubePending: n => `${n} pendientes de descarga`,
    youtubeUpdated: fecha => `Última revisión ${fecha}`,
    youtubeErrors: {
      enlace: 'Este enlace o vídeo de YouTube no es válido.',
      conector: 'Falta Python o ytmusicapi. Instala Python desde python.org y luego ejecuta «py -m pip install ytmusicapi».',
      sesion: 'YouTube Music ha rechazado la sesión. Conecta el navegador de nuevo o pega un token actualizado.',
      herramienta: 'Instala o actualiza yt-dlp para sincronizar la lista.',
      consulta: 'YouTube Music devolvió una respuesta que no se pudo leer. Inténtalo de nuevo.',
      red: 'No se pudo contactar con YouTube Music. Comprueba tu conexión e inténtalo de nuevo.',
      limite: 'YouTube Music está limitando las solicitudes. Espera unos minutos y vuelve a intentarlo.',
      descarga: 'Algunas canciones siguen pendientes. Comprueba que yt-dlp y FFmpeg estén actualizados.',
      disco: 'No se pudo guardar el audio. Comprueba el espacio y los permisos del disco.',
    },
    smartRecent: 'Añadidas esta semana', smartUnplayed: 'Sin escuchar',
    smartTopMonth: 'Más escuchadas del mes', homeStats: 'Tus estadísticas',
    smartDuplicates: 'Canciones duplicadas', duplicatesView: 'Ver', duplicatesWhere: 'Ubicación',
    duplicatesFound: (copias, grupos) => `${copias} canciones repetidas en ${grupos} ${grupos === 1 ? 'grupo' : 'grupos'}`,
    duplicatesNone: 'No hay canciones repetidas en la biblioteca',
    smartTopEmptyHelp: 'Escucha canciones para llenar esta lista automática.',
    clearFilter: 'Quitar filtro',
    replayGain: 'Igualar volumen', replayGainSub: 'Usa las etiquetas ReplayGain de cada archivo',
    lyrics: 'Letras', lyricsLoading: 'Cargando letra…', lyricsError: 'No se pudo leer la letra.',
    lyricsEmpty: 'No hay letra sincronizada guardada.', lyricsDownload: 'Descargar letra',
    lyricsUnavailable: 'LRCLIB no tiene letra sincronizada para esta pista.', lyricsDownloadError: 'No se pudo descargar o guardar la letra.',
    immersive: 'Vista inmersiva', close: 'Cerrar', audioCodec: 'Códec de audio',
    mediaMode: 'Vista', coverMode: 'Portada', videoMode: 'Vídeo',
    videoLoading: 'Preparando vídeo…', videoUnavailable: 'No hay vídeo disponible.', videoError: 'No se pudo cargar el vídeo.',
    videoExpand: 'Vídeo a pantalla completa', videoRestore: 'Salir de pantalla completa', videoRetry: 'Reintentar',
    ytSong: 'Canción de YouTube Music', ytVideo: 'Vídeo musical',
    videoQuality: 'Calidad de vídeo', videoAuto: 'Automática', videoUpTo: valor => `Hasta ${valor}`,
    videoBack: 'Retroceder 5 segundos', videoForward: 'Avanzar 5 segundos',
    navLabel: 'Navegación', minimize: 'Minimizar', maximize: 'Maximizar o restaurar',
    previous: 'Anterior', next: 'Siguiente', pause: 'Pausar', shuffle: 'Aleatorio',
    repeatState: { none: 'Sin repetir', all: 'Repetir todo', one: 'Repetir una' }, mute: 'Silenciar o recuperar volumen', position: 'Posición de reproducción',
    volume: 'Volumen', duration: 'Duración',
    updates: 'Actualizaciones', updatesHelp: 'Versión instalada y nuevas versiones',
    updateInstalledVersion: 'Versión instalada', updateCheckBtn: 'Buscar actualizaciones',
    updateChecking: 'Buscando actualizaciones…', updateUpToDate: 'Ya tienes la última versión.',
    updateLastCheck: hora => `Última comprobación: hoy, ${hora}`,
    updateAvailableTitle: version => `Versión ${version} disponible`, updateNotesTitle: 'Novedades',
    updateAvailable: 'Nueva actualización disponible',
    updateAvailableSub: version => `La versión ${version} está lista para descargar e instalar.`,
    updateInstallBtn: 'Descargar e instalar', updateLater: 'Más tarde',
    updatePill: version => `Actualizar a v${version}`,
    updatePillProgress: pct => `Actualizando · ${pct} %`,
    updateAutoCheck: 'Buscar actualizaciones al iniciar',
    updateAutoCheckHelp: 'Comprueba si hay una versión nueva al abrir la aplicación',
    updatePreparing: 'Preparando descarga…', updateDownloading: 'Descargando actualización',
    updateInstalling: 'Instalando actualización… La aplicación se reiniciará sola.',
    updateCheckError: 'No se pudo comprobar si hay actualizaciones.',
    updateInstallError: 'No se pudo descargar o instalar la actualización. Inténtalo de nuevo.',
    updateDownloadsWarn: n => `Hay ${n} descarga${n === 1 ? '' : 's'} de YouTube en curso; al instalar se cerrará la aplicación.`,

  },
  en: {
    songs: 'Songs', albums: 'Albums', artists: 'Artists',
    playlists: 'Playlists', settings: 'Settings', volver: 'Back',
    linkPlaylists: 'Link playlists', linkHelp: 'New songs are downloaded. When you sync your account, songs you add from now on are sent to the editable YT Music playlist. Local files are matched by title and artist.',
    linkLocal: 'Local', linkSave: 'Link and sync', unlinkPlaylist: 'Unlink',
    linkMissingLocal: 'Create a local playlist in Library.', linkMissingRemote: 'Sync your YouTube Music account to load its playlists.',
    linkSyncing: 'Syncing the local playlist…', linkDone: name => `Linked to ${name}`,
    linkPending: 'Some songs still need to be downloaded. You can sync again.',
    linkUnavailable: 'The linked playlist is unavailable.',
    library: 'Library', pinnedPlaylists: 'Pinned playlists', searchPlaylists: 'Search playlists',
    emptyPlaylists: 'You have no playlists yet.',
    pinPlaylist: 'Pin to sidebar', unpinPlaylist: 'Unpin from sidebar',
    playlistActions: nombre => `Actions for ${nombre}`,
    addFolder: 'Add folder', removeFolder: path => `Remove folder ${path}`, playAll: 'Play all',
    newPlaylist: 'New playlist', deletePlaylist: 'Delete playlist',
    emptyTitle: 'Your library is empty',
    emptySub: 'Add a folder with music to get started',
    searchPlaceholder: 'Search…',
    title: 'Title', artist: 'Artist', album: 'Album',
    noPlayback: 'Not playing',
    theme: 'Theme', themeSub: 'Light, dark or system',
    appearance: 'Playback',
    replayGainMode: 'Normalization mode', replayGainModeSub: 'Album keeps the volume differences between its songs',
    replayGainModes: ['Per song', 'Per album'],
    replayPreamp: 'Preamp', replayPreampSub: 'Raises or lowers everything normalized; useful if it sounds quiet',
    queueEnd: 'When the queue ends', queueEndSub: 'What to do when there are no songs left',
    queueEndModes: ['Stop', 'Keep playing random songs'],
    autoplayStart: 'Play on launch', autoplayStartSub: 'Keeps playing where you left off',
    fadePause: 'Fade on pause', fadePauseSub: 'Smooths the cut when pausing and resuming',
    themeAuto: 'Automatic', themeDark: 'Dark', themeLight: 'Light',
    musicFolders: 'Music folders', foldersEmpty: 'No music folders added yet',
    queue: 'Queue', songs_count: n => `${n} song${n !== 1 ? 's' : ''}`,
    albumType: 'Album', artistType: 'Artist',
    shuffleAll: 'Shuffle all',
    modalNewPlaylist: 'New playlist', modalPlaceholder: 'Playlist name…',
    cancel: 'Cancel', create: 'Create',
    ctxPlay: 'Play', ctxPlayNow: 'Play now', ctxPlayNext: 'Play next',
    ctxQueueEnd: 'Add to end of queue', ctxAddTo: 'Add to playlist', noLists: 'No local playlists',
    ctxMoveUp: 'Move up in queue', ctxMoveDown: 'Move down in queue', ctxQueueRemove: 'Remove from queue',
    ctxPlaylistRemove: 'Remove from this playlist', ctxMore: 'Song actions',
    moreActions: 'More options', removeFavorite: 'Remove from favorites',
    ctxNextDone: 'Set to play next', ctxEndDone: 'Added to end of queue',
    ctxCopied: name => `Added to “${name}”`, ctxContains: name => `Already in “${name}”`,
    home: 'Home', favorites: 'Favorites', like: 'Like',
    resumeLabel: 'Continue listening',
    historyTitle: 'Recently played',
    historyEmptySub: "You haven't listened to anything yet",
    favEmptyTitle: 'No favorites yet',
    favEmptySub: 'Tap the heart on a song to save it here',
    albumsEmptyTitle: 'No albums yet',
    albumsEmptySub: 'Add a music folder to see your albums',
    artistsEmptyTitle: 'No artists yet',
    artistsEmptySub: 'Add a music folder to see your artists',
    folderScanError: (n, name) => n === 1 ? `Could not open folder “${name}”` : `Could not open ${n} music folders`,
    queueTitle: 'Queue', queueNext: 'Up next', queueMoved: 'Song moved in the queue', queueRemoved: 'Song removed from the queue', lyricsFollow: 'Follow lyrics', queueEmpty: 'Nothing queued',
    importFiles: 'Import songs',
    dropImported: n => `${n} song${n !== 1 ? 's' : ''} imported`,
    dropFolders: n => `${n} folder${n !== 1 ? 's' : ''} added`,
    dropNothing: 'No supported audio files found',
    rescan: 'Refresh library', rescanDone: n => n ? `Library refreshed: ${n} new song${n !== 1 ? 's' : ''}` : 'Library refreshed: nothing new',
    m3uExport: 'Export as M3U', m3uImport: 'Import M3U playlist', m3uExported: n => `Playlist exported with ${n} song${n !== 1 ? 's' : ''}`,
    m3uImported: (n, missing) => `${n} song${n !== 1 ? 's' : ''} imported` + (missing ? ` · ${missing} not found` : ''),
    m3uNothing: 'None of the songs in that playlist were found', m3uError: 'The playlist could not be read or written', m3uUntitled: 'Imported playlist',
    filterPlaceholder: 'Filter…', noResults: 'No results', noResultsHelp: 'Try different words or clear the filter.',
    trackFailed: 'Couldn’t play', noAlbum: 'Loose tracks', favOn: 'Added to Liked', favOff: 'Removed from Liked',
    changeCover: 'Change',
    editPlaylist: 'Customize playlist', customize: 'Customize', save: 'Save',
    editTags: 'Edit tags', tagAlbumArtist: 'Album artist', tagYear: 'Year',
    tagTrack: 'Track #', tagGenre: 'Genre', tagSaved: 'Tags saved',
    tagSaveError: 'Could not save tags', saving: 'Saving…',
    fieldColor: 'Playlist color', fieldCover: 'Cover',
    colorMain: 'Main color', colorSecond: 'Second color',
    useGradient: 'Gradient', angle: 'Angle',
    chooseImage: 'Choose image', autoMosaic: 'Auto mosaic',
    colorAuto: 'Automatic', colorCustom: 'Custom',
    playlistPreview: 'Preview', playlistName: 'Name', playlistDescription: 'Description',
    coverColor: 'Use artwork color', removeCover: 'Remove artwork',
    noMosaicCovers: 'This playlist has no artwork for a mosaic yet.',
    noCoverColor: 'Could not extract a color from the artwork.',
    audioDetails: 'Audio details', audioOutput: 'Audio output', audioRate: 'Sample rate',
    audioDepth: 'Bit depth', audioBitrate: 'Bitrate', audioFormat: 'Codec',
    audioRouteTitle: 'Audio signal path', audioSource: 'Track', audioPlayback: 'Playback',
    audioFade: 'Crossfade', audioNoGain: 'No track gain data', audioDone: 'Done',
    audioChecking: 'Checking audio output…', audioOutputUnknown: 'Audio output unavailable',
    audioBtCodec: codec => `Bluetooth · ${codec}`,
    audioDefault: 'Default system output', audioRoute: route => `BookOS route: ${route}`,
    viewList: 'List view', viewGrid: 'Grid view', density: 'Density',
    crossfade: 'Crossfade', off: 'Off',
    crossfadeSub: 'Blends the end of a song into the start of the next one',
    audioLossless: 'Lossless', youtubeLogin: 'Sign in', youtubeLoginBtn: 'Sign in with Google',
    youtubeLoginHelp: 'Opens Google sign-in in a separate window.',
    youtubeBrowser: 'Browser session',
    youtubeBrowserHelp: 'Sign in at music.youtube.com and select the browser you used.',
    youtubeMethods: 'Other ways to connect',
    youtubeToken: 'Session token',
    youtubeSessionHelp: 'Paste the cookie or request headers from YouTube Music. These are stored on this device.',
    youtubeConnect: 'Connect', youtubeConnected: 'Account connected',
    youtubeAccountHelp: 'Library, likes, and playlists from your account.',
    youtubeDisconnect: 'Disconnect', youtubeDisconnected: 'Account disconnected',
    youtubePreferences: 'Synchronization and downloads',
    youtubeConnectHelp: 'Connect your account to sync your library and playlists.',
    youtubeConnectFailed: 'Could not connect the account',
    youtubeSessionSaved: 'Session saved', youtubeSessionRejected: 'Reconnect your account',
    youtubeSyncFailed: 'Could not sync', youtubeSyncing: 'Syncing library…',
    youtubePartial: 'Partially synced',
    youtubePartialHelp: (updated, pending) => `${updated} of ${updated + pending} lists updated. Previous copies are still available.`,
    youtubeDownloading: 'Downloading songs…', youtubeDownloadingHelp: 'Your library is up to date.',
    youtubePreparing: 'Preparing download…', youtubeQueued: 'Queued', youtubeProcessing: 'Preparing audio…',
    youtubePercent: n => `Downloading · ${n}%`,
    youtubeTransfers: (active, queued) => `${active} in progress${queued ? ` · ${queued} queued` : ''}`,
    downloads: 'Downloads', downloadsSubtitle: 'Your music, ready to listen offline.',
    downloadsClear: 'Clear history', downloadsOpen: 'View downloads', downloadsActive: 'In progress',
    mobileLink: 'BookOS Player on your phone', mobileLinkBtn: 'Link phone',
    mobileLinkHelp: 'Scan a code to take your session and downloaded songs with you',
    mobileLinkSteps: 'On your phone, open BookOS Player › Settings › Computer and tap Scan QR code, or type the code. The phone must be on the same network.',
    mobileLinkQr: 'QR code to link your phone', mobileLinkRenew: 'Unlink phones', mobileLinkClose: 'Done',
    mobileLinkAddress: (ip, puerto) => `This computer: ${ip}:${puerto}`, mobileLinkNoNetwork: 'Not connected to a local network',
    mobileLinkError: 'Port 47833 could not be opened. Is another copy of BookOS Player open?',
    mobileLinkRenewed: 'New code. Linked phones will have to scan it again.',
    downloadsQueued: 'Queued', downloadsHistory: 'Recent', downloadsEmpty: 'All caught up',
    downloadsEmptyDetail: 'Songs you download will appear here.', downloadsIdle: 'No downloads in progress',
    downloadsDone: 'Downloaded', downloadsFailed: 'Couldn’t download',
    downloadsSummary: (active, queued, done, failed) => `${active} in progress · ${queued} queued · ${done} completed${failed ? ` · ${failed} failed` : ''}`,
    settingsPlayback: 'Playback', settingsLibrary: 'Library', artistPhotos: 'Online artist photos',
    discord: 'Discord Rich Presence', discordHelp: 'Share what you are listening to with the Discord desktop app.',
    discordPreview: 'Discord preview',
    discordEstado: {
      desactivado: 'Disabled', buscando: 'Looking for Discord…', conectado: 'Connected · waiting for playback',
      publicando: 'Activity sent to Discord', sin_cliente: 'Open the Discord desktop app',
      rechazado: 'Discord rejected the connection.',
    },
    explicitBadge: 'Mark explicit content', explicitBadgeHelp: 'Shows an E next to songs YouTube Music marks as explicit.', explicit: 'Explicit',
    songNotifications: 'Notify on song change', songNotificationsHelp: 'Shows a Windows notification with the new song when the app isn’t in front.',
    settingsYoutubeHelp: 'Account, sync and downloads', settingsPlaybackHelp: 'Volume, fades and Discord',
    settingsLibraryHelp: 'Folders and artist photos',
    storage: 'Storage', storageHelp: 'Space used by downloads and cached photos',
    storageTotal: 'Total downloaded', storageRefresh: 'Refresh', storageAudio: 'Songs',
    storageVideo: 'Videos', storageArtwork: 'Artwork', storageLyrics: 'Lyrics',
    storageOther: 'Other files', storageCache: 'Artist photo cache',
    storageDelete: 'Delete', storageDeleteTitle: 'Delete {0}?', storageDeleteError: 'Could not delete.',
    storageDeleteBody: { video: 'Frees {0}. Videos download again when opened in the immersive view.',
      letras: 'Frees {0}. You can download each lyric again from the lyrics panel.',
      fotos_artistas: 'Frees {0}. Photos are fetched again when each artist is opened.' },
    storageLoading: 'Calculating storage usage…', storageError: 'Could not calculate storage usage.',
    artistPhotosHelp: 'Downloads artist photos from YouTube Music once and reuses the local copy.',
    youtubeAutoSync: 'Automatic synchronization',
    youtubeAutoSyncHelp: 'Refresh your library at startup and every 15 minutes',
    youtubeAutoDownload: 'Automatically download new songs',
    youtubeAutoDownloadHelp: 'Save pending tracks on sync so you can listen offline',
    youtubeQuality: 'Download quality', youtubeQualityHelp: 'Applies to future downloads',
    youtubeQualities: ['Original (best available)', 'Balanced · AAC 128 kb/s', 'Data saver · Opus 64 kb/s'],
    youtubeSync: 'Sync now', youtubeRetry: 'Retry', youtubeChecking: 'Checking YouTube Music…',
    youtubeRemove: 'Remove playlist copy', youtubeDownload: 'Download pending tracks', youtubePlay: 'Download and play',
    youtubeRetryDownload: 'Retry downloads',
    youtubeWaiting: 'Waiting for first sync', youtubeTrackPending: 'Waiting to download',
    youtubeProgress: (done, total) => `Downloading songs (${done}/${total})…`,
    youtubePending: n => `${n} pending downloads`,
    youtubeUpdated: date => `Last checked ${date}`,
    youtubeErrors: {
      enlace: 'This YouTube link or video is invalid.',
      conector: 'Python or ytmusicapi is missing. Install Python from python.org, then run "py -m pip install ytmusicapi".',
      sesion: 'YouTube Music rejected this session. Connect your browser again or paste an updated token.',
      herramienta: 'Install or update yt-dlp to sync the playlist.',
      consulta: 'Could not read the response from YouTube Music. Try again.',
      red: 'Could not reach YouTube Music. Check your connection and try again.',
      limite: 'YouTube Music is limiting requests. Wait a few minutes and try again.',
      descarga: 'Some songs are still pending. Check that yt-dlp and FFmpeg are up to date.',
      disco: 'Could not save the audio. Check disk space and permissions.',
    },
    smartRecent: 'Added this week', smartUnplayed: 'Unplayed',
    smartTopMonth: 'Most played this month', homeStats: 'Your stats',
    smartDuplicates: 'Duplicate songs', duplicatesView: 'View', duplicatesWhere: 'Location',
    duplicatesFound: (copias, grupos) => `${copias} repeated songs in ${grupos} ${grupos === 1 ? 'group' : 'groups'}`,
    duplicatesNone: 'No repeated songs in your library',
    smartTopEmptyHelp: 'Listen to some music to fill this automatic mix.',
    clearFilter: 'Clear filter',
    replayGain: 'Normalize volume', replayGainSub: 'Uses the ReplayGain tags of each file',
    lyrics: 'Lyrics', lyricsLoading: 'Loading lyrics…', lyricsError: 'Could not read the lyrics.',
    lyricsEmpty: 'No synced lyrics saved.', lyricsDownload: 'Download lyrics',
    lyricsUnavailable: 'LRCLIB has no synced lyrics for this track.', lyricsDownloadError: 'Could not download or save the lyrics.',
    immersive: 'Immersive view', close: 'Close', audioCodec: 'Audio codec',
    mediaMode: 'View', coverMode: 'Artwork', videoMode: 'Video',
    videoLoading: 'Preparing video…', videoUnavailable: 'No video available.', videoError: 'Could not load the video.',
    videoExpand: 'Full-screen video', videoRestore: 'Exit full screen', videoRetry: 'Retry',
    ytSong: 'YouTube Music song', ytVideo: 'Music video',
    videoQuality: 'Video quality', videoAuto: 'Auto', videoUpTo: value => `Up to ${value}`,
    videoBack: 'Back 5 seconds', videoForward: 'Forward 5 seconds',
    navLabel: 'Navigation', minimize: 'Minimize', maximize: 'Maximize or restore',
    previous: 'Previous', next: 'Next', pause: 'Pause', shuffle: 'Shuffle',
    repeatState: { none: 'Repeat off', all: 'Repeat all', one: 'Repeat one' }, mute: 'Mute or restore volume', position: 'Playback position',
    volume: 'Volume', duration: 'Duration',
    updates: 'Updates', updatesHelp: 'Installed version and updates',
    updateInstalledVersion: 'Installed version', updateCheckBtn: 'Check for updates',
    updateChecking: 'Checking for updates…', updateUpToDate: 'You already have the latest version.',
    updateLastCheck: hora => `Last checked: today, ${hora}`,
    updateAvailableTitle: version => `Version ${version} available`, updateNotesTitle: 'What’s new',
    updateAvailable: 'Update available',
    updateAvailableSub: version => `Version ${version} is ready to download and install.`,
    updateInstallBtn: 'Download and install', updateLater: 'Later',
    updatePill: version => `Update to v${version}`,
    updatePillProgress: pct => `Updating · ${pct}%`,
    updateAutoCheck: 'Check for updates on startup',
    updateAutoCheckHelp: 'Automatically checks for a new version when opening the app',
    updatePreparing: 'Preparing download…', updateDownloading: 'Downloading update',
    updateInstalling: 'Installing update… The app will restart automatically.',
    updateCheckError: 'Could not check for updates.',
    updateInstallError: 'Could not download or install the update. Try again.',
    updateDownloadsWarn: n => `${n} YouTube download${n === 1 ? '' : 's'} in progress; installing will close the app.`,

  }
};
let T = TRADUCCIONES[LANG];

// ── State ──────────────────────────────────────────────────────────────────
let state = {
  theme: 'auto',
  playlists: [], music_folders: [],
  volume: 1.0, crossfade: 0, queue: [], current_index: -1,
  shuffle: false, repeat: 'none',
  favorites: [], favoritas_youtube: {}, history: [],
  imported_tracks: [],
  added_at: {}, played_at: {}, replay_gain: false, playback_position: 0,
  replay_gain_mode: 'track', replay_preamp: 0, queue_end: 'stop', autoplay_start: false, fade_pause: false,
  youtube_sync: true, youtube_auto_download: false, youtube_quality: 'original', youtube_ahorrar_datos: false,
  saltar_silencios: false, online_artist_art: true, explicit_badge: true, discord_app_id: '', discord_habilitado: false,
  auto_check_updates: true, song_notifications: false,
};

// Personalización de listas. El estado se guarda como JSON sin esquema
// (~/.config/bookos-player/state.json), así que basta con rellenar los campos
// que falten al cargar: las listas viejas siguen funcionando.
const PL_DEFAULTS = { color: null, gradient: null, view: 'list', density: 'normal', pinned: false };

function normalizePlaylist(pl) {
  const out = Object.assign({ tracks: [], cover: null }, PL_DEFAULTS, pl);
  delete out.icon;   // los iconos se retiraron: el color es la seña de identidad
  return out;
}

// El degradado se compone siempre con la MISMA estructura (linear-gradient de
// dos paradas) tenga o no personalización: así el navegador puede interpolarlo
// al pasar de una lista a otra en vez de cortar.
function playlistGradient(pl) {
  if (pl?.gradient) return `linear-gradient(${pl.gradient.angle}deg, ${pl.gradient.from}, ${pl.gradient.to})`;
  // Un solo color elegido: se hace el degradado con una variante más oscura de
  // ese mismo color, así sigue siendo el color del usuario y no una mezcla rara.
  if (pl?.color) return `linear-gradient(135deg, ${pl.color}, color-mix(in srgb, ${pl.color} 65%, #000 35%))`;
  return 'linear-gradient(135deg, var(--accent), var(--accent-2))';
}

function playlistAccent(pl) {
  return pl?.color || pl?.gradient?.from || 'var(--accent)';
}

function playlistIsCustom(pl) {
  return !!(pl?.color || pl?.gradient);
}

let library = [];
let currentView = 'songs';
let activePlaylistId = null;
let contextoPista = null;
let modalCb = null;
let modalCancelCb = null;
let modalReturnFocus = null;
let searchQuery = '';
// Barra de progreso que se está arrastrando, o null. Mientras dura el arrastre
// solo se pinta la vista previa: saltar en cada 'input' pedía decenas de
// búsquedas al audio y al vídeo, y el timeupdate movía la barra bajo el dedo.
let arrastreProgreso = null;
let smartFilter = null;
let smartOrdenRanking = false;
let cancionesVisibles = [];
let savedPlayback;
let playbackLoaded = false;
let lastPositionSave = 0;
let historialRegistrado = false;

// ── Audio ──────────────────────────────────────────────────────────────────
// Dos elementos que se turnan. El crossfade necesita dos pistas sonando a la
// vez, y hacerlo con uno solo obligaría a re-buscar la posición a mitad de
// stream (corte audible). `audio` SIEMPRE apunta al elemento de la pista
// actual; al terminar el fundido se intercambian los papeles. Es `let` a
// propósito: mpris-bridge.js y updateProgress() lo leen en cada llamada, así
// que el cambio les llega solo.
const audioA = document.getElementById('audioEl');
const audioB = document.getElementById('audioEl2');
let audio = audioA;
const idleAudio = () => (audio === audioA ? audioB : audioA);

// El nivel va por el.volume y NO por un grafo de Web Audio. Se probó con
// createMediaElementSource → GainNode → destination para medir además el
// silencio del final, y en WebKitGTK 2.54 la salida del AudioContext entrega
// silencio digital a ratos aunque el grafo tenga señal: capturando el flujo de
// PipeWire, 7 s de 40 con sonido (pico 0 el resto) frente a pico ~1300
// constante con el.volume. Como el elemento deja de sonar por su cuenta en
// cuanto se engancha al grafo, activar el crossfade dejaba el reproductor mudo.
function setLevel(el, v) {
  el.volume = Math.max(0, Math.min(1, v));
}

// En modo álbum manda la ganancia del álbum, que conserva las diferencias de
// volumen entre sus pistas; si el archivo no la trae, se usa la de la pista.
function gananciaReplay(track) {
  const deAlbum = state.replay_gain_mode === 'album' && Number.isFinite(track?.album_gain);
  const db = deAlbum ? track.album_gain : track?.replay_gain;
  if (!Number.isFinite(db)) return null;
  return { db: db + state.replay_preamp, pico: deAlbum ? track.album_peak : track.replay_peak };
}

function playbackLevel(track, volume = state.volume) {
  const ganancia = state.replay_gain ? gananciaReplay(track) : null;
  if (!ganancia) return volume;
  const gain = 10 ** (ganancia.db / 20);
  const peakLimit = ganancia.pico > 0 ? 1 / ganancia.pico : Infinity;
  return Math.min(1, volume * Math.min(gain, peakLimit));
}

// ── DOM shortcuts ──────────────────────────────────────────────────────────
const $ = id => document.getElementById(id);
const app = $('app');

// ── Helpers ────────────────────────────────────────────────────────────────
const fmt = s => { if (!s || isNaN(s)) return '0:00'; s = Math.floor(s); return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; };
const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
const esc = s => (s || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const MIME_BY_EXT = {
  mp3: 'audio/mpeg', flac: 'audio/flac', ogg: 'audio/ogg', opus: 'audio/opus',
  m4a: 'audio/mp4', aac: 'audio/aac', wav: 'audio/wav', wv: 'audio/x-wavpack',
  ape: 'audio/x-ape', mpc: 'audio/x-musepack',
};
const mimeForPath = p => MIME_BY_EXT[(p.split('.').pop() || '').toLowerCase()] || '';

// ── Motion helpers ─────────────────────────────────────────────────────────
const reducedMotion = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;

// FLIP: los renderizadores reconstruyen la tabla entera (innerHTML = ''), así
// que un reordenado saltaba de golpe. Se miden las posiciones antes, se aplica
// la mutación tal cual, y se anima el desfase con WAAPI — acelerado por GPU e
// interrumpible, sin librerías.
function flip(container, mutate) {
  if (!container || reducedMotion()) { mutate(); return; }
  const before = new Map();
  for (const el of container.children) {
    if (el.dataset.path || el.dataset.id) {
      before.set(el.dataset.path || el.dataset.id, el.getBoundingClientRect());
    }
  }
  mutate();
  for (const el of container.children) {
    const key = el.dataset.path || el.dataset.id;
    const prev = key && before.get(key);
    if (!prev) continue;
    const now = el.getBoundingClientRect();
    const dx = prev.left - now.left;
    const dy = prev.top - now.top;
    if (!dx && !dy) continue;
    el.animate(
      [{ transform: `translate(${dx}px, ${dy}px)` }, { transform: 'none' }],
      { duration: 260, easing: 'cubic-bezier(.23, 1, .32, 1)' },
    );
  }
}

// Los atajos de teclado se repiten decenas de veces por sesión: animarlos hace
// que la app se sienta lenta y desconectada de la pulsación. Como el rebote y
// el morph se disparan desde eventos de <audio> (no desde el propio atajo), se
// marca el momento del atajo y se silencia la animación durante ese instante.
let kbActionAt = 0;
const markKbAction = () => { kbActionAt = Date.now(); };
const kbActionRecent = () => Date.now() - kbActionAt < 500;

// Entrada escalonada. Tope en 12 para que una rejilla larga no tarde un segundo
// en aparecer; no se usa en la vista Canciones (se pinta en bloques de 250).
const maybeStagger = (on, el, i) => (on ? stagger(el, i) : el);

function stagger(el, i) {
  if (reducedMotion()) return el;
  el.classList.add('stagger-in');
  el.style.setProperty('--i', Math.min(i, 12));
  return el;
}

// ── Color extraction ───────────────────────────────────────────────────────
function extractColor(src) {
  return new Promise(resolve => {
    if (!src) { resolve(null); return; }
    const img = new Image();
    img.onload = () => {
      try {
        const c = document.createElement('canvas'); c.width = c.height = 24;
        const cx = c.getContext('2d'); cx.drawImage(img, 0, 0, 24, 24);
        const d = cx.getImageData(0, 0, 24, 24).data;
        const main = avgColor(d, () => true);
        if (!main) { resolve(null); return; }
        const [a, b] = twoHues(d);
        resolve({ ...main, a: (a || main).hex, b: (b || a || main).hex });
      } catch { resolve(null); }
    };
    img.onerror = () => resolve(null);
    img.src = src;
  });
}

// Media de los píxeles de 24×24 que cumplen `inRegion`, sin los casi negros ni
// casi blancos (no dicen nada del color) y con la saturación subida un 55 %.
function avgColor(d, inRegion) {
  let r = 0, g = 0, b = 0, n = 0;
  for (let i = 0; i < d.length; i += 8) {
    const p = i / 4;
    if (!inRegion(p % 24, Math.floor(p / 24))) continue;
    const lum = .2126 * d[i] + .7152 * d[i + 1] + .0722 * d[i + 2];
    if (lum < 20 || lum > 235) continue;
    r += d[i]; g += d[i + 1]; b += d[i + 2]; n++;
  }
  if (!n) return null;
  r = Math.round(r / n); g = Math.round(g / n); b = Math.round(b / n);
  const mid = (r + g + b) / 3, f = 1.55;
  const sat = v => Math.max(0, Math.min(255, Math.round(mid + (v - mid) * f)));
  r = sat(r); g = sat(g); b = sat(b);
  return { hex: '#' + [r, g, b].map(v => v.toString(16).padStart(2, '0')).join(''), rgb: `${r},${g},${b}` };
}

// Los dos tonos que más pesan en la portada, para el degradado de pantalla
// completa. Se probó con la media de dos esquinas y en portadas de fondo negro
// salía gris: lo que da carácter es el color saturado, esté donde esté.
// Cubos de 30° de tono, cada píxel pesa su saturación; el segundo tono tiene
// que estar a más de 60° del primero para que el degradado no sea monocromo.
function twoHues(d) {
  const buckets = Array.from({ length: 12 }, () => ({ w: 0, r: 0, g: 0, b: 0 }));
  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], b = d[i + 2];
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    if (max < 40 || max - min < 40) continue;          // negros y grises
    const sat = (max - min) / max;
    let h = max === r ? (g - b) / (max - min) : max === g ? 2 + (b - r) / (max - min) : 4 + (r - g) / (max - min);
    h = ((h * 60) + 360) % 360;
    const k = buckets[Math.floor(h / 30)];
    k.w += sat; k.r += r * sat; k.g += g * sat; k.b += b * sat;
  }
  const order = buckets.map((k, i) => ({ ...k, i })).filter(k => k.w > 0).sort((x, y) => y.w - x.w);
  const first = order[0];
  if (!first) return [null, null];
  const second = order.find(k => Math.min(Math.abs(k.i - first.i), 12 - Math.abs(k.i - first.i)) > 2);
  const toColor = k => {
    const [r, g, b] = [k.r, k.g, k.b].map(v => Math.round(v / k.w));
    return { hex: '#' + [r, g, b].map(v => v.toString(16).padStart(2, '0')).join('') };
  };
  return [toColor(first), second ? toColor(second) : null];
}

// El acento de la app es el de Ajustes (--blue de la paleta de BookOS); el
// color de la carátula sólo tiñe la pantalla completa, que es donde la
// carátula manda. Antes pisaba --dyn en toda la app y el color elegido en
// Ajustes no se veía nunca mientras sonara algo con portada.
function applyDyn(color) {
  const imm = $('immersive');
  if (color?.hex) {
    app.style.setProperty('--player-cover-a', color.a);
    app.style.setProperty('--player-cover-b', color.b);
    imm.style.setProperty('--accent', color.hex);
    imm.style.setProperty('--imm-c1', color.a);
    imm.style.setProperty('--imm-c2', color.b);
  } else {
    ['--player-cover-a', '--player-cover-b'].forEach(v => app.style.removeProperty(v));
    ['--accent', '--imm-c1', '--imm-c2'].forEach(v => imm.style.removeProperty(v));
  }
}

// ── Theme / visual ─────────────────────────────────────────────────────────
let finTransicionTema;
let transicionTema;
async function applyTheme(t) {
  let r = t;
  if (t === 'auto') r = await invoke('detect_system_theme').catch(() => 'dark');
  if (transicionTema) {
    transicionTema.skipTransition();
    await transicionTema.updateCallbackDone;
  }
  const raiz = document.documentElement;
  const cambia = app.classList.contains('light-mode') !== (r === 'light');
  const aplicar = () => {
    app.classList.toggle('light-mode', r === 'light');
    // La paleta compartida también consulta :root; las tres clases deben
    // cambiar juntas para fotografiar una interfaz con un único tema.
    raiz.classList.toggle('light-mode', r === 'light');
    raiz.classList.toggle('dark-mode', r === 'dark');
  };
  if (!cambia || reducedMotion()) {
    aplicar();
    return;
  }
  if (document.startViewTransition) {
    // Desktop conserva la escena anterior y desvanece su foto sobre la nueva.
    // Interpolar cada nodo por separado retrasaba los colores heredados de
    // los hijos y dejaba los títulos oscuros sobre la cola ya oscurecida.
    const transicion = document.startViewTransition(aplicar);
    transicionTema = transicion;
    transicion.finished.then(() => {
      if (transicionTema === transicion) transicionTema = null;
    });
    await transicion.updateCallbackDone;
  } else {
    // WebKit antiguos carecen de captura de vistas: conservan el fundido de
    // colores con la misma duración y curva que el compositor.
    clearTimeout(finTransicionTema);
    raiz.classList.add('theme-transition');
    getComputedStyle(app).backgroundColor;
    aplicar();
    finTransicionTema = setTimeout(() => raiz.classList.remove('theme-transition'), 500);
  }
}


// ── State ──────────────────────────────────────────────────────────────────
// Las carátulas no se guardan: loadCovers() las vuelve a leer del archivo. Con
// ellas en imported_tracks e history el state.json llegó a 157 MB, y cada
// guardado costaba 0,6 s solo en Rust (medido), unas tres veces por cambio de
// pista y con la ventana congelada.
const withoutCover = ({ cover, ...t }) => t;
// Un cambio de pista llama a saveState() desde varios sitios seguidos; con
// agruparlos en un solo guardado basta.
let _saveTimer = null;
let guardandoEstado = Promise.resolve();
function saveState() {
  clearTimeout(_saveTimer);
  _saveTimer = setTimeout(flushState, 300);
}

function flushState() {
  clearTimeout(_saveTimer);
  guardandoEstado = guardandoEstado.then(() => invoke('save_state', {
    state: {
      ...state,
      queue: savedPlayback?.queue ?? state.queue.map(t => t.path),
      queue_remotas: savedPlayback?.remotas ?? state.queue.filter(t => t.youtubeRemota).map(withoutCover),
      descargas_youtube: serializarDescargasYoutube(),
      siguientes: savedPlayback?.siguientes ?? [...siguientesEnCola],
      current_index: savedPlayback?.index ?? state.current_index,
      playback_position: savedPlayback?.position ?? state.playback_position,
      imported_tracks: state.imported_tracks.map(withoutCover),
      history: state.history.map(withoutCover),
    },
  })).catch(err => console.error('No se pudo guardar el reproductor', err));
  return guardandoEstado;
}

async function loadState() {
  const s = await invoke('load_state').catch(() => ({}));
  state.discord_habilitado = s.discord_habilitado ?? !!s.discord_app_id;
  state.descargas_youtube = s.descargas_youtube;
  ['theme', 'playlists', 'music_folders', 'volume', 'crossfade', 'shuffle', 'repeat', 'favorites', 'favoritas_youtube', 'history', 'imported_tracks',
    'added_at', 'played_at', 'replay_gain', 'replay_gain_mode', 'replay_preamp', 'queue_end', 'autoplay_start', 'fade_pause', 'youtube_sync', 'youtube_auto_download', 'youtube_quality', 'youtube_ahorrar_datos', 'saltar_silencios', 'online_artist_art', 'explicit_badge', 'discord_app_id', 'auto_check_updates', 'song_notifications'].forEach(k => {
    if (s[k] !== undefined) state[k] = s[k];
  });
  // Migración de listas creadas antes de la personalización
  state.playlists = (state.playlists || []).map(normalizePlaylist);
  if (s.queue?.length) {
    savedPlayback = { queue: s.queue, index: s.current_index ?? -1, position: s.playback_position || 0,
      siguientes: s.siguientes ?? [], remotas: s.queue_remotas ?? [] };
  }
  for (const pista of state.history) state.played_at[pista.path] ??= pista.played_at;
}

// ── Scanning ───────────────────────────────────────────────────────────────
async function scanAll() {
  // Las carpetas se escanean a la vez: en serie, la última no empezaba hasta
  // que terminaba la anterior.
  const fallidas = [];
  const perFolder = await Promise.all(
    state.music_folders.map(f => invoke('scan_folder', { folder: f }).catch(err => {
      fallidas.push(f);
      console.warn('No se pudo escanear carpeta:', f, err);
      return [];
    }))
  );
  // Al volver a escanear se conservan las carátulas ya leídas: sin esto
  // loadCovers() las pedía todas otra vez.
  const portadasPrevias = new Map(library.map(pista => [pista.path, pista.cover]));
  library = perFolder.flat();
  for (const pista of library) pista.cover ||= portadasPrevias.get(pista.path);
  const seen = new Set();
  library = library.filter(t => { if (seen.has(t.path)) return false; seen.add(t.path); return true; });
  // Pistas importadas sueltas (fuera de cualquier carpeta registrada) —
  // sin esto desaparecían de la biblioteca (y de cualquier lista que las
  // usara) cada vez que se reescaneaba, porque scanAll() solo mira
  // state.music_folders.
  for (const t of state.imported_tracks) {
    if (!seen.has(t.path)) { seen.add(t.path); library.push(t); }
  }
  const ahora = Date.now();
  let nuevas = false;
  for (const pista of library) {
    if (state.added_at[pista.path] !== undefined) continue;
    state.added_at[pista.path] = ahora;
    nuevas = true;
  }
  if (nuevas) saveState();
  if (currentView === 'songs') renderSongs();
  if (currentView === 'albums') renderAlbums();
  if (currentView === 'artists') renderArtists();
  if (currentView === 'favorites') renderFavorites();
  if (currentView === 'home') renderHome();
  if (currentView === 'playlist') showPlaylistView(activePlaylistId);
  updatePlaylistNav();
  loadCovers();
  if (fallidas.length) {
    const nombre = fallidas[0].split(/[/\\]/).filter(Boolean).pop() || fallidas[0];
    mostrarAvisoCtx(T.folderScanError(fallidas.length, nombre));
  }
  pintarDuplicados();
}

// Las carátulas llegan después de que la lista ya esté a la vista. Se piden por
// trozos para no bloquear ni el backend ni el hilo de render, y solo se vuelve
// a pintar cuando un trozo ha traído algo.
let coversLoading = false;
async function loadCovers() {
  if (coversLoading) return;
  coversLoading = true;
  const byPath = new Map(library.map(t => [t.path, t]));
  const pending = library.filter(t => !t.cover).map(t => t.path);
  const CHUNK = 12;
  try {
    for (let i = 0; i < pending.length; i += CHUNK) {
      const slice = pending.slice(i, i + CHUNK);
      const got = await invoke('read_covers', { paths: slice }).catch(() => []);
      const changed = [];
      for (const [path, cover] of got) {
        const t = byPath.get(path);
        if (!t || !cover) continue;
        t.cover = await makeThumb(cover);
        if (t.cover) changed.push(t);
      }
      if (changed.length) paintRowCovers(changed);
      // Ceder el hilo entre trozos para que la interfaz siga respondiendo.
      await new Promise(r => setTimeout(r, 0));
    }
  } finally {
    coversLoading = false;
  }
  // La rejilla se pinta una vez al final: reconstruirla por cada lote era la
  // mayor parte del tiempo de arranque.
  if (currentView === 'albums') renderAlbums();
  if (currentView === 'home') renderHome();
  const cur = state.queue[state.current_index];
  if (cur && cur.cover) updateNowPlaying(cur);
}

// Las carátulas embebidas miden de media 650 KB (hasta 1,5 MB, 1280×720 en
// PNG) y cada fila de 34 px decodificaba la original: 140 MB en base64 vivos
// en la página y el scroll a tirones. Se guarda sólo una miniatura; la
// original se pide aparte para la pantalla completa.
// 384 px cubre la tarjeta de álbum más grande a escala 2.
const THUMB_PX = 384;
async function makeThumb(src) {
  const img = new Image();
  img.src = src;
  try {
    await img.decode();
  } catch (err) {
    console.error('carátula ilegible:', err);
    return null;
  }
  const k = Math.min(1, THUMB_PX / Math.max(img.naturalWidth, img.naturalHeight));
  const c = document.createElement('canvas');
  c.width = Math.round(img.naturalWidth * k);
  c.height = Math.round(img.naturalHeight * k);
  c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
  return c.toDataURL('image/jpeg', .85);
}

// Recorre las filas una vez por lote; buscar cada pista por separado hacía
// que el coste creciera con el producto entre portadas y filas visibles.
function paintRowCovers(tracks) {
  const byPath = new Map(tracks.map(t => [t.path, t.cover]));
  document.querySelectorAll('.tr .tr-cover-ph').forEach(ph => {
    const cover = byPath.get(ph.closest('.tr')?.dataset.path);
    if (!cover) return;
    const img = document.createElement('img');
    img.className = 'tr-cover';
    img.alt = '';
    img.src = cover;
    ph.replaceWith(img);
  });
}

// ── View switching ─────────────────────────────────────────────────────────
// ── Pila de navegación (la usa el gesto atrás, src/gestos.js) ──────────────
const pilaNavegacion = [];
let ubicacionActual = null;
let restaurandoNavegacion = false;

function claveUbicacion(u) {
  return `${u.tipo}|${u.id ?? u.alb?.name ?? u.art?.name ?? u.nombre}|${u.alb?.artist ?? ''}`;
}

// Se llama antes de cambiar de pantalla. Re-pintar la misma pantalla (por
// ejemplo showPlaylistView tras cada mutación) no apila nada.
function registrarNavegacion(destino) {
  if (restaurandoNavegacion) { ubicacionActual = destino; return; }
  if (ubicacionActual && claveUbicacion(ubicacionActual) !== claveUbicacion(destino)) {
    pilaNavegacion.push(ubicacionActual);
    if (pilaNavegacion.length > 30) pilaNavegacion.shift();
  }
  ubicacionActual = destino;
}

function nombreUbicacion(u) {
  if (u.tipo === 'lista') return state.playlists.find(p => p.id === u.id)?.name ?? '';
  if (u.tipo === 'album') return u.alb.name;
  if (u.tipo === 'artista') return u.art.name;
  return T[u.nombre] || u.nombre;
}

function irAUbicacion(u) {
  restaurandoNavegacion = true;
  try {
    if (u.tipo === 'lista') showPlaylistView(u.id);
    else if (u.tipo === 'album') showAlbumDetail(u.alb);
    else if (u.tipo === 'artista') showArtistDetail(u.art);
    else showView(u.nombre);
  } finally {
    restaurandoNavegacion = false;
  }
}

function volverAtras() {
  let destino = pilaNavegacion.pop();
  // Una lista borrada desde que se apiló ya no existe: se salta.
  while (destino?.tipo === 'lista' && !state.playlists.some(p => p.id === destino.id)) destino = pilaNavegacion.pop();
  if (destino) irAUbicacion(destino);
  return !!destino;
}

function marcarDestino(boton, activo) {
  boton.classList.toggle('active', activo);
  if (activo) boton.setAttribute('aria-current', 'page');
  else boton.removeAttribute('aria-current');
}

function showView(name) {
  const abreAjustes = name === 'settings' && currentView !== 'settings';
  if (abreAjustes) {
    pintarDuplicados();
    sidebarAntesDeAjustes = !$('sidebar').classList.contains('collapsed');
    mostrarSidebar(false);
  }
  if (name !== 'settings' && currentView === 'settings') mostrarSidebar(sidebarAntesDeAjustes);
  registrarNavegacion({ tipo: 'vista', nombre: name });
  currentView = name;
  document.querySelectorAll('.view').forEach(v => v.classList.remove('active'));
  document.querySelectorAll('.sb-item').forEach(b => marcarDestino(b, b.dataset.view === name));
  document.querySelectorAll('.sb-pl-item').forEach(b => {
    b.classList.remove('active');
    b.removeAttribute('aria-current');
  });
  const v = $(`view-${name}`);
  if (v) v.classList.add('active');
  if (name === 'songs') {
    $('songsTitle').textContent = smartFilter ? T[smartFilter] : T.songs;
    $('clearSmartBtn').hidden = !smartFilter;
    renderSongs();
  }
  if (name === 'albums') renderAlbums();
  if (name === 'artists') renderArtists();
  if (name === 'favorites') renderFavorites();
  if (name === 'home') renderHome();
  if (name === 'library') renderListasBiblioteca();
  if (name === 'downloads') pintarPaginaDescargas();
  if (name === 'youtube-search') pintarBusquedaYoutube();
  if (name === 'stats') renderEstadisticas();
  if (abreAjustes) {
    mostrarCategoriaAjustes(null);
    $('settingsTitle').focus({ preventScroll: true });
  }
}

function showDetailView(name) {
  document.querySelectorAll('.view').forEach(v => v.classList.remove('active'));
  document.querySelectorAll('.sb-item').forEach(b => marcarDestino(b, false));
  document.querySelectorAll('.sb-pl-item').forEach(b => b.classList.remove('active'));
  const v = $(`view-${name}`);
  if (v) v.classList.add('active');
}

// ── Favorites ──────────────────────────────────────────────────────────────
function isFavorite(path) { return state.favorites.includes(path); }

function toggleFavorite(path, btnEl, remota) {
  const i = state.favorites.indexOf(path);
  const nowFav = i === -1;
  if (nowFav) state.favorites.push(path); else state.favorites.splice(i, 1);
  if (nowFav && path.startsWith('bookos-youtube://')) {
    const pista = remota || state.queue.find(t => t.path === path) || state.history.find(t => t.path === path);
    if (pista) state.favoritas_youtube[path] = withoutCover(pista);
  }
  if (!nowFav) delete state.favoritas_youtube[path];
  saveState();
  const etiqueta = nowFav ? T.removeFavorite : T.like;
  document.querySelectorAll(`.tr[data-path="${cssEscape(path)}"] .tr-like`).forEach(btn => {
    // Contorno o relleno lo decide la clase (winui.css), no el fill del SVG.
    btn.classList.toggle('active', nowFav);
    btn.title = etiqueta;
    btn.setAttribute('aria-label', etiqueta);
    if (nowFav) {
      // quitar → rAF → poner reinicia el keyframe; el animationend limpia la
      // clase para que la próxima vez vuelva a dispararse desde cero.
      btn.classList.remove('pop');
      requestAnimationFrame(() => btn.classList.add('pop'));
      btn.addEventListener('animationend', () => btn.classList.remove('pop'), { once: true });
    }
  });
  if (currentView === 'favorites') renderFavorites();
  // La isla flotante pinta el corazón de cada pista de la cola; sin este aviso
  // no se enteraría hasta el siguiente latido.
  window.bookosMprisFavorite?.(path, nowFav);
}

function cssEscape(s) { return (window.CSS && CSS.escape) ? CSS.escape(s) : s.replace(/["\\]/g, '\\$&'); }

// ── Playback history ────────────────────────────────────────────────────────
function pushHistory(track) {
  if (!track || !track.path) return;
  const played_at = Date.now();
  state.played_at[track.path] = played_at;
  state.history = state.history.filter(t => t.path !== track.path);
  state.history.unshift(track.youtubeRemota ? { ...withoutCover(track), played_at }
    : { path: track.path, title: track.title, artist: track.artist, album: track.album, cover: track.cover, duration: track.duration, played_at });
  state.history = state.history.slice(0, 30);
  reiniciarEscucha();
  saveState();
}

// ── Track row builder ──────────────────────────────────────────────────────
function miniaturaFila(pista) {
  const portada = portadaPista(pista);
  return portada
    ? `<img class="tr-cover" src="${esc(portada)}" loading="lazy" alt="">`
    : `<div class="tr-cover-ph"><svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor"><path d="M19.6977 2.14829C19.8879 2.28981 20 2.51293 20 2.75001V16.25C20 16.2767 19.9986 16.303 19.9959 16.329C19.9986 16.3856 20 16.4427 20 16.5C20 18.433 18.433 20 16.5 20C14.567 20 13 18.433 13 16.5C13 14.567 14.567 13 16.5 13C17.2436 13 17.9331 13.2319 18.5 13.6273V7.75803L10 10.308V18.25C10 18.2766 9.99861 18.303 9.99589 18.3289C9.99862 18.3856 10 18.4426 10 18.5C10 20.433 8.433 22 6.5 22C4.567 22 3 20.433 3 18.5C3 16.567 4.567 15 6.5 15C7.24362 15 7.93308 15.2319 8.5 15.6273V5.75001C8.5 5.4188 8.71725 5.12681 9.03449 5.03164L19.0345 2.03164C19.2616 1.96351 19.5075 2.00677 19.6977 2.14829ZM10 8.74198L18.5 6.19198V3.75803L10 6.30803V8.74198ZM6.5 16.5C5.39543 16.5 4.5 17.3954 4.5 18.5C4.5 19.6046 5.39543 20.5 6.5 20.5C7.60457 20.5 8.5 19.6046 8.5 18.5C8.5 17.3954 7.60457 16.5 6.5 16.5ZM14.5 16.5C14.5 17.6046 15.3954 18.5 16.5 18.5C17.6046 18.5 18.5 17.6046 18.5 16.5C18.5 15.3954 17.6046 14.5 16.5 14.5C15.3954 14.5 14.5 15.3954 14.5 16.5Z"/></svg></div>`;
}

function makeRow(track, index, tracks, cols = '4col', opts = null) {
  const div = document.createElement('div');
  const conTresColumnas = cols === '3col' || cols === '3col-artist';
  div.className = 'tr' + (cols === '2col' ? ' tr-2col' : conTresColumnas ? ' tr-3col' : '');
  div.dataset.path = track.path;
  div.dataset.index = index;
  if (track.tipo_youtube) div.dataset.tipoYoutube = track.tipo_youtube;

  const title = esc(track.title || track.path.split(/[/\\]/).pop());
  const artist = esc(track.artist || '—');
  const album = esc(track.album || '—');
  const dur = fmt(track.duration);
  const coverHtml = miniaturaFila(track);

  const fav = isFavorite(track.path);
  const favLabel = fav ? T.removeFavorite : T.like;
  const likeHtml = `<button class="tr-like${fav ? ' active' : ''}" title="${favLabel}" aria-label="${favLabel}">
      <svg class="ico-reg" viewBox="0 0 24 24" width="15" height="15" fill="currentColor" aria-hidden="true"><path d="M12.8199 5.57912L11.9992 6.40163L11.1759 5.57838C9.07688 3.47931 5.67361 3.47931 3.57455 5.57838C1.47548 7.67744 1.47548 11.0807 3.57455 13.1798L11.4699 21.0751C11.7628 21.368 12.2377 21.368 12.5306 21.0751L20.432 13.1783C22.5264 11.0723 22.53 7.67857 20.4306 5.57912C18.3277 3.47623 14.9228 3.47623 12.8199 5.57912ZM19.3684 12.1206L12.0002 19.4842L4.63521 12.1191C3.12192 10.6058 3.12192 8.15232 4.63521 6.63904C6.14849 5.12575 8.602 5.12575 10.1153 6.63904L11.4727 7.99648C11.7706 8.29435 12.2553 8.28854 12.5459 7.98363L13.8806 6.63978C15.3977 5.12268 17.8528 5.12268 19.3699 6.63978C20.8836 8.15343 20.881 10.5997 19.3684 12.1206Z"/></svg><svg class="ico-fill" viewBox="0 0 24 24" width="15" height="15" fill="currentColor" aria-hidden="true"><path d="M12.8199 5.57912L11.9992 6.40163L11.1759 5.57838C9.07688 3.47931 5.67361 3.47931 3.57455 5.57838C1.47548 7.67744 1.47548 11.0807 3.57455 13.1798L11.4699 21.0751C11.7628 21.368 12.2377 21.368 12.5306 21.0751L20.432 13.1783C22.5264 11.0723 22.53 7.67857 20.4306 5.57912C18.3277 3.47623 14.9228 3.47623 12.8199 5.57912Z"/></svg>
    </button>`;
  const menuHtml = `<button class="tr-menu" type="button" aria-label="${T.ctxMore}">${$('qpMenuIcon').innerHTML}</button>`;

  let inner = '';
  if (cols === '2col') {
    inner = `<div class="tr-num">${index + 1}</div>
      <div class="tr-play-icon"><svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M5 5.27368C5 3.56682 6.82609 2.48151 8.32538 3.2973L20.687 10.0235C22.2531 10.8756 22.2531 13.124 20.687 13.9762L8.32538 20.7024C6.82609 21.5181 5 20.4328 5 18.726V5.27368Z"/></svg></div>
      <div class="tr-eq"><span class="eq-bar"></span><span class="eq-bar"></span><span class="eq-bar"></span></div>
      <div class="tr-title-wrap">${coverHtml}<button type="button" class="tr-title tr-play-track"><span class="tr-track-name">${title}</span></button>${likeHtml}</div>
      <div class="tr-dur">${dur}</div>
      ${menuHtml}`;
  } else if (conTresColumnas) {
    inner = `<div class="tr-num">${index + 1}</div>
      <div class="tr-play-icon"><svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M5 5.27368C5 3.56682 6.82609 2.48151 8.32538 3.2973L20.687 10.0235C22.2531 10.8756 22.2531 13.124 20.687 13.9762L8.32538 20.7024C6.82609 21.5181 5 20.4328 5 18.726V5.27368Z"/></svg></div>
      <div class="tr-eq"><span class="eq-bar"></span><span class="eq-bar"></span><span class="eq-bar"></span></div>
      <div class="tr-title-wrap">${coverHtml}<button type="button" class="tr-title tr-play-track"><span class="tr-track-name">${title}</span></button>${likeHtml}</div>
      ${cols === '3col-artist' ? `<div class="tr-artist">${artist}</div>` : `<div class="tr-album">${album}</div>`}
      <div class="tr-dur">${dur}</div>
      ${menuHtml}`;
  } else {
    inner = `<div class="tr-num">${index + 1}</div>
      <div class="tr-play-icon"><svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M5 5.27368C5 3.56682 6.82609 2.48151 8.32538 3.2973L20.687 10.0235C22.2531 10.8756 22.2531 13.124 20.687 13.9762L8.32538 20.7024C6.82609 21.5181 5 20.4328 5 18.726V5.27368Z"/></svg></div>
      <div class="tr-eq"><span class="eq-bar"></span><span class="eq-bar"></span><span class="eq-bar"></span></div>
      <div class="tr-title-wrap">${coverHtml}<button type="button" class="tr-title tr-play-track"><span class="tr-track-name">${title}</span></button>${likeHtml}</div>
      <div class="tr-artist">${artist}</div>
      <div class="tr-album">${album}</div>
      <div class="tr-dur">${dur}</div>
      ${menuHtml}`;
  }
  div.innerHTML = inner;
  marcarExplicita(div, track);
  marcarTipoYoutube(div, track);

  div.addEventListener('click', () => playTracklist(tracks, index));
  const obtenerContexto = () => ({
    pista: track,
    reproducir: () => playTracklist(tracks, index),
    quitarDeLista: opts?.onRemove ? () => opts.onRemove(track, index) : null,
  });
  const menu = div.querySelector('.tr-menu');
  enlazarMenuContextual(div, menu, obtenerContexto);
  menu.addEventListener('click', evento => {
    evento.stopPropagation();
    const caja = menu.getBoundingClientRect();
    showCtx(caja.left, caja.bottom, menu, obtenerContexto());
  });
  div.querySelector('.tr-like').addEventListener('click', e => {
    e.stopPropagation();
    toggleFavorite(track.path, e.currentTarget);
  });


  if (opts?.onReorder) {
    div.draggable = true;
    div.addEventListener('dragstart', e => {
      e.dataTransfer.setData('text/plain', String(index));
      e.dataTransfer.effectAllowed = 'move';
      div.classList.add('dragging');
    });
    div.addEventListener('dragend', () => div.classList.remove('dragging'));
    // La línea de destino va arriba o abajo según en qué mitad de la fila esté
    // el cursor: dice dónde va a caer, no sólo sobre qué fila está.
    div.addEventListener('dragover', e => {
      e.preventDefault();
      const r = div.getBoundingClientRect();
      const after = e.clientY > r.top + r.height / 2;
      div.classList.add('drag-over');
      div.classList.toggle('drop-after', after);
      div.classList.toggle('drop-before', !after);
    });
    div.addEventListener('dragleave', () => div.classList.remove('drag-over', 'drop-before', 'drop-after'));
    div.addEventListener('drop', e => {
      e.preventDefault();
      div.classList.remove('drag-over', 'drop-before', 'drop-after');
      const fromIndex = Number(e.dataTransfer.getData('text/plain'));
      if (!Number.isNaN(fromIndex) && fromIndex !== index) opts.onReorder(fromIndex, index);
    });
  }

  return div;
}

function highlightRows() {
  const cur = state.queue[state.current_index];
  document.querySelectorAll('.tr').forEach(r => {
    const playing = !!(cur && r.dataset.path === cur.path);
    r.classList.toggle('playing', playing);
  });
}

// ── Ordenación por columna ─────────────────────────────────────────────────
// Cada vista con tabla guarda su propio criterio; click en la cabecera
// alterna asc/desc, y un segundo click sobre otra columna empieza en asc.
const sortState = {
  // `scan_folder` (Rust) ya devuelve la biblioteca ordenada por título
  // ascendente, así que se declara ese estado en vez de fingir "sin orden":
  // si no, el primer click en "Título" volvía a ordenar ascendente y no
  // cambiaba nada visible, dando la sensación de que no funcionaba.
  songs: { key: 'title', dir: 'asc' },
  playlist: { key: null, dir: 'asc' },
  favorites: { key: null, dir: 'asc' },
  album: { key: null, dir: 'asc' },
  artist: { key: null, dir: 'asc' },
};

function sortTracks(tracks, view) {
  const st = sortState[view];
  if (!st || !st.key) return tracks;
  const mult = st.dir === 'desc' ? -1 : 1;
  return [...tracks].sort((a, b) => {
    if (st.key === 'duration') {
      return ((a.duration || 0) - (b.duration || 0)) * mult;
    }
    const av = (a[st.key] || '').toString();
    const bv = (b[st.key] || '').toString();
    return av.localeCompare(bv, undefined, { numeric: true, sensitivity: 'base' }) * mult;
  });
}

// Marca visualmente la columna activa con su flecha de dirección.
function paintSortHead(headEl, view) {
  if (!headEl) return;
  const st = sortState[view];
  headEl.querySelectorAll('[data-sort]').forEach(th => {
    const active = st.key === th.dataset.sort;
    th.classList.toggle('sorted', active);
    th.classList.toggle('desc', active && st.dir === 'desc');
    th.setAttribute('aria-sort', active ? (st.dir === 'desc' ? 'descending' : 'ascending') : 'none');
  });
}

function wireSortHead(headId, view, rerender) {
  const headEl = $(headId);
  if (!headEl) return;
  headEl.querySelectorAll('[data-sort]').forEach(th => {
    th.classList.add('sortable');
    th.tabIndex = 0;
    th.setAttribute('role', 'button');
    const activar = () => {
      const st = sortState[view];
      const key = th.dataset.sort;
      if (st.key === key) st.dir = st.dir === 'asc' ? 'desc' : 'asc';
      else { st.key = key; st.dir = 'asc'; }
      paintSortHead(headEl, view);
      rerender();
    };
    th.addEventListener('click', activar);
    th.addEventListener('keydown', e => {
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); activar(); }
    });
  });
  // Refleja el criterio inicial ya al arrancar (p.ej. Canciones viene
  // ordenado por título), para que la cabecera no mienta y siempre haya
  // una señal visible de por qué la lista está en ese orden.
  paintSortHead(headEl, view);
}

// ── Songs view ─────────────────────────────────────────────────────────────
// Render por lotes: con bibliotecas grandes construir miles de filas de golpe
// congela la UI. Pinta 250, cede el hilo y sigue; una búsqueda nueva cancela
// el lote pendiente (token de generación).
// ── Duplicados ─────────────────────────────────────────────────────────────
// Lo que YouTube añade al título y no forma parte de la canción.
const EXTRA_TITULO = /\s*[([][^)\]]*\b(official|oficial|video|vídeo|audio|lyrics?|letra|visualizer|mv|hd|4k)\b[^)\]]*[)\]]/gi;

// Mismo título y mismo artista principal: «A, B» y «A feat. B» son la misma
// canción, pero no se compara el álbum porque lo bajado de YouTube no lo trae.
function claveDuplicado(pista) {
  const titulo = plegar((pista.title || '').replace(EXTRA_TITULO, '')).replace(/\s+/g, ' ').trim();
  const artista = plegar((pista.artist || '').split(/,|&| feat\.?| ft\.?| x /i)[0]).trim();
  return titulo && `${titulo}\u0001${artista}`;
}

// Grupos de dos o más. Dentro de un mismo nombre se separa por duración: más
// de 3 s de diferencia suele ser otra versión (en directo, remix sin marcar,
// vídeo con intro) y no una copia.
function gruposDuplicados() {
  const porClave = new Map();
  for (const pista of library) {
    const clave = claveDuplicado(pista);
    if (!clave) continue;
    if (!porClave.has(clave)) porClave.set(clave, []);
    porClave.get(clave).push(pista);
  }
  const grupos = [];
  for (const pistas of porClave.values()) {
    if (pistas.length < 2) continue;
    pistas.sort((a, b) => (a.duration || 0) - (b.duration || 0));
    let grupo = [pistas[0]];
    for (const pista of pistas.slice(1)) {
      if (Math.abs((pista.duration || 0) - (grupo.at(-1).duration || 0)) <= 3) {
        grupo.push(pista);
        continue;
      }
      if (grupo.length > 1) grupos.push(grupo);
      grupo = [pista];
    }
    if (grupo.length > 1) grupos.push(grupo);
  }
  return grupos.sort((a, b) => (a[0].title || '').localeCompare(b[0].title || ''));
}

// Lo que distingue dos copias iguales en la lista: carpeta y formato.
function origenPista(pista) {
  const partes = pista.path.split(/[/\\]/);
  const formato = (partes.at(-1).split('.').pop() || '').toUpperCase();
  const carpeta = /[/\\]bookos-player[/\\]youtube[/\\]/i.test(pista.path) ? 'YouTube' : partes.at(-2) || '';
  return [carpeta, formato].filter(Boolean).join(' · ');
}

function pintarDuplicados() {
  const grupos = gruposDuplicados();
  const copias = grupos.reduce((suma, grupo) => suma + grupo.length, 0);
  $('duplicatesHelp').textContent = grupos.length ? T.duplicatesFound(copias, grupos.length) : T.duplicatesNone;
  $('duplicatesBtn').disabled = !grupos.length;
}

$('duplicatesBtn').addEventListener('click', () => {
  smartFilter = 'smartDuplicates';
  smartOrdenRanking = true;
  searchQuery = '';
  $('searchInput').value = '';
  showView('songs');
});

let _songsRenderGen = 0;
function renderSongs() {
  const tbl = $('trackTable');
  const empty = $('emptyState');
  tbl.innerHTML = '';
  const gen = ++_songsRenderGen;

  const esDuplicados = smartFilter === 'smartDuplicates';
  const grupos = esDuplicados ? gruposDuplicados() : [];
  const origen = smartFilter === 'smartTopMonth' ? rutasMasEscuchadas('mes')
    : esDuplicados ? grupos.flat()
      : library;
  // Primera pista de cada grupo, para marcar dónde empieza.
  const inicioGrupo = new Set(grupos.slice(1).map(grupo => grupo[0].path));
  $('songsHead').querySelector('.th-album').textContent = esDuplicados ? T.duplicatesWhere : T.album;

  // Cada palabra puede estar en cualquier campo: "queen bohemian" encuentra
  // la canción aunque cada palabra venga de un campo distinto.
  const palabras = searchQuery.split(/\s+/).filter(Boolean);
  let searched = palabras.length
    ? origen.filter(t => {
      const texto = plegar([t.title, t.artist, t.album].join(' '));
      return palabras.every(p => texto.includes(p));
    })
    : origen;
  if (smartFilter === 'smartRecent') {
    const desde = Date.now() - 7 * 24 * 60 * 60_000;
    searched = searched.filter(pista => state.added_at[pista.path] >= desde);
  } else if (smartFilter === 'smartUnplayed') {
    searched = searched.filter(pista => !state.played_at[pista.path]);
  }
  const esListaStats = smartFilter === 'smartTopMonth';
  $('emptyTitle').textContent = smartFilter || searchQuery ? T.noResults : T.emptyTitle;
  // Sin resultados también se explica qué hacer: un «Sin resultados» suelto
  // parecía un fallo de la biblioteca.
  $('emptySub').textContent = esDuplicados && !searchQuery
    ? T.duplicatesNone
    : esListaStats && !searchQuery
    ? T.smartTopEmptyHelp
    : smartFilter || searchQuery
      ? T.noResultsHelp
      : T.emptySub;
  $('emptyAddBtn').hidden = !!(smartFilter || searchQuery);
  // Los duplicados conservan su orden por grupos hasta que se ordena por
  // otra columna, igual que el ranking de las más escuchadas.
  const filtered = cancionesVisibles = (esListaStats || esDuplicados) && smartOrdenRanking
    ? searched
    : sortTracks(searched, 'songs');

  if (!filtered.length) { empty.classList.add('show'); tbl.style.display = 'none'; return; }
  empty.classList.remove('show'); tbl.style.display = '';

  const CHUNK = 250;
  let i = 0;
  function renderChunk() {
    if (gen !== _songsRenderGen) return;            // llegó un render más nuevo
    const frag = document.createDocumentFragment();
    const end = Math.min(i + CHUNK, filtered.length);
    for (; i < end; i++) {
      const fila = makeRow(filtered[i], i, filtered);
      if (esDuplicados) {
        fila.querySelector('.tr-album').textContent = origenPista(filtered[i]);
        fila.classList.toggle('dup-inicio', smartOrdenRanking && inicioGrupo.has(filtered[i].path));
      }
      frag.appendChild(fila);
    }
    tbl.appendChild(frag);
    if (i < filtered.length) requestAnimationFrame(renderChunk);
    else highlightRows();
  }
  renderChunk();
}

// ── Albums view ────────────────────────────────────────────────────────────
function renderAlbums() {
  const grid = $('albumGrid'); grid.innerHTML = '';
  const empty = $('albumsEmpty');
  const albums = {};
  library.forEach(t => {
    const key = (t.album || '—') + '|||' + (t.album_artist || t.artist || '—');
    // Sin etiqueta de álbum (casi todo lo bajado de YouTube) la ficha decía
    // "—": se titula con el artista y el subtítulo explica que son sueltas.
    if (!albums[key]) {
      const artista = t.album_artist || t.artist || '—';
      albums[key] = t.album
        ? { name: t.album, artist: artista, cover: '', tracks: [] }
        : { name: artista, artist: T.noAlbum, sinAlbum: true, cover: '', tracks: [] };
    }
    albums[key].cover ||= portadaPista(t);
    albums[key].tracks.push(t);
  });
  const lista = Object.values(albums).sort((a, b) => !!a.sinAlbum - !!b.sinAlbum || a.name.localeCompare(b.name));
  if (!lista.length) { empty.classList.add('show'); grid.style.display = 'none'; return; }
  empty.classList.remove('show'); grid.style.display = '';
  lista.forEach(alb => {
    const card = document.createElement('button');
    card.type = 'button';
    card.className = 'album-card';
    card.innerHTML = (alb.cover ? `<img src="${esc(alb.cover)}" loading="lazy" alt="">` : `<span class="album-card-ph"><svg width="40" height="40" viewBox="0 0 24 24" fill="currentColor"><path d="M19.6977 2.14829C19.8879 2.28981 20 2.51293 20 2.75001V16.25C20 16.2767 19.9986 16.303 19.9959 16.329C19.9986 16.3856 20 16.4427 20 16.5C20 18.433 18.433 20 16.5 20C14.567 20 13 18.433 13 16.5C13 14.567 14.567 13 16.5 13C17.2436 13 17.9331 13.2319 18.5 13.6273V7.75803L10 10.308V18.25C10 18.2766 9.99861 18.303 9.99589 18.3289C9.99862 18.3856 10 18.4426 10 18.5C10 20.433 8.433 22 6.5 22C4.567 22 3 20.433 3 18.5C3 16.567 4.567 15 6.5 15C7.24362 15 7.93308 15.2319 8.5 15.6273V5.75001C8.5 5.4188 8.71725 5.12681 9.03449 5.03164L19.0345 2.03164C19.2616 1.96351 19.5075 2.00677 19.6977 2.14829ZM10 8.74198L18.5 6.19198V3.75803L10 6.30803V8.74198ZM6.5 16.5C5.39543 16.5 4.5 17.3954 4.5 18.5C4.5 19.6046 5.39543 20.5 6.5 20.5C7.60457 20.5 8.5 19.6046 8.5 18.5C8.5 17.3954 7.60457 16.5 6.5 16.5ZM14.5 16.5C14.5 17.6046 15.3954 18.5 16.5 18.5C17.6046 18.5 18.5 17.6046 18.5 16.5C18.5 15.3954 17.6046 14.5 16.5 14.5C15.3954 14.5 14.5 15.3954 14.5 16.5Z"/></svg></span>`)
      + `<span class="album-card-info"><span class="album-card-name">${esc(alb.name)}</span><span class="album-card-artist">${esc(alb.artist)}</span></span>`;
    card.addEventListener('click', async evento => {
      await showAlbumDetail(alb);
      if (evento.detail === 0 && $('view-album-detail').classList.contains('active')) {
        $('adTitle').focus({ preventScroll: true });
      }
    });
    grid.appendChild(card);
  });
}

let currentAlbum = null;
let adRenderedKey = null;
async function showAlbumDetail(alb) {
  registrarNavegacion({ tipo: 'album', alb });
  currentAlbum = alb;
  $('adType').textContent = T.albumType;
  $('adTitle').textContent = alb.name;
  $('adMeta').textContent = `${alb.artist} · ${T.songs_count(alb.tracks.length)}`;
  mostrarPortada($('adArt'), $('adArtPh'), alb.cover);
  const cabecera = document.querySelector('.album-detail-header');
  // El degradado lo pinta winui.css con este color: así se adapta al tema.
  cabecera.style.removeProperty('--ad-tinte');
  if (alb.cover && !alb.cover.startsWith('https://')) {
    const color = await extractColor(alb.cover);
    if (currentAlbum !== alb) return;
    if (color) cabecera.style.setProperty('--ad-tinte', color.rgb);
  }
  const tbl = $('adTrackTable'); tbl.innerHTML = '';
  // Sin criterio elegido, el orden natural de un álbum es su nº de pista.
  const sorted = sortState.album.key
    ? sortTracks(alb.tracks, 'album')
    : [...alb.tracks].sort((a, b) => (a.track_number || 999) - (b.track_number || 999));
  // Igual que en las listas: sólo se escalona al entrar en otro álbum, no al
  // reordenar por columna.
  const fresh = adRenderedKey !== alb.name + '|' + alb.artist;
  adRenderedKey = alb.name + '|' + alb.artist;
  sorted.forEach((t, i) => tbl.appendChild(maybeStagger(fresh, makeRow(t, i, sorted, '3col-artist'), i)));
  $('adPlayBtn').onclick = () => playTracklist(sorted, 0);
  $('adShuffleBtn').onclick = () => {
    state.shuffle = true; syncShuffleRepeatUI();
    playTracklist(sorted, 0);
  };
  showDetailView('album-detail');
  highlightRows();
}

// ── Artists view ───────────────────────────────────────────────────────────
function renderArtists() {
  observarFotosArtistas.disconnect();
  const grid = $('artistGrid'); grid.innerHTML = '';
  const empty = $('artistsEmpty');
  const artists = {};
  library.forEach(t => {
    const key = t.artist || '—';
    if (!artists[key]) artists[key] = { name: key, count: 0, tracks: [] };
    artists[key].count++;
    artists[key].tracks.push(t);
  });
  const lista = Object.values(artists).sort((a, b) => a.name.localeCompare(b.name));
  if (!lista.length) { empty.classList.add('show'); grid.style.display = 'none'; return; }
  empty.classList.remove('show'); grid.style.display = '';
  lista.forEach(art => {
    const card = document.createElement('button');
    card.type = 'button';
    card.className = 'artist-card';
    card.innerHTML = `<span class="artist-card-avatar" aria-hidden="true">${esc((art.name[0] || '?').toUpperCase())}</span><span class="artist-card-name">${esc(art.name)}</span><span class="artist-card-count">${T.songs_count(art.count)}</span>`;
    const avatar = card.querySelector('.artist-card-avatar');
    avatar.dataset.artista = art.name;
    if (state.online_artist_art) observarFotosArtistas.observe(avatar);
    card.addEventListener('click', async evento => {
      await showArtistDetail(art);
      if (evento.detail === 0 && $('view-artist-detail').classList.contains('active')) {
        $('artDetailName').focus({ preventScroll: true });
      }
    });
    grid.appendChild(card);
  });
}

let currentArtist = null;
let artRenderedKey = null;
async function showArtistDetail(art) {
  registrarNavegacion({ tipo: 'artista', art });
  currentArtist = art;
  $('artDetailName').textContent = art.name;
  $('artDetailMeta').textContent = T.songs_count(art.tracks.length);
  const avatar = $('artAvatarLg');
  avatar.textContent = (art.name[0] || '?').toUpperCase();
  avatar.dataset.artista = art.name;
  pintarFotoArtista(avatar, art.name);
  const tbl = $('artTrackTable'); tbl.innerHTML = '';
  const artTracks = sortTracks(art.tracks, 'artist');
  const fresh = artRenderedKey !== art.name;
  artRenderedKey = art.name;
  artTracks.forEach((t, i) => tbl.appendChild(maybeStagger(fresh, makeRow(t, i, artTracks, '3col'), i)));
  $('artPlayBtn').onclick = () => playTracklist(art.tracks, 0);
  showDetailView('artist-detail');
  highlightRows();
}

// ── Favorites view ─────────────────────────────────────────────────────────
function renderFavorites() {
  const tbl = $('favTrackTable'); const empty = $('favEmpty');
  tbl.innerHTML = '';
  const tracks = sortTracks([...library, ...Object.values(state.favoritas_youtube)].filter(t => isFavorite(t.path)), 'favorites');
  if (!tracks.length) { empty.classList.add('show'); tbl.style.display = 'none'; return; }
  empty.classList.remove('show'); tbl.style.display = '';
  tracks.forEach((t, i) => tbl.appendChild(makeRow(t, i, tracks)));
  highlightRows();
}

// ── Home view ──────────────────────────────────────────────────────────────
function renderHome() {
  const cur = state.current_index >= 0 ? state.queue[state.current_index] : null;
  const last = state.history[0];
  // El historial guardado ya no lleva carátula: se toma la de la biblioteca.
  const resumeTrack = cur || (last && (library.find(t => t.path === last.path) || last)) || null;
  const card = $('resumeCard');
  if (resumeTrack) {
    card.style.display = '';
    $('resumeTitle').textContent = resumeTrack.title || resumeTrack.path.split(/[/\\]/).pop();
    $('resumeArtist').textContent = resumeTrack.artist || '—';
    const portada = portadaPista(resumeTrack);
    mostrarPortada($('resumeArtImg'), $('resumeArtPh'), portada);
    $('resumeFondo').hidden = !portada;
    if (portada) $('resumeFondo').src = portada;
  } else {
    card.style.display = 'none';
  }

  const semana = Date.now() - 7 * 24 * 60 * 60_000;
  $('smartRecentCount').textContent = T.songs_count(library.filter(pista => state.added_at[pista.path] >= semana).length);
  $('smartUnplayedCount').textContent = T.songs_count(library.filter(pista => !state.played_at[pista.path]).length);
  $('smartTopMonthCount').textContent = T.songs_count(rutasMasEscuchadas('mes').length);
  $('homeStatsCount').textContent = resumenEstadisticasMes();

  const tbl = $('historyTrackTable'); const empty = $('historyEmpty');
  tbl.innerHTML = '';
  if (!state.history.length) { empty.classList.add('show'); tbl.style.display = 'none'; return; }
  empty.classList.remove('show'); tbl.style.display = '';
  // Doce portadas llenan dos filas en una ventana de escritorio; las treinta
  // del historial empujaban todo lo demás fuera de la vista.
  const tracks = state.history.slice(0, 12).map(h => library.find(t => t.path === h.path) || h);
  tracks.forEach((t, i) => tbl.appendChild(makeRow(t, i, tracks, '3col-artist')));
  highlightRows();
}

$('resumePlayBtn').addEventListener('click', () => {
  const cur = state.current_index >= 0 ? state.queue[state.current_index] : null;
  if (cur) { reproducirCola(); return; }
  const t = state.history[0];
  if (!t) return;
  const full = library.find(x => x.path === t.path) || t;
  playTracklist([full], 0);
});

for (const [id, filtro] of [
  ['smartRecentBtn', 'smartRecent'],
  ['smartUnplayedBtn', 'smartUnplayed'],
  ['smartTopMonthBtn', 'smartTopMonth'],
]) {
  $(id).addEventListener('click', () => {
    smartFilter = filtro;
    smartOrdenRanking = filtro === 'smartTopMonth';
    searchQuery = '';
    $('searchInput').value = '';
    showView('songs');
  });
}
$('clearSmartBtn').addEventListener('click', () => {
  smartFilter = null;
  smartOrdenRanking = false;
  showView('songs');
});

$('homeStatsBtn').addEventListener('click', () => showView('stats'));

// ── Playlists ──────────────────────────────────────────────────────────────
const iconoLista = `<svg width="20" height="20" aria-hidden="true" viewBox="0 0 24 24" fill="currentColor"><path d="M7.75 9.25C8.30228 9.25 8.75 8.80228 8.75 8.25C8.75 7.69772 8.30228 7.25 7.75 7.25C7.19772 7.25 6.75 7.69772 6.75 8.25C6.75 8.80228 7.19772 9.25 7.75 9.25ZM11.25 7.5C10.8358 7.5 10.5 7.83579 10.5 8.25C10.5 8.66421 10.8358 9 11.25 9H16.75C17.1642 9 17.5 8.66421 17.5 8.25C17.5 7.83579 17.1642 7.5 16.75 7.5H11.25ZM11.2501 11.25C10.8358 11.25 10.5001 11.5858 10.5001 12C10.5001 12.4142 10.8358 12.75 11.2501 12.75H16.7499C17.1642 12.75 17.4999 12.4142 17.4999 12C17.4999 11.5858 17.1642 11.25 16.7499 11.25H11.2501ZM10.5001 15.75C10.5001 15.3358 10.8358 15 11.2501 15H16.7499C17.1642 15 17.4999 15.3358 17.4999 15.75C17.4999 16.1642 17.1642 16.5 16.7499 16.5H11.2501C10.8358 16.5 10.5001 16.1642 10.5001 15.75ZM8.75 12C8.75 12.5523 8.30228 13 7.75 13C7.19772 13 6.75 12.5523 6.75 12C6.75 11.4477 7.19772 11 7.75 11C8.30228 11 8.75 11.4477 8.75 12ZM7.75 16.75C8.30228 16.75 8.75 16.3023 8.75 15.75C8.75 15.1977 8.30228 14.75 7.75 14.75C7.19772 14.75 6.75 15.1977 6.75 15.75C6.75 16.3023 7.19772 16.75 7.75 16.75ZM6.25 3C4.45507 3 3 4.45507 3 6.25V17.75C3 19.5449 4.45507 21 6.25 21H17.75C19.5449 21 21 19.5449 21 17.75V6.25C21 4.45507 19.5449 3 17.75 3H6.25ZM4.5 6.25C4.5 5.2835 5.2835 4.5 6.25 4.5H17.75C18.7165 4.5 19.5 5.2835 19.5 6.25V17.75C19.5 18.7165 18.7165 19.5 17.75 19.5H6.25C5.2835 19.5 4.5 18.7165 4.5 17.75V6.25Z"/></svg>`;

function abrirLista(id) {
  if (activePlaylistId !== id) plFilterQuery = '';
  showPlaylistView(id);
  if (ventanaCompacta.matches) mostrarSidebar(false);
}

function renderListasBiblioteca() {
  const consulta = plegar($('libraryPlaylistSearch').value.trim());
  const listas = state.playlists.filter(lista => plegar(lista.name).includes(consulta));
  const rejilla = $('libraryPlaylistGrid');
  rejilla.replaceChildren();
  for (const lista of listas) {
    const ficha = document.createElement('div');
    ficha.className = 'library-playlist album-card';
    ficha.dataset.id = lista.id;
    const portada = portadaLista(lista);
    ficha.innerHTML = `
      <button class="library-playlist-open" type="button">
        ${portada ? `<img src="${esc(portada)}" alt="" loading="lazy" draggable="false">`
          : `<span class="album-card-ph">${iconoLista}</span>`}
        <span class="album-card-info">
          <span class="album-card-name">${esc(lista.name)}</span>
          <span class="album-card-artist">${esc(T.songs_count(lista.youtube?.entries.length ?? lista.tracks.length))}</span>
        </span>
      </button>
      <button class="library-playlist-menu" type="button" aria-label="${esc(T.playlistActions(lista.name))}" aria-controls="ctx">
        ${$('qpMenuIcon').innerHTML}
      </button>`;
    ficha.style.setProperty('--pl-grad', playlistGradient(lista));
    const abrir = ficha.querySelector('.library-playlist-open');
    const menu = ficha.querySelector('.library-playlist-menu');
    abrir.addEventListener('click', () => abrirLista(lista.id));
    enlazarMenuContextual(ficha, abrir, () => ({ lista }));
    menu.addEventListener('click', () => {
      const caja = menu.getBoundingClientRect();
      showCtx(caja.left, caja.bottom, menu, { lista });
    });
    rejilla.appendChild(ficha);
  }
  const vacio = $('libraryPlaylistEmpty');
  vacio.classList.toggle('show', !listas.length);
  rejilla.hidden = !listas.length;
  vacio.textContent = listas.length ? '' : consulta ? T.noResults : T.emptyPlaylists;
}

$('libraryPlaylistSearch').addEventListener('input', renderListasBiblioteca);

function updatePlaylistNav() {
  const nav = $('playlistNav'); nav.innerHTML = '';
  $('pinnedPlaylists').hidden = !state.playlists.some(pl => pl.pinned);
  state.playlists.forEach((pl, index) => {
    if (!pl.pinned) return;
    const btn = document.createElement('button');
    const activa = currentView === 'playlist' && activePlaylistId === pl.id;
    btn.className = 'sb-pl-item' + (activa ? ' active' : '');
    if (activa) btn.setAttribute('aria-current', 'page');
    btn.dataset.id = pl.id;
    // Con el panel plegado en carril solo queda la portada: el nombre, al señalar.
    btn.title = pl.name;
    btn.setAttribute('aria-label', pl.name);
    btn.style.setProperty('--pl-item-accent', playlistAccent(pl));
    const portada = portadaLista(pl);
    const iconHtml = portada
      ? `<img src="${esc(portada)}" alt="" loading="lazy">`
      : iconoLista;
    const dotHtml = playlistIsCustom(pl) ? '<span class="sb-pl-dot"></span>' : '';
    btn.innerHTML = `${iconHtml}<span class="sb-pl-name">${esc(pl.name)}</span>${dotHtml}`;
    btn.addEventListener('click', () => abrirLista(pl.id));
    enlazarMenuContextual(btn, btn, () => ({ lista: pl }));

    // Reordenar listas arrastrando en la barra lateral
    btn.draggable = true;
    btn.addEventListener('dragstart', e => {
      e.dataTransfer.setData('application/x-bookos-playlist', pl.id);
      e.dataTransfer.effectAllowed = 'move';
      btn.classList.add('dragging');
    });
    btn.addEventListener('dragend', () => btn.classList.remove('dragging'));
    btn.addEventListener('dragover', e => {
      if (!e.dataTransfer.types.includes('application/x-bookos-playlist')) return;
      e.preventDefault();
      const r = btn.getBoundingClientRect();
      const after = e.clientY > r.top + r.height / 2;
      btn.classList.add('drag-over');
      btn.classList.toggle('drop-after', after);
    });
    btn.addEventListener('dragleave', () => btn.classList.remove('drag-over', 'drop-after'));
    btn.addEventListener('drop', e => {
      e.preventDefault();
      btn.classList.remove('drag-over', 'drop-after');
      const id = e.dataTransfer.getData('application/x-bookos-playlist');
      const from = state.playlists.findIndex(lista => lista.pinned && lista.id === id);
      if (from < 0 || from === index) return;
      flip(nav, () => {
        const [moved] = state.playlists.splice(from, 1);
        state.playlists.splice(index, 0, moved);
        updatePlaylistNav();
      });
      saveState();
    });

    nav.appendChild(btn);
  });
  if (currentView === 'library') renderListasBiblioteca();
  if (currentView === 'playlist') {
    const activa = state.playlists.find(lista => lista.id === activePlaylistId);
    document.querySelector('[data-view="library"]').classList.toggle('active', !!activa && !activa.pinned);
  }
}

let plFilterQuery = '';
let plRenderedId = null;   // última lista escalonada, para no repetir la entrada
const vistaLista = $('view-playlist');
const cabeceraLista = vistaLista.querySelector('.pl-banner');

function ajustarCabeceraLista() {
  // La reserva del banner conserva el recorrido aunque se encoja su contenido.
  const alto = cabeceraLista.offsetHeight;
  const recorrido = alto - 60;
  if (recorrido <= 0) return;
  const progreso = Math.min(1, Math.max(0, vistaLista.scrollTop / recorrido));
  cabeceraLista.style.setProperty('--pl-collapse', progreso);
  cabeceraLista.classList.toggle('compacta', alto - progreso * recorrido <= 132);
}

vistaLista.addEventListener('scroll', ajustarCabeceraLista, { passive: true });
new ResizeObserver(ajustarCabeceraLista).observe(cabeceraLista);

// Nombre, portada y color de la lista, sin reconstruir la tabla. El editor la
// llama en cada cambio para que se vea en el momento sobre la cabecera real.
function applyPlaylistTheme(pl, actualizarNav = true) {
  const view = $('view-playlist');
  // Color de la lista: variables con ámbito en la vista. No se toca --dyn ni
  // --accent globales, que pertenecen al color extraído de la carátula que suena.
  view.style.setProperty('--pl-accent', playlistAccent(pl));
  view.style.setProperty('--pl-grad', playlistGradient(pl));
  view.classList.toggle('pl-custom', playlistIsCustom(pl));
  $('plViewTitle').textContent = pl.name;
  $('plDescription').textContent = pl.description || '';
  $('plDescription').hidden = !pl.description;
  mostrarPortada($('plCoverImg'), $('plCoverPh'), portadaLista(pl));
  if (actualizarNav) updatePlaylistNav();
}

function showPlaylistView(id) {
  const pl = state.playlists.find(p => p.id === id);
  if (!pl) return;
  const desplazamiento = currentView === 'playlist' && activePlaylistId === id ? vistaLista.scrollTop : 0;
  activePlaylistId = id;
  registrarNavegacion({ tipo: 'lista', id });
  if (currentView === 'settings') mostrarSidebar(sidebarAntesDeAjustes);
  currentView = 'playlist';
  applyPlaylistTheme(pl, false);
  const espejo = !!pl.youtube;
  $('plHeaderLabel').hidden = !espejo;
  $('plImportBtn').hidden = espejo;
  $('plExportBtn').hidden = espejo;
  $('plExportBtn').disabled = !pl.tracks.length;
  $('youtubeSyncBtn').hidden = !espejo;
  $('youtubeStatus').hidden = !espejo;
  $('deletePlBtn').hidden = !!pl.youtube?.account;
  $('deletePlBtn').textContent = espejo ? T.youtubeRemove : T.deletePlaylist;
  $('youtubeDownloadBtn').hidden = !espejo;
  if (espejo) pintarEstadoYoutube(pl);
  pintarEnlaceLocal(pl);
  $('plSearchInput').value = plFilterQuery;

  const porRuta = new Map(library.map(pista => [pista.path, pista]));
  const allTracks = espejo
    ? pl.youtube.entries.map(pista => porRuta.get(pista.path) || { ...pista, path: null })
    : pl.tracks.map(ruta => porRuta.get(ruta)).filter(Boolean);
  $('plCount').textContent = T.songs_count(allTracks.length);
  const q = plegar(plFilterQuery.trim());
  const tracks = q
    ? allTracks.filter(t => plegar([t.title, t.artist, t.album].join(' ')).includes(q))
    : allTracks;
  const reproducibles = tracks.map(pista => pista.path ? pista : pistaRemotaYoutube(pista, pl.youtube.account));
  const reproducir = aleatorio => {
    if (!tracks.length) return;
    if (aleatorio) { state.shuffle = true; syncShuffleRepeatUI(); }
    playTracklist(reproducibles, aleatorio ? Math.floor(Math.random() * tracks.length) : 0);
  };
  $('plPlayBtn').disabled = $('plShuffleBtn').disabled = !tracks.length;
  $('plPlayBtn').onclick = () => reproducir(false);
  $('plShuffleBtn').onclick = () => reproducir(true);

  const tbl = $('plTrackTable'); tbl.innerHTML = '';
  tbl.dataset.view = pl.view;
  tbl.dataset.density = pl.density;
  for (const [boton, activo] of [
    [$('plViewListBtn'), pl.view === 'list'],
    [$('plViewGridBtn'), pl.view === 'grid'],
    [$('plDensityBtn'), pl.density === 'compact'],
  ]) {
    boton.classList.toggle('active', activo);
    boton.setAttribute('aria-pressed', String(activo));
  }

  // showPlaylistView() se vuelve a llamar en cada mutación (quitar, reordenar,
  // filtrar, cambiar vista). El escalonado sólo tiene sentido al ENTRAR en una
  // lista distinta; si no, cada borrado haría parpadear la tabla entera.
  const fresh = plRenderedId !== id;
  plRenderedId = id;

  const empty = $('plEmpty');
  if (!tracks.length) {
    empty.classList.add('show'); tbl.style.display = 'none';
  } else {
    empty.classList.remove('show'); tbl.style.display = '';
    tracks.forEach((t, i) => {
      if (!t.path) {
        const fila = document.createElement('div');
        fila.className = 'tr tr-pending';
        fila.dataset.youtubeId = t.id;
        if (t.tipo_youtube) fila.dataset.tipoYoutube = t.tipo_youtube;
        const portada = miniaturaFila(t);
        fila.innerHTML = `<div class="tr-num">${i + 1}</div>
          <div class="tr-title-wrap">${portada}<div class="tr-title">${esc(t.title)}</div></div>
          <div class="tr-artist">${esc(t.artist || '—')}</div>
          <div class="tr-pending-state"><button class="btn-action" type="button">${T.youtubePlay}</button></div>
          <button class="tr-menu" type="button" aria-label="${T.ctxMore}">${$('qpMenuIcon').innerHTML}</button>`;
        marcarExplicita(fila, t);
        marcarTipoYoutube(fila, t);
        const boton = fila.querySelector('button');
        pintarDescargaPista(fila, descargasYoutube.get(t.id)?.avance);
        boton.addEventListener('click', () => playTracklist(reproducibles, i));
        const obtenerContexto = () => ({
          pista: t,
          pistaParaCola: reproducibles[i],
          reproducir: () => boton.click(),
          preparar: () => descargarPistaYoutube(t, pl.youtube.account),
        });
        const menu = fila.querySelector('.tr-menu');
        enlazarMenuContextual(fila, menu, obtenerContexto);
        menu.addEventListener('click', () => {
          const caja = menu.getBoundingClientRect();
          showCtx(caja.left, caja.bottom, menu, obtenerContexto());
        });
        tbl.appendChild(fila);
        return;
      }
      const fila = makeRow(t, i, reproducibles, '4col', espejo ? null : {
      onRemove: (track) => {
        pl.tracks = pl.tracks.filter(p => p !== track.path);
        if (pl.youtube_pendientes) pl.youtube_pendientes = pl.youtube_pendientes.filter(p => p !== track.path);
        showPlaylistView(id);
        saveState();
      },
      // Sin filtro activo: los índices visibles coinciden con los reales.
      onReorder: q ? null : (fromIdx, toIdx) => {
        const fromPath = tracks[fromIdx].path;
        const toPath = tracks[toIdx].path;
        const realFrom = pl.tracks.indexOf(fromPath);
        const realTo = pl.tracks.indexOf(toPath);
        if (realFrom === -1 || realTo === -1) return;
        // FLIP: la tabla se reconstruye entera, pero las filas se deslizan.
        flip(tbl, () => {
          pl.tracks.splice(realFrom, 1);
          pl.tracks.splice(realTo, 0, fromPath);
          showPlaylistView(id);
        });
        saveState();
      },
      });
      if (espejo) fila.querySelector('.tr-num').textContent = i + 1;
      tbl.appendChild(maybeStagger(fresh, fila, i));
    });
  }
  showDetailView('playlist');
  vistaLista.scrollTop = desplazamiento;
  ajustarCabeceraLista();
  document.querySelectorAll('.sb-pl-item').forEach(b => {
    const activa = b.dataset.id === id;
    b.classList.toggle('active', activa);
    if (activa) b.setAttribute('aria-current', 'page');
    else b.removeAttribute('aria-current');
  });
  marcarDestino(document.querySelector('[data-view="library"]'), !pl.pinned);
  highlightRows();
}

// ── Vista y densidad de la lista ───────────────────────────────────────────
function setPlaylistOption(patch) {
  const pl = state.playlists.find(p => p.id === activePlaylistId);
  if (!pl) return;
  Object.assign(pl, patch);
  // FLIP para que el cambio de disposición deslice en vez de saltar.
  flip($('plTrackTable'), () => showPlaylistView(pl.id));
  saveState();
}

$('plViewListBtn').addEventListener('click', () => setPlaylistOption({ view: 'list' }));
$('plViewGridBtn').addEventListener('click', () => setPlaylistOption({ view: 'grid' }));
$('plDensityBtn').addEventListener('click', () => {
  const pl = state.playlists.find(p => p.id === activePlaylistId);
  if (pl) setPlaylistOption({ density: pl.density === 'compact' ? 'normal' : 'compact' });
});

$('plSearchInput').addEventListener('input', e => {
  plFilterQuery = e.target.value;
  vistaLista.scrollTop = 0;
  if (activePlaylistId) showPlaylistView(activePlaylistId);
});

// Elegir una imagen del disco como portada. Devuelve el data URL o null.
async function pickCoverImage() {
  const path = await elegirRuta('open', {
    multiple: false, directory: false,
    filters: [{ name: 'Imagen', extensions: ['png', 'jpg', 'jpeg', 'webp', 'gif', 'bmp'] }],
  }).catch(() => null);
  if (!path) return null;
  return await invoke('read_image_as_data_url', { path }).catch(() => null);
}

async function buildPlaylistMosaic(pl) {
  const porRuta = new Map(library.map(pista => [pista.path, pista.cover]));
  let portadas = [...new Set(pl.tracks.map(ruta => porRuta.get(ruta)).filter(Boolean))].slice(0, 4);
  if (!portadas.length && pl.tracks.length) {
    const paths = [...new Set(pl.tracks)].slice(0, 12);
    const leidas = await invoke('read_covers', { paths }).catch(() => []);
    portadas = [...new Set(leidas.map(([, portada]) => portada).filter(Boolean))].slice(0, 4);
  }
  const imagenes = (await Promise.all(portadas.map(async portada => {
    const imagen = new Image();
    imagen.src = portada;
    try { await imagen.decode(); return imagen; }
    catch { return null; }
  }))).filter(Boolean);

  if (!imagenes.length) return null;
  if (imagenes.length === 1) return imagenes[0].src;
  const lienzo = document.createElement('canvas');
  const mitad = 200;
  lienzo.width = lienzo.height = mitad * 2;
  const dibujo = lienzo.getContext('2d');
  imagenes.forEach((imagen, i) => {
    const alta = imagenes.length === 2 || (imagenes.length === 3 && i === 0);
    const x = imagenes.length < 4 ? Number(i > 0) : i % 2;
    const y = imagenes.length === 3 ? Number(i === 2) : Math.floor(i / 2);
    const alto = alta ? mitad * 2 : mitad;
    const escala = Math.max(mitad / imagen.naturalWidth, alto / imagen.naturalHeight);
    const anchoFuente = mitad / escala, altoFuente = alto / escala;
    dibujo.drawImage(imagen, (imagen.naturalWidth - anchoFuente) / 2,
      (imagen.naturalHeight - altoFuente) / 2, anchoFuente, altoFuente, x * mitad, y * mitad, mitad, alto);
  });
  return lienzo.toDataURL('image/jpeg', .87);
}

$('plCover').addEventListener('click', () => {
  if (activePlaylistId) openPlaylistEditor(activePlaylistId);
});

$('plEditBtn').addEventListener('click', () => {
  if (activePlaylistId) openPlaylistEditor(activePlaylistId);
});

$('newPlaylistBtn').addEventListener('click', () => {
  openModal(T.modalNewPlaylist, '', name => {
    if (!name.trim()) return;
    state.playlists.push(normalizePlaylist({ id: uid(), name: name.trim() }));
    $('libraryPlaylistSearch').value = '';
    updatePlaylistNav(); saveState();
  });
});

// ── Selector de color ───────────────────────────────────────────────────────
// El de bookos-explorer (swatchRow/wireSwatches en explorer/src/main.js): los
// seis tonos fijos y un «+» que despliega superficie, tono y hex. Sustituye a
// <input type="color">, que en WebKitGTK abre el diálogo de GTK: otra ventana,
// con otro tema y sin la paleta.
const SWATCHES = ['#FFCC00', '#FF3B30', '#FF9500', '#34C759', '#007AFF', '#AF52DE'];
const icoFluent = cuerpo => `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">${cuerpo}</svg>`;
const ICO_CHECK = icoFluent('<path d="M4.53033 12.9697C4.23744 12.6768 3.76256 12.6768 3.46967 12.9697C3.17678 13.2626 3.17678 13.7374 3.46967 14.0303L7.96967 18.5303C8.26256 18.8232 8.73744 18.8232 9.03033 18.5303L20.0303 7.53033C20.3232 7.23744 20.3232 6.76256 20.0303 6.46967C19.7374 6.17678 19.2626 6.17678 18.9697 6.46967L8.5 16.9393L4.53033 12.9697Z"/>');
const ICO_PLUS = icoFluent('<path d="M12 3.25C12.4142 3.25 12.75 3.58579 12.75 4V11.25H20C20.4142 11.25 20.75 11.5858 20.75 12C20.75 12.4142 20.4142 12.75 20 12.75H12.75V20C12.75 20.4142 12.4142 20.75 12 20.75C11.5858 20.75 11.25 20.4142 11.25 20V12.75H4C3.58579 12.75 3.25 12.4142 3.25 12C3.25 11.5858 3.58579 11.25 4 11.25H11.25V4C11.25 3.58579 11.5858 3.25 12 3.25Z"/>');
const ICO_NONE = icoFluent('<path d="M12 2C17.5228 2 22 6.47715 22 12C22 17.5228 17.5228 22 12 22C6.47715 22 2 17.5228 2 12C2 6.47715 6.47715 2 12 2ZM18.5173 6.54309L6.54309 18.5173C8.01955 19.7549 9.92276 20.5 12 20.5C16.6944 20.5 20.5 16.6944 20.5 12C20.5 9.92276 19.7549 8.01955 18.5173 6.54309ZM12 3.5C7.30558 3.5 3.5 7.30558 3.5 12C3.5 14.0772 4.24513 15.9804 5.48268 17.4569L17.4569 5.48268C15.9804 4.24513 14.0772 3.5 12 3.5Z"/>');

function hsvHex(h, s, v) {
  const c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return '#' + [r, g, b].map(n => Math.round((n + m) * 255).toString(16).padStart(2, '0')).join('').toUpperCase();
}

function hexHsv(hex) {
  const [r, g, b] = [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16) / 255);
  const max = Math.max(r, g, b), d = max - Math.min(r, g, b);
  const h = !d ? 0 : max === r ? ((g - b) / d + 6) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return [h * 60, max ? d / max : 0, max];
}

// Pinta el selector dentro de `root`. `onPick` recibe el hex elegido, o cadena
// vacía al volver al color automático. Devuelve `set(hex)` para mostrar otro
// color sin avisar (al cambiar de qué parada del degradado se edita).
function colorPicker(root, onPick) {
  root.innerHTML = `<div class="swatches">
      <button type="button" class="sw sw-auto" data-color="" title="${T.colorAuto}">${ICO_NONE}</button>` +
    SWATCHES.map(hex => `<button type="button" class="sw" data-color="${hex}" style="--sw:${hex}">${ICO_CHECK}</button>`).join('') +
    `<button type="button" class="sw sw-add" title="${T.colorCustom}">${ICO_PLUS}${ICO_CHECK}</button>
    </div>
    <div class="custom-color" hidden>
      <div class="picker-surface"><i class="picker-dot"></i></div>
      <input class="picker-hue" type="range" min="0" max="360" value="210">
      <label>HEX</label><input class="hex-input" type="text" maxlength="7" spellcheck="false" placeholder="#RRGGBB">
    </div>`;
  const q = sel => root.querySelector(sel);
  const surface = q('.picker-surface'), dot = q('.picker-dot'), hue = q('.picker-hue');
  const hexIn = q('.hex-input'), custom = q('.custom-color'), add = q('.sw-add');
  let h = 210, s = .5, v = .8;

  // `desdeHex` es false cuando el cambio viene de arrastrar: sacar el tono de
  // vuelta de un gris o un negro da 0, y la superficie saltaría a rojo bajo
  // el puntero.
  const pinta = (hex, desdeHex) => {
    const libre = !!hex && !SWATCHES.includes(hex);
    root.querySelectorAll('.sw[data-color]').forEach(b => b.classList.toggle('on', b.dataset.color === hex));
    add.classList.toggle('on', libre);
    add.style.setProperty('--sw', libre ? hex : 'transparent');
    if (hex) {
      hexIn.value = hex;
      if (desdeHex) [h, s, v] = hexHsv(hex);
    }
    surface.style.background = `linear-gradient(to bottom,transparent,#000),linear-gradient(to right,#fff,hsl(${h} 100% 50%))`;
    hue.value = h;
    dot.style.left = s * 100 + '%';
    dot.style.top = (1 - v) * 100 + '%';
  };
  const elige = (hex, desdeHex = true) => { pinta(hex, desdeHex); onPick(hex); };

  q('.swatches').onclick = ev => {
    const b = ev.target.closest('.sw');
    if (!b) return;
    if (b === add) { custom.hidden = !custom.hidden; return; }
    // Un tono fijo no necesita el panel libre: abierto, el diálogo no cabe
    // en la ventana mínima (700 px) con el degradado activo.
    custom.hidden = true;
    elige(b.dataset.color);
  };
  hue.oninput = () => { h = Number(hue.value); elige(hsvHex(h, s, v), false); };
  const arrastra = ev => {
    const r = surface.getBoundingClientRect();
    s = Math.max(0, Math.min(1, (ev.clientX - r.left) / r.width));
    v = Math.max(0, Math.min(1, 1 - (ev.clientY - r.top) / r.height));
    elige(hsvHex(h, s, v), false);
  };
  surface.onpointerdown = ev => { surface.setPointerCapture(ev.pointerId); arrastra(ev); };
  surface.onpointermove = ev => { if (ev.buttons) arrastra(ev); };
  hexIn.oninput = () => {
    const hex = hexIn.value.trim().toUpperCase();
    if (/^#[0-9A-F]{6}$/.test(hex)) elige(hex);
  };

  return {
    set(hex) {
      const libre = !!hex && !SWATCHES.includes(hex);
      if (libre) custom.hidden = false;
      pinta(hex, true);
    },
  };
}

// ── Editor de lista ───────────────────────────────────────────────────────
let edicionPlaylist;

function openPlaylistEditor(id) {
  const lista = state.playlists.find(p => p.id === id);
  const dialogo = $('playlistEditor');
  if (!lista || dialogo.open) return;
  // El reproductor guarda su estado durante la escucha. La vista previa
  // trabaja en una copia para que ese guardado no confirme cambios sin querer.
  const edicion = { lista, borrador: { name: lista.name, description: lista.description || '', cover: lista.cover } };
  edicionPlaylist = edicion;
  const borrador = edicion.borrador;
  const nombre = $('playlistName');
  const descripcion = $('playlistDescription');
  const angulo = $('mfAngle');
  const interruptor = $('mfTwo');
  const paradas = $('mfParadas');
  const estadoPortada = $('playlistCoverStatus');
  const tono = {
    from: (lista.gradient?.from || lista.color || '').toUpperCase(),
    to: (lista.gradient?.to || lista.color || '').toUpperCase(),
  };
  let degradado = !!lista.gradient;
  let parada = 'from';
  let operacionPortada = 0;
  nombre.value = lista.name;
  descripcion.value = borrador.description;
  angulo.value = lista.gradient?.angle ?? 135;
  estadoPortada.hidden = true;
  $('mfMosaic').disabled = false;
  $('mfPickCover').disabled = false;
  $('playlistCoverColor').disabled = false;

  const previsualizar = () => {
    borrador.name = nombre.value.trim() || lista.name;
    borrador.description = descripcion.value.trim();
    borrador.color = tono.from || null;
    borrador.gradient = degradado && tono.from ? { ...tono, angle: Number(angulo.value) } : null;
    $('playlistPreview').style.setProperty('--preview-gradient', playlistGradient(borrador));
    $('playlistPreviewName').textContent = borrador.name;
    $('playlistPreviewDescription').textContent = borrador.description;
    $('playlistPreviewDescription').hidden = !borrador.description;
    const imagen = $('playlistPreviewImage');
    if (borrador.cover) imagen.src = borrador.cover;
    else imagen.removeAttribute('src');
    imagen.hidden = !borrador.cover;
    $('playlistPreviewPlaceholder').hidden = !!borrador.cover;
    $('playlistCoverColor').hidden = !borrador.cover;
    $('mfClearCover').disabled = !borrador.cover;
    interruptor.classList.toggle('on', degradado);
    interruptor.setAttribute('aria-checked', String(degradado));
    paradas.hidden = !degradado;
    $('mfAngleRow').hidden = !degradado;
    for (const boton of paradas.querySelectorAll('button')) {
      const activa = boton.dataset.parada === parada;
      boton.classList.toggle('on', activa);
      boton.setAttribute('aria-pressed', String(activa));
      boton.querySelector('i').style.backgroundColor = tono[boton.dataset.parada];
    }
    angulo.style.setProperty('--pct', (angulo.value / 360) * 100 + '%');
    $('mfAngleVal').textContent = angulo.value + '°';
  };
  const cambiarColor = hex => {
    if (!hex) {
      tono.from = tono.to = '';
      degradado = false;
      parada = 'from';
    } else {
      tono[parada] = hex;
      if (!degradado) tono.to = hex;
    }
    previsualizar();
  };
  const selector = colorPicker($('mfPicker'), cambiarColor);
  selector.set(tono.from);
  nombre.oninput = descripcion.oninput = angulo.oninput = previsualizar;
  paradas.onclick = evento => {
    const boton = evento.target.closest('button');
    if (!boton) return;
    parada = boton.dataset.parada;
    selector.set(tono[parada]);
    previsualizar();
  };
  interruptor.onclick = () => {
    degradado = !degradado;
    if (degradado && !tono.from) tono.from = tono.to = SWATCHES[4];
    parada = degradado ? 'to' : 'from';
    selector.set(tono[parada]);
    previsualizar();
  };

  function aplicarPortada(portada) {
    borrador.cover = portada;
    estadoPortada.hidden = true;
    previsualizar();
  }

  async function seleccionarPortada(boton, cargar, mensaje) {
    const operacion = ++operacionPortada;
    estadoPortada.hidden = true;
    boton.disabled = true;
    try {
      const portada = await cargar();
      if (!dialogo.open || edicionPlaylist !== edicion || operacion !== operacionPortada) return;
      if (portada) aplicarPortada(portada);
      else if (mensaje) {
        estadoPortada.textContent = mensaje;
        estadoPortada.hidden = false;
      }
    } finally {
      if (edicionPlaylist === edicion) boton.disabled = false;
    }
  }

  $('mfPickCover').onclick = () => seleccionarPortada($('mfPickCover'), pickCoverImage);
  $('mfMosaic').onclick = () => seleccionarPortada($('mfMosaic'), () => buildPlaylistMosaic(lista), T.noMosaicCovers);
  $('mfClearCover').onclick = () => { operacionPortada++; aplicarPortada(null); };
  $('playlistCoverColor').onclick = async evento => {
    const boton = evento.currentTarget;
    const portada = borrador.cover;
    boton.disabled = true;
    try {
      const color = await extractColor(portada);
      if (!dialogo.open || edicionPlaylist !== edicion || portada !== borrador.cover) return;
      estadoPortada.hidden = !!color;
      if (color) {
        cambiarColor(color.hex.toUpperCase());
        selector.set(tono[parada]);
      } else estadoPortada.textContent = T.noCoverColor;
    } finally {
      if (edicionPlaylist === edicion) boton.disabled = false;
    }
  };
  previsualizar();
  dialogo.showModal();
}

$('playlistEditorCancel').addEventListener('click', () => $('playlistEditor').close());
$('playlistEditor').addEventListener('close', evento => {
  if (!evento.currentTarget.open) edicionPlaylist = null;
});
$('playlistEditorForm').addEventListener('submit', evento => {
  evento.preventDefault();
  if (!edicionPlaylist) return;
  const { lista, borrador } = edicionPlaylist;
  Object.assign(lista, borrador);
  $('playlistEditor').close();
  updatePlaylistNav();
  if (currentView === 'playlist' && activePlaylistId === lista.id) applyPlaylistTheme(lista, false);
  saveState();
});

$('deletePlBtn').addEventListener('click', () => {
  if (!activePlaylistId) return;
  state.playlists = state.playlists.filter(p => p.id !== activePlaylistId);
  activePlaylistId = null;
  plFilterQuery = '';
  updatePlaylistNav();
  showView('library'); saveState();
});

// ── Playback ───────────────────────────────────────────────────────────────
function playTracklist(tracks, idx) {
  siguientesEnCola.clear();
  state.queue = [...tracks];
  state.current_index = idx;
  if (state.shuffle) shuffleFrom(idx);
  loadAndPlay(state.current_index);
  saveState();
}

function playIndex(idx) {
  if (idx < 0 || idx >= state.queue.length) return;
  state.current_index = idx;
  loadAndPlay(idx); saveState();
}

// Fundido corto al pausar y al reanudar: sin él, el corte seco suena a golpe
// en mitad de una nota. 200 ms quitan el chasquido sin que la pausa parezca
// lenta en responder.
const FUNDIDO_PAUSA_MS = 200;
let pausaConFundido = null;

function cancelarPausaConFundido() {
  clearTimeout(pausaConFundido);
  pausaConFundido = null;
}

function pausarReproduccion() {
  if (audio.paused || pausaConFundido) return;
  if (!state.fade_pause || crossfading) { audio.pause(); return; }
  const el = audio;
  rampVolume(el, el.volume, 0, FUNDIDO_PAUSA_MS);
  pausaConFundido = setTimeout(() => {
    pausaConFundido = null;
    cancelRamp(el);
    el.pause();
    // El nivel no se restaura aquí: con el elemento en pausa WebKitGTK no lo
    // aplica. Lo pone reproducirCola() al volver a sonar.
  }, FUNDIDO_PAUSA_MS);
}

function reproducirCola() {
  const nivel = () => playbackLevel(state.queue[state.current_index]);
  // Play durante el fundido de pausa: se deshace y vuelve a subir.
  if (pausaConFundido) {
    cancelarPausaConFundido();
    rampVolume(audio, audio.volume, nivel(), FUNDIDO_PAUSA_MS);
    return;
  }
  if (_loading || !audio.paused) return;
  if (playbackLoaded) {
    const conFundido = state.fade_pause && !crossfading;
    // El nivel se fija ya sonando: WebKitGTK no aplica el volumen que se pone
    // con el elemento en pausa (medido: tras una pausa con fundido el.volume
    // seguía en 0,03 y la reanudación sonaba casi muda). Esto también cubre
    // las pausas que dejan el volumen bajo, como la del temporizador. El 0
    // del fundido va justo después de play(), cuando el elemento ya no está
    // en pausa y sí lo aplica.
    const reproduccion = audio.play();
    if (conFundido) setLevel(audio, 0);
    reproduccion
      .then(() => {
        if (conFundido) rampVolume(audio, 0, nivel(), FUNDIDO_PAUSA_MS);
        else setLevel(audio, nivel());
      })
      .catch(error => {
        setLevel(audio, nivel());
        console.warn('No se pudo reanudar la reproducción', error);
      });
  } else if (state.queue.length) {
    playIndex(Math.max(0, state.current_index));
  }
}

function alternarReproduccion() {
  if (audio.paused || pausaConFundido) reproducirCola();
  else pausarReproduccion();
}

// Fija audio.src y espera a canplay/error. Devuelve true si quedó listo
// para reproducir, false si el navegador no pudo con esa fuente.
const cargasAudio = new WeakMap();
function trySrc(url, el = audio) {
  cargasAudio.get(el)?.();
  el.src = url;
  return new Promise(resolve => {
    const onOk = () => terminar(true);
    const onErr = () => terminar(false);
    const plazo = setTimeout(onErr, 18_000);
    function terminar(ok) {
      clearTimeout(plazo);
      cargasAudio.delete(el);
      el.removeEventListener('canplay', onOk);
      el.removeEventListener('error', onErr);
      resolve(ok);
    }
    cargasAudio.set(el, onErr);
    el.addEventListener('canplay', onOk, { once: true });
    el.addEventListener('error', onErr, { once: true });
    el.load();
  });
}

// ── Servidor HTTP Local para Audio ──────────────────────────────────────────
let localServerPort = 0;
invoke('get_server_port').then(p => { localServerPort = p || 0; }).catch(() => { });

async function getAudioSrc(path) {
  if (!localServerPort) {
    localServerPort = await invoke('get_server_port').catch(() => 0);
  }
  if (localServerPort) {
    return `http://127.0.0.1:${localServerPort}/stream?path=${encodeURIComponent(path)}`;
  }
  return convertFileSrc(path);
}

function fuentePista(pista, renovar = false) {
  if (!pista.youtubeRemota) return getAudioSrc(pista.path);
  const guardada = state.imported_tracks.find(t => t.youtube_id === pista.id);
  if (guardada) return getAudioSrc(guardada.path);
  return resolverAudioYoutube(pista.id, renovar);
}

// Lee el archivo entero y arma un Blob URL con el mime correcto — el
// respaldo de siempre cuando asset:// o HTTP no andan.
async function loadAsBlobUrl(path, el = audio) {
  if (el._blobUrl) { URL.revokeObjectURL(el._blobUrl); el._blobUrl = null; }
  const buf = await invoke('read_audio_bytes', { path });
  const blob = new Blob([buf], { type: mimeForPath(path) });
  const url = URL.createObjectURL(blob);
  el._blobUrl = url;
  return url;
}

// Si la fuente se corta A MITAD de la reproducción (archivos corruptos/red), reintenta con Blob
let _usingAsset = false;
let _fallbackTried = false;
// Token de generación: mismo patrón que `_songsRenderGen` en renderSongs().
// Cada llamada a loadAndPlay() se queda con un número; si llega otra (o el
// usuario cambia de pista), la vieja deja de tocar `audio.src`.
let _loadGen = 0;
// Mientras loadAndPlay() resuelve su propia cadena de fuentes, el listener de
// 'error' y el watchdog NO deben intervenir: si no, los dos caminos se pisan
// el `audio.src` a la vez. Con un mp3 pequeño casi no se solapan, pero con un
// FLAC de decenas de MB la lectura a Blob tarda y rompe la reproducción.
let _loading = false;
// Pistas seguidas que no se pudieron abrir. Corta el salto automático cuando
// toda la cola falla (una carpeta desmontada), en vez de recorrerla en bucle.
let fallosSeguidos = 0;

async function recuperarReproduccion() {
  if (_loading) return;
  const t = state.queue[state.current_index];
  if (!t) return;
  if (_fallbackTried) {
    if (t.youtubeRemota && playbackLoaded) {
      playbackLoaded = false;
      saltarPistaFallida(t, state.current_index, false);
    }
    return;
  }
  _fallbackTried = true;
  const myGen = _loadGen;
  const resumeAt = audio.currentTime;
  if (t.youtubeRemota) {
    await loadAndPlay(state.current_index, { posicion: resumeAt, reintentoYoutube: true });
    return;
  }
  try {
    const url = await loadAsBlobUrl(t.path);
    if (myGen !== _loadGen) return;   // llegó una carga más nueva
    _usingAsset = false;
    const ok = await trySrc(url);
    if (myGen !== _loadGen) return;
    if (ok) { audio.currentTime = resumeAt; await audio.play(); return; }
  } catch (err) {
    console.error('fallback playback failed:', err);
  }
  if (myGen === _loadGen) {
    mostrarAvisoCtx(`${T.trackFailed}: ${t.title || t.path.split(/[/\\]/).pop()}`);
  }
}
// Solo el elemento activo dispara la recuperación: el que se está apagando en
// un crossfade no debe reescribir la fuente de nada.
[audioA, audioB].forEach(el => el.addEventListener('error', () => {
  if (el !== audio) return;
  const e = el.error;
  console.error('audio error code', e && e.code, e && e.message);
  recuperarReproduccion();
}));

// Watchdog de stream colgado: si currentTime no avanza durante unos segundos mientras debería estar sonando
let _lastProgressTime = 0;
let _lastProgressAt = 0;
const STALL_TIMEOUT_MS = 6000;
const silenciosPorAudio = new WeakMap();

function prepararSilencios(pista, elemento) {
  if (!state.saltar_silencios || pista.youtubeRemota || !Number.isFinite(elemento.duration)) return;
  const fuente = elemento.src;
  invoke('detectar_silencios', { ruta: pista.path, duracion: elemento.duration }).then(bordes => {
    if (elemento.src !== fuente) return;
    silenciosPorAudio.set(elemento, { ...bordes, fuente });
    if (elemento === audio && !elemento.paused) saltarSilencios(elemento);
  }).catch(error => console.warn('No se pudieron analizar los silencios', error));
}

function saltarSilencios(elemento) {
  const bordes = silenciosPorAudio.get(elemento);
  if (!state.saltar_silencios || bordes?.fuente !== elemento.src || elemento.seeking) return;
  const posicion = elemento.currentTime;
  if (bordes.intro > posicion) elemento.currentTime = bordes.intro;
  else if (!state.crossfade && bordes.final_desde !== null && posicion >= bordes.final_desde) {
    elemento.currentTime = elemento.duration;
  }
}

[audioA, audioB].forEach(el => el.addEventListener('timeupdate', () => {
  if (el !== audio) return;
  if (!el.paused) saltarSilencios(el);
  _lastProgressTime = el.currentTime;
  _lastProgressAt = performance.now();
}));
setInterval(() => {
  if (_loading || audio.paused || (_fallbackTried && !state.queue[state.current_index]?.youtubeRemota)) return;
  if (!_lastProgressAt) return;
  const stuckFor = performance.now() - _lastProgressAt;
  if (stuckFor > STALL_TIMEOUT_MS && audio.currentTime === _lastProgressTime) {
    console.warn('El audio no avanza desde hace', Math.round(stuckFor / 1000), 's');
    recuperarReproduccion();
  }
}, 2000);

// ── Crossfade ──────────────────────────────────────────────────────────────
// state.crossfade son segundos; 0 = desactivado.
let crossfading = false;
const _ramps = new WeakMap();

// Rampa de volumen por rAF. No se usa una transición CSS porque .volume no es
// una propiedad de estilo, y un setInterval a 60 Hz gasta más de lo necesario.
function rampVolume(el, from, to, ms, curva = Math.sqrt) {
  cancelRamp(el);
  const t0 = performance.now();
  setLevel(el, from);
  const step = now => {
    const k = Math.min(1, (now - t0) / ms);
    const v = from + (to - from) * curva(k);
    setLevel(el, v);
    if (k < 1) _ramps.set(el, requestAnimationFrame(step));
    else _ramps.delete(el);
  };
  _ramps.set(el, requestAnimationFrame(step));
}

function cancelRamp(el) {
  const id = _ramps.get(el);
  if (id) { cancelAnimationFrame(id); _ramps.delete(el); }
}

// Aparca el elemento que se apaga: parar, soltar la fuente y devolver el
// volumen, para que la próxima vez que le toque el turno empiece limpio.
function parkAudio(el) {
  cargasAudio.get(el)?.();
  silenciosPorAudio.delete(el);
  cancelRamp(el);
  el.pause();
  el.removeAttribute('src');
  el.load();
  setLevel(el, state.volume);
  if (el._blobUrl) { URL.revokeObjectURL(el._blobUrl); el._blobUrl = null; }
}

function cancelCrossfade() {
  discardPreload();
  if (!crossfading) return;
  clearTimeout(finDeFundido);
  crossfading = false;
  parkAudio(idleAudio());
  cancelRamp(audio);
  setLevel(audio, state.volume);
}

function nextIndexForCrossfade() {
  if (state.repeat === 'one' || !state.queue.length) return -1;
  const n = state.current_index + 1;
  if (n < state.queue.length) return n;
  return state.repeat === 'all' ? 0 : -1;
}

// El crossfade NO alarga la reproducción: los N segundos se solapan. La pista
// entrante arranca N segundos antes de que acabe la saliente, así que el total
// se acorta en N, no se alarga.
//
// Para que el fundido dure exactamente N, la fuente tiene que estar lista ANTES
// de llegar al punto de solape. Cargarla al llegar (como se hacía) tenía dos
// fallos: el fundido salía más corto que lo pedido, y con un crossfade corto o
// un archivo grande la pista podía terminar durante la carga — entonces saltaba
// 'ended', el relevo normal cancelaba el fundido y sonaba un corte seco.
const PRELOAD_LEAD = 12;
let _preload = null;
let finDeFundido;

function discardPreload() {
  if (!_preload) return;
  const el = _preload.el;
  _preload = null;
  parkAudio(el);
}

async function preloadNext(idx) {
  let t = state.queue[idx];
  if (!t) return;
  const el = idleAudio();
  const mine = { idx, path: t.path, el, ready: false };
  _preload = mine;

  if (!t.title || !Object.hasOwn(t, 'replay_gain')) {
    t = await invoke('read_track_meta', { path: t.path }).catch(() => t);
    if (_preload !== mine) return;
    state.queue[idx] = t;
  }
  let ok = false;
  try {
    const url = await fuentePista(t);
    if (_preload !== mine) return;              // se descartó mientras cargaba
    ok = await trySrc(url, el);
    if (!ok && !t.youtubeRemota && _preload === mine) ok = await trySrc(convertFileSrc(t.path), el);
  } catch (err) {
    console.warn('No se pudo precargar la siguiente pista', err);
  }
  if (_preload !== mine) return;
  // Sin caída a Blob a propósito: leer un FLAC entero a memoria llegaría tarde
  // igualmente. Si la fuente falla, se deja el relevo normal sin fundido.
  if (!ok) { parkAudio(el); return; }
  setLevel(el, 0);
  prepararSilencios(t, el);
  mine.ready = true;
}

// Llamado desde 'timeupdate' del elemento activo (~4 veces por segundo).
function maybeCrossfade() {
  const secs = Number(state.crossfade) || 0;
  if (crossfading || _loading || temporizadorBloqueaFundido()) return;
  const dur = audio.duration;
  if (!dur || !isFinite(dur)) return;

  const n = nextIndexForCrossfade();
  if (n < 0) { discardPreload(); return; }
  const siguiente = state.queue[n];
  if (_preload && (_preload.idx !== n || _preload.path !== siguiente.path)) discardPreload();

  const left = dur - audio.currentTime;
  if ((secs || siguiente.youtubeRemota) && left <= secs + PRELOAD_LEAD && !_preload) preloadNext(n);

  if (!secs || left > secs || left < .25) return;
  if (!_preload || !_preload.ready) return;              // aún cargando: se reintenta al siguiente tick
  beginFade(n, Math.min(secs, left) * 1000);
}

// Síncrona a propósito: en el punto de solape ya no se puede esperar a nada.
async function beginFade(idx, ms) {
  const t = state.queue[idx];
  const preparada = _preload;
  const incoming = preparada.el;
  preparada.ready = false;
  try {
    await incoming.play();
  } catch (error) {
    if (_preload === preparada) parkAudio(incoming);
    console.warn('No se pudo iniciar el fundido', error);
    return;
  }
  if (_preload !== preparada) return;
  _preload = null;

  const outgoing = audio;
  ms = Math.max(1, Math.min(ms, (outgoing.duration - outgoing.currentTime) * 1000));
  crossfading = true;

  // Seno y coseno mantienen la suma de potencias durante el solape.
  rampVolume(outgoing, outgoing.volume, 0, ms, k => 1 - Math.cos(k * Math.PI / 2));
  rampVolume(incoming, 0, playbackLevel(t), ms, k => Math.sin(k * Math.PI / 2));

  // El relevo de "pista actual" es inmediato: la barra, el inmersivo, MPRIS y
  // la cola deben hablar ya de lo que se está oyendo entrar.
  audio = incoming;
  state.current_index = idx;
  playbackLoaded = true;
  historialRegistrado = true;
  state.playback_position = incoming.currentTime;
  updateNowPlaying(t);
  highlightRows();
  pushHistory(t);
  if (currentView === 'home') renderHome();
  renderQueuePanel();
  saveState();
  extractColor(t.cover || null).then(applyDyn);

  finDeFundido = setTimeout(() => {
    if (!crossfading) return;
    crossfading = false;
    parkAudio(outgoing);
    setLevel(audio, playbackLevel(state.queue[state.current_index]));
  }, ms + 60);
}

async function loadAndPlay(idx, { enPausa = false, posicion = 0, reintentoYoutube = false } = {}) {
  let t = state.queue[idx];
  if (!t) return;
  savedPlayback = undefined;
  const myGen = ++_loadGen;
  actualizarVideoInmersivo(t);
  playbackLoaded = false;
  historialRegistrado = false;
  state.playback_position = posicion;
  _loading = true;
  renderQueuePanel();
  const precargada = _preload?.ready && _preload.idx === idx && _preload.path === t.path ? _preload.el : null;
  if (precargada) _preload = null;
  // Un cambio de pista manual manda sobre cualquier fundido en curso.
  cancelCrossfade();
  cancelarPausaConFundido();
  audio.pause();
  if (precargada) {
    parkAudio(audio);
    audio = precargada;
  }
  if (!t.title || !Object.hasOwn(t, 'replay_gain')) {
    t = await invoke('read_track_meta', { path: t.path }).catch(() => t);
    if (myGen !== _loadGen) return;
    state.queue[state.current_index] = t;
  }
  setLevel(audio, playbackLevel(t));

  _fallbackTried = reintentoYoutube;
  _lastProgressAt = 0;
  _lastProgressTime = 0;
  let ok = false;
  try {
    // Cadena de fuentes, en orden de preferencia. Se corta en cuanto una
    // funciona, y se aborta entera si entretanto empezó otra carga.
    if (precargada) {
      ok = true;
    } else {
      const srcUrl = await fuentePista(t, reintentoYoutube);
      if (myGen !== _loadGen) return;
      ok = await trySrc(srcUrl);
    }
    if (!ok && !t.youtubeRemota && myGen === _loadGen) {
      ok = await trySrc(convertFileSrc(t.path));
    }
    if (!ok && !t.youtubeRemota && myGen === _loadGen) {
      const blobUrl = await loadAsBlobUrl(t.path);
      if (myGen !== _loadGen) return;
      ok = await trySrc(blobUrl);
    }
    if (myGen !== _loadGen) return;
    if (ok) {
      if (posicion > 0) audio.currentTime = Math.min(posicion, audio.duration || posicion);
      playbackLoaded = true;
      updateProgress();
      if (!precargada) prepararSilencios(t, audio);
      if (!enPausa) await audio.play();
      if (myGen === _loadGen) fallosSeguidos = 0;
    }
  } catch (err) {
    ok = false;
    if (myGen === _loadGen) playbackLoaded = false;
    console.error('No se pudo reproducir la pista', err);
  } finally {
    // Solo la carga vigente levanta el flag: si otra la reemplazó, ella manda.
    if (myGen === _loadGen) _loading = false;
  }
  if (myGen !== _loadGen) return;
  if (!ok) {
    // Antes solo quedaba en la consola: la app se callaba sin explicar nada.
    // Un archivo borrado llega aquí por el catch (falla la lectura a Blob).
    if (t.youtubeRemota && !reintentoYoutube && !enPausa) {
      await loadAndPlay(idx, { posicion, reintentoYoutube: true });
      return;
    }
    if (saltarPistaFallida(t, idx, enPausa)) return;
  }
  updateNowPlaying(t);
  highlightRows();
  if (currentView === 'home') renderHome();
  saveState();
  // Extract dominant color off the critical path (don't block playback start)
  extractColor(t.cover || null).then(color => { if (myGen === _loadGen) applyDyn(color); });
}

function saltarPistaFallida(pista, indice, enPausa) {
  mostrarAvisoCtx(`${T.trackFailed}: ${pista.title || pista.path.split(/[/\\]/).pop()}`);
  let siguiente = indice + 1;
  if (siguiente === state.queue.length && state.repeat === 'all') siguiente = 0;
  if (enPausa || ++fallosSeguidos >= Math.min(6, state.queue.length) || siguiente >= state.queue.length) return false;
  playIndex(siguiente);
  return true;
}

async function restaurarReproduccion() {
  if (!savedPlayback) return;
  const { queue, index, position, siguientes, remotas } = savedPlayback;
  savedPlayback = undefined;
  const porRuta = new Map([...library, ...remotas].map(pista => [pista.path, pista]));
  const pistas = queue.map(ruta => porRuta.get(ruta));
  state.queue = pistas.filter(Boolean);
  siguientesEnCola = new Set(siguientes.filter(i => i > index && pistas[i])
    .map(i => pistas.slice(0, i).filter(Boolean).length));
  if (!pistas[index]) {
    renderQueuePanel();
    return;
  }
  state.current_index = pistas.slice(0, index).filter(Boolean).length;
  await loadAndPlay(state.current_index, { enPausa: !state.autoplay_start, posicion: position });
}

let generacionCodec = 0;
let calidadActual;
let generacionSalida = 0;

function frecuenciaAudio(hz) {
  return hz ? `${(hz / 1000).toLocaleString(LANG)} kHz` : '';
}

function pintarDetallesAudio() {
  const calidad = calidadActual;
  const pista = state.queue[state.current_index];
  const portada = $('audioTrackCover');
  const imagen = pista && portadaPista(pista);
  portada.hidden = !imagen;
  portada.onerror = () => { portada.hidden = true; };
  if (imagen && portada.getAttribute('src') !== imagen) portada.src = imagen;
  if (!imagen) portada.removeAttribute('src');
  $('audioTrackName').textContent = $('immTitle').textContent;
  $('audioTrackArtist').textContent = $('immArtist').textContent;
  $('audioFormat').textContent = calidad?.codec || '—';
  $('audioLossless').hidden = !['FLAC', 'ALAC', 'PCM', 'PCM Float', 'WavPack', 'Monkey’s Audio'].includes(calidad?.codec);
  $('audioRate').textContent = frecuenciaAudio(calidad?.sample_rate) || '—';
  $('audioDepthRow').hidden = !calidad?.bit_depth;
  $('audioDepth').textContent = calidad?.bit_depth ? `${calidad.bit_depth} bit` : '';
  $('audioBitrateRow').hidden = !calidad?.bitrate;
  $('audioBitrate').textContent = calidad?.bitrate ? `${calidad.bitrate} kb/s` : '';
  const ganancia = gananciaReplay(pista);
  $('audioGain').textContent = !state.replay_gain ? T.off
    : ganancia ? `${ganancia.db.toLocaleString(LANG, { signDisplay: 'exceptZero', maximumFractionDigits: 2 })} dB` : T.audioNoGain;
  $('audioFade').textContent = state.crossfade ? `${state.crossfade} s` : T.off;
}

async function pintarSalidaAudio() {
  const generacion = ++generacionSalida;
  const nombre = $('audioOutputName');
  const nota = $('audioOutputNote');
  nombre.textContent = T.audioChecking;
  nota.hidden = true;
  $('audioBtCodec').hidden = true;
  const salida = await invoke('read_audio_output').catch(() => null);
  if (generacion !== generacionSalida || !$('audioDetails').open) return;
  nombre.textContent = salida?.nombre || T.audioOutputUnknown;
  if (!salida) return;
  $('audioBtCodec').textContent = salida.codec_bluetooth ? T.audioBtCodec(salida.codec_bluetooth) : '';
  $('audioBtCodec').hidden = !salida.codec_bluetooth;
  const puerto = salida.puerto && !salida.nombre.toLowerCase().includes(salida.puerto.toLowerCase()) ? salida.puerto : '';
  nota.textContent = [puerto, salida.predeterminada ? T.audioDefault : '', salida.ruta ? T.audioRoute(salida.ruta) : '']
    .filter(Boolean).join(' · ');
  nota.hidden = !nota.textContent;
}

$('immCodec').addEventListener('click', () => {
  const dialogo = $('audioDetails');
  if (dialogo.open) return;
  pintarDetallesAudio();
  dialogo.showModal();
  pintarSalidaAudio();
});
$('audioDetails').addEventListener('click', evento => {
  const dialogo = evento.currentTarget;
  if (evento.target !== dialogo) return;
  const caja = dialogo.getBoundingClientRect();
  if (evento.clientX < caja.left || evento.clientX > caja.right ||
      evento.clientY < caja.top || evento.clientY > caja.bottom) dialogo.close();
});

// La E va dentro del título, en línea con el texto: así se apoya en su línea
// base como una letra más. Centrada como caja aparte quedaba baja, porque la
// caja de línea incluye el hueco de los descendentes. El SVG no tiene texto,
// así que el textContent del título sigue limpio para quien lo copia.
const marcasTitulo = {
  pb: [$('pbTitle'), $('pbExplicit')],
  imm: [$('immTitle'), $('immExplicit')],
};
for (const [, marca] of Object.values(marcasTitulo)) marca.appendChild($('explicitoIcon').content.cloneNode(true));
function ponerTitulo(donde, texto, explicita) {
  const [titulo, marca] = marcasTitulo[donde];
  titulo.textContent = texto;
  marca.hidden = !explicita;
  marca.title = T.explicit;
  marca.setAttribute('aria-label', T.explicit);
  titulo.prepend(marca);
}

function refrescarTituloEnBarra(t) {
  const title = t.title || t.path.split(/[/\\]/).pop();
  const artist = t.artist || '—';
  // player bar
  ponerTitulo('pb', title, t.explicit);
  $('pbArtist').textContent = artist;
  // En ventanas estrechas el título se corta pronto: el completo, al señalar.
  $('pbTitle').title = title;
  $('pbArtist').title = artist;
  // immersive
  ponerTitulo('imm', title, t.explicit);
  $('immArtist').textContent = artist;
}

function updateNowPlaying(t) {
  actualizarVideoInmersivo(t);
  syncImmFavorite();
  refrescarTituloEnBarra(t);
  const portada = portadaPista(t);
  $('pbArt').classList.toggle('pb-art-video', t.tipo_youtube === 'video');
  mostrarPortada($('pbArtImg'), $('pbArtPh'), portada);
  const insignia = $('immCodec');
  const generacion = ++generacionCodec;
  calidadActual = null;
  insignia.hidden = false;
  $('immCodecName').textContent = T.audioDetails;
  $('immCodecSpec').textContent = '';
  $('immCodecSpec').hidden = true;
  if ($('audioDetails').open) {
    pintarDetallesAudio();
    pintarSalidaAudio();
  }
  invoke('read_audio_quality', { path: t.path }).then(calidadPista => {
    if (generacion !== generacionCodec || !calidadPista) return;
    calidadActual = calidadPista;
    if ($('audioDetails').open) pintarDetallesAudio();
    const { codec, sample_rate, bit_depth, bitrate } = calidadPista;
    if (!codec) return;
    const frecuencia = frecuenciaAudio(sample_rate);
    const sinPerdida = ['FLAC', 'ALAC', 'PCM', 'PCM Float', 'Monkey’s Audio'].includes(codec);
    const calidad = sinPerdida && bit_depth ? `${bit_depth} bit` : bitrate ? `${bitrate} kb/s` : '';
    const detalle = [calidad, frecuencia].filter(Boolean).join(' · ');
    $('immCodecName').textContent = codec;
    $('immCodecSpec').textContent = detalle;
    $('immCodecSpec').hidden = !detalle;
  }).catch(error => console.warn('No se pudo leer el códec', error));
  cargarLetra(t);
  cargarPortadaInmersiva(t);
}

const muestraPortada = document.createElement('canvas');
muestraPortada.width = muestraPortada.height = 96;
const pixelesPortada = muestraPortada.getContext('2d', { willReadFrequently: true });

function escalaSinFranjas(imagen) {
  const { naturalWidth: ancho, naturalHeight: alto } = imagen;
  const lado = muestraPortada.width;
  let datos;
  try {
    pixelesPortada.drawImage(imagen, 0, 0, lado, lado);
    datos = pixelesPortada.getImageData(0, 0, lado, lado).data;
  } catch {
    // Miniatura remota sin CORS: no se pueden leer los píxeles. Las «hq» de
    // YouTube (4:3) llevan siempre el 16:9 dentro, con franjas de 1/8.
    return (ancho === 640 && alto === 480) || (ancho === 480 && alto === 360) ? 4 / 3 : 1;
  }
  // Mismo umbral que el encuadre del vídeo: casi negra salvo 3 píxeles sueltos.
  const oscura = y => {
    let claros = 0;
    for (let x = 0; x < lado; x++) {
      const i = (y * lado + x) * 4;
      if (Math.max(datos[i], datos[i + 1], datos[i + 2]) > 24 && ++claros > 3) return false;
    }
    return true;
  };
  let arriba = 0, abajo = 0;
  while (arriba < 30 && oscura(arriba)) arriba++;
  while (abajo < 30 && oscura(lado - 1 - abajo)) abajo++;
  const borde = Math.min(arriba, abajo);
  // Franjas de un solo lado o de todo el alto son la propia imagen, no relleno.
  if (borde < 2 || borde === 30 || Math.abs(arriba - abajo) > 2) return 1;
  // object-fit: cover ya agranda las imágenes verticales; solo falta lo que
  // no cubre el contenido útil.
  return Math.max(1, lado / (lado - 2 * borde) / Math.max(1, alto / ancho));
}

let turnoPortadaInmersiva = 0;
const recuperacionesPortada = new Map();

async function cargarPortadaInmersiva(pista) {
  const turno = ++turnoPortadaInmersiva;
  const pintar = async portada => {
    if (turno !== turnoPortadaInmersiva) return;
    const imagen = $('immArt');
    // La portada es siempre cuadrada: las miniaturas de vídeo (16:9) se
    // recortan al centro en vez de ensanchar el marco. Muchas traen el 16:9
    // con franjas negras arriba y abajo (las «hq» de YouTube y también las
    // incrustadas al descargar), así que se miden en los píxeles y se amplía
    // lo justo para que el recorte caiga dentro de la imagen real.
    imagen.style.removeProperty('--franjas');
    mostrarPortada(imagen, $('immArtPh'), portada);
    if (portada) {
      imagen.decode().then(() => {
        if (turno !== turnoPortadaInmersiva || imagen.src !== portada) return;
        const escala = escalaSinFranjas(imagen);
        if (escala > 1) imagen.style.setProperty('--franjas', String(escala));
      }).catch(() => {});
    }
    // Una miniatura remota puede mostrarse aunque su servidor no permita leer
    // sus píxeles desde un canvas.
    const remota = /^https:\/\//.test(portada);
    const campo = portada && !remota ? await colorField(portada) : portada;
    if (turno === turnoPortadaInmersiva) setImmersiveBg(campo, remota);
  };

  await pintar(portadaPista(pista));
  if (turno !== turnoPortadaInmersiva) return;
  if (!$('immersive').classList.contains('active')) return;
  const [[, local] = []] = await invoke('read_covers', { paths: [pista.path] }).catch(() => []);
  if (turno !== turnoPortadaInmersiva) return;
  if (local) {
    await pintar(local);
    return;
  }

  if (!navigator.onLine || !/[/\\]bookos-player[/\\]youtube[/\\][\w-]{11}\.(?:m4a|opus)$/.test(pista.path)) return;
  if (!recuperacionesPortada.has(pista.path)) {
    const consulta = invoke('recuperar_portada_youtube', { path: pista.path, portada: pista.artwork ?? null })
      .catch(error => console.warn('No se pudo recuperar la carátula de YouTube', error))
      .finally(() => recuperacionesPortada.delete(pista.path));
    recuperacionesPortada.set(pista.path, consulta);
  }
  const recuperada = await recuperacionesPortada.get(pista.path);
  if (recuperada) await pintar(recuperada);
}

// Fondo de pantalla completa: la portada reducida a 6×6 píxeles, cada uno la
// media de su zona, que luego CSS estira a toda la ventana. Quedan campos de
// color suaves sin ninguna forma reconocible. Se probó con blur de CSS sobre la
// portada girando, y WebKit no aplica bien el filtro a capas animadas: en la
// app se leían las letras de la carátula. Esto no depende del filtro.
// Reducción en dos pasos (→48→6): de golpe, drawImage muestrea en vez de
// promediar y salen colores de píxeles sueltos.
async function colorField(src) {
  const img = new Image();
  img.src = src;
  try {
    await img.decode();
  } catch (err) {
    console.error('carátula ilegible:', err);
    return null;
  }
  const step = n => { const c = document.createElement('canvas'); c.width = c.height = n; return c; };
  const mid = step(48), out = step(6);
  mid.getContext('2d').drawImage(img, 0, 0, 48, 48);
  out.getContext('2d').drawImage(mid, 0, 0, 6, 6);
  return out.toDataURL('image/png');
}

// Dos capas alternándose: `background-image` no es interpolable, así que la
// transición anterior no animaba nada y el cambio de carátula era un corte.
// El crossfade se hace con opacity, que se compone en GPU.
let immBgFront = 0;
let immBgSrc = '';
function setImmersiveBg(src, remota) {
  const image = src ? `url(${JSON.stringify(src)})` : '';
  // Comparación contra el valor crudo: el navegador normaliza style.backgroundImage
  // (url('x') → url("x")), así que compararlo consigo mismo nunca coincidiría.
  if (image === immBgSrc) return;
  immBgSrc = image;
  const layers = [$('immBg'), $('immBg2')];
  const front = layers[immBgFront];
  const back = layers[1 - immBgFront];
  // Variable y no background-image: la pintan las dos copias giratorias de
  // dentro (::before/::after), no la capa.
  back.style.setProperty('--art', image || 'none');
  back.style.setProperty('--imm-blur', remota ? '32px' : '12px');
  back.classList.add('show');
  front.classList.remove('show');
  immBgFront = 1 - immBgFront;
}

function setPlayIcon(playing) {
  const animate = !kbActionRecent() && !reducedMotion();
  [$('playBtn'), $('immPlay')].forEach(btn => {
    btn.classList.toggle('is-playing', playing);
    btn.setAttribute('aria-label', playing ? T.pause : T.ctxPlay);
    btn.title = `${btn.getAttribute('aria-label')} (Ctrl+P)`;
    const shown = btn.querySelector(playing ? '.icon-pause' : '.icon-play');
    btn.querySelector('.icon-play').style.display = playing ? 'none' : 'block';
    btn.querySelector('.icon-pause').style.display = playing ? 'block' : 'none';
    shown.classList.remove('morphing');
    if (animate) requestAnimationFrame(() => shown.classList.add('morphing'));
  });
  document.querySelectorAll('.tr.playing').forEach(r => r.classList.toggle('paused', !playing));
}

function shuffleFrom(idx) {
  const first = state.queue[idx];
  const siguientes = state.queue.filter((_, i) => i > idx && siguientesEnCola.has(i));
  const rest = state.queue.filter((_, i) => i !== idx && !(i > idx && siguientesEnCola.has(i)));
  for (let i = rest.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1));[rest[i], rest[j]] = [rest[j], rest[i]]; }
  state.queue = first ? [first, ...siguientes, ...rest] : [...siguientes, ...rest];
  siguientesEnCola = new Set(siguientes.map((_, i) => i + Number(!!first)));
  state.current_index = first ? 0 : -1;
}

function bounceCtrl(btn, dir) {
  if (!btn || kbActionRecent() || reducedMotion()) return;
  const cls = 'bounce-' + dir;
  btn.classList.remove(cls);
  requestAnimationFrame(() => btn.classList.add(cls));
  btn.addEventListener('animationend', () => btn.classList.remove(cls), { once: true });
}

function playNext() {
  bounceCtrl($('nextBtn'), 'next'); bounceCtrl($('immNext'), 'next');
  if (!state.queue.length) return;
  let n = state.current_index + 1;
  if (n >= state.queue.length) {
    if (state.repeat === 'all') n = 0;
    else if (state.queue_end !== 'random' || !seguirConAleatorias()) return;
  }
  playIndex(n);
}

// Al acabarse la cola sigue con canciones de la biblioteca que no estaban en
// ella. Veinte de golpe: con una sola, la cola se recalculaba a cada canción
// y el panel de la cola no enseñaba lo que venía después.
function seguirConAleatorias() {
  const enCola = new Set(state.queue.map(pista => pista.path));
  const candidatas = library.filter(pista => !enCola.has(pista.path));
  if (!candidatas.length) return false;
  for (let i = candidatas.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [candidatas[i], candidatas[j]] = [candidatas[j], candidatas[i]];
  }
  state.queue.push(...candidatas.slice(0, 20));
  renderQueuePanel();
  return true;
}
function playPrev() {
  bounceCtrl($('prevBtn'), 'prev'); bounceCtrl($('immPrev'), 'prev');
  if (audio.currentTime > 3) { audio.currentTime = 0; return; }
  let p = state.current_index - 1;
  if (p < 0) p = state.repeat === 'all' ? state.queue.length - 1 : 0;
  playIndex(p);
}

// ── Audio events ───────────────────────────────────────────────────────────
let fotogramaProgreso = null;
function sincronizarAvanceProgreso() {
  if (fotogramaProgreso !== null) cancelAnimationFrame(fotogramaProgreso);
  fotogramaProgreso = null;
  if (document.hidden || audio.paused || audio.ended || audio.seeking || audio.readyState < 3) return;
  const pintar = () => {
    if (!arrastreProgreso) pintarAvanceProgreso(audio.currentTime);
    fotogramaProgreso = requestAnimationFrame(pintar);
  };
  fotogramaProgreso = requestAnimationFrame(pintar);
}
document.addEventListener('visibilitychange', sincronizarAvanceProgreso);

[audioA, audioB].forEach(el => {
  // timeupdate llega unas cuatro veces por segundo. Solo el relleno sigue
  // los fotogramas: letras, etiquetas y guardado conservan su ritmo anterior.
  for (const evento of ['playing', 'pause', 'ended', 'waiting', 'seeking', 'seeked']) {
    el.addEventListener(evento, () => { if (el === audio) sincronizarAvanceProgreso(); });
  }
  el.addEventListener('playing', () => {
    if (el !== audio) return;
    setPlayIcon(true);
    if (!historialRegistrado) {
      historialRegistrado = true;
      pushHistory(state.queue[state.current_index]);
    }
  });
  el.addEventListener('pause', () => { if (el === audio) { setPlayIcon(false); guardarPosicion(); } });
  el.addEventListener('seeked', () => { if (el === audio) guardarPosicion(); });
  // El elemento que se apaga en un crossfade también emite 'ended': si no se
  // filtrara, saltaría DOS pistas.
  el.addEventListener('ended', () => {
    if (el !== audio) return;
    if (pararAlTerminarPista()) return;
    // Repetir una solo aplica al terminar sola la pista; el botón Siguiente
    // sí salta a la siguiente (como en Spotify o Apple Music).
    if (state.repeat === 'one') { reiniciarEscucha(); audio.currentTime = 0; audio.play(); return; }
    playNext();
  });
  el.addEventListener('timeupdate', () => {
    if (el !== audio) return;
    updateProgress();
    registrarEscucha();
    maybeCrossfade();
    if (Date.now() - lastPositionSave > 5000) guardarPosicion();
  });
  el.addEventListener('durationchange', () => { if (el === audio) updateProgress(); });
});
function guardarPosicion() {
  if (!playbackLoaded) return;
  state.playback_position = audio.currentTime;
  lastPositionSave = Date.now();
  saveState();
}
// (el manejador de 'error' con la recuperación automática vive junto a
// loadAndPlay/trySrc, más arriba)

// Sin tildes ni mayúsculas, para que "cancion" encuentre "Canción".
function plegar(texto) {
  return texto.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

function updateProgress() {
  if (!arrastreProgreso) pintarProgreso(audio.currentTime);
  actualizarProgresoVideo();
  actualizarLetra(audio.currentTime);
}

function pintarAvanceProgreso(ct) {
  const dur = audio.duration;
  const pct = dur ? (ct / dur) * 100 : 0;
  $('pbProgFill').style.width = pct + '%';
  $('immProgFill').style.width = pct + '%';
  $('immVideoProgressFill').style.width = pct + '%';
}

function pintarProgreso(ct) {
  const dur = audio.duration;
  const val = dur ? Math.round((ct / dur) * 1000) : 0;
  pintarAvanceProgreso(ct);
  $('pbProgRange').value = val;
  $('immProgRange').value = val;
  $('pbTimeCur').textContent = fmt(ct);
  $('pbTimeDur').textContent = fmt(dur);
  $('immTimeCur').textContent = fmt(ct);
  // En la inmersiva el label derecho es lo que QUEDA, en negativo. Sin
  // duración todavía (metadatos sin cargar) no hay resta posible: se deja el
  // 0:00 de siempre en vez de un "-0:00" que parpadearía en cada pista.
  $('immTimeDur').textContent = dur ? '-' + fmt(Math.max(0, dur - ct)) : fmt(0);
}

function setVolume(v) {
  v = Math.max(0, Math.min(1, v));
  state.volume = v;
  // Durante un fundido las rampas mandan sobre el nivel; tocarlo aquí daría un
  // salto. El valor nuevo se aplica igualmente al acabar la rampa.
  if (!crossfading) setLevel(audio, playbackLevel(state.queue[state.current_index], v));
  // La barra del dock es vertical (crece hacia arriba) y la inmersiva
  // horizontal, así que cada relleno se pinta por el eje de su pista.
  document.querySelectorAll('.js-vol-fill').forEach(el => {
    const vertical = el.closest('.js-vol-track')?.classList.contains('vertical');
    el.style[vertical ? 'height' : 'width'] = (v * 100) + '%';
  });
  const pct = Math.round(v * 100);
  document.querySelectorAll('.js-vol-track').forEach(track => {
    track.setAttribute('aria-valuenow', String(pct));
    track.setAttribute('aria-valuetext', `${pct}%`);
  });
  // sync mute icon to actual volume
  const muted = v === 0;
  document.querySelectorAll('.js-mute-btn').forEach(btn => {
    btn.classList.toggle('muted', muted);
    btn.setAttribute('aria-pressed', String(muted));
    btn.querySelector('.icon-vol').style.display = muted ? 'none' : 'block';
    btn.querySelector('.icon-mute').style.display = muted ? 'block' : 'none';
  });
}

// ── Seek inputs ────────────────────────────────────────────────────────────
// El arrastre lo lleva el puntero y no el range nativo: con el dedo, WebKitGTK
// tomaba el gesto como scroll del inmersivo (.imm-body tiene overflow) y el
// range solo recibía un toque. Mismo patrón que el volumen; el teclado sigue
// siendo el nativo. Se emiten 'input' y 'change' para que quien escucha la
// barra no note la diferencia.
function arrastrarProgreso(barra, evento) {
  const caja = barra.getBoundingClientRect();
  const avance = Math.min(1, Math.max(0, (evento.clientX - caja.left) / caja.width));
  barra.value = Math.round(avance * Number(barra.max));
  barra.dispatchEvent(new Event('input', { bubbles: true }));
}
for (const barra of [$('pbProgRange'), $('immProgRange'), $('immVideoProgress')]) {
  barra.addEventListener('pointerdown', evento => {
    if (evento.button !== 0 || barra.disabled) return;
    evento.preventDefault();
    barra.focus({ preventScroll: true });
    barra.setPointerCapture(evento.pointerId);
    barra.parentElement.classList.add('pulsada');
    arrastrarProgreso(barra, evento);
  });
  barra.addEventListener('pointermove', evento => {
    if (barra.hasPointerCapture(evento.pointerId)) arrastrarProgreso(barra, evento);
  });
  barra.addEventListener('pointerup', evento => {
    if (!barra.hasPointerCapture(evento.pointerId)) return;
    arrastrarProgreso(barra, evento);
    barra.dispatchEvent(new Event('change', { bubbles: true }));
  });
  // Un arrastre cancelado (el sistema se quedó el gesto) no salta: la barra
  // vuelve a seguir a la canción.
  for (const fin of ['pointerup', 'pointercancel', 'lostpointercapture']) {
    barra.addEventListener(fin, () => {
      barra.parentElement.classList.remove('pulsada');
      if (fin !== 'pointerup') arrastreProgreso = null;
    });
  }
}
for (const barra of [$('pbProgRange'), $('immProgRange')]) {
  barra.addEventListener('input', () => {
    if (!audio.duration) return;
    arrastreProgreso = barra;
    pintarProgreso(barra.value / 1000 * audio.duration);
  });
  barra.addEventListener('change', () => {
    arrastreProgreso = null;
    if (audio.duration) audio.currentTime = barra.value / 1000 * audio.duration;
  });
}

// ── Volume — tracks via pointer drag (dock vertical + immersive horizontal) ─
let prevVol = 1;

function volFromPointer(track, clientX, clientY) {
  const rect = track.getBoundingClientRect();
  // En vertical el 100% está ARRIBA, de ahí el 1 - …
  const v = track.classList.contains('vertical')
    ? 1 - (clientY - rect.top) / rect.height
    : (clientX - rect.left) / rect.width;
  setVolume(v);
  saveState();
}

document.querySelectorAll('.js-vol-track').forEach(track => {
  track.tabIndex = 0;
  track.setAttribute('role', 'slider');
  track.setAttribute('aria-valuemin', '0');
  track.setAttribute('aria-valuemax', '100');
  track.setAttribute('aria-valuenow', String(Math.round(state.volume * 100)));
  track.addEventListener('pointerdown', e => {
    e.preventDefault();
    track.focus({ preventScroll: true });
    track.classList.add('dragging');
    track.setPointerCapture(e.pointerId);
    volFromPointer(track, e.clientX, e.clientY);
  });
  track.addEventListener('pointermove', e => {
    if (track.classList.contains('dragging')) volFromPointer(track, e.clientX, e.clientY);
  });
  track.addEventListener('pointerup', () => {
    track.classList.remove('dragging');
  });
  // scroll wheel over the volume = adjust
  track.addEventListener('wheel', e => {
    e.preventDefault();
    setVolume(state.volume + (e.deltaY < 0 ? .05 : -.05));
    saveState();
  }, { passive: false });
  track.addEventListener('keydown', e => {
    const pasos = { ArrowUp: .05, ArrowRight: .05, ArrowDown: -.05, ArrowLeft: -.05, PageUp: .1, PageDown: -.1 };
    let nuevo;
    if (e.key in pasos) nuevo = state.volume + pasos[e.key];
    else if (e.key === 'Home') nuevo = 0;
    else if (e.key === 'End') nuevo = 1;
    else return;
    e.preventDefault();
    e.stopPropagation();
    setVolume(nuevo);
    saveState();
  });
});

// ── Mute toggle ────────────────────────────────────────────────────────────
document.querySelectorAll('.js-mute-btn').forEach(btn => {
  btn.addEventListener('click', () => {
    if (state.volume > 0) {
      prevVol = state.volume;
      setVolume(0);
    } else {
      setVolume(prevVol || 0.7);
    }
    saveState();
  });
});

// ── Control buttons ────────────────────────────────────────────────────────
$('playBtn').addEventListener('click', alternarReproduccion);
$('prevBtn').addEventListener('click', playPrev);
$('nextBtn').addEventListener('click', playNext);
$('immPlay').addEventListener('click', alternarReproduccion);
$('immPrev').addEventListener('click', playPrev);
$('immNext').addEventListener('click', playNext);

// ── Shuffle / repeat — mirrored between mini bar and immersive view ────────
function syncShuffleRepeatUI() {
  document.querySelectorAll('.js-shuffle-btn').forEach(b => {
    b.classList.toggle('active', state.shuffle);
    b.setAttribute('aria-pressed', String(state.shuffle));
  });
  document.querySelectorAll('.js-repeat-btn').forEach(b => {
    b.classList.toggle('active', state.repeat !== 'none');
    // 'one' y 'all' se tiñen igual; el punto que dibuja .repeat-one es lo
    // único que los distingue de un vistazo.
    b.classList.toggle('repeat-one', state.repeat === 'one');
    b.title = T.repeatState[state.repeat];
    b.setAttribute('aria-label', b.title);
  });
}

document.querySelectorAll('.js-shuffle-btn').forEach(btn => btn.addEventListener('click', () => {
  state.shuffle = !state.shuffle;
  syncShuffleRepeatUI();
  bounceCtrl(btn, 'toggle');
  if (state.shuffle && state.queue.length) shuffleFrom(state.current_index);
  actualizarCola();
}));

document.querySelectorAll('.js-repeat-btn').forEach(btn => btn.addEventListener('click', () => {
  const m = ['none', 'all', 'one'];
  state.repeat = m[(m.indexOf(state.repeat) + 1) % 3];
  syncShuffleRepeatUI();
  bounceCtrl(btn, 'toggle');
  saveState();
}));

// ── Window ─────────────────────────────────────────────────────────────────
$('closeBtn').addEventListener('click', async () => {
  guardarPosicion();
  await Promise.all([flushState(), guardarEstadisticas()]);
  appWindow.close();
});
$('minBtn').addEventListener('click', () => appWindow.minimize());
$('maxBtn').addEventListener('click', () => appWindow.toggleMaximize());
const ventanaCompacta = matchMedia('(max-width: 720px)');
let sidebarAntesDeAjustes = true;
// Plegado en ventana ancha, el panel se queda como carril de iconos (el modo
// compacto de NavigationView) y sigue siendo usable; solo en ventana estrecha,
// donde flota sobre la biblioteca, desaparece y deja de recibir el foco.
function mostrarSidebar(abierta) {
  $('sidebar').classList.toggle('collapsed', !abierta);
  $('sidebar').inert = !abierta && ventanaCompacta.matches;
  $('sidebarToggle').setAttribute('aria-expanded', String(abierta));
}
$('sidebarToggle').addEventListener('click', () => mostrarSidebar($('sidebar').classList.contains('collapsed')));
ventanaCompacta.addEventListener('change', evento => {
  if (currentView === 'settings') return;
  if (!evento.matches || !$('sidebar').contains(document.activeElement)) mostrarSidebar(!evento.matches);
});

// Sin decoraciones nativas, la ventana dibuja su propio borde redondeado de
// 8px "en modo ventana" — pero maximizada debe pegar a los bordes de la
// pantalla sin esquinas ni borde, si no algunos compositores dejan un hilo
// de escritorio visible entre la ventana y la pantalla (las "franjas").
async function syncMaximizedState() {
  const maxed = await appWindow.isMaximized().catch(() => false);
  // El glifo de maximizar/restaurar lo cambia winui.css con esta clase.
  app.classList.toggle('maximized', maxed);
}
syncMaximizedState();
appWindow.onResized(syncMaximizedState).catch(() => { });

// Snap Layouts de Windows 11 al dejar el ratón sobre maximizar. Windows no ve
// este botón (lo dibuja la página), así que el backend pulsa Win+Z. El retraso
// evita abrirlo al cruzar el botón camino de cerrar; el foco, que Win+Z actúe
// sobre esta ventana y no sobre la que esté delante. Windows 10 no tiene Snap
// Layouts: se reconoce por las Client Hints (platformVersion 13+ es 11).
navigator.userAgentData?.getHighEntropyValues(['platformVersion']).then(({ platformVersion }) => {
  if (parseInt(platformVersion, 10) < 13) return;
  let temporizador;
  const cancelar = () => clearTimeout(temporizador);
  $('maxBtn').addEventListener('mouseenter', () => {
    temporizador = setTimeout(() => {
      if (document.hasFocus()) invoke('mostrar_snap_layouts').catch(() => { });
    }, 500);
  });
  $('maxBtn').addEventListener('mouseleave', cancelar);
  $('maxBtn').addEventListener('pointerdown', cancelar);
}).catch(() => { });

// ── Immersive ──────────────────────────────────────────────────────────────
// Con sitio, la cola vive dentro del inmersivo como columna fija: se mueve
// con él y comparte su fondo. En estrecho no cabe
// junto a la carátula y sigue siendo el popover de siempre.
const immWide = window.matchMedia('(min-width: 900px)');
function openImmersive() {
  const vista = $('immersive');
  if (vista.classList.contains('active')) return;
  const origen = $('pbArt').getBoundingClientRect();
  const viajar = !reducedMotion() && origen.width > 0;
  vista.classList.toggle('desde-barra', viajar);
  vista.classList.add('active');
  const pista = state.queue[state.current_index];
  // La portada del inmersivo llega asíncrona; sin esto el viaje desde la
  // barra lo hacía un marco vacío (se ve en el primer fotograma capturado).
  const enBarra = $('pbArtImg');
  if (enBarra.style.display !== 'none' && enBarra.src) mostrarPortada($('immArt'), $('immArtPh'), enBarra.src);
  if (pista) cargarPortadaInmersiva(pista);
  actualizarVideoInmersivo(pista);
  vista.inert = false;
  vista.querySelector('.imm-body').appendChild($('queuePanel'));
  for (const hermano of app.children) if (hermano !== vista) hermano.inert = true;
  syncImmFavorite();
  if (immWide.matches && state.current_index + 1 < state.queue.length) {
    renderQueuePanel();
    cambiarCola(true);
  } else closeQueuePanel();
  $('immClose').focus({ preventScroll: true });
  if (viajar) {
    // Se mide después de abrir la cola: .desde-barra quita la transición del
    // margen, así que este rectángulo ya es el final.
    const marco = vista.querySelector('.imm-art-wrap');
    const destino = marco.getBoundingClientRect();
    const escala = origen.width / destino.width;
    const dx = origen.left + origen.width / 2 - (destino.left + destino.width / 2);
    const dy = origen.top + origen.height / 2 - (destino.top + destino.height / 2);
    marco.animate([
      { transform: `translate(${dx}px, ${dy}px) scale(${escala})` },
      { transform: 'none' },
    ], { duration: 320, easing: 'cubic-bezier(.32, .72, 0, 1)' })
      .finished.catch(() => { }).then(() => vista.classList.remove('desde-barra'));
  }
}

// La cola se abre POR ENCIMA del inmersivo; al salir hay que cerrarla también.
// Antes seguía abierta sobre la biblioteca, tapando media ventana sin que se
// hubiera pedido desde ahí.
function closeImmersive() {
  const vista = $('immersive');
  if (!vista.classList.contains('active')) return;
  if ($('audioDetails').open) $('audioDetails').close();
  hideCtx(false);
  vista.classList.remove('active');
  turnoPortadaInmersiva++;
  soltarVideoInmersivo();
  vista.inert = true;
  closeQueuePanel();
  cerrarLetra();
  for (const hermano of app.children) if (hermano !== vista) hermano.inert = false;
  app.appendChild($('queuePanel'));
  $('sidebar').inert = $('sidebar').classList.contains('collapsed');
  $('queuePanel').inert = !$('queuePanel').classList.contains('active');
  $('modalBack').inert = !$('modalBack').classList.contains('active');
  ctx.inert = !contextoPista;
  $('playerBar').focus({ preventScroll: true });
}

$('immersive').addEventListener('keydown', evento => {
  if (evento.key !== 'Tab') return;
  const controles = [...$('immersive').querySelectorAll('button, input, select')].filter(control =>
    !control.disabled && !control.closest('[inert]') && control.getClientRects().length
    && getComputedStyle(control).visibility === 'visible');
  const extremo = evento.shiftKey ? controles[0] : controles.at(-1);
  if (document.activeElement !== extremo) return;
  evento.preventDefault();
  (evento.shiftKey ? controles.at(-1) : controles[0])?.focus();
});

$('pbArt').addEventListener('click', openImmersive);
$('immClose').addEventListener('click', closeImmersive);

// Corazón: hasta ahora sólo se podía marcar favorito desde la tabla, justo lo
// que no se ve estando en pantalla completa.
function syncImmFavorite() {
  const t = state.queue[state.current_index];
  const btn = $('immFav');
  const on = !!t && isFavorite(t.path);
  btn.classList.toggle('active', on);
  btn.setAttribute('aria-pressed', String(on));
  const etiqueta = on ? T.removeFavorite : T.like;
  btn.title = etiqueta;
  btn.setAttribute('aria-label', etiqueta);
}
$('immFav').addEventListener('click', () => {
  const t = state.queue[state.current_index];
  if (!t) return;
  toggleFavorite(t.path);
  syncImmFavorite();
});

// ── Queue panel ("Up next") ─────────────────────────────────────────────────
let colaArrastrada = -1;
let siguientesEnCola = new Set();
let avisoCola;

function actualizarCola(orden) {
  // El índice de la siguiente pista puede seguir siendo el mismo después
  // de insertar o mover una fila, aunque el audio precargado ya sea otro.
  discardPreload();
  renderQueuePanel(orden);
  saveState();
}

function anunciarCola(mensaje, indice) {
  cerrarLetra();
  cambiarCola(true);
  const aviso = $('qpFeedback');
  aviso.textContent = mensaje;
  clearTimeout(avisoCola);
  avisoCola = setTimeout(() => { aviso.textContent = ''; }, 2500);
  const fila = $('qpList').querySelector(`[data-indice-cola="${indice}"]`);
  fila?.scrollIntoView({ block: 'nearest' });
  (fila?.querySelector('.qp-item-menu') || $('qpClose')).focus({ preventScroll: true });
  if (fila && !reducedMotion()) {
    fila.animate([{ opacity: .6 }, { opacity: 1 }], { duration: 220, easing: 'ease-out' });
  }
}

function moverEnCola(origen, destino, reproducirSiguiente = false) {
  if (Math.min(origen, destino) <= state.current_index || Math.max(origen, destino) >= state.queue.length) return;
  if (!reproducirSiguiente && siguientesEnCola.has(origen) !== siguientesEnCola.has(destino)) return;
  if (origen === destino && !reproducirSiguiente) return;
  const orden = state.queue.map((_, i) => i);
  orden.splice(destino, 0, ...orden.splice(origen, 1));
  flip($('qpList'), () => {
    const [pista] = state.queue.splice(origen, 1);
    state.queue.splice(destino, 0, pista);
    if (reproducirSiguiente) siguientesEnCola.add(origen);
    siguientesEnCola = new Set(orden.flatMap((indice, i) => siguientesEnCola.has(indice) ? [i] : []));
    actualizarCola(orden);
  });
  anunciarCola(reproducirSiguiente ? T.ctxNextDone : T.queueMoved, destino);
}

function quitarProximaDeCola(indice) {
  if (indice <= state.current_index || indice >= state.queue.length) return;
  const orden = state.queue.map((_, i) => i).filter(i => i !== indice);
  flip($('qpList'), () => {
    state.queue.splice(indice, 1);
    siguientesEnCola = new Set(orden.flatMap((anterior, i) => siguientesEnCola.has(anterior) ? [i] : []));
    actualizarCola(orden);
  });
  anunciarCola(T.queueRemoved, Math.min(indice, state.queue.length - 1));
}

function renderQueuePanel(orden) {
  const list = $('qpList'); const empty = $('qpEmpty');
  if (contextoPista?.indiceCola !== undefined) hideCtx(false);
  colaArrastrada = -1;
  const posicion = list.scrollTop;
  list.innerHTML = '';
  for (const indice of siguientesEnCola) if (indice <= state.current_index) siguientesEnCola.delete(indice);
  const upcoming = state.queue.slice(state.current_index + 1);
  if (!upcoming.length) { empty.classList.add('show'); list.style.display = 'none'; return; }
  empty.classList.remove('show'); list.style.display = '';
  const indices = upcoming.map((_, i) => state.current_index + 1 + i);
  const prioridades = indices.filter(i => siguientesEnCola.has(i));
  const normales = indices.filter(i => !siguientesEnCola.has(i));
  [...prioridades, ...normales].forEach((realIdx, i) => {
    if (prioridades.length && (i === 0 || i === prioridades.length)) {
      const encabezado = document.createElement('h3');
      encabezado.className = 'qp-section-title';
      encabezado.textContent = i === 0 ? T.queueNext : T.queueTitle;
      list.appendChild(encabezado);
    }
    const t = state.queue[realIdx];
    const item = document.createElement('div');
    item.className = 'qp-item';
    item.dataset.indiceCola = realIdx;
    item.dataset.id = orden?.[realIdx] ?? realIdx;
    item.draggable = true;
    const portada = portadaPista(t);
    const coverHtml = portada
      ? `<img class="qp-item-cover" src="${esc(portada)}" loading="lazy" alt="">`
      : `<div class="qp-item-cover qp-item-cover-ph"><svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor"><path d="M19.6977 2.14829C19.8879 2.28981 20 2.51293 20 2.75001V16.25C20 16.2767 19.9986 16.303 19.9959 16.329C19.9986 16.3856 20 16.4427 20 16.5C20 18.433 18.433 20 16.5 20C14.567 20 13 18.433 13 16.5C13 14.567 14.567 13 16.5 13C17.2436 13 17.9331 13.2319 18.5 13.6273V7.75803L10 10.308V18.25C10 18.2766 9.99861 18.303 9.99589 18.3289C9.99862 18.3856 10 18.4426 10 18.5C10 20.433 8.433 22 6.5 22C4.567 22 3 20.433 3 18.5C3 16.567 4.567 15 6.5 15C7.24362 15 7.93308 15.2319 8.5 15.6273V5.75001C8.5 5.4188 8.71725 5.12681 9.03449 5.03164L19.0345 2.03164C19.2616 1.96351 19.5075 2.00677 19.6977 2.14829ZM10 8.74198L18.5 6.19198V3.75803L10 6.30803V8.74198ZM6.5 16.5C5.39543 16.5 4.5 17.3954 4.5 18.5C4.5 19.6046 5.39543 20.5 6.5 20.5C7.60457 20.5 8.5 19.6046 8.5 18.5C8.5 17.3954 7.60457 16.5 6.5 16.5ZM14.5 16.5C14.5 17.6046 15.3954 18.5 16.5 18.5C17.6046 18.5 18.5 17.6046 18.5 16.5C18.5 15.3954 17.6046 14.5 16.5 14.5C15.3954 14.5 14.5 15.3954 14.5 16.5Z"/></svg></div>`;
    item.innerHTML = `<span class="qp-item-num">${i + 1}</span>
      ${coverHtml}
      <button class="qp-item-info" type="button">
        <span class="qp-item-title">${esc(t.title || t.path.split(/[/\\]/).pop())}</span>
        <span class="qp-item-artist">${esc(t.artist || '—')}</span>
      </button>
      <button class="qp-item-menu" type="button"></button>`;
    const menu = item.querySelector('.qp-item-menu');
    menu.appendChild($('qpMenuIcon').content.cloneNode(true));
    menu.title = T.ctxMore;
    menu.setAttribute('aria-label', T.ctxMore);
    const obtenerContexto = () => ({ pista: t, reproducir: () => playIndex(realIdx), indiceCola: realIdx });
    enlazarMenuContextual(item, menu, obtenerContexto);
    menu.addEventListener('click', () => {
      const caja = menu.getBoundingClientRect();
      showCtx(caja.left, caja.bottom, menu, obtenerContexto());
    });
    item.addEventListener('click', e => {
      if (!e.target.closest('.qp-item-menu')) playIndex(realIdx);
    });
    item.addEventListener('dragstart', evento => {
      colaArrastrada = realIdx;
      evento.dataTransfer.setData('text/plain', String(realIdx));
      evento.dataTransfer.effectAllowed = 'move';
      item.classList.add('qp-dragging');
    });
    item.addEventListener('dragend', () => {
      colaArrastrada = -1;
      item.classList.remove('qp-dragging');
      list.querySelectorAll('.qp-drop-before, .qp-drop-after').forEach(fila =>
        fila.classList.remove('qp-drop-before', 'qp-drop-after'));
    });
    const despuesDeFila = evento => evento.clientY >= item.getBoundingClientRect().top + item.offsetHeight / 2;
    item.addEventListener('dragover', evento => {
      if (colaArrastrada < 0 || colaArrastrada === realIdx
          || siguientesEnCola.has(colaArrastrada) !== siguientesEnCola.has(realIdx)) return;
      evento.preventDefault();
      evento.dataTransfer.dropEffect = 'move';
      const despues = despuesDeFila(evento);
      item.classList.toggle('qp-drop-before', !despues);
      item.classList.toggle('qp-drop-after', despues);
    });
    item.addEventListener('dragleave', evento => {
      if (!item.contains(evento.relatedTarget)) item.classList.remove('qp-drop-before', 'qp-drop-after');
    });
    item.addEventListener('drop', evento => {
      if (colaArrastrada < 0 || colaArrastrada === realIdx
          || siguientesEnCola.has(colaArrastrada) !== siguientesEnCola.has(realIdx)) return;
      evento.preventDefault();
      const insercion = realIdx + Number(despuesDeFila(evento));
      moverEnCola(colaArrastrada, insercion - Number(colaArrastrada < insercion));
    });
    list.appendChild(item);
  });
  list.scrollTop = posicion;
  // El siguiente cambio parte de los índices nuevos, incluidos los duplicados.
  if (orden) queueMicrotask(() => {
    for (const fila of list.querySelectorAll('[data-indice-cola]')) fila.dataset.id = fila.dataset.indiceCola;
  });
}

function cambiarCola(abierta) {
  $('queuePanel').classList.toggle('active', abierta);
  $('queuePanel').inert = !abierta;
  document.querySelectorAll('.js-queue-btn').forEach(boton => {
    boton.classList.toggle('active', abierta);
    boton.setAttribute('aria-expanded', String(abierta));
  });
}
function closeQueuePanel() { cambiarCola(false); }

document.querySelectorAll('.js-queue-btn').forEach(btn => btn.addEventListener('click', () => {
  cerrarLetra();
  renderQueuePanel();
  cambiarCola(!$('queuePanel').classList.contains('active'));
}));
$('qpClose').addEventListener('click', closeQueuePanel);

// ── Search ─────────────────────────────────────────────────────────────────
let _searchDebounce = null;
let buscarEnYoutube = false;
function actualizarBusqueda(inmediata = false) {
  const consulta = $('searchInput').value.trim();
  clearTimeout(_searchDebounce);
  if (buscarEnYoutube) {
    prepararBusquedaYoutube(consulta);
    if (currentView !== 'youtube-search') showView('youtube-search');
    const ejecutar = () => solicitarBusquedaYoutube(consulta);
    if (inmediata) ejecutar();
    else _searchDebounce = setTimeout(ejecutar, 500);
    return;
  }
  searchQuery = plegar(consulta);
  smartFilter = null;
  smartOrdenRanking = false;
  _searchDebounce = setTimeout(() => {
    showView('songs');
  }, inmediata ? 0 : 120);
}
$('searchInput').addEventListener('input', () => actualizarBusqueda());
$('searchInput').addEventListener('keydown', evento => {
  if (evento.key !== 'Enter' || evento.isComposing) return;
  actualizarBusqueda(true);
  if (buscarEnYoutube && ventanaCompacta.matches) {
    mostrarSidebar(false);
    $('youtubeSearchHeading').focus({ preventScroll: true });
  }
});
for (const [id, youtube] of [['searchLocal', false], ['searchYoutube', true]]) {
  $(id).addEventListener('click', () => {
    buscarEnYoutube = youtube;
    $('searchLocal').setAttribute('aria-pressed', String(!youtube));
    $('searchYoutube').setAttribute('aria-pressed', String(youtube));
    traducirBusquedaYoutube();
    actualizarBusqueda(true);
    $('searchInput').focus();
  });
}

// ── Sidebar nav ────────────────────────────────────────────────────────────
document.querySelectorAll('.sb-item[data-view]').forEach(btn => {
  btn.addEventListener('click', () => {
    if (btn.dataset.view === 'songs') { smartFilter = null; smartOrdenRanking = false; }
    showView(btn.dataset.view);
    if (btn.dataset.view !== 'settings' && ventanaCompacta.matches) mostrarSidebar(false);
  });
});

// ── Add folder ─────────────────────────────────────────────────────────────
async function addFolder() {
  const folder = await elegirRuta('open', { directory: true, multiple: false }).catch(() => null);
  if (!folder || state.music_folders.includes(folder)) return;
  state.music_folders.push(folder);
  renderFolders(); await flushState(); await scanAll();
}
$('addFolderBtn').addEventListener('click', addFolder);
document.querySelectorAll('.js-add-folder-btn').forEach(btn => btn.addEventListener('click', addFolder));
$('settingsAddFolderBtn').addEventListener('click', addFolder);

// ── Import individual files (into the library, or straight into a playlist) ─
const AUDIO_FILTER_EXTS = ['mp3', 'flac', 'ogg', 'opus', 'm4a', 'aac', 'wav', 'wv', 'ape', 'mpc'];

function registrarPistaImportada(pista) {
  const existente = library.find(t => t.path === pista.path);
  if (!existente) library.push(pista);
  if (existente && pista.tipo_youtube) existente.tipo_youtube = pista.tipo_youtube;
  if (existente) existente.explicit = pista.explicit;
  if (!state.imported_tracks.some(t => t.path === pista.path)) state.imported_tracks.push(existente || pista);
  state.added_at[pista.path] ??= Date.now();
}

async function importarRutas(paths, playlistId = null) {
  if (!paths?.length) return [];
  const byPath = new Map(library.map(t => [t.path, t]));
  const added = [];
  for (const p of paths) {
    let t = byPath.get(p);
    if (!t) {
      t = await invoke('read_track_meta', { path: p }).catch(() => ({ path: p }));
      if (t.cover) t.cover = await makeThumb(t.cover);
      byPath.set(p, t);
    }
    added.push(t);
    registrarPistaImportada(t);
  }

  if (playlistId) {
    const pl = state.playlists.find(x => x.id === playlistId);
    if (pl && !pl.youtube) added.forEach(t => { if (!pl.tracks.includes(t.path)) anadirPistaLocal(pl, t.path); });
  }

  renderSongs(); renderAlbums(); renderArtists(); renderFavorites(); renderHome();
  if (playlistId) showPlaylistView(playlistId);
  await flushState();
  return added;
}

async function importFiles(playlistId) {
  const picked = await elegirRuta('open', {
    multiple: true, directory: false,
    filters: [{ name: 'Audio', extensions: AUDIO_FILTER_EXTS }],
  }).catch(() => null);
  if (!picked) return;
  const paths = Array.isArray(picked) ? picked : [picked];
  await importarRutas(paths, playlistId);
}

$('importFilesBtn').addEventListener('click', () => importFiles(null));

async function registrarCarpetasNuevas(rutas) {
  let agregadas = 0;
  for (const r of rutas) {
    if (!state.music_folders.includes(r)) {
      state.music_folders.push(r);
      agregadas++;
    }
  }
  if (agregadas) {
    renderFolders();
    await flushState();
  }
  return agregadas;
}

async function procesarRutasSoltadas(paths) {
  const clasificadas = await invoke('clasificar_rutas', { paths }).catch(() => []);
  if (!clasificadas.length) {
    mostrarAvisoCtx(T.dropNothing);
    return;
  }
  const carpetas = clasificadas.filter(r => r.is_dir).map(r => r.path);
  const archivos = clasificadas.filter(r => !r.is_dir).map(r => r.path);
  const nuevasCarpetas = carpetas.length ? await registrarCarpetasNuevas(carpetas) : 0;
  if (nuevasCarpetas) await scanAll();

  let destinoPlaylist = null;
  if (currentView === 'playlist' && activePlaylistId) {
    const pl = state.playlists.find(p => p.id === activePlaylistId);
    if (pl && !pl.youtube) destinoPlaylist = pl.id;
  }
  const importadas = archivos.length ? await importarRutas(archivos, destinoPlaylist) : [];
  if (importadas.length) {
    mostrarAvisoCtx(T.dropImported(importadas.length));
  } else if (nuevasCarpetas) {
    mostrarAvisoCtx(T.dropFolders(nuevasCarpetas));
  }
}

if (typeof appWindow.onDragDropEvent === 'function') {
  appWindow.onDragDropEvent(({ payload }) => {
    if (payload.type === 'enter' || payload.type === 'over') {
      app.classList.add('drag-hover');
    } else if (payload.type === 'leave') {
      app.classList.remove('drag-hover');
    } else if (payload.type === 'drop') {
      app.classList.remove('drag-hover');
      if (payload.paths?.length) procesarRutasSoltadas(payload.paths);
    }
  });
} else if (typeof appWindow.listen === 'function') {
  appWindow.listen('tauri://drag-drop', ({ payload }) => {
    app.classList.remove('drag-hover');
    if (payload?.paths?.length) procesarRutasSoltadas(payload.paths);
  });
}

// Abrir archivos desde el explorador con la app ya abierta: la segunda
// instancia se cierra y sus rutas llegan aquí. Se reproducen, como al abrirlos
// con la app cerrada; soltarlos en la ventana, en cambio, solo los añade.
window.__TAURI__.event.listen('bookos://abrir-rutas', async ({ payload }) => {
  const carpetas = payload.filter(r => r.is_dir).map(r => r.path);
  if (carpetas.length && await registrarCarpetasNuevas(carpetas)) await scanAll();
  const archivos = payload.filter(r => !r.is_dir).map(r => r.path);
  const agregadas = archivos.length ? await importarRutas(archivos) : [];
  if (agregadas.length) await playTracklist(agregadas, 0);
  else if (carpetas.length) mostrarAvisoCtx(T.dropFolders(carpetas.length));
});

// Lo que se copia o se descarga fuera de la app no aparecía hasta reiniciar:
// el escaneo solo corría al arrancar y al cambiar de carpetas.
$('rescanBtn').addEventListener('click', async () => {
  const boton = $('rescanBtn');
  boton.disabled = true;
  const antes = new Set(library.map(pista => pista.path));
  try {
    await scanAll();
  } finally {
    boton.disabled = false;
  }
  mostrarAvisoCtx(T.rescanDone(library.filter(pista => !antes.has(pista.path)).length));
});

// ── Listas M3U ─────────────────────────────────────────────────────────────
const FILTRO_M3U = [{ name: 'M3U', extensions: ['m3u8', 'm3u'] }];

$('plExportBtn').addEventListener('click', async () => {
  const lista = state.playlists.find(pl => pl.id === activePlaylistId);
  if (!lista) return;
  const nombre = lista.name.replace(/[\\/:*?"<>|]/g, '_');
  const ruta = await elegirRuta('save', { defaultPath: `${nombre}.m3u8`, filters: FILTRO_M3U }).catch(() => null);
  if (!ruta) return;
  const porRuta = new Map(library.map(pista => [pista.path, pista]));
  const pistas = lista.tracks.map(path => {
    const pista = porRuta.get(path);
    return { path, title: pista?.title, artist: pista?.artist, duration: pista?.duration };
  });
  try {
    await invoke('exportar_m3u', { ruta, pistas });
    mostrarAvisoCtx(T.m3uExported(pistas.length));
  } catch (error) {
    console.error('No se pudo exportar la lista', error);
    mostrarAvisoCtx(T.m3uError);
  }
});

$('libraryImportM3uBtn').addEventListener('click', async () => {
  const ruta = await elegirRuta('open', { multiple: false, directory: false, filters: FILTRO_M3U }).catch(() => null);
  if (!ruta) return;
  let leida;
  try {
    leida = await invoke('importar_m3u', { ruta });
  } catch (error) {
    console.error('No se pudo importar la lista', error);
    mostrarAvisoCtx(T.m3uError);
    return;
  }
  const rutas = [...new Set(leida.pistas)];
  if (!rutas.length) { mostrarAvisoCtx(T.m3uNothing); return; }
  await importarRutas(rutas);
  const lista = normalizePlaylist({ id: uid(), name: leida.nombre || T.m3uUntitled, tracks: rutas });
  state.playlists.push(lista);
  updatePlaylistNav();
  await flushState();
  abrirLista(lista.id);
  mostrarAvisoCtx(T.m3uImported(rutas.length, leida.perdidas));
});
$('plImportBtn').addEventListener('click', () => importFiles(activePlaylistId));

function renderFolders() {
  const list = $('foldersList'); list.innerHTML = '';
  if (!state.music_folders.length) {
    const empty = document.createElement('p');
    empty.className = 'folders-empty';
    empty.textContent = T.foldersEmpty;
    list.appendChild(empty);
    return;
  }
  state.music_folders.forEach(f => {
    const row = document.createElement('div');
    row.className = 'folder-row';
    row.innerHTML = `<span class="folder-path">${esc(f)}</span><button class="folder-rm" type="button" aria-label="${esc(T.removeFolder(f))}"><svg width="12" height="12" aria-hidden="true" viewBox="0 0 24 24" fill="currentColor"><path d="M4.39705 4.55379L4.46967 4.46967C4.73594 4.2034 5.1526 4.1792 5.44621 4.39705L5.53033 4.46967L12 10.939L18.4697 4.46967C18.7626 4.17678 19.2374 4.17678 19.5303 4.46967C19.8232 4.76256 19.8232 5.23744 19.5303 5.53033L13.061 12L19.5303 18.4697C19.7966 18.7359 19.8208 19.1526 19.6029 19.4462L19.5303 19.5303C19.2641 19.7966 18.8474 19.8208 18.5538 19.6029L18.4697 19.5303L12 13.061L5.53033 19.5303C5.23744 19.8232 4.76256 19.8232 4.46967 19.5303C4.17678 19.2374 4.17678 18.7626 4.46967 18.4697L10.939 12L4.46967 5.53033C4.2034 5.26406 4.1792 4.8474 4.39705 4.55379L4.46967 4.46967L4.39705 4.55379Z"/></svg></button>`;
    row.querySelector('.folder-rm').addEventListener('click', async () => {
      state.music_folders = state.music_folders.filter(x => x !== f);
      renderFolders(); await flushState(); await scanAll();
    });
    list.appendChild(row);
  });
}

// ── Shuffle all ────────────────────────────────────────────────────────────
$('shuffleAllBtn').addEventListener('click', () => {
  if (!cancionesVisibles.length) return;
  state.shuffle = true; syncShuffleRepeatUI();
  playTracklist(cancionesVisibles, Math.floor(Math.random() * cancionesVisibles.length));
});

// ── Settings ───────────────────────────────────────────────────────────────
const categoriasAjustes = document.querySelectorAll('[data-settings-panel]');
let categoriaAjustes = null;

function formatearEspacio(bytes) {
  const unidades = ['B', 'KiB', 'MiB', 'GiB', 'TiB'];
  const indice = bytes ? Math.min(Math.floor(Math.log2(bytes) / 10), unidades.length - 1) : 0;
  return `${(bytes / 1024 ** indice).toLocaleString(LANG, { maximumFractionDigits: 1 })} ${unidades[indice]}`;
}

async function actualizarAlmacenamiento() {
  const boton = $('storageRefresh');
  if (boton.disabled) return;
  const estado = $('storageStatus');
  const desglose = $('storageBreakdown');
  boton.disabled = true;
  estado.textContent = T.storageLoading;
  try {
    const uso = await invoke('leer_almacenamiento');
    const total = uso.audio + uso.video + uso.portadas + uso.letras + uso.otros;
    $('storageTotal').textContent = formatearEspacio(total);
    for (const dato of desglose.querySelectorAll('[data-storage]')) {
      dato.textContent = formatearEspacio(uso[dato.dataset.storage]);
    }
    for (const boton of desglose.querySelectorAll('[data-storage-delete]')) boton.hidden = !uso[boton.dataset.storageDelete];
    $('storageOtherRow').hidden = !uso.otros;
    desglose.hidden = false;
    estado.textContent = '';
  } catch (error) {
    $('storageTotal').textContent = '—';
    desglose.hidden = true;
    estado.textContent = T.storageError;
    console.warn('No se pudo leer el almacenamiento', error);
  } finally {
    boton.disabled = false;
  }
}

$('storageRefresh').addEventListener('click', actualizarAlmacenamiento);

for (const boton of document.querySelectorAll('[data-storage-delete]')) {
  boton.addEventListener('click', () => {
    const categoria = boton.dataset.storageDelete;
    const fila = boton.closest('.settings-row');
    const dialogo = $('storageConfirm');
    $('storageConfirmTitle').textContent = T.storageDeleteTitle.replace('{0}', fila.querySelector('dt').textContent.toLowerCase());
    $('storageConfirmBody').textContent = T.storageDeleteBody[categoria].replace('{0}', fila.querySelector('dd').textContent);
    dialogo.returnValue = '';
    dialogo.onclose = async () => {
      if (dialogo.returnValue !== 'borrar') return;
      boton.disabled = true;
      try {
        await invoke('borrar_almacenamiento', { categoria });
        await actualizarAlmacenamiento();
      } catch (error) {
        $('storageStatus').textContent = T.storageDeleteError;
        console.warn('No se pudo borrar el almacenamiento', error);
      } finally {
        boton.disabled = false;
        boton.focus();
      }
    };
    dialogo.showModal();
  });
}

// Con sitio, lista y detalle conviven en dos columnas y siempre hay una
// sección abierta; en estrecho se navega por niveles (lista → sección).
const ajustesAnchos = window.matchMedia('(min-width: 760px)');

function mostrarCategoriaAjustes(categoria, { enfocar = true } = {}) {
  const anterior = categoriaAjustes;
  if (ajustesAnchos.matches) categoria ||= anterior || 'youtube';
  categoriaAjustes = categoria;
  const niveles = !ajustesAnchos.matches && !!categoria;
  $('view-settings').classList.toggle('settings-detail', niveles);
  $('settingsParent').hidden = $('settingsCrumb').hidden = !niveles;
  const titulo = $('settingsTitle');
  titulo.textContent = T.settings;
  for (const boton of categoriasAjustes) {
    const activa = boton.dataset.settingsPanel === categoria;
    boton.setAttribute('aria-current', activa ? 'page' : 'false');
    $(boton.getAttribute('aria-controls')).hidden = !activa;
    if (activa && niveles) titulo.textContent = boton.querySelector('.settings-category-copy > span').textContent;
  }
  $('view-settings').querySelector('.settings-wrap').scrollTop = 0;
  if (categoria === 'storage' && categoria !== anterior) actualizarAlmacenamiento();
  if (categoria === 'playback' && categoria !== anterior) window.bookosMprisPublish?.();
  if (!enfocar || ajustesAnchos.matches) return;
  const retorno = anterior && !categoria && [...categoriasAjustes].find(boton => boton.dataset.settingsPanel === anterior);
  (retorno || titulo).focus({ preventScroll: true });
}

ajustesAnchos.addEventListener('change', () => mostrarCategoriaAjustes(categoriaAjustes, { enfocar: false }));
for (const boton of categoriasAjustes) {
  boton.addEventListener('click', () => mostrarCategoriaAjustes(boton.dataset.settingsPanel));
}
$('settingsParent').addEventListener('click', () => mostrarCategoriaAjustes(null));
$('settingsBackBtn').addEventListener('click', () => {
  if (categoriaAjustes && !ajustesAnchos.matches) {
    mostrarCategoriaAjustes(null);
  } else if (!volverAtras()) {
    showView('library');
  }
});
$('youtubeTransfersBtn').addEventListener('click', () => {
  showView('downloads');
});
$('openDownloadsBtn').addEventListener('click', () => showView('downloads'));
let estadoDiscord = 'desactivado';
// Identificador público de BookOS Player en el portal de desarrolladores.
function idDiscordActivo() {
  return state.discord_habilitado ? state.discord_app_id || '1583467650783383574' : '';
}

function pintarEstadoDiscord(estado = estadoDiscord) {
  estadoDiscord = estado;
  $('discordStatus').textContent = T.discordEstado[estado];
}

$('discordToggle').addEventListener('change', ({ target }) => {
  state.discord_habilitado = target.checked;
  pintarEstadoDiscord(target.checked ? 'buscando' : 'desactivado');
  if (!target.checked) $('discordPreview').hidden = true;
  saveState();
  window.bookosMprisPublish?.();
});
window.__TAURI__.event.listen('discord://estado', ({ payload }) => {
  if (payload.id === idDiscordActivo()) pintarEstadoDiscord(payload.estado);
});

function pintarVistaPreviaDiscord(pista, sesion) {
  if (currentView !== 'settings' || $('settingsPlaybackPanel').hidden) return;
  const vista = $('discordPreview');
  vista.hidden = !state.discord_habilitado || sesion.status !== 'Playing' || !pista;
  if (vista.hidden) return;
  const arte = $('discordPreviewArt');
  const portada = portadaPista(pista);
  arte.hidden = !portada;
  if (portada && arte.getAttribute('src') !== portada) arte.src = portada;
  $('discordPreviewTitle').textContent = pista.title;
  $('discordPreviewArtist').textContent = [pista.artist, pista.album].filter(Boolean).join(' · ');
  const progreso = $('discordPreviewProgress');
  const duracion = sesion.queue[sesion.index].length;
  progreso.hidden = !duracion;
  if (duracion) {
    progreso.max = duracion;
    progreso.value = sesion.position;
  }
}
$('artistPhotosToggle').addEventListener('change', evento => {
  state.online_artist_art = evento.target.checked;
  saveState();
});
// Con una clase en la raíz no hace falta repintar cada lista al cambiarlo.
function aplicarMarcaExplicita() {
  document.documentElement.classList.toggle('sin-marca-explicita', !state.explicit_badge);
}
// La notificación la decide y la muestra windows_medios.rs, que ya recibe
// cada cambio de pista para el panel multimedia; aquí solo se le pasa el ajuste.
$('songNotificationsToggle').addEventListener('change', evento => {
  state.song_notifications = evento.target.checked;
  invoke('avisar_cambio_de_cancion', { activo: state.song_notifications });
  saveState();
});
$('explicitToggle').addEventListener('change', evento => {
  state.explicit_badge = evento.target.checked;
  aplicarMarcaExplicita();
  saveState();
});
// Crossfade: deslizador de 0 a 12 s. Al arrastrar se actualiza el estado en el
// momento (para que el próximo relevo ya use el valor nuevo) pero el guardado a
// disco espera a soltar: si no, un arrastre escribiría el state.json ~60 veces.
function paintCrossfade() {
  const r = $('crossfadeRange');
  const v = Number(r.value) || 0;
  r.style.setProperty('--pct', (v / Number(r.max)) * 100 + '%');
  $('crossfadeVal').textContent = v ? `${v} s` : T.off;
}

function setCrossfade(v, persist) {
  state.crossfade = Number(v) || 0;
  if (!state.crossfade) cancelCrossfade();
  paintCrossfade();
  if (persist) saveState();
}

$('crossfadeRange').addEventListener('input', e => setCrossfade(e.target.value, false));
$('crossfadeRange').addEventListener('change', e => setCrossfade(e.target.value, true));

// Modo y preamplificación solo cuentan con ReplayGain activado; apagados se
// ven deshabilitados en vez de desaparecer, para que se sepa que existen.
function sincronizarAjustesReplay() {
  $('replayGainMode').disabled = !state.replay_gain;
  $('replayPreampRange').disabled = !state.replay_gain;
}

function paintPreamp() {
  const r = $('replayPreampRange');
  const v = Number(r.value) || 0;
  r.style.setProperty('--pct', ((v - Number(r.min)) / (Number(r.max) - Number(r.min))) * 100 + '%');
  $('replayPreampVal').textContent = `${v.toLocaleString(LANG, { signDisplay: 'exceptZero' })} dB`;
}

function aplicarNivelActual() {
  if (!crossfading) setLevel(audio, playbackLevel(state.queue[state.current_index]));
}

$('replayGainMode').addEventListener('change', evento => {
  state.replay_gain_mode = evento.target.value;
  aplicarNivelActual();
  saveState();
});
// Igual que el crossfade: se aplica al arrastrar y se guarda al soltar.
$('replayPreampRange').addEventListener('input', evento => {
  state.replay_preamp = Number(evento.target.value) || 0;
  paintPreamp();
  aplicarNivelActual();
});
$('replayPreampRange').addEventListener('change', () => saveState());
$('queueEndSelect').addEventListener('change', evento => {
  state.queue_end = evento.target.value;
  saveState();
});
$('autoplayStartToggle').addEventListener('change', evento => {
  state.autoplay_start = evento.target.checked;
  saveState();
});
$('fadePauseToggle').addEventListener('change', evento => {
  state.fade_pause = evento.target.checked;
  saveState();
});

// ── Context menu ───────────────────────────────────────────────────────────
const ctx = $('ctx');

// Los botones conservan sus manejadores y sus estados hidden/disabled al
// pasar al menú. Duplicarlos dejaría dos versiones de cada acción desincronizadas.
function prepararAccionesVista(id, elementos) {
  const vista = $(id);
  const cabecera = vista.querySelector(':scope > .view-header');
  const acciones = cabecera.querySelector('.view-actions');
  const boton = document.createElement('button');
  boton.type = 'button';
  boton.className = 'btn-action view-more';
  boton.dataset.moreActions = '';
  boton.setAttribute('aria-controls', id + '-actions');
  boton.setAttribute('aria-expanded', 'false');
  boton.appendChild($('qpMenuIcon').content.cloneNode(true));
  acciones.appendChild(boton);
  const menu = document.createElement('div');
  menu.id = id + '-actions';
  menu.className = 'toolbar-menu';
  menu.popover = 'auto';
  menu.setAttribute('role', 'group');
  for (const elemento of elementos) menu.appendChild(elemento);
  app.appendChild(menu);
  const abrir = (x, y) => {
    hideCtx(false);
    menu.showPopover();
    menu.style.left = Math.max(8, Math.min(x, innerWidth - menu.offsetWidth - 8)) + 'px';
    menu.style.top = Math.max(8, Math.min(y, innerHeight - menu.offsetHeight - 8)) + 'px';
    [...menu.querySelectorAll('button')].find(b => !b.disabled && b.getClientRects().length)?.focus();
  };
  boton.addEventListener('click', () => {
    if (menu.matches(':popover-open')) { menu.hidePopover(); return; }
    const caja = boton.getBoundingClientRect();
    abrir(caja.right - 256, caja.bottom + 6);
  });
  vista.addEventListener('contextmenu', evento => {
    if (evento.defaultPrevented || evento.target.closest('input, textarea, button, .tr, .library-playlist')) return;
    evento.preventDefault();
    abrir(evento.clientX, evento.clientY);
  });
  menu.addEventListener('toggle', () => boton.setAttribute('aria-expanded', String(menu.matches(':popover-open'))));
  menu.addEventListener('keydown', evento => {
    if (evento.key === 'Escape') {
      evento.preventDefault();
      menu.hidePopover();
      boton.focus();
    } else if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(evento.key)) {
      evento.preventDefault();
      const botones = [...menu.querySelectorAll('button')].filter(b => !b.disabled && b.getClientRects().length);
      const indice = botones.indexOf(document.activeElement);
      const siguiente = evento.key === 'Home' ? 0 : evento.key === 'End' ? botones.length - 1
        : (indice + (evento.key === 'ArrowDown' ? 1 : -1) + botones.length) % botones.length;
      botones[siguiente]?.focus();
    }
  });
  menu.addEventListener('click', evento => {
    if (evento.target.closest('button')) menu.hidePopover();
  });
}
prepararAccionesVista('view-songs', [$('importFilesBtn'), $('addFolderBtn'), $('rescanBtn')]);
prepararAccionesVista('view-library', [$('libraryLinkBtn'), $('libraryImportM3uBtn')]);
prepararAccionesVista('view-playlist', [...document.querySelector('#view-playlist > .view-header .view-actions').children]);
let anclaCtx;
let posicionCtx;
let avisoCtx;

function enlazarMenuContextual(fila, ancla, obtenerContexto) {
  fila.addEventListener('contextmenu', evento => {
    evento.preventDefault();
    const caja = ancla.getBoundingClientRect();
    const teclado = evento.clientX === 0 && evento.clientY === 0;
    showCtx(teclado ? caja.left : evento.clientX, teclado ? caja.bottom : evento.clientY, ancla, obtenerContexto());
  });
  fila.addEventListener('keydown', evento => {
    if (evento.key !== 'ContextMenu' && !(evento.shiftKey && evento.key === 'F10')) return;
    evento.preventDefault();
    const origen = evento.target.closest('button') || ancla;
    const caja = origen.getBoundingClientRect();
    showCtx(caja.left, caja.bottom, origen, obtenerContexto());
  });
}

function colocarCtx() {
  const [x, y] = posicionCtx;
  const margen = 8;
  ctx.style.left = Math.max(margen, Math.min(x, innerWidth - ctx.offsetWidth - margen)) + 'px';
  ctx.style.top = Math.max(margen, Math.min(y, innerHeight - ctx.offsetHeight - margen)) + 'px';
  ctx.style.setProperty('--ctx-origin', (y > innerHeight / 2 ? 'bottom' : 'top') + ' ' + (x > innerWidth / 2 ? 'right' : 'left'));
}

function showCtx(x, y, ancla, contexto) {
  document.querySelectorAll('.toolbar-menu:popover-open').forEach(menu => menu.hidePopover());
  contextoPista = contexto;
  anclaCtx = ancla;
  posicionCtx = [x, y];
  const inmersivo = $('immersive');
  (inmersivo.classList.contains('active') ? inmersivo : app).appendChild(ctx);
  ctx.inert = false;
  $('ctxPlaylistActions').hidden = !contexto.lista;
  $('ctxTrackActions').hidden = !!contexto.lista;
  const detalle = [contexto.pista?.artist, contexto.pista?.album]
    .filter(valor => valor && valor !== '—').join(' · ');
  $('ctxTrackMeta').textContent = detalle;
  $('ctxTrackMeta').hidden = !detalle;
  if (contexto.lista) {
    $('ctxTitle').textContent = contexto.lista.name;
    $('ctxPinPlaylist').textContent = contexto.lista.pinned ? T.unpinPlaylist : T.pinPlaylist;
  } else {
    const indice = contexto.indiceCola;
    const enCola = indice !== undefined;
    $('ctxTitle').textContent = contexto.pista.title || contexto.pista.path?.split(/[/\\]/).pop();
    $('ctxFavorite').textContent = isFavorite((contexto.pistaParaCola || contexto.pista).path) ? T.removeFavorite : T.like;
    $('ctxQueueActions').hidden = !enCola;
    $('ctxPlaylistRemove').hidden = !contexto.quitarDeLista;
    $('ctxQueueRemove').hidden = !enCola;
    $('ctxRemoveSeparator').hidden = !enCola && !contexto.quitarDeLista;
    $('ctxMoveUp').disabled = indice <= state.current_index + 1 || siguientesEnCola.has(indice) !== siguientesEnCola.has(indice - 1);
    $('ctxMoveDown').disabled = indice >= state.queue.length - 1 || siguientesEnCola.has(indice) !== siguientesEnCola.has(indice + 1);
    $('ctxMoveUp').hidden = $('ctxMoveUp').disabled;
    $('ctxMoveDown').hidden = $('ctxMoveDown').disabled;
    $('ctxPlayNext').disabled = enCola && siguientesEnCola.has(indice);
    $('ctxQueueEnd').hidden = enCola;
    $('ctxAddTo').setAttribute('aria-expanded', 'false');
    $('ctxPls').hidden = true;
    $('ctxEditTags').hidden = !contexto.pista.path || !!contexto.pista.youtubeRemota;
  }
  ctx.classList.add('active');
  ctx.scrollTop = 0;
  colocarCtx();
  $(contexto.lista ? 'ctxPinPlaylist' : 'ctxPlay').focus({ preventScroll: true });
}

function hideCtx(devolverFoco = true) {
  if (!contextoPista) return;
  ctx.classList.remove('active');
  ctx.inert = true;
  contextoPista = null;
  if (ctx.parentElement !== app) app.appendChild(ctx);
  if (devolverFoco && anclaCtx?.isConnected) anclaCtx.focus({ preventScroll: true });
}

function mostrarAvisoCtx(texto) {
  const aviso = $('ctxFeedback');
  const inmersivo = $('immersive');
  (inmersivo.classList.contains('active') ? inmersivo : app).appendChild(aviso);
  aviso.inert = false;
  aviso.textContent = texto;
  clearTimeout(avisoCtx);
  avisoCtx = setTimeout(() => { aviso.textContent = ''; }, 3000);
}

function asegurarPistaCtx(contexto, accion) {
  const { pista } = contexto;
  const preparar = contexto.preparar || (pista.youtubeRemota && (() => descargarPistaYoutube(pista, pista.youtubeCuenta, true)));
  if (!preparar) { accion(pista); return; }
  preparar().then(pista => {
    refrescarBibliotecaYoutube();
    accion(pista);
  }).catch(error => mostrarAvisoCtx(T.youtubeErrors[error] || T.youtubeErrors.descarga));
}

function copiarPistaALista(contexto, destino) {
  asegurarPistaCtx(contexto, pista => {
    if (!state.playlists.includes(destino)) return;
    if (destino.tracks.includes(pista.path)) {
      mostrarAvisoCtx(T.ctxContains(destino.name));
      return;
    }
    anadirPistaLocal(destino, pista.path);
    if (currentView === 'playlist' && activePlaylistId === destino.id) showPlaylistView(destino.id);
    saveState();
    mostrarAvisoCtx(T.ctxCopied(destino.name));
  });
}

document.addEventListener('pointerdown', evento => {
  if (!ctx.contains(evento.target)) hideCtx(false);
});
window.addEventListener('resize', () => { if (contextoPista) colocarCtx(); });
ctx.addEventListener('focusout', evento => {
  if (evento.relatedTarget && !ctx.contains(evento.relatedTarget)) hideCtx(false);
});
ctx.addEventListener('keydown', evento => {
  if (evento.key === 'Escape') {
    evento.preventDefault();
    hideCtx();
    return;
  }
  const teclas = ['ArrowDown', 'ArrowUp', 'Home', 'End'];
  if (!teclas.includes(evento.key)) return;
  evento.preventDefault();
  const botones = [...ctx.querySelectorAll('button:not(:disabled)')].filter(boton => !boton.closest('[hidden]'));
  const i = botones.indexOf(document.activeElement);
  const siguiente = evento.key === 'Home' ? 0 : evento.key === 'End' ? botones.length - 1
    : (i + (evento.key === 'ArrowDown' ? 1 : -1) + botones.length) % botones.length;
  botones[siguiente]?.focus();
});

$('ctxAddTo').addEventListener('click', () => {
  const destinos = $('ctxPls');
  destinos.hidden = !destinos.hidden;
  $('ctxAddTo').setAttribute('aria-expanded', String(!destinos.hidden));
  if (!destinos.hidden) {
    const manuales = state.playlists.filter(lista => !lista.youtube);
    destinos.replaceChildren();
    if (!manuales.length) {
      const mensaje = document.createElement('p');
      mensaje.className = 'ctx-label';
      mensaje.textContent = T.noLists;
      destinos.appendChild(mensaje);
    }
    for (const lista of manuales) {
      const boton = document.createElement('button');
      boton.type = 'button';
      boton.className = 'ctx-item';
      boton.textContent = lista.name;
      boton.addEventListener('click', () => {
        const contexto = contextoPista;
        hideCtx();
        copiarPistaALista(contexto, lista);
      });
      destinos.appendChild(boton);
    }
  }
  colocarCtx();
});

function ejecutarCtx(id, accion) {
  $(id).addEventListener('click', () => {
    const contexto = contextoPista;
    if (!contexto) return;
    const origen = anclaCtx;
    hideCtx();
    accion(contexto, origen);
  });
}

ejecutarCtx('ctxPlay', contexto => contexto.reproducir());
ejecutarCtx('ctxFavorite', contexto => {
  const pista = contexto.pistaParaCola || contexto.pista;
  toggleFavorite(pista.path, null, pista.youtubeRemota ? pista : null);
  syncImmFavorite();
});
ejecutarCtx('ctxEditPlaylist', ({ lista }) => openPlaylistEditor(lista.id));
ejecutarCtx('ctxEditTags', contexto => { if (contexto.pista?.path) openTagEditor(contexto.pista); });
ejecutarCtx('ctxPinPlaylist', ({ lista }, origen) => {
  if (!state.playlists.includes(lista)) return;
  lista.pinned = !lista.pinned;
  updatePlaylistNav();
  const id = CSS.escape(lista.id);
  const ficha = origen.closest('.library-playlist');
  const accion = origen.classList.contains('library-playlist-menu') ? 'library-playlist-menu' : 'library-playlist-open';
  const destino = ficha
    ? document.querySelector(`#libraryPlaylistGrid [data-id="${id}"] .${accion}`)
    : document.querySelector(`#playlistNav [data-id="${id}"]`) || document.querySelector('[data-view="library"]');
  destino?.focus({ preventScroll: true });
  saveState();
});
ejecutarCtx('ctxPlaylistRemove', contexto => contexto.quitarDeLista());
ejecutarCtx('ctxQueueRemove', contexto => quitarProximaDeCola(contexto.indiceCola));

ejecutarCtx('ctxMoveUp', contexto => moverEnCola(contexto.indiceCola, contexto.indiceCola - 1));
ejecutarCtx('ctxMoveDown', contexto => moverEnCola(contexto.indiceCola, contexto.indiceCola + 1));
// «Reproducir a continuación» respeta el orden en que se pide: cada canción
// va al final del bloque «A continuación», no delante de las ya añadidas.
// El bloque es siempre contiguo tras la actual, porque solo se entra en él
// por aquí; su final es la actual más cuántas hay.
function finDeSiguientes() {
  return state.current_index + 1 + [...siguientesEnCola].filter(i => i > state.current_index).length;
}
ejecutarCtx('ctxPlayNext', contexto => {
  if (contexto.indiceCola !== undefined) {
    moverEnCola(contexto.indiceCola, finDeSiguientes(), true);
    return;
  }
  const pista = contexto.pistaParaCola || contexto.pista;
  const destino = finDeSiguientes();
  state.queue.splice(destino, 0, pista);
  siguientesEnCola = new Set([destino, ...[...siguientesEnCola].map(i => i + Number(i >= destino))]);
  actualizarCola();
  anunciarCola(T.ctxNextDone, destino);
});
ejecutarCtx('ctxQueueEnd', contexto => {
  state.queue.push(contexto.pistaParaCola || contexto.pista);
  actualizarCola();
  mostrarAvisoCtx(T.ctxEndDone);
});

// ── Modal ──────────────────────────────────────────────────────────────────
// Un solo diálogo sirve para los dos casos: el prompt de siempre (un input) y
// el formulario de personalizar lista. openModal() queda como envoltorio para
// no tocar a quien ya lo usaba.
function openFormModal({ title, okLabel, nameValue = '', namePlaceholder, fieldsHtml = '', onReady, onSubmit, onCancel }) {
  modalReturnFocus = document.activeElement;
  modalCancelCb = onCancel;
  $('modalTitle').textContent = title;
  $('modalInput').value = nameValue;
  if (namePlaceholder) $('modalInput').placeholder = namePlaceholder;
  $('modalOk').textContent = okLabel || T.create;
  $('modalFields').innerHTML = fieldsHtml;
  $('modalBox').classList.toggle('modal-form', !!fieldsHtml);
  modalCb = onSubmit;
  const back = $('modalBack');
  back.inert = false;
  back.setAttribute('aria-hidden', 'false');
  back.classList.remove('closing');
  back.classList.add('active');
  onReady?.();
  $('modalInput').focus();
  $('modalInput').select();
}

function openModal(title, val, cb) {
  openFormModal({ title, nameValue: val, namePlaceholder: T.modalPlaceholder, okLabel: T.create, onSubmit: cb });
}

function closeModal({ cancelled = true } = {}) {
  const back = $('modalBack');
  if (!back.classList.contains('active') || back.classList.contains('closing')) return;
  const cancel = modalCancelCb;
  const retorno = modalReturnFocus;
  modalCb = null;
  modalCancelCb = null;
  modalReturnFocus = null;
  // Cerrar sin aceptar deshace lo que se estuviera previsualizando en vivo.
  if (cancelled) cancel?.();
  back.inert = true;
  back.setAttribute('aria-hidden', 'true');
  if (retorno?.isConnected) retorno.focus({ preventScroll: true });
  // La salida se anima (140ms) y sólo después se oculta; antes desaparecía
  // de golpe. Más rápida que la entrada: el sistema responde, no delibera.
  back.classList.add('closing');
  const finish = () => {
    back.classList.remove('active', 'closing');
    $('modalFields').innerHTML = '';
    $('modalBox').classList.remove('modal-form');
  };
  if (reducedMotion()) { finish(); return; }
  back.addEventListener('animationend', finish, { once: true });
  setTimeout(finish, 260); // red de seguridad si el animationend no llega
}

function submitModal() {
  const cb = modalCb;
  const value = $('modalInput').value;
  closeModal({ cancelled: false });
  cb?.(value);
}

$('modalCancel').addEventListener('click', () => closeModal());
$('modalOk').addEventListener('click', submitModal);
$('modalInput').addEventListener('keydown', e => {
  if (e.key === 'Enter') submitModal();
});
$('modalBack').addEventListener('keydown', e => {
  if (e.key === 'Escape') { e.preventDefault(); closeModal(); return; }
  if (e.key !== 'Tab') return;
  const controles = [...$('modalBox').querySelectorAll('input, button, select, textarea, [tabindex]:not([tabindex="-1"])')]
    .filter(el => !el.disabled && !el.closest('[hidden]') && el.getClientRects().length);
  if (!controles.length) return;
  const extremo = e.shiftKey ? controles[0] : controles.at(-1);
  if (document.activeElement !== extremo && $('modalBox').contains(document.activeElement)) return;
  e.preventDefault();
  (e.shiftKey ? controles.at(-1) : controles[0]).focus();
});
$('modalBack').addEventListener('click', e => { if (e.target === $('modalBack')) closeModal(); });

// ── Editor de etiquetas ────────────────────────────────────────────────────
let pistaEnEdicionTags = null;

function openTagEditor(pista) {
  const dialogo = $('tagEditor');
  if (!pista?.path || dialogo.open) return;
  pistaEnEdicionTags = pista;
  $('tagTitle').value = pista.title || '';
  $('tagArtist').value = pista.artist || '';
  $('tagAlbum').value = pista.album || '';
  $('tagAlbumArtist').value = pista.album_artist || '';
  $('tagYear').value = pista.year || '';
  $('tagTrack').value = pista.track_number || '';
  $('tagGenre').value = pista.genre || '';
  $('tagEditorStatus').hidden = true;
  $('tagEditorStatus').textContent = '';
  $('tagEditorSave').disabled = false;
  $('tagEditorSave').textContent = T.save;
  dialogo.showModal();
  $('tagTitle').focus();
  $('tagTitle').select();
}

function aplicarMetaEditada(actualizada) {
  const campos = ['title', 'artist', 'album', 'album_artist', 'year', 'track_number', 'genre'];
  const copiar = destino => {
    if (!destino || destino.path !== actualizada.path) return;
    for (const c of campos) destino[c] = actualizada[c];
  };
  library.forEach(copiar);
  state.queue.forEach(copiar);
  state.history.forEach(copiar);
  state.imported_tracks.forEach(copiar);
  for (const pl of state.playlists) pl.youtube?.entries?.forEach(copiar);

  const actual = state.queue[state.current_index];
  if (actual?.path === actualizada.path) {
    refrescarTituloEnBarra(actual);
    window.bookosMprisPublish?.();
  }
  renderSongs(); renderAlbums(); renderArtists(); renderFavorites(); renderHome(); renderQueuePanel();
  if (currentView === 'playlist' && activePlaylistId) showPlaylistView(activePlaylistId);
  if (currentView === 'album-detail' && currentAlbum) {
    const pistas = library.filter(t => (t.album || '—') === currentAlbum.name);
    if (pistas.length) showAlbumDetail({ ...currentAlbum, tracks: pistas });
  }
  if (currentView === 'artist-detail' && currentArtist) {
    const pistas = library.filter(t => (t.artist || '—') === currentArtist.name);
    if (pistas.length) showArtistDetail({ ...currentArtist, count: pistas.length, tracks: pistas });
  }
  saveState();
}

$('tagEditorCancel').addEventListener('click', () => $('tagEditor').close());
$('tagEditor').addEventListener('close', () => { pistaEnEdicionTags = null; });
$('tagEditorForm').addEventListener('submit', async evento => {
  evento.preventDefault();
  if (!pistaEnEdicionTags) return;
  const boton = $('tagEditorSave');
  const estado = $('tagEditorStatus');
  boton.disabled = true;
  boton.textContent = T.saving;
  estado.hidden = true;
  const entero = id => {
    const n = parseInt($(id).value, 10);
    return Number.isFinite(n) && n > 0 ? n : null;
  };
  const texto = id => {
    const v = $(id).value.trim();
    return v ? v : null;
  };
  try {
    const actualizada = await invoke('save_track_meta', {
      meta: {
        path: pistaEnEdicionTags.path,
        title: texto('tagTitle'),
        artist: texto('tagArtist'),
        album: texto('tagAlbum'),
        album_artist: texto('tagAlbumArtist'),
        year: entero('tagYear'),
        track_number: entero('tagTrack'),
        genre: texto('tagGenre'),
      },
    });
    aplicarMetaEditada(actualizada);
    $('tagEditor').close();
    mostrarAvisoCtx(T.tagSaved);
  } catch (err) {
    estado.textContent = T.tagSaveError;
    estado.hidden = false;
    console.warn('Error al guardar etiquetas:', err);
  } finally {
    boton.disabled = false;
    boton.textContent = T.save;
  }
});

// ── Keyboard ───────────────────────────────────────────────────────────────
document.addEventListener('keydown', e => {
  if (e.defaultPrevented || $('playlistEditor').open || $('playlistLink').open || $('audioDetails').open
      || $('tagEditor').open || $('updateDialog')?.open || $('storageConfirm').open || $('mobileLink').open || $('modalBack').classList.contains('active')) return;
  if (e.altKey && e.code === 'ArrowLeft') return;
  if (videoAmpliado() && e.code === 'Escape') { volverDelVideo(); return; }
  if (videoAmpliado() && !e.target.closest('input, select')) {
    if (e.code === 'Space' && !e.target.closest('button')) { e.preventDefault(); alternarReproduccion(); return; }
    if (!e.altKey && !e.ctrlKey && !e.metaKey && (e.code === 'ArrowLeft' || e.code === 'ArrowRight')) {
      e.preventDefault();
      saltarVideo(e.code === 'ArrowRight' ? 5 : -5);
      return;
    }
  }
  if (e.code === 'Escape' && $('immersive').classList.contains('active')) { closeImmersive(); return; }
  if ((e.code === 'KeyF' && e.ctrlKey && !e.altKey && !e.shiftKey)
      || (e.key === '/' && !e.target.closest('input, select, textarea, [contenteditable]'))) {
    e.preventDefault();
    closeImmersive();
    if (ventanaCompacta.matches) mostrarSidebar(true);
    $('searchInput').focus();
    $('searchInput').select();
    return;
  }
  // Los atajos de los reproductores de Windows (Reproductor multimedia,
  // Groove): funcionan aunque el foco esté en un botón o en la búsqueda,
  // salvo Ctrl+flechas dentro de un texto, donde saltan de palabra. Ctrl+P
  // además evita el diálogo de imprimir de WebView2.
  if (e.ctrlKey && !e.altKey && !e.metaKey && !e.shiftKey && e.code === 'KeyP') {
    e.preventDefault();
    markKbAction();
    alternarReproduccion();
    return;
  }
  if (e.ctrlKey && !e.altKey && !e.metaKey && !e.shiftKey && (e.code === 'ArrowRight' || e.code === 'ArrowLeft')
      && !e.target.closest('input, textarea, [contenteditable]')) {
    e.preventDefault();
    markKbAction();
    if (e.code === 'ArrowRight') playNext(); else playPrev();
    return;
  }
  if (e.code === 'KeyF' && !e.repeat && !e.ctrlKey && !e.altKey && !e.metaKey
      && !e.target.closest('input, select, textarea, [contenteditable]')) {
    $('immersive').classList.contains('active') ? closeImmersive() : openImmersive();
    return;
  }
  if (e.target.closest('input, button, select, textarea, a, [contenteditable], [role="slider"]')) return;
  if (['Space', 'ArrowRight', 'ArrowLeft', 'ArrowUp', 'ArrowDown'].includes(e.code)) markKbAction();
  if (e.code === 'Space') { e.preventDefault(); alternarReproduccion(); }
  if (e.code === 'ArrowRight' && e.shiftKey) audio.currentTime = Math.min(audio.duration || 0, audio.currentTime + 10);
  else if (e.code === 'ArrowRight') playNext();
  if (e.code === 'ArrowLeft' && e.shiftKey) audio.currentTime = Math.max(0, audio.currentTime - 10);
  else if (e.code === 'ArrowLeft') playPrev();
  if (e.code === 'KeyM' && !e.ctrlKey && !e.altKey && !e.metaKey) document.querySelector('.js-mute-btn')?.click();
  if (!e.ctrlKey && !e.altKey && !e.metaKey && !e.repeat) {
    if (e.code === 'KeyS') { markKbAction(); $('shuffleBtn').click(); return; }
    if (e.code === 'KeyR') { markKbAction(); $('repeatBtn').click(); return; }
    if (e.code === 'KeyQ') { document.querySelector('.js-queue-btn')?.click(); return; }
    if (/^Digit[0-9]$/.test(e.code) && playbackLoaded && Number.isFinite(audio.duration) && audio.duration > 0) {
      markKbAction();
      audio.currentTime = (Number(e.code.slice(5)) / 10) * audio.duration;
      return;
    }
  }
  if (e.code === 'KeyL' && !e.ctrlKey && !e.altKey && !e.metaKey && state.queue[state.current_index]) {
    const { path } = state.queue[state.current_index];
    toggleFavorite(path);
    syncImmFavorite();
    mostrarAvisoCtx(isFavorite(path) ? T.favOn : T.favOff);
  }
  if (e.code === 'ArrowUp') { setVolume(state.volume + .05); saveState(); }
  if (e.code === 'ArrowDown') { setVolume(state.volume - .05); saveState(); }
  if (e.code === 'Escape') { closeImmersive(); closeModal(); }
});

// ── Init ───────────────────────────────────────────────────────────────────
function applyTranslations() {
  // Sidebar nav labels — find last text node to avoid clobbering SVG
  const setSbLabel = (sel, text) => {
    const btn = document.querySelector(sel);
    // last child is the text node after the SVG
    const nodes = [...btn.childNodes].filter(n => n.nodeType === 3);
    if (nodes.length) nodes[nodes.length - 1].textContent = ' ' + text;
    btn.setAttribute('aria-label', text);
    btn.title = text;
  };
  setSbLabel('[data-view="home"]', T.home);
  setSbLabel('[data-view="songs"]', T.songs);
  setSbLabel('[data-view="albums"]', T.albums);
  setSbLabel('[data-view="artists"]', T.artists);
  setSbLabel('[data-view="favorites"]', T.favorites);
  setSbLabel('[data-view="stats"]', T.stats);
  setSbLabel('[data-view="settings"]', T.settings);
  setSbLabel('[data-view="library"]', T.library);
  traducirBusquedaYoutube();
  $('youtubeDataSaverLabel').textContent = T.youtubeDataSaver;
  $('youtubeDataSaverHelp').textContent = T.youtubeDataHelp;
  $('saltarSilenciosLabel').textContent = T.saltarSilencios;
  $('saltarSilenciosHelp').textContent = T.saltarSilenciosHelp;
  const setLastText = (id, text) => {
    const el = $(id);
    const nodes = [...el.childNodes].filter(n => n.nodeType === 3);
    if (nodes.length) nodes[nodes.length - 1].textContent = ' ' + text;
    else el.appendChild(document.createTextNode(' ' + text));
  };
  setLastText('addFolderBtn', T.addFolder);
  setLastText('shuffleAllBtn', T.shuffleAll);
  $('importFilesLabel').textContent = T.importFiles;
  $('plImportLabel').textContent = T.importFiles;
  $('rescanLabel').textContent = T.rescan;
  $('plExportLabel').textContent = T.m3uExport;
  $('libraryImportM3uBtn').textContent = T.m3uImport;
  $('plSearchInput').placeholder = T.filterPlaceholder;
  // El click en la portada abre el editor completo, no sólo el selector de imagen
  $('plCoverEditLabel').textContent = T.customize;
  $('plEditLabel').textContent = T.customize;
  syncImmFavorite();
  $('plViewListBtn').title = T.viewList;
  $('plViewGridBtn').title = T.viewGrid;
  $('plDensityBtn').title = T.density;
  $('plEmptySub').textContent = T.noResults;
  document.querySelectorAll('.js-add-folder-btn').forEach(btn => { btn.textContent = T.addFolder; });
  $('emptyState').querySelector('.empty-title').textContent = T.emptyTitle;
  $('emptyState').querySelector('.empty-sub').textContent = T.emptySub;
  $('albumsEmptyTitle').textContent = T.albumsEmptyTitle;
  $('albumsEmptySub').textContent = T.albumsEmptySub;
  $('artistsEmptyTitle').textContent = T.artistsEmptyTitle;
  $('artistsEmptySub').textContent = T.artistsEmptySub;
  ponerTitulo('pb', T.noPlayback, false);
  ponerTitulo('imm', T.noPlayback, false);
  $('deletePlBtn').textContent = T.deletePlaylist;
  const etiquetas = {
    libraryTitle: 'library', libraryPlaylistsTitle: 'playlists', pinnedPlaylistsTitle: 'pinnedPlaylists',
    libraryLinkBtn: 'linkPlaylists', playlistLinkBtn: 'linkPlaylists', playlistLinkSync: 'youtubeSync',
    playlistLinkTitle: 'linkPlaylists', playlistLinkHelp: 'linkHelp', playlistLinkLocalLabel: 'linkLocal',
    playlistUnlink: 'unlinkPlaylist', playlistLinkCancel: 'cancel', playlistLinkSave: 'linkSave',
    newPlaylistBtn: 'newPlaylist', ctxEditPlaylist: 'editPlaylist', ctxEditTags: 'editTags',
    tagEditorTitle: 'editTags', tagTitleLabel: 'title', tagArtistLabel: 'artist', tagAlbumLabel: 'album',
    tagAlbumArtistLabel: 'tagAlbumArtist', tagYearLabel: 'tagYear', tagTrackLabel: 'tagTrack', tagGenreLabel: 'tagGenre',
    tagEditorCancel: 'cancel', tagEditorSave: 'save',
    immCoverMode: 'coverMode', immVideoMode: 'videoMode', immVideoRetry: 'videoRetry', immVideoAuto: 'videoAuto',
    playlistEditorTitle: 'editPlaylist', playlistPreviewLabel: 'playlistPreview', playlistNameLabel: 'playlistName',
    playlistDescriptionLabel: 'playlistDescription', playlistCoverLabel: 'fieldCover', playlistColorLabel: 'fieldColor',
    playlistColorMain: 'colorMain', playlistColorSecond: 'colorSecond', playlistGradientLabel: 'useGradient',
    playlistAngleLabel: 'angle', playlistCoverColor: 'coverColor', mfPickCover: 'chooseImage', mfMosaic: 'autoMosaic',
    mfClearCover: 'removeCover', playlistEditorCancel: 'cancel', playlistEditorSave: 'save',
    audioDetailsTitle: 'audioRouteTitle', audioOutputLabel: 'audioOutput',
    audioSourceLabel: 'audioSource', audioPlaybackLabel: 'audioPlayback', audioFadeLabel: 'audioFade',
    audioDetailsClose: 'audioDone',
    audioRateLabel: 'audioRate', audioDepthLabel: 'audioDepth', audioBitrateLabel: 'audioBitrate',
    appearanceTitle: 'appearance',
    audioLossless: 'audioLossless', youtubeLoginLabel: 'youtubeLogin', youtubeLoginHelp: 'youtubeLoginHelp', youtubeLoginBtn: 'youtubeLoginBtn',
    youtubeBrowserLabel: 'youtubeBrowser', youtubeBrowserHelp: 'youtubeBrowserHelp', youtubeBrowserBtn: 'youtubeConnect',
    youtubeSessionLabel: 'youtubeToken', youtubeSessionHelp: 'youtubeSessionHelp', youtubeConnectBtn: 'youtubeConnect',
    youtubeMethodsLabel: 'youtubeMethods', youtubePreferencesTitle: 'youtubePreferences', youtubeDisconnectBtn: 'youtubeDisconnect',
    youtubeSyncToggleLabel: 'youtubeAutoSync', youtubeSyncToggleHelp: 'youtubeAutoSyncHelp',
    youtubeDownloadToggleLabel: 'youtubeAutoDownload', youtubeDownloadToggleHelp: 'youtubeAutoDownloadHelp',
    youtubeQualityLabel: 'youtubeQuality', youtubeQualityHelp: 'youtubeQualityHelp',
    youtubeSyncLabel: 'youtubeSync', youtubeAccountSyncBtn: 'youtubeSync', youtubeDownloadBtn: 'youtubeDownload',
    musicFoldersTitle: 'musicFolders', plShuffleLabel: 'shuffle',
    settingsPlaybackLabel: 'settingsPlayback', settingsLibraryLabel: 'settingsLibrary', settingsParent: 'settings',
    storageLabel: 'storage', storageHelp: 'storageHelp', storageConfirmCancel: 'cancel', storageConfirmOk: 'storageDelete', storageTotalLabel: 'storageTotal',
    storageRefresh: 'storageRefresh', storageAudio: 'storageAudio', storageVideo: 'storageVideo',
    storageArtwork: 'storageArtwork', storageLyrics: 'storageLyrics', storageOther: 'storageOther', storageCache: 'storageCache',
    settingsYoutubeHelp: 'settingsYoutubeHelp', settingsPlaybackHelp: 'settingsPlaybackHelp', settingsLibraryHelp: 'settingsLibraryHelp',
    artistPhotosLabel: 'artistPhotos', artistPhotosHelp: 'artistPhotosHelp',
    discordLabel: 'discord', discordHelp: 'discordHelp', discordPreviewLabel: 'discordPreview',
    explicitLabel: 'explicitBadge', explicitHelp: 'explicitBadgeHelp',
    songNotificationsLabel: 'songNotifications', songNotificationsHelp: 'songNotificationsHelp',
    smartRecentLabel: 'smartRecent', smartUnplayedLabel: 'smartUnplayed',
    smartTopMonthLabel: 'smartTopMonth', homeStatsLabel: 'homeStats', clearSmartBtn: 'clearFilter',
    duplicatesLabel: 'smartDuplicates', duplicatesBtn: 'duplicatesView',
    replayGainTitle: 'replayGain', replayGainSub: 'replayGainSub',
    replayGainModeTitle: 'replayGainMode', replayGainModeSub: 'replayGainModeSub',
    replayPreampTitle: 'replayPreamp', replayPreampSub: 'replayPreampSub',
    queueEndTitle: 'queueEnd', queueEndSub: 'queueEndSub', autoplayStartTitle: 'autoplayStart',
    autoplayStartSub: 'autoplayStartSub', fadePauseTitle: 'fadePause', fadePauseSub: 'fadePauseSub', lyricsTitle: 'lyrics', lyricsDownload: 'lyricsDownload', lyricsFollow: 'lyricsFollow', plPlayLabel: 'ctxPlay',
  };
  for (const [id, clave] of Object.entries(etiquetas)) $(id).textContent = T[clave];
  for (const boton of document.querySelectorAll('[data-storage-delete]')) boton.textContent = T.storageDelete;
  $('shuffleBtn').setAttribute('aria-keyshortcuts', 's');
  $('immShuffleBtn').setAttribute('aria-keyshortcuts', 's');
  $('repeatBtn').setAttribute('aria-keyshortcuts', 'r');
  $('immRepeatBtn').setAttribute('aria-keyshortcuts', 'r');
  document.querySelectorAll('.js-queue-btn').forEach(b => b.setAttribute('aria-keyshortcuts', 'q'));
  for (const [id, clave] of Object.entries({
    pbArt: 'immersive', immClose: 'close', immLyricsBtn: 'lyrics', immCodec: 'audioDetails', qpClose: 'close',
    plPlayBtn: 'ctxPlay', plShuffleBtn: 'shuffle',
    immMediaToggle: 'mediaMode',
    immVideoQuality: 'videoQuality', immVideoProgress: 'position', immVideoBack: 'videoBack', immVideoForward: 'videoForward',
    settingsBackBtn: 'volver', settingsNavigation: 'settings',
    plCover: 'editPlaylist',
    searchInput: 'searchPlaceholder', plSearchInput: 'filterPlaceholder',
    sidebarToggle: 'navLabel', closeBtn: 'close', minBtn: 'minimize', maxBtn: 'maximize',
    playBtn: 'ctxPlay', immPlay: 'ctxPlay', prevBtn: 'previous', immPrev: 'previous',
    nextBtn: 'next', immNext: 'next', shuffleBtn: 'shuffle', immShuffleBtn: 'shuffle',
    muteBtn: 'mute', immMuteBtn: 'mute', resumePlayBtn: 'ctxPlay',
    pbProgRange: 'position', immProgRange: 'position',
  })) {
    const elemento = $(id);
    elemento.setAttribute('aria-label', T[clave]);
    if (elemento.matches('button')) elemento.title = T[clave];
  }
  // El atajo va solo en la descripción emergente: en aria-label el lector
  // de pantalla lo leería en cada botón; para eso está aria-keyshortcuts.
  for (const [id, atajo] of Object.entries({
    playBtn: 'Control+P', immPlay: 'Control+P', prevBtn: 'Control+ArrowLeft', immPrev: 'Control+ArrowLeft',
    nextBtn: 'Control+ArrowRight', immNext: 'Control+ArrowRight', muteBtn: 'M', immMuteBtn: 'M',
  })) {
    $(id).setAttribute('aria-keyshortcuts', atajo);
    $(id).title += ` (${atajo.replace('Control', 'Ctrl').replace('ArrowLeft', '←').replace('ArrowRight', '→')})`;
  }
  for (const opcion of document.querySelectorAll('#immVideoQualityMenu [data-quality]:not([data-quality="0"])')) {
    opcion.textContent = T.videoUpTo(opcion.dataset.quality === '2160' ? '4K' : `${opcion.dataset.quality}p`);
  }
  actualizarCalidadVideo();
  $('settingsAddFolderLabel').textContent = T.addFolder;
  [...$('youtubeQuality').options].forEach((opcion, i) => { opcion.textContent = T.youtubeQualities[i]; });
  [...$('replayGainMode').options].forEach((opcion, i) => { opcion.textContent = T.replayGainModes[i]; });
  [...$('queueEndSelect').options].forEach((opcion, i) => { opcion.textContent = T.queueEndModes[i]; });
  $('crossfadeTitle').textContent = T.crossfade;
  $('crossfadeSub').textContent = T.crossfadeSub;
  paintCrossfade();
  // Track table heads
  document.querySelectorAll('.th-title').forEach(el => el.textContent = T.title);
  document.querySelectorAll('.th-artist').forEach(el => el.textContent = T.artist);
  document.querySelectorAll('.th-album').forEach(el => el.textContent = T.album);
  document.querySelectorAll('.th-dur[data-sort]').forEach(el => {
    el.setAttribute('aria-label', T.duration);
    el.title = T.duration;
  });
  document.querySelectorAll('.js-vol-track').forEach(track => track.setAttribute('aria-label', T.volume));
  // Views titles
  document.querySelector('#view-songs .view-title').textContent = T.songs;
  document.querySelector('#view-albums .view-title').textContent = T.albums;
  document.querySelector('#view-artists .view-title').textContent = T.artists;
  document.querySelector('#view-settings .view-title').textContent = T.settings;
  $('homeTitle').textContent = T.home;
  $('favTitle').textContent = T.favorites;
  $('favThTitle').textContent = T.title;
  $('favThArtist').textContent = T.artist;
  $('favThAlbum').textContent = T.album;
  $('favEmptyTitle').textContent = T.favEmptyTitle;
  $('favEmptySub').textContent = T.favEmptySub;
  $('resumeLabel').textContent = T.resumeLabel;
  $('historyTitle').textContent = T.historyTitle;
  $('historyEmptySub').textContent = T.historyEmptySub;
  $('qpTitle').textContent = T.queueTitle;
  $('qpEmpty').textContent = T.queueEmpty;
  for (const boton of document.querySelectorAll('.js-queue-btn')) {
    boton.title = T.queueTitle;
    boton.setAttribute('aria-label', T.queueTitle);
  }
  $('libraryPlaylistSearch').setAttribute('aria-label', T.searchPlaylists);
  $('libraryPlaylistSearch').placeholder = T.searchPlaylists + '…';
  document.querySelectorAll('[data-more-actions]').forEach(boton => {
    boton.title = T.moreActions;
    boton.setAttribute('aria-label', T.moreActions);
    $(boton.getAttribute('aria-controls')).setAttribute('aria-label', T.moreActions);
  });
  // ctx
  for (const [id, clave] of Object.entries({
    ctxPlay: 'ctxPlayNow', ctxPlayNext: 'ctxPlayNext', ctxQueueEnd: 'ctxQueueEnd', ctxAddTo: 'ctxAddTo',
    ctxMoveUp: 'ctxMoveUp', ctxMoveDown: 'ctxMoveDown', ctxQueueRemove: 'ctxQueueRemove', ctxPlaylistRemove: 'ctxPlaylistRemove',
  })) $(id).textContent = T[clave];
  // modal
  $('modalTitle').textContent = T.modalNewPlaylist;
  $('modalInput').placeholder = T.modalPlaceholder;
  $('modalCancel').textContent = T.cancel;
  $('modalOk').textContent = T.create;
  traducirDescargas();
  traducirMovil();
  traducirEstadisticas();
  traducirTemporizador();
  traducirActualizador();
}

// Cabeceras ordenables de cada vista
wireSortHead('songsHead', 'songs', () => { smartOrdenRanking = false; renderSongs(); });
wireSortHead('favHead', 'favorites', () => renderFavorites());
wireSortHead('plHead', 'playlist', () => { if (activePlaylistId) showPlaylistView(activePlaylistId); });
wireSortHead('adHead', 'album', () => { if (currentAlbum) showAlbumDetail(currentAlbum); });
wireSortHead('artHead', 'artist', () => { if (currentArtist) showArtistDetail(currentArtist); });

async function init() {
  await loadState();
  LANG = (await invoke('bookos_language').catch(() => null)) || LANG;
  T = TRADUCCIONES[LANG];
  state.theme = 'auto';
  await applyTheme(state.theme);
  matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { if (state.theme === 'auto') applyTheme('auto'); });
  setVolume(state.volume);
  applyTranslations();

  $('crossfadeRange').value = state.crossfade || 0;
  $('replayGainToggle').checked = state.replay_gain;
  $('replayGainMode').value = state.replay_gain_mode;
  $('replayPreampRange').value = state.replay_preamp;
  paintPreamp();
  sincronizarAjustesReplay();
  $('queueEndSelect').value = state.queue_end;
  $('autoplayStartToggle').checked = state.autoplay_start;
  $('fadePauseToggle').checked = state.fade_pause;
  $('saltarSilenciosToggle').checked = state.saltar_silencios;
  $('artistPhotosToggle').checked = state.online_artist_art;
  $('discordToggle').checked = state.discord_habilitado;
  pintarEstadoDiscord(state.discord_habilitado ? 'buscando' : 'desactivado');
  $('discordPreviewProgress').setAttribute('aria-label', T.position);
  $('explicitToggle').checked = state.explicit_badge;
  aplicarMarcaExplicita();
  $('songNotificationsToggle').checked = state.song_notifications;
  invoke('avisar_cambio_de_cancion', { activo: state.song_notifications });
  paintCrossfade();
  syncShuffleRepeatUI();

  mostrarSidebar(!ventanaCompacta.matches);
  showView('songs');
  updatePlaylistNav();
  renderFolders();
  renderQueuePanel();

  // La ventana se muestra ANTES de escanear. Antes se hacía al revés y con una
  // biblioteca grande el reproductor no aparecía en pantalla durante minutos,
  // dando la sensación de que no había arrancado.
  await appWindow.show();
  iniciarYoutube();
  iniciarActualizador();

  const iniciales = await invoke('rutas_iniciales').catch(() => []);
  const carpetasIniciales = iniciales.filter(r => r.is_dir).map(r => r.path);
  if (carpetasIniciales.length) await registrarCarpetasNuevas(carpetasIniciales);

  if (state.music_folders.length || state.imported_tracks.length) {
    await scanAll();
  }

  const archivosIniciales = iniciales.filter(r => !r.is_dir).map(r => r.path);
  const agregadas = archivosIniciales.length ? await importarRutas(archivosIniciales) : [];
  if (agregadas.length) {
    await playTracklist(agregadas, 0);
  } else if (savedPlayback) {
    restaurarReproduccion();
  }
}

$('replayGainToggle').addEventListener('change', evento => {
  state.replay_gain = evento.target.checked;
  sincronizarAjustesReplay();
  setVolume(state.volume);
  saveState();
});

$('saltarSilenciosToggle').addEventListener('change', evento => {
  state.saltar_silencios = evento.target.checked;
  const pista = state.queue[state.current_index];
  if (pista && playbackLoaded) prepararSilencios(pista, audio);
  discardPreload();
  saveState();
});

document.addEventListener('DOMContentLoaded', init, { once: true });
