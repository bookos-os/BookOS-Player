const intervaloYoutube = 15 * 60_000;
const descargasYoutube = new Map();
const historialDescargasYoutube = new Map();
const estadosYoutube = new Map();
const colaDescargasYoutube = [];
let descargasActivasYoutube = 0;
let descargasYoutubePausadas = false;
let sesionYoutube = 'comprobando';
let ocupadaSesionYoutube = false;
let faseSincronizacionYoutube = null;
let errorCuentaYoutube = null;
let ultimaRevisionYoutube = null;
let generacionYoutube = 0;
const sincronizacionesPublicas = new Map();
const urlsAudioYoutube = new Map();

Object.assign(TRADUCCIONES.es, {
  searchWhere: 'Buscar en', searchYoutubePlaceholder: 'Buscar en YouTube Music…',
  youtubeSearchHint: 'Busca una canción, álbum o artista.',
  youtubeSearchWaiting: 'Buscando en YouTube Music…',
  youtubeSearchEmpty: 'No se encontraron canciones ni vídeos.',
  youtubeSearchCount: n => n === 1 ? '1 resultado' : `${n} resultados`,
  youtubeSaveTrack: 'Añadir', youtubeSavedTrack: 'En biblioteca', youtubePlay: 'Escuchar',
  youtubePauseQueue: 'Pausar cola', youtubeResumeQueue: 'Reanudar cola', youtubeCancelJob: 'Cancelar',
  youtubeCancelledJob: 'Descarga cancelada',
  youtubeDataSaver: 'Ahorrar datos al escuchar', youtubeDataHelp: 'Baja la calidad en redes medidas por Windows',
  saltarSilencios: 'Saltar silencios', saltarSilenciosHelp: 'Al principio y al final de las canciones guardadas',
});
Object.assign(TRADUCCIONES.en, {
  searchWhere: 'Search in', searchYoutubePlaceholder: 'Search YouTube Music…',
  youtubeSearchHint: 'Search for a song, album or artist.',
  youtubeSearchWaiting: 'Searching YouTube Music…',
  youtubeSearchEmpty: 'No songs or videos found.',
  youtubeSearchCount: n => n === 1 ? '1 result' : `${n} results`,
  youtubeSaveTrack: 'Add', youtubeSavedTrack: 'In library', youtubePlay: 'Listen',
  youtubePauseQueue: 'Pause queue', youtubeResumeQueue: 'Resume queue', youtubeCancelJob: 'Cancel',
  youtubeCancelledJob: 'Download cancelled',
  youtubeDataSaver: 'Use less data while listening', youtubeDataHelp: 'Lowers quality on networks marked as metered by Windows',
  saltarSilencios: 'Skip silence', saltarSilenciosHelp: 'At the start and end of saved songs',
});
TRADUCCIONES.es.youtubeErrors.cancelada = TRADUCCIONES.es.youtubeCancelledJob;
TRADUCCIONES.en.youtubeErrors.cancelada = TRADUCCIONES.en.youtubeCancelledJob;

let busquedaYoutube = { consulta: '' };
let consultandoYoutube = false;

function traducirBusquedaYoutube() {
  $('searchSources').setAttribute('aria-label', T.searchWhere);
  $('searchLocal').textContent = T.library;
  const etiqueta = buscarEnYoutube ? T.searchYoutubePlaceholder : T.searchPlaceholder;
  $('searchInput').placeholder = etiqueta;
  $('searchInput').setAttribute('aria-label', etiqueta);
  if (currentView === 'youtube-search') pintarBusquedaYoutube();
}

function prepararBusquedaYoutube(consulta) {
  if (busquedaYoutube.consulta !== consulta || busquedaYoutube.error) {
    busquedaYoutube = { consulta };
    pintarBusquedaYoutube();
  }
}

async function solicitarBusquedaYoutube(consulta) {
  const peticion = busquedaYoutube;
  if (!consulta || consulta !== peticion.consulta || peticion.resultados || consultandoYoutube) return;
  consultandoYoutube = true;
  try {
    peticion.resultados = await invoke('buscar_youtube_music', { consulta, idioma: LANG });
  } catch (error) {
    peticion.error = error;
  } finally {
    consultandoYoutube = false;
    if (peticion === busquedaYoutube) pintarBusquedaYoutube();
    else if (buscarEnYoutube && currentView === 'youtube-search') solicitarBusquedaYoutube(busquedaYoutube.consulta);
  }
}

function pistaRemotaYoutube(entrada, cuenta = false) {
  return {
    ...entrada, path: `bookos-youtube://${entrada.id}`, youtubeRemota: true,
    youtubeCuenta: !!cuenta, replay_gain: null,
  };
}

function pistaReproducibleYoutube(entrada) {
  return library.find(pista => pista.path === entrada.path) || pistaRemotaYoutube(entrada);
}

function resolverAudioYoutube(id, renovar) {
  const ahorrarDatos = state.youtube_ahorrar_datos;
  const pedir = () => invoke('fuente_audio_youtube', { id, ahorrarDatos });
  if (ahorrarDatos) return pedir();
  const anterior = urlsAudioYoutube.get(id);
  if (!renovar && anterior && Date.now() - anterior.fecha < 5 * 60_000) return anterior.promesa;
  const promesa = pedir().catch(error => {
    if (urlsAudioYoutube.get(id)?.promesa === promesa) urlsAudioYoutube.delete(id);
    throw error;
  });
  // Reutilizar la URL también permite que WebKit reaproveche sus rangos al repetir.
  urlsAudioYoutube.delete(id);
  urlsAudioYoutube.set(id, { fecha: Date.now(), promesa });
  if (urlsAudioYoutube.size > 32) urlsAudioYoutube.delete(urlsAudioYoutube.keys().next().value);
  return promesa;
}

function pintarBusquedaYoutube() {
  if (currentView !== 'youtube-search') return;
  const { consulta, resultados, error } = busquedaYoutube;
  $('youtubeSearchStatus').textContent = !consulta ? T.youtubeSearchHint
    : error ? (T.youtubeErrors[error] || T.youtubeErrors.consulta)
      : !resultados ? T.youtubeSearchWaiting
        : resultados.length ? T.youtubeSearchCount(resultados.length) : T.youtubeSearchEmpty;
  $('youtubeSearchResults').replaceChildren(...(resultados || []).map((entrada, indice) => {
    const fila = document.createElement('article');
    fila.className = 'youtube-search-row';
    const pista = pistaReproducibleYoutube(entrada);
    fila.innerHTML = `<div class="tr-title-wrap">${miniaturaFila(pista)}
      <div class="youtube-search-copy"><div class="tr-title">${esc(pista.title)}</div>
      <div class="tr-artist">${esc([pista.artist, pista.album].filter(Boolean).join(' · ') || '—')}</div></div></div>
      <button class="btn-action" type="button"></button>
      <button class="btn-action" type="button"></button>
      <button class="btn-action youtube-search-menu" type="button">${$('qpMenuIcon').innerHTML}</button>`;
    const [escuchar, guardar, menu] = fila.querySelectorAll('button');
    marcarExplicita(fila, pista);
    const reproducir = () => playTracklist(resultados.map(pistaReproducibleYoutube), indice);
    const preparar = () => descargarPistaYoutube(entrada, true, true).then(guardada => {
      entrada.path = guardada.path;
      return guardada;
    });
    escuchar.textContent = T.youtubePlay;
    escuchar.setAttribute('aria-label', `${T.youtubePlay}: ${pista.title}`);
    escuchar.addEventListener('click', reproducir);
    const guardada = !pista.youtubeRemota;
    guardar.textContent = guardada ? T.youtubeSavedTrack : T.youtubeSaveTrack;
    guardar.disabled = guardada || descargasYoutube.has(entrada.id);
    guardar.setAttribute('aria-label', `${guardar.textContent}: ${pista.title}`);
    guardar.addEventListener('click', () => {
      guardar.disabled = true;
      preparar().then(refrescarBibliotecaYoutube).catch(error => {
        mostrarAvisoCtx(T.youtubeErrors[error] || T.youtubeErrors.descarga);
      }).finally(pintarBusquedaYoutube);
    });
    menu.setAttribute('aria-label', `${T.ctxMore}: ${pista.title}`);
    const contexto = () => ({
      pista: guardada ? pista : entrada, pistaParaCola: pista, reproducir, preparar: guardada ? null : preparar,
    });
    enlazarMenuContextual(fila, menu, contexto);
    menu.addEventListener('click', () => {
      const caja = menu.getBoundingClientRect();
      showCtx(caja.left, caja.bottom, menu, contexto());
    });
    return fila;
  }));
}

function estadoListaYoutube(lista) {
  const estado = estadosYoutube.get(lista.id);
  if (estado?.total) return T.youtubeProgress(estado.hechas, estado.total);
  if (estado?.error) return T.youtubeErrors[estado.error] || T.youtubeErrors.consulta;
  const pendientes = lista.youtube.entries.filter(pista => !pista.path).length;
  if (pendientes) return T.youtubePending(pendientes);
  if (lista.youtube.syncedAt) return T.youtubeUpdated(formatoRevision(lista.youtube.syncedAt));
  return T.youtubeWaiting;
}

function formatoRevision(fecha) {
  return new Date(fecha).toLocaleString(LANG, { dateStyle: 'short', timeStyle: 'short' });
}

function pintarEstadoYoutube(lista) {
  const estado = estadosYoutube.get(lista.id);
  $('youtubeSyncBtn').disabled = !!faseSincronizacionYoutube || !!estado?.total || sincronizacionesPublicas.has(lista.id);
  $('youtubeSyncLabel').textContent = estado?.falloSync ? T.youtubeRetry : T.youtubeSync;
  $('youtubeDownloadBtn').hidden = !lista.youtube.entries.some(pista => !pista.path);
  $('youtubeDownloadBtn').disabled = !!estado?.total;
  $('youtubeDownloadBtn').textContent = estado?.error && !estado.falloSync ? T.youtubeRetryDownload : T.youtubeDownload;
  $('youtubeStatus').textContent = estadoListaYoutube(lista);
}

function pintarCuentaYoutube() {
  const guardada = sesionYoutube === 'guardada';
  const rechazada = sesionYoutube === 'rechazada';
  const esperando = sesionYoutube === 'comprobando';
  const ocupada = ocupadaSesionYoutube || !!faseSincronizacionYoutube;
  const parciales = ultimaRevisionYoutube?.pendientes ?? 0;
  const fecha = ultimaRevisionYoutube?.fecha;
  const titulo = ocupadaSesionYoutube ? T.youtubeChecking
    : faseSincronizacionYoutube === 'biblioteca' ? T.youtubeSyncing
    : faseSincronizacionYoutube === 'descargas' ? T.youtubeDownloading
    : rechazada ? T.youtubeSessionRejected
    : errorCuentaYoutube ? (guardada ? T.youtubeSyncFailed : T.youtubeConnectFailed)
    : esperando ? T.youtubeChecking
    : !guardada ? T.youtubeDisconnected
    : parciales ? T.youtubePartial
    : ultimaRevisionYoutube?.actualizadas ? T.youtubeConnected : T.youtubeSessionSaved;
  const detalle = ocupadaSesionYoutube || faseSincronizacionYoutube === 'biblioteca' ? ''
    : errorCuentaYoutube ? (T.youtubeErrors[errorCuentaYoutube] || T.youtubeErrors.consulta)
    : parciales ? T.youtubePartialHelp(ultimaRevisionYoutube.actualizadas, parciales)
    : faseSincronizacionYoutube === 'descargas' ? T.youtubeDownloadingHelp
    : guardada ? (fecha ? T.youtubeAccountHelp : T.youtubeWaiting)
    : esperando ? '' : T.youtubeConnectHelp;

  const opciones = $('youtubeConnectOptions');
  if (guardada && opciones.contains(document.activeElement)) $('youtubeAccountState').focus();
  opciones.hidden = guardada || esperando;
  $('youtubeAccountActions').hidden = !guardada && !rechazada;
  $('youtubeAccountState').dataset.status = !ocupada && (rechazada || errorCuentaYoutube || parciales) ? 'aviso' : '';
  for (const [id, valor] of [
    ['youtubeAccountLabel', titulo],
    ['youtubeAccountStatus', detalle],
    ['youtubeAccountDate', fecha && (guardada || rechazada) ? T.youtubeUpdated(formatoRevision(fecha)) : ''],
  ]) {
    const etiqueta = $(id);
    if (etiqueta.textContent !== valor) etiqueta.textContent = valor;
    etiqueta.hidden = !valor;
  }
  for (const id of ['youtubeLoginBtn', 'youtubeBrowserBtn', 'youtubeBrowser', 'youtubeConnectBtn', 'youtubeSession']) {
    $(id).disabled = ocupada;
  }
  $('youtubeDisconnectBtn').disabled = ocupadaSesionYoutube;
  $('youtubeAccountSyncBtn').hidden = rechazada;
  $('youtubeAccountSyncBtn').disabled = !guardada || ocupada;
  $('youtubeAccountSyncBtn').textContent = errorCuentaYoutube || parciales ? T.youtubeRetry : T.youtubeSync;
  const lista = state.playlists.find(lista => lista.id === activePlaylistId);
  if (lista && currentView === 'playlist') {
    if (lista.youtube) pintarEstadoYoutube(lista);
    else pintarEnlaceLocal(lista);
  }
}

function actualizarRutasYoutube(lista) {
  lista.tracks = lista.youtube.entries.flatMap(pista => pista.path ? [pista.path] : []);
}

function refrescarBibliotecaYoutube() {
  if (currentView === 'playlist') {
    showPlaylistView(activePlaylistId);
  }
  else if (currentView === 'songs') renderSongs();
  else if (currentView === 'albums') renderAlbums();
  else if (currentView === 'artists') renderArtists();
  else if (currentView === 'home') renderHome();
  else if (currentView === 'favorites') renderFavorites();
  else if (currentView === 'library') renderListasBiblioteca();
  else if (currentView === 'youtube-search') pintarBusquedaYoutube();
}

function origenDeListaLocal(lista) {
  return lista?.youtube_vinculada && state.playlists.find(origen => origen.youtube?.id === lista.youtube_vinculada);
}

function pintarEnlaceLocal(lista) {
  const vinculada = !lista.youtube && !!lista.youtube_vinculada;
  $('playlistLinkSync').hidden = !vinculada;
  if (!vinculada) return;
  const origen = origenDeListaLocal(lista);
  const estado = origen && estadosYoutube.get(origen.id);
  $('playlistLinkSync').disabled = !origen || !!faseSincronizacionYoutube || !!estado?.total
    || sincronizacionesPublicas.has(origen.id);
  const mensaje = !origen ? T.linkUnavailable : estado?.total || faseSincronizacionYoutube === 'biblioteca' || sincronizacionesPublicas.has(origen.id)
    ? T.linkSyncing : estado?.falloSync ? estadoListaYoutube(origen)
      : origen.youtube.account && (sesionYoutube !== 'guardada' || errorCuentaYoutube)
        ? T.youtubeErrors[errorCuentaYoutube] || T.linkMissingRemote
        : origen.youtube.entries.some(pista => !pista.path) ? T.linkPending : '';
  $('youtubeStatus').hidden = false;
  $('youtubeStatus').textContent = [origen && T.linkDone(origen.name), mensaje,
    lista.youtube_pendientes?.length && (LANG === 'es' ? 'Pendientes de enviar a YT Music' : 'Pending upload to YT Music')].filter(Boolean).join(' · ');
}

// La misma canción puede estar dos veces con rutas distintas: el FLAC que ya
// tenías en la lista y la descarga .opus de YouTube. Comparar solo por ruta
// metía las dos (una lista de 15 pasó a 43 con 28 remotas).
function claveCancion(pista) {
  if (!pista?.title) return null;
  const limpio = texto => plegar(texto || '').replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
  // YouTube Music traduce «(feat. X)» a «(con X)» según el idioma; el
  // archivo descargado conserva el original.
  const titulo = pista.title.replace(/\s*[([](feat\.?|ft\.?|con|with)\s[^)\]]*[)\]]/gi, '');
  return `${limpio(titulo)}|${limpio((pista.artist || '').split(',')[0])}`;
}

function incorporarDescargas(origen) {
  const vinculadas = state.playlists.filter(local => !local.youtube && local.youtube_vinculada === origen.youtube.id);
  if (!vinculadas.length) return false;
  const porRuta = new Map(library.map(pista => [pista.path, pista]));
  const remotas = new Set(origen.youtube.entries.map(pista => pista.path).filter(Boolean));
  let cambio = false;
  for (const local of vinculadas) {
    // Las pistas que eligió la usuaria mandan: una descarga que repite una de
    // ellas sobra, también si ya entró en una sincronización anterior.
    const propias = new Set(local.tracks.filter(ruta => !remotas.has(ruta))
      .map(ruta => claveCancion(porRuta.get(ruta))).filter(Boolean));
    const antes = local.tracks.length;
    local.tracks = local.tracks.filter(ruta => !remotas.has(ruta) || !propias.has(claveCancion(porRuta.get(ruta))));
    if (local.tracks.length !== antes) cambio = true;
    // Una actualización en línea añade pistas. Las rutas locales ya elegidas se conservan.
    const rutas = new Set(local.tracks);
    for (const pista of origen.youtube.entries) {
      if (!pista.path || rutas.has(pista.path) || propias.has(claveCancion(porRuta.get(pista.path) ?? pista))) continue;
      rutas.add(pista.path);
      local.tracks.push(pista.path);
      cambio = true;
    }
  }
  return cambio;
}

function seleccionEnlace(id) {
  return $(id).querySelector('input:checked')?.value;
}

function marcarEnlace(id, valor) {
  for (const opcion of $(id).querySelectorAll('input')) opcion.checked = opcion.value === valor;
}

function abrirEnlaceListas(lista) {
  const locales = state.playlists.filter(pista => !pista.youtube);
  const remotas = state.playlists.filter(pista => pista.youtube);
  for (const [id, opciones] of [['playlistLinkLocal', locales], ['playlistLinkRemote', remotas]]) {
    $(id).replaceChildren(...opciones.map(opcion => {
      const fila = document.createElement('label');
      fila.className = 'playlist-link-option';
      const radio = document.createElement('input');
      radio.type = 'radio';
      radio.name = id;
      radio.value = opcion.id;
      const imagen = portadaLista(opcion);
      const arte = document.createElement('span');
      arte.className = 'playlist-link-art';
      if (imagen) {
        const miniatura = document.createElement('img');
        miniatura.alt = '';
        miniatura.loading = 'lazy';
        miniatura.src = imagen;
        miniatura.onerror = () => { arte.innerHTML = iconoLista; };
        arte.append(miniatura);
      } else arte.innerHTML = iconoLista;
      const nombre = document.createElement('span');
      nombre.textContent = opcion.name;
      fila.append(radio, arte, nombre);
      return fila;
    }));
  }
  marcarEnlace('playlistLinkLocal', lista?.youtube ? '' : lista?.id);
  marcarEnlace('playlistLinkRemote', lista?.youtube ? lista.id : origenDeListaLocal(lista)?.id);
  $('playlistLinkRemote').dataset.preseleccion = lista?.youtube ? lista.id : '';
  const estado = $('playlistLinkStatus');
  estado.textContent = !locales.length ? T.linkMissingLocal : !remotas.length ? T.linkMissingRemote : '';
  estado.hidden = !estado.textContent;
  pintarFormularioEnlace();
  $('playlistLink').showModal();
}

function pintarFormularioEnlace() {
  const lista = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkLocal') && !lista.youtube);
  $('playlistUnlink').hidden = !lista?.youtube_vinculada;
  $('playlistLinkSave').disabled = !lista || !seleccionEnlace('playlistLinkRemote');
}

$('libraryLinkBtn').addEventListener('click', () => abrirEnlaceListas());
$('playlistLinkBtn').addEventListener('click', () => abrirEnlaceListas(state.playlists.find(lista => lista.id === activePlaylistId)));
$('playlistLinkCancel').addEventListener('click', () => $('playlistLink').close());
$('playlistLinkLocal').addEventListener('change', () => {
  const lista = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkLocal'));
  const origen = origenDeListaLocal(lista);
  marcarEnlace('playlistLinkRemote', origen?.id || seleccionEnlace('playlistLinkRemote') || $('playlistLinkRemote').dataset.preseleccion);
  pintarFormularioEnlace();
});
$('playlistLinkRemote').addEventListener('change', pintarFormularioEnlace);
$('playlistLinkForm').addEventListener('submit', evento => {
  evento.preventDefault();
  const local = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkLocal') && !lista.youtube);
  const origen = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkRemote') && lista.youtube);
  if (!local || !origen) return;
  if (local.youtube_vinculada !== origen.youtube.id || !local.youtube_pendientes) local.youtube_pendientes = [];
  local.youtube_vinculada = origen.youtube.id;
  $('playlistLink').close();
  sincronizarEnlaceLocal(origen);
});
$('playlistUnlink').addEventListener('click', () => {
  const local = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkLocal') && !lista.youtube);
  if (!local) return;
  delete local.youtube_vinculada;
  delete local.youtube_pendientes;
  $('playlistLink').close();
  saveState();
  refrescarBibliotecaYoutube();
});
$('playlistLinkSync').addEventListener('click', () => {
  const lista = state.playlists.find(lista => lista.id === activePlaylistId);
  const origen = lista && origenDeListaLocal(lista);
  if (origen) sincronizarEnlaceLocal(origen);
});

async function sincronizarEnlaceLocal(origen) {
  incorporarDescargas(origen);
  saveState();
  refrescarBibliotecaYoutube();
  if (!navigator.onLine) return;
  if (origen.youtube.account && sesionYoutube === 'guardada') {
    await revisarListasYoutube(true);
  } else if (origen.youtube.url) {
    await sincronizarListaPublica(origen);
  }
}

function aplicarListaYoutube(lista, remota, rutas) {
  lista.youtube.artwork = remota.artwork || lista.youtube.artwork;
  if (remota.entries === null) {
    estadosYoutube.set(lista.id, { error: 'consulta', falloSync: true });
    return;
  }
  if (lista.name === lista.youtube.remoteTitle || !lista.youtube.remoteTitle) lista.name = remota.title;
  lista.youtube.remoteTitle = remota.title;
  lista.youtube.syncedAt = Date.now();
  const anteriores = new Map(lista.youtube.entries.map(pista => [pista.id, pista.tipo_youtube]));
  lista.youtube.entries = remota.entries.map(pista => {
    const local = rutas.get(pista.path);
    pista.tipo_youtube ??= anteriores.get(pista.id) ?? local?.tipo_youtube;
    if (local && pista.artwork) local.artwork = pista.artwork;
    if (local && pista.tipo_youtube) local.tipo_youtube = pista.tipo_youtube;
    if (local) local.explicit = !!pista.explicit;
    return { ...pista, path: local ? pista.path : null };
  });
  actualizarRutasYoutube(lista);
  if (!estadosYoutube.get(lista.id)?.total) estadosYoutube.delete(lista.id);
}

function porcentajeDescarga(avance) {
  return avance?.total ? Math.min(100, Math.floor(avance.bytes / avance.total * 100)) : null;
}

function textoDescarga(avance) {
  const porcentaje = porcentajeDescarga(avance);
  if (avance.fase === 'procesando') return T.youtubeProcessing;
  if (avance.fase === 'preparando') return T.youtubePreparing;
  if (avance.fase === 'cola') return T.youtubeQueued;
  return porcentaje === null ? T.youtubeDownloading : T.youtubePercent(porcentaje);
}

function pintarDescargaPista(fila, avance) {
  const boton = fila.querySelector('button');
  boton.textContent = T.youtubePlay;
  boton.title = avance ? textoDescarga(avance) : '';
  boton.setAttribute('aria-label', `${boton.textContent}: ${fila.querySelector('.tr-title').textContent}`);
}

function pintarTransferenciasYoutube(id) {
  const trabajos = [...descargasYoutube.values()];
  const activo = trabajos.find(trabajo => trabajo.avance.fase !== 'cola') || trabajos[0];
  $('youtubeTransfersBtn').hidden = !activo;
  $('downloadsBadge').hidden = !trabajos.length;
  $('downloadsBadge').textContent = trabajos.length;
  $('youtubeTransferCount').textContent = T.downloads;
  $('youtubeTransferDetail').textContent = activo ? T.youtubeTransfers(descargasActivasYoutube, trabajos.length - descargasActivasYoutube) : T.downloadsIdle;
  if (activo) {
    const detalle = textoDescarga(activo.avance);
    const cantidad = T.youtubeTransfers(descargasActivasYoutube, trabajos.length - descargasActivasYoutube);
    const resumen = trabajos.length > 1 ? cantidad : detalle;
    $('youtubeTransfersLabel').textContent = resumen;
  }
  pintarPaginaDescargas();
  pintarProgresoBarraTareas(trabajos);
  if (!id) return;
  for (const fila of document.querySelectorAll(`[data-youtube-id="${CSS.escape(id)}"]`)) {
    pintarDescargaPista(fila, descargasYoutube.get(id)?.avance);
  }
}

// Progreso en el icono de la barra de tareas de Windows: la media de las
// descargas pendientes (las de la cola cuentan como 0). Solo se manda cuando
// cambia el número; cada aviso de yt-dlp sería una llamada al backend.
let progresoBarraTareas = null;
function pintarProgresoBarraTareas(trabajos) {
  const porcentaje = trabajos.length
    ? Math.floor(trabajos.reduce((suma, trabajo) => suma + (porcentajeDescarga(trabajo.avance) || 0), 0) / trabajos.length)
    : null;
  if (porcentaje === progresoBarraTareas) return;
  progresoBarraTareas = porcentaje;
  invoke('progreso_barra_tareas', { porcentaje }).catch(() => { });
}

function ejecutarDescargasYoutube() {
  // Dos procesos dejan margen para navegar y reproducir mientras se prepara el audio.
  while (!descargasYoutubePausadas && descargasActivasYoutube < 2 && colaDescargasYoutube.length) {
    descargasActivasYoutube++;
    colaDescargasYoutube.shift()();
  }
}

function descargarPistaYoutube(entrada, cuenta, prioritaria = false, calidad = state.youtube_quality) {
  const anterior = descargasYoutube.get(entrada.id);
  if (anterior) return anterior.promesa;
  historialDescargasYoutube.delete(entrada.id);
  const trabajo = { entrada, cuenta, calidad, avance: { fase: 'cola' } };
  trabajo.promesa = new Promise((resolver, rechazar) => {
    const ejecutar = async () => {
      const actualizar = avance => {
        trabajo.avance = avance;
        pintarTransferenciasYoutube(entrada.id);
      };
      actualizar({ fase: 'preparando' });
      try {
        const progreso = new window.__TAURI__.core.Channel(actualizar);
        const pista = await invoke('descargar_pista_youtube', {
          id: entrada.id, portada: entrada.artwork ?? null, calidad: trabajo.calidad,
          usarSesion: !!cuenta && sesionYoutube === 'guardada',
          titulo: entrada.title, artista: entrada.artist ?? null, progreso,
        });
        if (!pista.title || pista.title === entrada.id) pista.title = entrada.title;
        pista.artist ||= entrada.artist;
        pista.album ||= entrada.album;
        pista.artwork = entrada.artwork;
        pista.youtube_id = entrada.id;
        pista.tipo_youtube = entrada.tipo_youtube;
        pista.explicit = !!entrada.explicit;
        const [[, portada] = []] = await invoke('read_covers', { paths: [pista.path] }).catch(() => []);
        if (portada) pista.cover = await makeThumb(portada);
        registrarPistaImportada(pista);
        for (const lista of state.playlists.filter(lista => lista.youtube)) {
          const filas = lista.youtube.entries.filter(fila => fila.id === entrada.id);
          if (!filas.length) continue;
          for (const fila of filas) fila.path = pista.path;
          actualizarRutasYoutube(lista);
        }
        saveState();
        historialDescargasYoutube.set(entrada.id, { entrada, cuenta, estado: 'completada' });
        resolver(pista);
      } catch (error) {
        if (error !== 'cancelada') historialDescargasYoutube.set(entrada.id, { entrada, cuenta, estado: 'error', error });
        rechazar(error);
      } finally {
        // El historial es de esta sesión; limitarlo evita retener toda una biblioteca.
        if (historialDescargasYoutube.size > 50) historialDescargasYoutube.delete(historialDescargasYoutube.keys().next().value);
        descargasYoutube.delete(entrada.id);
        saveState();
        descargasActivasYoutube--;
        pintarTransferenciasYoutube(entrada.id);
        ejecutarDescargasYoutube();
      }
    };
    if (prioritaria) colaDescargasYoutube.unshift(ejecutar);
    else colaDescargasYoutube.push(ejecutar);
    trabajo.cancelar = async () => {
      const posicion = colaDescargasYoutube.indexOf(ejecutar);
      if (posicion === -1) return invoke('cancelar_descarga_youtube', { id: entrada.id });
      colaDescargasYoutube.splice(posicion, 1);
      descargasYoutube.delete(entrada.id);
      rechazar('cancelada');
      saveState();
      pintarTransferenciasYoutube(entrada.id);
      return true;
    };
  });
  descargasYoutube.set(entrada.id, trabajo);
  saveState();
  pintarTransferenciasYoutube(entrada.id);
  ejecutarDescargasYoutube();
  return trabajo.promesa;
}

function serializarDescargasYoutube() {
  if (state.descargas_youtube) return state.descargas_youtube;
  return {
    pausada: descargasYoutubePausadas,
    pendientes: [...descargasYoutube.values()].map(({ entrada, cuenta, calidad }) => ({ entrada, cuenta, calidad })),
    listas: [...estadosYoutube].filter(([, estado]) => estado.total).map(([id]) => id),
  };
}

function restaurarDescargasYoutube({ pausada = false, pendientes = [], listas = [] } = {}) {
  descargasYoutubePausadas = true;
  for (const { entrada, cuenta, calidad } of pendientes) {
    descargarPistaYoutube(entrada, cuenta, false, calidad).then(refrescarBibliotecaYoutube).catch(error => {
      if (error !== 'cancelada') console.warn('No se pudo completar la descarga restaurada', error);
    });
  }
  for (const id of listas) {
    const lista = state.playlists.find(lista => lista.id === id && lista.youtube);
    if (lista) descargarPendientesYoutube(lista);
  }
  descargasYoutubePausadas = pausada;
  ejecutarDescargasYoutube();
}

async function descargarPendientesYoutube(lista, generacion = generacionYoutube) {
  if (estadosYoutube.get(lista.id)?.total) return;
  const pendientes = new Map(lista.youtube.entries.filter(pista => !pista.path).map(pista => [pista.id, pista]));
  if (!pendientes.size) return;
  const estado = { hechas: 0, total: pendientes.size };
  estadosYoutube.set(lista.id, estado);
  pintarCuentaYoutube();
  const cola = pendientes.values();
  const trabajar = async () => {
    for (const entrada of cola) {
      if (!state.playlists.includes(lista) || generacion !== generacionYoutube ||
          ['herramienta', 'disco'].includes(estado.error)) return;
      try {
        if (!entrada.path) await descargarPistaYoutube(entrada, lista.youtube.account);
        estado.hechas++;
      } catch (error) {
        estado.error = error;
      }
      if (currentView === 'playlist' && activePlaylistId === lista.id) pintarEstadoYoutube(lista);
    }
  };
  await Promise.all([trabajar(), trabajar()]);
  estado.total = 0;
  // Se añaden en el orden de la lista remota, aunque las descargas terminen en distinto orden.
  if (state.playlists.includes(lista)) incorporarDescargas(lista);
  saveState();
  refrescarBibliotecaYoutube();
}

function anadirPistaLocal(lista, ruta) {
  lista.tracks.push(ruta);
  lista.youtube_pendientes?.push(ruta);
}

async function enviarNovedadesYoutube(origen, generacion) {
  const lista = origen.youtube.id;
  const presentes = new Set(origen.youtube.entries.map(p => p.id));
  for (const local of state.playlists) {
    if (local.youtube_vinculada !== lista || !local.youtube_pendientes?.length) continue;
    const resueltas = new Map();
    for (const ruta of [...local.youtube_pendientes]) {
      const pista = library.find(p => p.path === ruta) || state.imported_tracks.find(p => p.path === ruta);
      let video = pista?.youtube_id;
      if (!video && pista?.title?.trim() && pista.artist?.trim()) {
        const consulta = pista.title + ' ' + pista.artist;
        const resultados = await invoke('buscar_youtube_music', { consulta, idioma: LANG });
        const iguales = resultados.filter(p => p.title.toLowerCase() === pista.title.toLowerCase()
          && p.artist?.toLowerCase() === pista.artist.toLowerCase());
        if (iguales.length === 1) video = iguales[0].id;
      }
      if (video) resueltas.set(ruta, video);
    }
    if (generacion !== generacionYoutube) return;
    if (!state.playlists.includes(local) || local.youtube_vinculada !== lista) continue;
    const rutas = local.youtube_pendientes.filter(r => resueltas.has(r) && local.tracks.includes(r));
    const videos = [...new Set(rutas.map(r => resueltas.get(r)))].filter(id => !presentes.has(id));
    if (videos.length) {
      await invoke('anadir_a_youtube', { lista, videos });
      videos.forEach(id => presentes.add(id));
    }
    if (local.youtube_vinculada === lista) {
      local.youtube_pendientes = local.youtube_pendientes.filter(r => !rutas.includes(r));
      saveState();
    }
  }
}

async function revisarListasYoutube(manual = false) {
  if (faseSincronizacionYoutube || ocupadaSesionYoutube || sesionYoutube !== 'guardada' || (!manual && (!state.youtube_sync || !navigator.onLine))) return;
  const generacion = generacionYoutube;
  faseSincronizacionYoutube = 'biblioteca';
  errorCuentaYoutube = null;
  pintarCuentaYoutube();
  try {
    const biblioteca = await invoke('leer_biblioteca_youtube', { idioma: LANG });
    if (generacion !== generacionYoutube) return;
    const rutas = new Map(state.imported_tracks.map(pista => [pista.path, pista]));
    const recibidas = new Set(biblioteca.map(lista => lista.id));
    state.playlists = state.playlists.filter(lista => !lista.youtube?.account || recibidas.has(lista.youtube.id));
    const listas = [];
    for (const remota of biblioteca) {
      let lista = state.playlists.find(lista => lista.youtube?.id === remota.id);
      if (!lista) {
        if (remota.entries === null) continue;
        lista = normalizePlaylist({ id: uid(), name: remota.title, youtube: { id: remota.id, entries: [] } });
        state.playlists.push(lista);
      }
      lista.youtube.account = true;
      aplicarListaYoutube(lista, remota, rutas);
      if (remota.entries !== null) listas.push(lista);
    }
    if (currentView === 'playlist' && !state.playlists.some(lista => lista.id === activePlaylistId)) showView('songs');
    ultimaRevisionYoutube = {
      fecha: listas.length ? Date.now() : ultimaRevisionYoutube?.fecha,
      actualizadas: listas.length,
      pendientes: biblioteca.length - listas.length,
    };
    updatePlaylistNav();
    for (const lista of listas) incorporarDescargas(lista);
    saveState();
    refrescarBibliotecaYoutube();
    for (const lista of listas) {
      if (generacion !== generacionYoutube) return;
      try {
        await enviarNovedadesYoutube(lista, generacion);
      } catch (error) {
        errorCuentaYoutube = error;
      }
    }
    refrescarBibliotecaYoutube();
    const descargar = lista => state.youtube_auto_download || state.playlists.some(local => !local.youtube && local.youtube_vinculada === lista.youtube.id);
    if (listas.some(lista => descargar(lista) && lista.youtube.entries.some(pista => !pista.path))) {
      faseSincronizacionYoutube = 'descargas';
      pintarCuentaYoutube();
      for (const lista of listas) {
        if (generacion !== generacionYoutube) break;
        if (descargar(lista)) await descargarPendientesYoutube(lista, generacion);
      }
    }
  } catch (error) {
    if (generacion === generacionYoutube) {
      errorCuentaYoutube = error;
      if (error === 'sesion') sesionYoutube = 'rechazada';
    }
  } finally {
    if (generacion === generacionYoutube) {
      faseSincronizacionYoutube = null;
      pintarCuentaYoutube();
    }
  }
}

async function iniciarYoutube() {
  $('youtubeSyncToggle').checked = state.youtube_sync;
  $('youtubeDownloadToggle').checked = state.youtube_auto_download;
  $('youtubeQuality').value = state.youtube_quality;
  $('youtubeDataSaver').checked = state.youtube_ahorrar_datos;
  try {
    sesionYoutube = await invoke('tiene_sesion_youtube') ? 'guardada' : 'sin_sesion';
    if (sesionYoutube === 'guardada') {
      const fecha = state.playlists.reduce((ultima, lista) =>
        lista.youtube?.account ? Math.max(ultima, Number(lista.youtube.syncedAt) || 0) : ultima, 0);
      if (fecha) ultimaRevisionYoutube = { fecha };
    }
  } catch (error) {
    sesionYoutube = 'sin_sesion';
    errorCuentaYoutube = error;
  }
  pintarCuentaYoutube();
  const pendientes = state.descargas_youtube;
  delete state.descargas_youtube;
  restaurarDescargasYoutube(pendientes);
  sincronizarYoutubeAutomaticamente();
  setInterval(sincronizarYoutubeAutomaticamente, intervaloYoutube);
  window.addEventListener('online', sincronizarYoutubeAutomaticamente);
}

$('youtubeDataSaver').addEventListener('change', evento => {
  state.youtube_ahorrar_datos = evento.target.checked;
  urlsAudioYoutube.clear();
  discardPreload();
  saveState();
});

$('youtubeSession').addEventListener('paste', evento => {
  const texto = evento.clipboardData.getData('text/plain').trim();
  if (!texto.includes('\n')) return;
  evento.preventDefault();
  evento.currentTarget.value = JSON.stringify({ cabeceras: texto });
});
async function conectarYoutube(comando, parametros = {}) {
  if (ocupadaSesionYoutube || faseSincronizacionYoutube) return;
  ocupadaSesionYoutube = true;
  errorCuentaYoutube = null;
  pintarCuentaYoutube();
  try {
    await invoke(comando, { ...parametros, idioma: LANG });
    sesionYoutube = 'guardada';
    ultimaRevisionYoutube = null;
    $('youtubeSession').value = '';
    generacionYoutube++;
  } catch (error) {
    errorCuentaYoutube = error;
  } finally {
    ocupadaSesionYoutube = false;
    pintarCuentaYoutube();
  }
  if (!errorCuentaYoutube) revisarListasYoutube(true);
}

$('youtubeSessionForm').addEventListener('submit', evento => {
  evento.preventDefault();
  conectarYoutube('guardar_sesion_youtube', { sesion: $('youtubeSession').value });
});
$('youtubeLoginBtn').addEventListener('click', () => conectarYoutube('iniciar_sesion_youtube'));
$('youtubeBrowserBtn').addEventListener('click', () =>
  conectarYoutube('importar_sesion_navegador', { navegador: $('youtubeBrowser').value }));
$('youtubeDisconnectBtn').addEventListener('click', async () => {
  ocupadaSesionYoutube = true;
  pintarCuentaYoutube();
  try {
    await invoke('cerrar_sesion_youtube');
    sesionYoutube = 'sin_sesion';
    errorCuentaYoutube = null;
    ultimaRevisionYoutube = null;
    faseSincronizacionYoutube = null;
    $('youtubeAccountState').focus();
    generacionYoutube++;
  } catch (error) {
    errorCuentaYoutube = error;
  } finally {
    ocupadaSesionYoutube = false;
    pintarCuentaYoutube();
  }
});
$('youtubeAccountSyncBtn').addEventListener('click', () => revisarListasYoutube(true));
$('youtubeSyncToggle').addEventListener('change', evento => {
  state.youtube_sync = evento.target.checked;
  saveState();
  if (state.youtube_sync) sincronizarYoutubeAutomaticamente();
});
$('youtubeDownloadToggle').addEventListener('change', evento => {
  state.youtube_auto_download = evento.target.checked;
  saveState();
  if (state.youtube_auto_download && state.youtube_sync) revisarListasYoutube();
});
$('youtubeQuality').addEventListener('change', evento => {
  state.youtube_quality = evento.target.value;
  saveState();
});
$('youtubeDownloadBtn').addEventListener('click', () => {
  const lista = state.playlists.find(lista => lista.id === activePlaylistId);
  if (lista?.youtube) descargarPendientesYoutube(lista);
});
function sincronizarYoutubeAutomaticamente() {
  if (!state.youtube_sync || !navigator.onLine) return;
  revisarListasYoutube();
  const origenes = new Set(state.playlists.filter(lista => !lista.youtube).map(origenDeListaLocal));
  for (const origen of origenes) {
    if (origen?.youtube.url && !origen.youtube.account) sincronizarListaPublica(origen);
  }
}

function sincronizarListaPublica(lista) {
  if (sincronizacionesPublicas.has(lista.id)) return sincronizacionesPublicas.get(lista.id);
  const sincronizar = async () => {
    try {
      const remota = await invoke('leer_lista_youtube', { enlace: lista.youtube.url });
      if (!state.playlists.includes(lista)) return;
      aplicarListaYoutube(lista, remota, new Map(state.imported_tracks.map(pista => [pista.path, pista])));
      if (incorporarDescargas(lista)) refrescarBibliotecaYoutube();
      saveState();
      if (state.playlists.some(local => !local.youtube && local.youtube_vinculada === lista.youtube.id)) {
        await descargarPendientesYoutube(lista);
      }
    } catch (error) {
      estadosYoutube.set(lista.id, { error, falloSync: true });
    } finally {
      sincronizacionesPublicas.delete(lista.id);
      refrescarBibliotecaYoutube();
    }
  };
  const consulta = sincronizar();
  sincronizacionesPublicas.set(lista.id, consulta);
  pintarCuentaYoutube();
  return consulta;
}

$('youtubeSyncBtn').addEventListener('click', () => {
  const lista = state.playlists.find(lista => lista.id === activePlaylistId);
  if (!lista?.youtube) return;
  if (lista.youtube.account) {
    if (sesionYoutube === 'guardada') revisarListasYoutube(true);
    else {
      showView('settings');
      mostrarCategoriaAjustes('youtube');
      $('youtubeBrowser').focus();
    }
    return;
  }
  if (lista.youtube.url) sincronizarListaPublica(lista);
});
