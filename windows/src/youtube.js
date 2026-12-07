const intervaloYoutube = 15 * 60_000;
const descargasYoutube = new Map();
const historialDescargasYoutube = new Map();
const estadosYoutube = new Map();
const colaDescargasYoutube = [];
let descargasActivasYoutube = 0;
let peticionReproducirYoutube = 0;
let sesionYoutube = 'comprobando';
let ocupadaSesionYoutube = false;
let faseSincronizacionYoutube = null;
let errorCuentaYoutube = null;
let ultimaRevisionYoutube = null;
let generacionYoutube = 0;
const sincronizacionesPublicas = new Map();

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
  $('youtubeStatus').textContent = [origen && T.linkDone(origen.name), mensaje].filter(Boolean).join(' · ');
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
  local.youtube_vinculada = origen.youtube.id;
  $('playlistLink').close();
  sincronizarEnlaceLocal(origen);
});
$('playlistUnlink').addEventListener('click', () => {
  const local = state.playlists.find(lista => lista.id === seleccionEnlace('playlistLinkLocal') && !lista.youtube);
  if (!local) return;
  delete local.youtube_vinculada;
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
  boton.disabled = !!avance;
  boton.textContent = avance ? textoDescarga(avance) : T.youtubePlay;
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
  while (descargasActivasYoutube < 2 && colaDescargasYoutube.length) {
    descargasActivasYoutube++;
    colaDescargasYoutube.shift()();
  }
}

function descargarPistaYoutube(entrada, cuenta, prioritaria = false) {
  const anterior = descargasYoutube.get(entrada.id);
  if (anterior) return anterior.promesa;
  historialDescargasYoutube.delete(entrada.id);
  const trabajo = { entrada, cuenta, avance: { fase: 'cola' } };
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
        historialDescargasYoutube.set(entrada.id, { entrada, cuenta, estado: 'error', error });
        rechazar(error);
      } finally {
        // El historial es de esta sesión; limitarlo evita retener toda una biblioteca.
        if (historialDescargasYoutube.size > 50) historialDescargasYoutube.delete(historialDescargasYoutube.keys().next().value);
        descargasYoutube.delete(entrada.id);
        descargasActivasYoutube--;
        pintarTransferenciasYoutube(entrada.id);
        ejecutarDescargasYoutube();
      }
    };
    if (prioritaria) colaDescargasYoutube.unshift(ejecutar);
    else colaDescargasYoutube.push(ejecutar);
  });
  trabajo.calidad = state.youtube_quality;
  descargasYoutube.set(entrada.id, trabajo);
  pintarTransferenciasYoutube(entrada.id);
  ejecutarDescargasYoutube();
  return trabajo.promesa;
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
  if (state.playlists.includes(lista) && incorporarDescargas(lista)) saveState();
  refrescarBibliotecaYoutube();
}

async function reproducirDesdeYoutube(entrada, lista, aleatorio = state.shuffle) {
  const peticion = ++peticionReproducirYoutube;
  const carga = _loadGen;
  try {
    const pista = await descargarPistaYoutube(entrada, lista.youtube.account, true);
    refrescarBibliotecaYoutube();
    if (peticion !== peticionReproducirYoutube || carga !== _loadGen || activePlaylistId !== lista.id || currentView !== 'playlist') return;
    const porRuta = new Map(library.map(pista => [pista.path, pista]));
    const cola = lista.youtube.entries.map(fila => porRuta.get(fila.path)).filter(Boolean);
    const indice = cola.findIndex(fila => fila.path === pista.path);
    if (indice >= 0) {
      state.shuffle = aleatorio;
      syncShuffleRepeatUI();
      playTracklist(cola, indice);
    }
  } catch (error) {
    if (!estadosYoutube.get(lista.id)?.total) estadosYoutube.set(lista.id, { error });
    if (activePlaylistId === lista.id && currentView === 'playlist') pintarEstadoYoutube(lista);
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
  sincronizarYoutubeAutomaticamente();
  setInterval(sincronizarYoutubeAutomaticamente, intervaloYoutube);
  window.addEventListener('online', sincronizarYoutubeAutomaticamente);
}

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
