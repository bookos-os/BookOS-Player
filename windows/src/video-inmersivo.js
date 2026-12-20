'use strict';

const videoInmersivo = $('immVideo');
const modoPortada = $('immCoverMode');
const modoVideo = $('immVideoMode');
const estadoVideo = $('immVideoStatus');
const marcoVideo = videoInmersivo.closest('.imm-art-wrap');
const vistaVideo = $('immersive');
const ampliarVideo = $('immVideoExpand');
const calidadVideo = $('immVideoQuality');
const menuCalidadVideo = $('immVideoQualityMenu');
const opcionesCalidadVideo = [...menuCalidadVideo.querySelectorAll('[data-quality]')];
const reproducirVideo = $('immVideoPlay');
const progresoVideo = $('immVideoProgress');
let calidadCargada = '0';
const videosPendientes = new Map();
let pistaVideoInmersivo;
let turnoVideoInmersivo = 0;
let animacionMarco;
let animacionImagen;
let cambioFullscreenVideo = Promise.resolve();
let restaurarMaximizada = null;
let geometriaPrevia = null;
let temporizadorReposo;
let seguirAmpliado = false;
// [segundo de la canción, desfase]: dónde cae cada trozo del audio dentro del videoclip oficial.
let tramosVideo = [];

// A pantalla completa los controles se apartan tras 2,5 s quietos para dejar
// el vídeo solo; cualquier movimiento o tecla los devuelve. En pausa, o con el
// puntero o el foco sobre ellos, no se ocultan: sería esconder lo que se usa.
function despertarVideo() {
  vistaVideo.classList.remove('reposo');
  clearTimeout(temporizadorReposo);
  if (!videoAmpliado()) return;
  temporizadorReposo = setTimeout(() => {
    const enUso = vistaVideo.querySelector('.imm-video-controls:hover, .imm-video-tools:hover, .imm-video-controls:focus-within');
    if (videoAmpliado() && !audio.paused && !enUso) vistaVideo.classList.add('reposo');
  }, 2500);
}
for (const evento of ['pointermove', 'pointerdown', 'keydown']) {
  vistaVideo.addEventListener(evento, despertarVideo, { passive: true });
}

function solicitarFullscreenVideo() {
  cambioFullscreenVideo = cambioFullscreenVideo.then(async () => {
    if (videoAmpliado() && restaurarMaximizada === null) {
      const maximizada = await appWindow.isMaximized();
      // Se guarda el marco para devolverlo tal cual: al salir, el compositor
      // recolocaba la ventana a su criterio, desplazada y con otro tamaño.
      geometriaPrevia = maximizada ? null
        : await Promise.all([appWindow.outerPosition(), appWindow.innerSize()]);
      if (!videoAmpliado()) return;
      await appWindow.setFullscreen(true);
      restaurarMaximizada = maximizada;
    } else if (!videoAmpliado() && restaurarMaximizada !== null) {
      const maximizada = restaurarMaximizada;
      restaurarMaximizada = null;
      // maximize() justo detrás de setFullscreen(false) llegaba al compositor
      // con la ventana aún a pantalla completa: la dejaba con tamaño normal y
      // bloqueada para moverla. Se espera a que el compositor deje de
      // redimensionarla (150 ms sin resize, 1 s como tope): el primer resize
      // es intermedio. Y no se pregunta isMaximized(): justo ahí puede devolver
      // el estado viejo (tao lo actualiza con el evento de estado, que llega
      // después), se saltaba el maximize() y la ventana quedaba
      // desmaximizada. Maximizar una ventana ya maximizada no hace nada.
      let quitarEscucha;
      const salida = new Promise(resolve => {
        let calma = setTimeout(resolve, 600);
        setTimeout(resolve, 1000);
        appWindow.listen('tauri://resize', () => {
          clearTimeout(calma);
          calma = setTimeout(resolve, 150);
        }).then(quitar => { quitarEscucha = quitar; });
      });
      await appWindow.setFullscreen(false);
      await salida;
      quitarEscucha?.();
      if (maximizada) await appWindow.maximize();
      else if (geometriaPrevia) {
        const [posicion, tamano] = geometriaPrevia;
        await appWindow.setSize(tamano);
        await appWindow.setPosition(posicion);
      }
    }
    await syncMaximizedState();
  }).catch(error => console.warn('No se pudo cambiar la pantalla completa del vídeo', error));
}

function pintarVideoInmersivo(estado) {
  const portada = estado === 'portada';
  const cargando = estado === 'cargando';
  const listo = estado === 'listo';
  const anteriorEsVideo = !!marcoVideo.dataset.modo && marcoVideo.dataset.modo !== 'portada';
  const cambiaFormato = anteriorEsVideo !== !portada;
  if (cambiaFormato || estado === 'listo' || portada) {
    animacionMarco?.cancel();
    animacionImagen?.cancel();
  }
  const animar = !videoAmpliado() && vistaVideo.classList.contains('active') && !reducedMotion();
  const anterior = cambiaFormato && animar ? marcoVideo.getBoundingClientRect() : null;
  marcoVideo.dataset.modo = estado;
  videoInmersivo.hidden = !listo;
  if (anterior) {
    const siguiente = marcoVideo.getBoundingClientRect();
    const dy = anterior.bottom - siguiente.bottom;
    animacionMarco = marcoVideo.animate([
      { transform: `translateY(${dy}px) scale(.97)`, opacity: .55 },
      { transform: 'none', opacity: 1 },
    ], { duration: 150, easing: 'ease-out' });
  } else if (listo && animar) {
    animacionImagen = videoInmersivo.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 150, easing: 'ease-out' });
  }
  ampliarVideo.hidden = portada;
  modoPortada.setAttribute('aria-pressed', String(portada));
  modoVideo.setAttribute('aria-pressed', String(!portada));
  modoVideo.disabled = !pistaVideoInmersivo || pistaVideoInmersivo.startsWith('bookos-youtube://') || cargando;
  $('immVideoMessage').hidden = portada || listo;
  $('immVideoSpinner').hidden = !cargando;
  $('immVideoRetry').hidden = estado !== 'error';
  $('immVideoControls').hidden = portada || !videoAmpliado();
  calidadVideo.disabled = cargando || !/[/\\]bookos-player[/\\]youtube[/\\][\w-]{11}\.(?:m4a|opus)$/.test(pistaVideoInmersivo)
    || !navigator.onLine;
  actualizarCalidadVideo();
  if (calidadVideo.disabled) cerrarCalidadVideo();
  estadoVideo.textContent = cargando ? T.videoLoading
    : estado === 'vacio' ? T.videoUnavailable : estado === 'error' ? T.videoError : '';
  ajustarBotonVideo();
}

function ajustarBotonVideo() {
  const etiqueta = videoAmpliado() ? T.videoRestore : T.videoExpand;
  ampliarVideo.title = etiqueta;
  ampliarVideo.setAttribute('aria-label', etiqueta);
}

function videoAmpliado() {
  return vistaVideo.classList.contains('video-ampliado');
}

function volverDelVideo(devolverFoco = true) {
  if (!videoAmpliado()) return;
  cerrarCalidadVideo();
  vistaVideo.classList.remove('video-ampliado', 'reposo');
  clearTimeout(temporizadorReposo);
  solicitarFullscreenVideo();
  $('immVideoControls').hidden = true;
  ajustarBotonVideo();
  sincronizarVideoInmersivo();
  if (devolverFoco) vistaVideo.focus({ preventScroll: true });
}

function soltarVideoInmersivo() {
  seguirAmpliado = false;
  volverDelVideo(false);
  vaciarVideo();
  pintarVideoInmersivo('portada');
}

function vaciarVideo() {
  turnoVideoInmersivo++;
  videoInmersivo.pause();
  videoInmersivo.removeAttribute('src');
  videoInmersivo.load();
  tramosVideo = [];
  limpiarEncuadreVideo();
  $('immVideoResolution').textContent = '';
  calidadCargada = '0';
}

// A pantalla completa, el cambio de canción no te devuelve a la ventana: se
// vacía el vídeo anterior y se pide el siguiente. La petición espera a que
// termine la carga del audio porque cargarVideoInmersivo la descarta durante
// _loading; loadAndPlay vuelve a llamar aquí (vía updateNowPlaying) al acabar.
function actualizarVideoInmersivo(pista) {
  if (pistaVideoInmersivo !== pista?.path) {
    pistaVideoInmersivo = pista?.path;
    if (videoAmpliado() && pista && !pista.youtubeRemota) {
      seguirAmpliado = true;
      vaciarVideo();
      videoInmersivo.hidden = true;
      // Si el vídeo anterior seguía cargando, el modo 'cargando' bloquearía la
      // nueva petición; su resultado ya lo descarta el turno.
      marcoVideo.dataset.modo = 'portada';
      $('immVideoTitle').textContent = pista.title || pista.path.split(/[/\\]/).pop();
      $('immVideoArtist').textContent = pista.artist || '';
    } else {
      calidadVideo.value = '0';
      soltarVideoInmersivo();
    }
  }
  if (seguirAmpliado && !_loading) {
    seguirAmpliado = false;
    cargarVideoInmersivo();
  }
}

function sincronizarVideoInmersivo(forzarPosicion = false) {
  if (videoInmersivo.hidden || videoInmersivo.readyState < HTMLMediaElement.HAVE_METADATA) return;
  const desfase = tramosVideo.findLast(([desde]) => desde <= audio.currentTime)?.[1] ?? 0;
  const tiempo = Math.min(audio.currentTime + desfase, videoInmersivo.duration);
  if (Number.isFinite(tiempo) && (forzarPosicion || Math.abs(videoInmersivo.currentTime - tiempo) > .35)) {
    videoInmersivo.currentTime = tiempo;
  }
  videoInmersivo.playbackRate = audio.playbackRate;
  if (audio.paused || audio.seeking || audio.readyState < HTMLMediaElement.HAVE_FUTURE_DATA || tiempo >= videoInmersivo.duration) {
    videoInmersivo.pause();
  } else if (videoInmersivo.paused) {
    videoInmersivo.play().catch(error => {
      if (error.name !== 'AbortError') console.warn('No se pudo reproducir el vídeo', error);
    });
  }
}

modoPortada.addEventListener('click', soltarVideoInmersivo);
marcoVideo.querySelector('.imm-video-stage').addEventListener('dblclick', () => {
  if (!ampliarVideo.hidden) ampliarVideo.click();
});
ampliarVideo.addEventListener('click', () => {
  if (videoAmpliado()) {
    volverDelVideo();
    return;
  }
  // Mantener el vídeo en el mismo nodo evita reconstruir la superficie de WebKit al ampliar.
  animacionMarco?.cancel();
  animacionImagen?.cancel();
  vistaVideo.classList.add('video-ampliado');
  $('immVideoTitle').textContent = $('immTitle').textContent;
  $('immVideoArtist').textContent = $('immArtist').textContent;
  despertarVideo();
  solicitarFullscreenVideo();
  $('immVideoControls').hidden = false;
  ajustarBotonVideo();
  actualizarProgresoVideo();
  sincronizarVideoInmersivo();
  ampliarVideo.focus({ preventScroll: true });
});

async function cargarVideoInmersivo() {
  const pista = state.queue[state.current_index];
  if (!pista || _loading || marcoVideo.dataset.modo === 'cargando') return;
  const { path } = pista;
  const turno = ++turnoVideoInmersivo;
  const calidad = Number(calidadVideo.value) || null;
  const clave = JSON.stringify([path, calidad]);
  videoInmersivo.pause();
  pintarVideoInmersivo('cargando');
  try {
    if (!videosPendientes.has(clave)) {
      const contraparte = pista.tipo_youtube === 'cancion';
      videosPendientes.set(clave, invoke('preparar_video_inmersivo', { path, descargar: navigator.onLine, contraparte, calidad })
        .finally(() => videosPendientes.delete(clave)));
    }
    const video = await videosPendientes.get(clave);
    if (turno !== turnoVideoInmersivo) return;
    if (!video) {
      falloVideoInmersivo('vacio');
      return;
    }
    const src = await getAudioSrc(video.ruta);
    if (turno !== turnoVideoInmersivo) return;
    tramosVideo = video.tramos;
    videoInmersivo.muted = true;
    videoInmersivo.preload = 'auto';
    limpiarEncuadreVideo();
    if (src.startsWith('http://127.0.0.1:')) videoInmersivo.crossOrigin = 'anonymous';
    else videoInmersivo.removeAttribute('crossorigin');
    videoInmersivo.src = src;
    videoInmersivo.load();
  } catch (error) {
    if (turno !== turnoVideoInmersivo) return;
    falloVideoInmersivo('error');
    console.warn('No se pudo preparar el vídeo', error);
  }
}

function falloVideoInmersivo(estado) {
  if (videoInmersivo.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && !videoInmersivo.error) {
    calidadVideo.value = calidadCargada;
    pintarVideoInmersivo('listo');
    $('immVideoMessage').hidden = false;
    estadoVideo.textContent = estado === 'vacio' ? T.videoUnavailable : T.videoError;
    sincronizarVideoInmersivo(true);
  } else pintarVideoInmersivo(estado);
}
modoVideo.addEventListener('click', cargarVideoInmersivo);
$('immVideoRetry').addEventListener('click', cargarVideoInmersivo);
calidadVideo.addEventListener('change', cargarVideoInmersivo);

function actualizarCalidadVideo() {
  for (const opcion of opcionesCalidadVideo) {
    const seleccionada = opcion.dataset.quality === calidadVideo.value;
    opcion.setAttribute('aria-checked', String(seleccionada));
    if (seleccionada) $('immVideoQualityLabel').textContent = opcion.textContent;
  }
}

function cerrarCalidadVideo(devolverFoco = false) {
  if (!menuCalidadVideo.matches(':popover-open')) return;
  menuCalidadVideo.hidePopover();
  if (devolverFoco) calidadVideo.focus({ preventScroll: true });
}

calidadVideo.addEventListener('click', () => {
  if (menuCalidadVideo.matches(':popover-open')) { cerrarCalidadVideo(); return; }
  menuCalidadVideo.showPopover();
  const caja = calidadVideo.getBoundingClientRect();
  menuCalidadVideo.style.left = Math.max(16, Math.min(caja.right - menuCalidadVideo.offsetWidth, innerWidth - menuCalidadVideo.offsetWidth - 16)) + 'px';
  menuCalidadVideo.style.top = Math.max(16, caja.top - menuCalidadVideo.offsetHeight - 8) + 'px';
  opcionesCalidadVideo.find(opcion => opcion.dataset.quality === calidadVideo.value).focus({ preventScroll: true });
});
menuCalidadVideo.addEventListener('toggle', () => {
  calidadVideo.setAttribute('aria-expanded', String(menuCalidadVideo.matches(':popover-open')));
});
for (const opcion of opcionesCalidadVideo) {
  opcion.addEventListener('click', () => {
    cerrarCalidadVideo(true);
    if (calidadVideo.value === opcion.dataset.quality) return;
    calidadVideo.value = opcion.dataset.quality;
    actualizarCalidadVideo();
    calidadVideo.dispatchEvent(new Event('change'));
  });
}
menuCalidadVideo.addEventListener('keydown', evento => {
  if (evento.key === 'Escape') {
    evento.preventDefault();
    cerrarCalidadVideo(true);
  } else if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(evento.key)) {
    evento.preventDefault();
    const indice = opcionesCalidadVideo.indexOf(document.activeElement);
    const siguiente = evento.key === 'Home' ? 0 : evento.key === 'End' ? opcionesCalidadVideo.length - 1
      : (indice + (evento.key === 'ArrowDown' ? 1 : -1) + opcionesCalidadVideo.length) % opcionesCalidadVideo.length;
    opcionesCalidadVideo[siguiente].focus();
  }
});
window.addEventListener('resize', () => cerrarCalidadVideo());

videoInmersivo.addEventListener('loadeddata', () => {
  if (!videoInmersivo.hasAttribute('src')) return;
  calidadCargada = calidadVideo.value;
  ajustarProporcionVideo();
  pintarVideoInmersivo('listo');
  sincronizarVideoInmersivo(true);
});

function ajustarProporcionVideo() {
  const { videoWidth, videoHeight } = videoInmersivo;
  if (!videoWidth || !videoHeight || !videoInmersivo.hasAttribute('src')) return;
  if (!marcoVideo.style.getPropertyValue('--video-scale')) {
    marcoVideo.style.setProperty('--video-ratio', String(videoWidth / videoHeight));
  }
  $('immVideoResolution').textContent = `${videoHeight}p`;
}

// Se confirma el mismo borde en tres fotogramas claros para no recortar un fundido.
const muestraVideo = document.createElement('canvas');
muestraVideo.width = 96;
muestraVideo.height = 96;
const pixelesVideo = muestraVideo.getContext('2d', { willReadFrequently: true });
let bordesVideo = [];
let ultimaMuestraVideo = -1;

function limpiarEncuadreVideo() {
  bordesVideo = [];
  ultimaMuestraVideo = -1;
  for (const variable of ['--video-ratio', '--video-scale', '--video-offset']) {
    marcoVideo.style.removeProperty(variable);
  }
}

function encuadrarVideo() {
  if (!pixelesVideo || videoInmersivo.hidden || videoInmersivo.seeking ||
      videoInmersivo.readyState < HTMLMediaElement.HAVE_CURRENT_DATA || bordesVideo.length === 3) return;
  if (Math.abs(videoInmersivo.currentTime - ultimaMuestraVideo) < .15) return;
  ultimaMuestraVideo = videoInmersivo.currentTime;
  const lado = muestraVideo.width;
  let datos;
  try {
    pixelesVideo.drawImage(videoInmersivo, 0, 0, lado, lado);
    datos = pixelesVideo.getImageData(0, 0, lado, lado).data;
  } catch (error) {
    if (error.name === 'SecurityError') bordesVideo = [0, 0, 0];
    return;
  }
  const oscura = y => {
    let claros = 0;
    for (let x = 0; x < lado; x++) {
      const i = (y * lado + x) * 4;
      if (Math.max(datos[i], datos[i + 1], datos[i + 2]) > 24 && ++claros > 3) return false;
    }
    return true;
  };
  if ([36, 48, 60].every(oscura)) return;
  let arriba = 0, abajo = 0;
  while (arriba < 16 && oscura(arriba)) arriba++;
  while (abajo < 16 && oscura(lado - 1 - abajo)) abajo++;
  bordesVideo.push(Math.abs(arriba - abajo) <= 1 ? Math.min(arriba, abajo) : 0);
  if (bordesVideo.length !== 3) return;
  const borde = Math.min(...bordesVideo);
  if (borde < 2 || borde === 16 || Math.max(...bordesVideo) - borde > 1) return;
  const escala = lado / (lado - 2 * borde);
  marcoVideo.style.setProperty('--video-ratio', String(videoInmersivo.videoWidth / videoInmersivo.videoHeight * escala));
  marcoVideo.style.setProperty('--video-scale', `${100 * escala}%`);
  marcoVideo.style.setProperty('--video-offset', `${50 * (1 - escala)}%`);
}

videoInmersivo.addEventListener('timeupdate', encuadrarVideo);
videoInmersivo.addEventListener('seeked', encuadrarVideo);
videoInmersivo.addEventListener('loadedmetadata', ajustarProporcionVideo);
videoInmersivo.addEventListener('resize', ajustarProporcionVideo);
videoInmersivo.addEventListener('canplay', () => sincronizarVideoInmersivo());

videoInmersivo.addEventListener('error', () => {
  if (!videoInmersivo.hasAttribute('src')) return;
  videoInmersivo.removeAttribute('src');
  pintarVideoInmersivo('error');
});

// El audio sigue siendo el reloj de reproducción para la letra, la cola y MPRIS.
for (const elemento of [audioA, audioB]) {
  for (const evento of ['play', 'playing', 'pause', 'waiting', 'seeking', 'seeked', 'ratechange', 'timeupdate', 'ended']) {
    elemento.addEventListener(evento, () => {
      if (elemento !== audio) return;
      if (evento === 'play' || evento === 'pause' || evento === 'seeked') {
        actualizarProgresoVideo();
        despertarVideo();
      }
      if (evento === 'waiting' || evento === 'seeking' || evento === 'ended') videoInmersivo.pause();
      else sincronizarVideoInmersivo(evento === 'seeked');
    });
  }
}

function actualizarProgresoVideo() {
  if (!videoAmpliado() || arrastreProgreso) return;
  pintarProgresoVideo(audio.currentTime);
  reproducirVideo.classList.toggle('is-playing', !audio.paused);
  reproducirVideo.setAttribute('aria-label', audio.paused ? T.ctxPlay : T.pause);
}

function pintarProgresoVideo(tiempo) {
  const duracion = Number.isFinite(audio.duration) ? audio.duration : 0;
  progresoVideo.disabled = !duracion;
  const avance = duracion ? tiempo / duracion : 0;
  progresoVideo.value = 1000 * avance;
  $('immVideoProgressFill').style.width = `${100 * avance}%`;
  progresoVideo.setAttribute('aria-valuetext', fmt(tiempo));
  $('immVideoCurrent').textContent = fmt(tiempo);
  $('immVideoDuration').textContent = duracion ? '-' + fmt(Math.max(0, duracion - tiempo)) : fmt(0);
}

function saltarVideo(segundos) {
  if (Number.isFinite(audio.duration)) {
    audio.currentTime = Math.min(audio.duration, Math.max(0, audio.currentTime + segundos));
  }
}

$('immVideoBack').addEventListener('click', () => saltarVideo(-5));
$('immVideoForward').addEventListener('click', () => saltarVideo(5));
reproducirVideo.addEventListener('click', alternarReproduccion);
progresoVideo.addEventListener('input', () => {
  arrastreProgreso = progresoVideo;
  pintarProgresoVideo(audio.duration * progresoVideo.value / 1000);
});
progresoVideo.addEventListener('change', () => {
  arrastreProgreso = null;
  audio.currentTime = audio.duration * progresoVideo.value / 1000;
});
