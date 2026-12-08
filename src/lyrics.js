let versos = [];
let versoActivo = -1;
let generacionLetra = 0;
let seguirLetra = true;
let letraSincronizada = false;
let fotogramaLetra = 0;

const MARCA = /<(\d+):(\d{2})(?:[.:](\d{1,3}))?>/g;
const aSegundos = (min, seg, fraccion) => Number(min) * 60 + Number(seg) + Number('0.' + (fraccion || '0'));

// Las marcas <mm:ss.xx> del LRC mejorado dan el instante de cada palabra; sin
// ellas el relleno avanza a ritmo constante hasta el verso siguiente.
function parsearLetra(contenido) {
  const desfase = Number(contenido.match(/\[offset:([+-]?\d+)\]/i)?.[1] || 0) / 1000;
  const resultado = [];
  for (const linea of contenido.split(/\r?\n/)) {
    const tiempos = [...linea.matchAll(/\[(\d+):(\d{2})(?:[.:](\d{1,3}))?\]/g)];
    const ultimo = tiempos.at(-1);
    if (!ultimo) continue;
    const cuerpo = linea.slice(ultimo.index + ultimo[0].length);
    const marcas = [...cuerpo.matchAll(MARCA)];
    const palabras = marcas.map((marca, i) => ({
      segundo: aSegundos(marca[1], marca[2], marca[3]) - desfase,
      texto: cuerpo.slice(marca.index + marca[0].length, marcas[i + 1]?.index),
    })).filter(palabra => palabra.texto.trim());
    const texto = cuerpo.replace(MARCA, '').trim();
    for (const [, min, seg, fraccion] of tiempos) {
      resultado.push({ segundo: aSegundos(min, seg, fraccion) - desfase, texto, palabras });
    }
  }
  resultado.sort((a, b) => a.segundo - b.segundo);
  // Un verso repetido con varias marcas [..] comparte las palabras del primero:
  // sus tiempos solo valen para la primera aparición.
  resultado.forEach((verso, i) => {
    verso.fin = resultado[i + 1]?.segundo ?? Infinity;
    if (verso.palabras[0] && Math.abs(verso.palabras[0].segundo - verso.segundo) > 1) verso.palabras = [];
  });
  if (resultado.length) return conPausas(resultado);

  // Letra sin marcas de tiempo (USLT plano o archivo de texto): se muestra legible sin karaoke.
  const cabeceraLrc = /^\[(?:ti|ar|al|au|by|offset|re|ve|length):[^\]]*\]$/i;
  return contenido
    .split(/\r?\n/)
    .map(l => l.trim())
    .filter(l => l && !cabeceraLrc.test(l))
    .map(texto => ({ segundo: 0, fin: Infinity, texto, palabras: [], plana: true }));
}

// Los tramos sin voz se marcan con tres puntos que se van encendiendo: la
// intro, las líneas vacías del LRC y los huecos largos entre versos. Por
// debajo de 4 s (3 s si el LRC ya marca la pausa) los puntos apenas llegaban
// a verse antes del verso siguiente y solo hacían saltar la lista.
function conPausas(lista) {
  const pausa = (segundo, fin) => ({ segundo, fin, texto: '', palabras: [], pausa: true });
  const salida = [];
  if (lista[0]?.segundo >= 4) salida.push(pausa(0, lista[0].segundo));
  for (const [i, verso] of lista.entries()) {
    if (!verso.texto) {
      if (verso.fin - verso.segundo >= 3) salida.push(pausa(verso.segundo, verso.fin));
      continue;
    }
    salida.push(verso);
    const siguiente = lista[i + 1];
    if (!siguiente?.texto) continue;
    // Sin el final real del verso se estima: tiempos por palabra si los hay,
    // si no 1 s más 0,2 s por carácter, holgado para no tapar notas largas.
    const ultima = verso.palabras.at(-1);
    const finCantado = ultima ? ultima.segundo + ultima.texto.length * 0.35 : verso.segundo + 1 + verso.texto.length * 0.2;
    if (siguiente.segundo - finCantado >= 4) {
      verso.fin = finCantado;
      salida.push(pausa(finCantado, siguiente.segundo));
    }
  }
  return salida;
}

// Fracción cantada del verso, 0–1. Sin tiempos por palabra se reparte el tramo
// hasta el verso siguiente, con tope de 0,35 s por carácter para que una pausa
// instrumental larga no deje la línea a medio rellenar todo el rato.
function avanceVerso(verso, segundo) {
  if (verso.pausa) return Math.min(1, (segundo - verso.segundo) / (verso.fin - verso.segundo));
  const { palabras } = verso;
  if (palabras.length) {
    const total = palabras.reduce((suma, p) => suma + p.texto.length, 0);
    let hecho = 0;
    for (const [i, palabra] of palabras.entries()) {
      const fin = palabras[i + 1]?.segundo ?? Math.min(verso.fin, palabra.segundo + palabra.texto.length * 0.35);
      if (segundo < palabra.segundo) break;
      hecho += palabra.texto.length * Math.min(1, (segundo - palabra.segundo) / Math.max(0.05, fin - palabra.segundo));
    }
    return hecho / total;
  }
  const duracion = Math.min(verso.fin - verso.segundo, verso.texto.length * 0.35);
  return Math.min(1, (segundo - verso.segundo) / Math.max(0.05, duracion));
}

function actualizarLetra(segundo, centrar = false) {
  if (!letraSincronizada || !$('lyricsPanel').classList.contains('active')) return;
  const indice = versos.findLastIndex(verso => verso.segundo <= segundo);
  const filas = $('lyricsList').children;
  const fila = filas[indice];
  const verso = versos[indice];
  if (verso?.pausa) fila.style.setProperty('--pausa', avanceVerso(verso, segundo).toFixed(3));
  else if (verso?.texto) fila.style.setProperty('--avance', (avanceVerso(verso, segundo) * 100).toFixed(1) + '%');
  if (indice === versoActivo && !centrar) return;
  if (indice !== versoActivo) {
    filas[versoActivo]?.removeAttribute('aria-current');
    filas[versoActivo]?.style.removeProperty('--avance');
    filas[versoActivo]?.style.removeProperty('--pausa');
  }
  versoActivo = indice;
  if (verso?.texto || verso?.pausa) fila.setAttribute('aria-current', 'true');
  // Las filas lejanas conservan su espacio para que el seguimiento no salte,
  // pero salen del foco y del árbol accesible mientras están ocultas.
  for (const [i, f] of [...filas].entries()) {
    const distancia = Math.abs(i - Math.max(0, indice));
    f.style.setProperty('--distancia', distancia);
    f.inert = seguirLetra && distancia > 2;
  }
  if (!seguirLetra) return;
  const lista = $('lyricsList');
  const top = fila ? lista.scrollTop + fila.getBoundingClientRect().top - lista.getBoundingClientRect().top
    - (lista.clientHeight - fila.getBoundingClientRect().height) / 2 : 0;
  lista.scrollTo({ top, behavior: reducedMotion() ? 'instant' : 'smooth' });
}

function seguirVersos() {
  seguirLetra = true;
  $('lyricsFollow').hidden = true;
  $('lyricsList').classList.remove('explorando');
  actualizarLetra(audio.currentTime, true);
}

function explorarLetra() {
  if (!letraSincronizada || !versos.length || !seguirLetra) return;
  seguirLetra = false;
  $('lyricsList').classList.add('explorando');
  for (const fila of $('lyricsList').children) fila.inert = false;
  $('lyricsList').scrollTo({ top: $('lyricsList').scrollTop, behavior: 'instant' });
  $('lyricsFollow').hidden = false;
}

function relojLetra() {
  cancelAnimationFrame(fotogramaLetra);
  fotogramaLetra = 0;
  if (!letraSincronizada || !$('lyricsPanel').classList.contains('active')) return;
  if (versos.length) actualizarLetra(audio.currentTime);
  if (!audio.paused) fotogramaLetra = requestAnimationFrame(relojLetra);
}

for (const el of [audioA, audioB]) {
  el.addEventListener('play', () => {
    if (el === audio) relojLetra();
  });
  el.addEventListener('seeked', () => {
    if (el === audio && letraSincronizada && $('lyricsPanel').classList.contains('active')) {
      actualizarLetra(el.currentTime, seguirLetra);
    }
  });
}

async function cargarLetra(pista) {
  if (!$('lyricsPanel').classList.contains('active')) return;
  const generacion = ++generacionLetra;
  const contenedor = $('lyricsList');
  const descarga = $('lyricsDownload');
  descarga.hidden = true;
  descarga.disabled = false;
  versos = [];
  versoActivo = -1;
  seguirVersos();
  contenedor.replaceChildren();
  $('lyricsStatus').textContent = T.lyricsLoading;
  let contenido;
  try {
    contenido = pista && await invoke('read_local_lyrics', { path: pista.path });
  } catch {
    if (generacion === generacionLetra) $('lyricsStatus').textContent = T.lyricsError;
    return;
  }
  if (generacion !== generacionLetra) return;
  const disponible = pintarLetra(contenido, T.lyricsEmpty);
  descarga.hidden = disponible || !pista?.title || !pista.artist;
}

function pintarLetra(contenido, vacio) {
  const contenedor = $('lyricsList');
  versos = contenido ? parsearLetra(contenido) : [];
  letraSincronizada = versos.some(verso => !verso.plana);
  if (!versos.some(verso => verso.texto)) {
    versos = [];
    letraSincronizada = false;
    $('lyricsStatus').textContent = vacio;
    return false;
  }
  $('lyricsStatus').textContent = '';
  versoActivo = -1;
  contenedor.replaceChildren(...versos.map(verso => {
    const fila = document.createElement(verso.plana ? 'p' : verso.texto ? 'button' : 'span');
    fila.className = verso.pausa
      ? 'lyric-line lyric-pausa'
      : verso.plana
        ? 'lyric-line lyric-plain'
        : 'lyric-line';
    if (verso.pausa) {
      fila.setAttribute('aria-hidden', 'true');
      fila.append(...[0, 1, 2].map(i => {
        const punto = document.createElement('i');
        punto.style.setProperty('--i', i);
        return punto;
      }));
      return fila;
    }
    // Span en línea: el degradado del relleno recorre seguidas las líneas en
    // que se parte el verso, en vez de pintar todo el bloque a la vez.
    const texto = document.createElement('span');
    texto.textContent = verso.texto;
    fila.append(texto);
    if (verso.texto && !verso.plana) {
      fila.type = 'button';
      fila.addEventListener('click', () => {
        if (!playbackLoaded || !Number.isFinite(audio.duration)) return;
        audio.currentTime = Math.max(0, Math.min(audio.duration, verso.segundo));
        seguirVersos();
      });
    } else if (!verso.plana) fila.setAttribute('aria-hidden', 'true');
    return fila;
  }));
  if (letraSincronizada) {
    seguirVersos();
    relojLetra();
  } else {
    cancelAnimationFrame(fotogramaLetra);
    fotogramaLetra = 0;
    $('lyricsFollow').hidden = true;
    contenedor.classList.remove('explorando');
    contenedor.scrollTop = 0;
  }
  return true;
}

for (const evento of ['wheel', 'touchmove']) $('lyricsList').addEventListener(evento, explorarLetra, { passive: true });
$('lyricsList').addEventListener('keydown', evento => {
  if (['PageUp', 'PageDown', 'Home', 'End', 'ArrowUp', 'ArrowDown'].includes(evento.key)) explorarLetra();
});
$('lyricsFollow').addEventListener('click', () => {
  seguirVersos();
  $('immLyricsBtn').focus({ preventScroll: true });
});

$('lyricsDownload').addEventListener('click', async () => {
  const pista = state.queue[state.current_index];
  if (!pista?.title || !pista.artist) return;
  const generacion = generacionLetra;
  const boton = $('lyricsDownload');
  boton.disabled = true;
  $('lyricsStatus').textContent = T.lyricsLoading;
  try {
    const contenido = await invoke('descargar_letra', {
      path: pista.path, titulo: pista.title, artista: pista.artist,
      album: pista.album ?? null, duracion: pista.duration ?? null,
    });
    if (generacion !== generacionLetra) return;
    boton.hidden = pintarLetra(contenido, T.lyricsUnavailable);
    if (boton.hidden) $('immLyricsBtn').focus({ preventScroll: true });
  } catch (error) {
    if (generacion === generacionLetra) $('lyricsStatus').textContent = T.lyricsDownloadError;
    console.warn('No se pudo descargar la letra', error);
  } finally {
    if (generacion === generacionLetra) boton.disabled = false;
  }
});

function cerrarLetra() {
  cancelAnimationFrame(fotogramaLetra);
  $('lyricsPanel').classList.remove('active');
  $('lyricsPanel').inert = true;
  $('immLyricsBtn').setAttribute('aria-pressed', 'false');
  $('immLyricsBtn').classList.remove('active');
  generacionLetra++;
}

$('immLyricsBtn').addEventListener('click', () => {
  if ($('lyricsPanel').classList.contains('active')) {
    cerrarLetra();
    return;
  }
  closeQueuePanel();
  $('lyricsPanel').classList.add('active');
  $('lyricsPanel').inert = false;
  $('immLyricsBtn').setAttribute('aria-pressed', 'true');
  $('immLyricsBtn').classList.add('active');
  cargarLetra(state.queue[state.current_index]);
});
