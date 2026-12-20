'use strict';

// ── Estadísticas de escucha ────────────────────────────────────────────────
// Se guardan agregadas por mes y no como un registro de cada escucha: el
// registro crecía sin límite y con esto el archivo depende de cuántas
// canciones distintas suenan al mes, no de cuántas veces.
//
// stats.json:
//   meses: { 'AAAA-MM': { pistas: { ruta: [reproducciones, segundos] },
//                         dias: { día: segundos }, horas: [24 × segundos] } }
//   meta:  { ruta: [título, artista, álbum, artista del álbum, carátula https] }
//   diario: { 'AAAA-MM-DD': { pistas: { ruta: [reproducciones, segundos] },
//                             horas: [24 × segundos] } }  ← solo los últimos 7 días
//
// meta existe para que una canción borrada de la biblioteca (o una de YouTube
// que ya no está) siga saliendo con su nombre en los meses en que sonó.

Object.assign(TRADUCCIONES.es, {
  stats: 'Estadísticas', statsWeek: '7 días', statsLast7: 'Últimos 7 días', statsMonth: 'Este mes', statsYear: 'Este año', statsAll: 'Siempre', statsAllTime: 'Todo el tiempo',
  statsExperience: 'Tu experiencia musical', statsListened: 'Minutos escuchados', statsSince: 'Escuchando desde',
  statsPlaysLine: n => `${n} reproducciones`, statsPlayTop: 'Reproducir tu resumen',
  statsTopSongs: 'Canciones principales', statsTopArtists: 'Artistas principales', statsTopAlbums: 'Álbumes principales',
  statsHabits: 'Tus hábitos de escucha', statsSongs: 'Canciones', statsArtists: 'Artistas', statsAlbums: 'Álbumes',
  statsEmpty: 'Todavía no hay escuchas', statsEmptySub: 'Cuando escuches música, aquí verás cuánto, qué y cuándo.',
  statsError: 'No se pudieron leer las estadísticas', statsErrorSub: 'El archivo stats.json está dañado; no se guardará nada nuevo hasta repararlo.',
  statsTimes: n => `${n} ${n === 1 ? 'vez' : 'veces'}`,
  statsHoursPeak: (desde, hasta) => `Sueles escuchar sobre todo entre las ${desde} y las ${hasta}.`,
  statsBestDay: (fecha, tiempo) => `Tu día con más actividad fue el ${fecha}, con ${tiempo} de música.`,
  statsStreakLine: n => `Llevas ${n} días seguidos escuchando música.`,
  statsUnit: { h: 'h', min: 'min', menos: 'menos de 1 min' },
  statsHomeMonth: t => `${t} este mes`, statsHomeEmpty: 'Sin escuchas este mes',
  statsSummary: 'Tu resumen', statsSeeSummary: 'Ver tu resumen', statsSavePng: 'Guardar PNG',
  statsPrevious: 'Anterior', statsNext: 'Siguiente', statsClose: 'Cerrar',
  statsSaved: 'Se ha guardado la imagen', statsSaveError: 'No se pudo guardar la imagen',
  statsCopyPng: 'Copiar imagen', statsCopied: 'Imagen copiada', statsCopyError: 'No se pudo copiar. Puedes guardar el PNG.',
});
Object.assign(TRADUCCIONES.en, {
  stats: 'Statistics', statsWeek: '7 days', statsLast7: 'Last 7 days', statsMonth: 'This month', statsYear: 'This year', statsAll: 'All time', statsAllTime: 'All time',
  statsExperience: 'Your music experience', statsListened: 'Minutes listened', statsSince: 'Listening since',
  statsPlaysLine: n => `${n} plays`, statsPlayTop: 'Play your summary',
  statsTopSongs: 'Top songs', statsTopArtists: 'Top artists', statsTopAlbums: 'Top albums',
  statsHabits: 'Your listening habits', statsSongs: 'Songs', statsArtists: 'Artists', statsAlbums: 'Albums',
  statsEmpty: 'No listening yet', statsEmptySub: 'Once you play some music you will see how much, what and when here.',
  statsError: 'Statistics could not be read', statsErrorSub: 'stats.json is damaged; nothing new will be saved until it is fixed.',
  statsTimes: n => `${n} ${n === 1 ? 'play' : 'plays'}`,
  statsHoursPeak: (desde, hasta) => `You mostly listen between ${desde} and ${hasta}.`,
  statsBestDay: (fecha, tiempo) => `Your most active day was ${fecha}, with ${tiempo} of music.`,
  statsStreakLine: n => `You have listened ${n} days in a row.`,
  statsUnit: { h: 'h', min: 'min', menos: 'under 1 min' },
  statsHomeMonth: t => `${t} this month`, statsHomeEmpty: 'Nothing played this month',
  statsSummary: 'Your summary', statsSeeSummary: 'View your summary', statsSavePng: 'Save PNG',
  statsPrevious: 'Previous', statsNext: 'Next', statsClose: 'Close',
  statsSaved: 'Saved image', statsSaveError: 'Could not save the image',
  statsCopyPng: 'Copy image', statsCopied: 'Copied image', statsCopyError: 'Could not copy the image. You can save the PNG.',
});

// undefined mientras carga; null si el archivo no se pudo leer. Con null no se
// registra nada: guardar encima de un archivo ilegible lo borraría.
let estadisticas;
let estadisticasSucias = false;
let periodoEstadisticas = 'mes';
// La escucha en curso: se cuenta como reproducción al pasar el umbral, una
// sola vez por arranque de la pista.
let escucha = null;
let ultimaPosicion = null;
let segundosPendientes = 0;

invoke('load_stats')
  .then(datos => {
    estadisticas = datos ?? { meses: {}, meta: {} };
    // Los archivos de antes de la vista de 7 días no tienen detalle diario.
    estadisticas.diario ??= {};
  })
  .catch(error => {
    estadisticas = null;
    console.error('No se pudieron leer las estadísticas', error);
  })
  .finally(() => {
    if (currentView === 'stats') renderEstadisticas();
    if (currentView === 'home') renderHome();
  });

const claveMes = fecha => `${fecha.getFullYear()}-${String(fecha.getMonth() + 1).padStart(2, '0')}`;

function mesEstadisticas(fecha) {
  const clave = claveMes(fecha);
  return estadisticas.meses[clave] ??= { pistas: {}, dias: {}, horas: Array(24).fill(0) };
}

const claveDia = fecha => `${claveMes(fecha)}-${String(fecha.getDate()).padStart(2, '0')}`;
// Detalle por día solo de la última semana, que es lo que pide la vista de
// 7 días. Guardarlo siempre haría crecer el archivo con cada día escuchado;
// así ocupa como mucho siete días de canciones distintas.
const DIAS_DIARIO = 7;

function diaEstadisticas(fecha) {
  const clave = claveDia(fecha);
  if (!estadisticas.diario[clave]) {
    const limite = claveDia(new Date(fecha.getFullYear(), fecha.getMonth(), fecha.getDate() - (DIAS_DIARIO - 1)));
    // Las claves AAAA-MM-DD ordenan igual como texto que como fecha.
    for (const vieja of Object.keys(estadisticas.diario)) {
      if (vieja < limite) delete estadisticas.diario[vieja];
    }
    estadisticas.diario[clave] = { pistas: {}, horas: Array(24).fill(0) };
  }
  return estadisticas.diario[clave];
}

// Lo llaman pushHistory (cada arranque de pista, con o sin crossfade) y el
// «repetir una»: sin esto, la misma canción en bucle contaba una sola vez.
function reiniciarEscucha() {
  escucha = null;
}

// Se llama en cada timeupdate de la pista actual (unas cuatro veces por
// segundo). Solo cuenta el avance normal: un salto con la barra o el cambio
// de pista dan deltas negativos o de varios segundos y se descartan.
function registrarEscucha() {
  if (!estadisticas) return;
  const pista = state.queue[state.current_index];
  if (!pista?.path) return;
  const posicion = audio.currentTime;
  if (escucha?.path !== pista.path) {
    escucha = { path: pista.path, segundos: 0, contada: false };
    ultimaPosicion = posicion;
    segundosPendientes = 0;
    return;
  }
  const delta = posicion - ultimaPosicion;
  ultimaPosicion = posicion;
  if (audio.paused || audio.seeking || !(delta > 0 && delta < 2)) return;
  segundosPendientes += delta;
  // Se suman segundos enteros: con decimales el JSON llevaba quince cifras
  // por número para nada.
  const enteros = Math.floor(segundosPendientes);
  if (!enteros) return;
  segundosPendientes -= enteros;
  escucha.segundos += enteros;

  const ahora = new Date();
  const mes = mesEstadisticas(ahora);
  const cuenta = mes.pistas[pista.path] ??= [0, 0];
  cuenta[1] += enteros;
  mes.dias[ahora.getDate()] = (mes.dias[ahora.getDate()] || 0) + enteros;
  mes.horas[ahora.getHours()] += enteros;
  const dia = diaEstadisticas(ahora);
  const cuentaDia = dia.pistas[pista.path] ??= [0, 0];
  cuentaDia[1] += enteros;
  dia.horas[ahora.getHours()] += enteros;
  estadisticasSucias = true;

  // 30 s, o la mitad si la canción es más corta: el mismo criterio que
  // Spotify para dar una escucha por buena.
  const umbral = Math.min(30, (pista.duration || audio.duration || 60) / 2);
  if (!escucha.contada && escucha.segundos >= umbral) {
    escucha.contada = true;
    cuenta[0]++;
    cuentaDia[0]++;
    const portada = portadaPista(pista);
    estadisticas.meta[pista.path] = [pista.title || '', pista.artist || '', pista.album || '',
      pista.album_artist || '', portada.startsWith('https://') ? portada : ''];
    guardarEstadisticas();
    if (currentView === 'stats') renderEstadisticas();
  }
}

function guardarEstadisticas() {
  if (!estadisticas || !estadisticasSucias) return Promise.resolve();
  estadisticasSucias = false;
  return invoke('save_stats', { stats: estadisticas })
    .catch(error => { estadisticasSucias = true; console.error('No se pudieron guardar las estadísticas', error); });
}

// Un guardado por minuto como mucho mientras suena: el resto lo recogen la
// pausa, el cambio de pista y el cierre.
setInterval(guardarEstadisticas, 60_000);
[audioA, audioB].forEach(el => el.addEventListener('pause', () => guardarEstadisticas()));

// ── Agregados ──────────────────────────────────────────────────────────────
// Cada bloque es un mes o, en la vista de 7 días, un día; los dos con
// pistas, horas y segundos por día del mes, para agregarlos igual.
function bloquesDelPeriodo(periodo, hoy = new Date()) {
  if (periodo === 'semana') {
    return Array.from({ length: DIAS_DIARIO }, (_, atras) => {
      const fecha = new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate() - atras);
      const dia = estadisticas.diario[claveDia(fecha)];
      return dia && {
        clave: claveMes(fecha), pistas: dia.pistas, horas: dia.horas,
        dias: { [fecha.getDate()]: dia.horas.reduce((a, b) => a + b, 0) },
      };
    }).filter(Boolean);
  }
  const todas = Object.keys(estadisticas.meses).sort();
  const claves = periodo === 'mes' ? todas.filter(clave => clave === claveMes(hoy))
    : periodo === 'anio' ? todas.filter(clave => clave.startsWith(`${hoy.getFullYear()}-`))
      : todas;
  return claves.map(clave => ({ clave, ...estadisticas.meses[clave] }));
}

function agregarEstadisticas(bloques) {
  const pistas = new Map();
  const horas = Array(24).fill(0);
  for (const mes of bloques) {
    for (const [ruta, [n, s]] of Object.entries(mes.pistas)) {
      const total = pistas.get(ruta) ?? [0, 0];
      total[0] += n; total[1] += s;
      pistas.set(ruta, total);
    }
    mes.horas.forEach((s, h) => { horas[h] += s; });
  }
  const porRuta = new Map(library.map(pista => [pista.path, pista]));
  const filas = [...pistas].map(([path, [n, s]]) => {
    const [title, artist, album, albumArtist, artwork] = estadisticas.meta[path] ?? [];
    const enBiblioteca = porRuta.get(path);
    return {
      path, n, s, enBiblioteca,
      title: enBiblioteca?.title || title || path.split(/[\\/]/).pop(),
      artist: enBiblioteca?.artist || artist || '—',
      album: enBiblioteca?.album || album || '',
      albumArtist: enBiblioteca?.album_artist || albumArtist || enBiblioteca?.artist || artist || '—',
      cover: enBiblioteca ? portadaPista(enBiblioteca) : artwork,
    };
  });
  const porVeces = (a, b) => b.n - a.n || b.s - a.s;
  const agrupar = clave => {
    const grupos = new Map();
    for (const fila of filas) {
      const nombre = clave(fila);
      if (!nombre) continue;
      const grupo = grupos.get(nombre) ?? { nombre, n: 0, s: 0, cover: '', fila };
      grupo.n += fila.n; grupo.s += fila.s;
      grupo.cover ||= fila.cover;
      grupos.set(nombre, grupo);
    }
    return [...grupos.values()].sort(porVeces);
  };
  return {
    segundos: filas.reduce((suma, fila) => suma + fila.s, 0),
    reproducciones: filas.reduce((suma, fila) => suma + fila.n, 0),
    canciones: filas.filter(fila => fila.n).sort(porVeces),
    artistas: agrupar(fila => fila.artist !== '—' && fila.artist),
    albumes: agrupar(fila => fila.album && `${fila.album}\u0001${fila.albumArtist}`),
    horas,
  };
}

// Reutiliza la agregación mensual de stats.json para listas automáticas de Inicio.
function rutasMasEscuchadas(periodo = 'mes') {
  if (!estadisticas?.meses) return [];
  const { canciones } = agregarEstadisticas(bloquesDelPeriodo(periodo));
  return canciones.filter(fila => fila.enBiblioteca).map(fila => fila.enBiblioteca);
}

// La ficha de Inicio que lleva a esta vista.
function resumenEstadisticasMes() {
  if (!estadisticas?.meses) return '';
  const { segundos } = agregarEstadisticas(bloquesDelPeriodo('mes'));
  return segundos ? T.statsHomeMonth(duracionEscuchada(segundos)) : T.statsHomeEmpty;
}

// Días seguidos con algo escuchado, contando hasta hoy. Si hoy aún no ha
// sonado nada la racha sigue viva desde ayer: a primera hora no se rompe.
function rachaEstadisticas() {
  const dia = new Date();
  const segundosDe = fecha => estadisticas.meses[claveMes(fecha)]?.dias[fecha.getDate()] || 0;
  if (!segundosDe(dia)) dia.setDate(dia.getDate() - 1);
  let racha = 0;
  while (segundosDe(dia)) { racha++; dia.setDate(dia.getDate() - 1); }
  return racha;
}

// ── Formato ────────────────────────────────────────────────────────────────
function duracionEscuchada(segundos) {
  const minutos = Math.floor(segundos / 60);
  if (!minutos) return T.statsUnit.menos;
  const horas = Math.floor(minutos / 60);
  const numero = new Intl.NumberFormat(LANG).format;
  if (!horas) return `${minutos} ${T.statsUnit.min}`;
  return `${numero(horas)} ${T.statsUnit.h} ${minutos % 60} ${T.statsUnit.min}`;
}

function pintarArteEstadistica(nodo, portada, titulo) {
  const inicial = (titulo[0] || '?').toUpperCase();
  nodo.innerHTML = portada ? `<img src="${esc(portada)}" loading="lazy" alt="">` : esc(inicial);
  nodo.querySelector('img')?.addEventListener('error', evento => { evento.target.replaceWith(inicial); });
}

function itemEstadistica({ portada, redonda, titulo, detalle, veces, accion }) {
  const item = document.createElement('li');
  const boton = document.createElement('button');
  boton.type = 'button';
  boton.className = 'stats-item';
  boton.disabled = !accion;
  boton.innerHTML = `<span class="stats-item-rango"></span>
    <span class="stats-item-arte${redonda ? ' redonda' : ''}"></span>
    <span class="stats-item-texto"><span class="stats-item-titulo"></span><span class="stats-item-detalle"></span></span>
    <span class="stats-item-veces"></span>`;
  boton.querySelector('.stats-item-titulo').textContent = titulo;
  boton.querySelector('.stats-item-detalle').textContent = detalle;
  // Solo el número, como en la lista de referencia; el lector de pantalla
  // recibe la frase completa.
  const cifra = boton.querySelector('.stats-item-veces');
  cifra.textContent = new Intl.NumberFormat(LANG).format(veces);
  cifra.setAttribute('aria-label', T.statsTimes(veces));
  cifra.title = T.statsTimes(veces);
  pintarArteEstadistica(boton.querySelector('.stats-item-arte'), portada, titulo);
  if (accion) boton.addEventListener('click', accion);
  item.appendChild(boton);
  return item;
}

// El día con más escucha del periodo, como fecha completa.
function diaMasActivo(bloques) {
  let mejor = null;
  for (const { clave, dias } of bloques) {
    for (const [dia, segundos] of Object.entries(dias)) {
      if (!mejor || segundos > mejor.segundos) mejor = { clave, dia: Number(dia), segundos };
    }
  }
  if (!mejor) return null;
  const [anio, mes] = mejor.clave.split('-').map(Number);
  return { fecha: new Date(anio, mes - 1, mejor.dia), segundos: mejor.segundos };
}

// Cinco por lista: con más, la vista se convertía en un listado que había
// que recorrer en vez de un resumen que se lee de un vistazo.
const PUESTOS_ESTADISTICAS = 5;

let tarjetasResumen = [];
let paginaResumen = 0;

function mostrarResumen(datos, periodo) {
  const numero = new Intl.NumberFormat(LANG);
  tarjetasResumen = [
    { titulo: T.statsListened, cifra: numero.format(Math.floor(datos.segundos / 60)),
      filas: [T.statsPlaysLine(numero.format(datos.reproducciones))], fondo: '#20264e', acento: '#b7c8ff' },
    { titulo: T.statsTopSongs, filas: datos.canciones.slice(0, 5).map(fila => `${fila.title} · ${fila.artist}`),
      fondo: '#462344', acento: '#ffc0eb' },
    { titulo: T.statsTopArtists, filas: datos.artistas.slice(0, 5).map(fila => fila.nombre),
      fondo: '#203c38', acento: '#a5eed6' },
    { titulo: T.statsTopAlbums, filas: datos.albumes.slice(0, 5).map(({ fila }) => fila.album),
      fondo: '#48331e', acento: '#ffd299' },
  ].filter(tarjeta => tarjeta.filas.length).map(tarjeta => ({ ...tarjeta, periodo }));
  paginaResumen = 0;
  $('statsSummaryCopy').hidden = !(navigator.clipboard?.write && window.ClipboardItem);
  pintarTarjetaResumen();
  $('statsSummaryDialog').showModal();
}

function pintarTarjetaResumen() {
  const lienzo = $('statsSummaryCanvas');
  const ctx = lienzo.getContext('2d');
  const { titulo, cifra, filas, fondo, acento, periodo } = tarjetasResumen[paginaResumen];
  const margen = 96;
  const ancho = lienzo.width - 2 * margen;
  const texto = (contenido, y, tamano, color, peso = 700, x = margen, limite = ancho) => {
    ctx.fillStyle = color;
    ctx.font = `${peso} ${tamano}px system-ui, sans-serif`;
    if (ctx.measureText(contenido).width > limite) {
      const letras = Array.from(contenido);
      while (ctx.measureText(letras.join('') + '…').width > limite) letras.pop();
      contenido = letras.join('') + '…';
    }
    ctx.fillText(contenido, x, y);
  };
  ctx.fillStyle = fondo;
  ctx.fillRect(0, 0, lienzo.width, lienzo.height);
  ctx.strokeStyle = acento;
  ctx.lineWidth = 2;
  ctx.strokeRect(margen, 240, ancho, 2);
  texto('BookOS Player', 184, 44, '#ffffff');
  texto(periodo, 410, 42, acento, 500);
  texto(titulo, 560, 78, '#ffffff');
  if (cifra !== undefined) texto(cifra, 1000, 248, acento);
  for (const [indice, fila] of filas.entries()) {
    const y = (cifra === undefined ? 760 : 1160) + indice * 157;
    if (cifra === undefined) texto(String(indice + 1).padStart(2, '0'), y, 35, acento);
    texto(fila, y, 50, '#ffffff', 600, margen + (cifra === undefined ? 93 : 0), ancho - 93);
  }
  texto(T.statsSummary, 1750, 42, acento);
  lienzo.setAttribute('aria-label', [periodo, titulo, cifra, ...filas].filter(Boolean).join('. '));
  $('statsSummaryPage').value = `${paginaResumen + 1} / ${tarjetasResumen.length}`;
  $('statsSummaryPrevious').disabled = paginaResumen === 0;
  $('statsSummaryNext').disabled = paginaResumen === tarjetasResumen.length - 1;
}

$('statsSummaryPrevious').addEventListener('click', () => { paginaResumen--; pintarTarjetaResumen(); });
$('statsSummaryNext').addEventListener('click', () => { paginaResumen++; pintarTarjetaResumen(); });
$('statsSummaryClose').addEventListener('click', () => $('statsSummaryDialog').close());
$('statsSummaryCopy').addEventListener('click', async () => {
  try {
    await navigator.clipboard.write([new ClipboardItem({ 'image/png': imagenResumen() })]);
    $('statsSummaryPage').value = T.statsCopied;
  } catch (error) {
    console.warn(T.statsCopyError, error);
    $('statsSummaryPage').value = T.statsCopyError;
  }
});

function imagenResumen() {
  return new Promise((resolver, rechazar) => {
    $('statsSummaryCanvas').toBlob(imagen => {
      if (imagen) resolver(imagen);
      else rechazar(new Error(T.statsSaveError));
    }, 'image/png');
  });
}

$('statsSummarySave').addEventListener('click', async () => {
  const pagina = paginaResumen + 1;
  try {
    const imagen = await imagenResumen();
    const ruta = await elegirRuta('save', {
      defaultPath: `BookOS-resumen-${pagina}.png`, filters: [{ name: 'PNG', extensions: ['png'] }],
    });
    if (!ruta) return;
    await window.__TAURI__.fs.writeFile(/\.png$/i.test(ruta) ? ruta : ruta + '.png', new Uint8Array(await imagen.arrayBuffer()));
    $('statsSummaryPage').value = T.statsSaved;
  } catch (error) {
    console.error(T.statsSaveError, error);
    $('statsSummaryPage').value = T.statsSaveError;
  }
});

function renderEstadisticas() {
  const vista = $('view-stats');
  vista.querySelectorAll('[data-periodo]').forEach(boton => {
    boton.setAttribute('aria-checked', String(boton.dataset.periodo === periodoEstadisticas));
  });
  if (estadisticas === undefined) return;
  const contenido = $('statsContenido');
  const vacio = $('statsEmpty');
  if (estadisticas === null) {
    contenido.hidden = true;
    $('statsEmptyTitle').textContent = T.statsError;
    $('statsEmptySub').textContent = T.statsErrorSub;
    vacio.classList.add('show');
    return;
  }
  const bloques = bloquesDelPeriodo(periodoEstadisticas);
  const datos = agregarEstadisticas(bloques);
  const hayDatos = datos.segundos > 0;
  contenido.hidden = !hayDatos;
  vacio.classList.toggle('show', !hayDatos);
  $('statsEmptyTitle').textContent = T.statsEmpty;
  $('statsEmptySub').textContent = T.statsEmptySub;
  if (!hayDatos) return;

  const hoy = new Date();
  const numero = new Intl.NumberFormat(LANG).format;
  $('statsPeriodoNombre').textContent = {
    semana: () => T.statsLast7,
    mes: () => new Intl.DateTimeFormat(LANG, { month: 'long', year: 'numeric' }).format(hoy),
    anio: () => String(hoy.getFullYear()),
    siempre: () => T.statsAllTime,
  }[periodoEstadisticas]();

  // Minutos y no horas: un número grande y redondo se recuerda mejor que
  // «38 h 13 min», y es la que muestra el resumen de BitChord.
  $('statsTotal').textContent = numero(Math.floor(datos.segundos / 60));
  $('statsSub').textContent = T.statsPlaysLine(numero(datos.reproducciones));
  const primeraClave = Object.keys(estadisticas.meses).sort()[0];
  $('statsSince').textContent = primeraClave ? `${primeraClave.slice(5)}/${primeraClave.slice(2, 4)}` : '—';

  // La portada de la canción nº 1 tiñe la tarjeta: cada periodo se reconoce
  // por su música y no por un degradado que siempre es el mismo.
  const primera = datos.canciones[0];
  $('statsHeroFondo').hidden = !primera?.cover;
  if (primera?.cover) $('statsHeroFondo').src = primera.cover;

  const reproducibles = datos.canciones.filter(fila => fila.enBiblioteca).map(fila => fila.enBiblioteca);
  $('statsPlayBtn').disabled = !reproducibles.length;
  $('statsPlayBtn').onclick = () => playTracklist(reproducibles.slice(0, 50), 0);
  $('statsSummaryBtn').onclick = () => mostrarResumen(datos, $('statsPeriodoNombre').textContent);

  $('statsTop').replaceChildren(...datos.canciones.slice(0, PUESTOS_ESTADISTICAS).map(fila => itemEstadistica({
    portada: fila.cover, titulo: fila.title, detalle: `${fila.artist} · ${duracionEscuchada(fila.s)}`, veces: fila.n,
    accion: fila.enBiblioteca && (() => playTracklist(reproducibles, reproducibles.indexOf(fila.enBiblioteca))),
  })));

  $('statsArtistas').replaceChildren(...datos.artistas.slice(0, PUESTOS_ESTADISTICAS).map(grupo => {
    const pistas = library.filter(pista => (pista.artist || '—') === grupo.nombre);
    // Sin foto del artista, la portada de su canción más escuchada; la foto
    // la sustituye si llega.
    const item = itemEstadistica({
      redonda: true, portada: grupo.cover, titulo: grupo.nombre, detalle: duracionEscuchada(grupo.s), veces: grupo.n,
      accion: pistas.length && (() => showArtistDetail({ name: grupo.nombre, count: pistas.length, tracks: pistas })),
    });
    const arte = item.querySelector('.stats-item-arte');
    arte.dataset.artista = grupo.nombre;
    pintarFotoArtista(arte, grupo.nombre);
    return item;
  }));

  $('statsAlbumes').replaceChildren(...datos.albumes.slice(0, PUESTOS_ESTADISTICAS).map(grupo => {
    const { album, albumArtist } = grupo.fila;
    const pistas = library.filter(pista => pista.album === album && (pista.album_artist || pista.artist || '—') === albumArtist);
    return itemEstadistica({
      portada: grupo.cover, titulo: album, detalle: `${albumArtist} · ${duracionEscuchada(grupo.s)}`, veces: grupo.n,
      accion: pistas.length && (() => showAlbumDetail({
        name: album, artist: albumArtist, cover: pistas.map(portadaPista).find(Boolean) || '', tracks: pistas,
      })),
    });
  }));
  $('statsAlbumes').closest('section').hidden = !datos.albumes.length;

  for (const [id, valor] of [['statsSongs', datos.canciones.length], ['statsArtists', datos.artistas.length],
    ['statsAlbums', datos.albumes.length]]) {
    $(id).textContent = numero(valor);
  }

  const hora = h => new Intl.DateTimeFormat(LANG, { hour: 'numeric' }).format(new Date(2000, 0, 1, h));
  // La franja de tres horas con más escucha: una hora suelta es demasiado
  // ruidosa con pocos datos.
  let mejor = 0;
  for (let h = 1; h < 24; h++) {
    const suma = i => datos.horas[i] + datos.horas[(i + 1) % 24] + datos.horas[(i + 2) % 24];
    if (suma(h) > suma(mejor)) mejor = h;
  }
  $('statsHorasResumen').textContent = T.statsHoursPeak(hora(mejor), hora((mejor + 3) % 24));
  const dia = diaMasActivo(bloques);
  $('statsDiaTop').hidden = !dia;
  if (dia) {
    const fecha = new Intl.DateTimeFormat(LANG, { day: 'numeric', month: 'long' }).format(dia.fecha);
    $('statsDiaTop').textContent = T.statsBestDay(fecha, duracionEscuchada(dia.segundos));
  }
  const racha = rachaEstadisticas();
  $('statsRacha').hidden = racha < 2;
  $('statsRacha').textContent = T.statsStreakLine(racha);
}

$('view-stats').querySelectorAll('[data-periodo]').forEach(boton => boton.addEventListener('click', () => {
  periodoEstadisticas = boton.dataset.periodo;
  renderEstadisticas();
}));

function traducirEstadisticas() {
  for (const [id, clave] of Object.entries({
    statsSummaryBtn: 'statsSeeSummary', statsSummaryTitle: 'statsSummary', statsSummaryClose: 'statsClose',
    statsSummaryPrevious: 'statsPrevious', statsSummaryNext: 'statsNext', statsSummarySave: 'statsSavePng',
    statsSummaryCopy: 'statsCopyPng',
    statsTitle: 'stats', statsPeriodSemana: 'statsWeek', statsPeriodMes: 'statsMonth', statsPeriodAnio: 'statsYear', statsPeriodSiempre: 'statsAll',
    statsHeroLabel: 'statsExperience', statsListenedLabel: 'statsListened', statsSinceLabel: 'statsSince',
    statsPlayLabel: 'statsPlayTop', statsTopTitle: 'statsTopSongs', statsArtistsTitle: 'statsTopArtists',
    statsAlbumsTitle: 'statsTopAlbums', statsHabitsTitle: 'statsHabits', statsSongsLabel: 'statsSongs',
    statsArtistsLabel: 'statsArtists', statsAlbumsLabel: 'statsAlbums',
  })) $(id).textContent = T[clave];
}
