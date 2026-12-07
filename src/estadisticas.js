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
//
// meta existe para que una canción borrada de la biblioteca (o una de YouTube
// que ya no está) siga saliendo con su nombre en los meses en que sonó.

Object.assign(TRADUCCIONES.es, {
  stats: 'Estadísticas', statsMonth: 'Este mes', statsYear: 'Este año', statsAll: 'Siempre',
  statsListened: 'Tiempo escuchado', statsPlays: 'Reproducciones', statsSongs: 'Canciones', statsArtists: 'Artistas',
  statsStreak: 'Días seguidos', statsActivity: 'Actividad', statsTopSongs: 'Canciones más escuchadas',
  statsTopAlbums: 'Álbumes', statsHours: 'Cuándo escuchas', statsPlayTop: 'Reproducir las más escuchadas',
  statsEmpty: 'Todavía no hay escuchas', statsEmptySub: 'Cuando escuches música, aquí verás cuánto, qué y cuándo.',
  statsError: 'No se pudieron leer las estadísticas', statsErrorSub: 'El archivo stats.json está dañado; no se guardará nada nuevo hasta repararlo.',
  statsPeriod: { mes: m => `en ${m}`, anio: a => `en ${a}`, siempre: () => 'desde que empezaste' },
  statsTimes: n => `${n} ${n === 1 ? 'vez' : 'veces'}`,
  statsHoursPeak: (desde, hasta) => `Sobre todo entre las ${desde} y las ${hasta}`,
  statsUnit: { h: 'h', min: 'min', menos: 'menos de 1 min' },
});
Object.assign(TRADUCCIONES.en, {
  stats: 'Statistics', statsMonth: 'This month', statsYear: 'This year', statsAll: 'All time',
  statsListened: 'Time listened', statsPlays: 'Plays', statsSongs: 'Songs', statsArtists: 'Artists',
  statsStreak: 'Day streak', statsActivity: 'Activity', statsTopSongs: 'Most played songs',
  statsTopAlbums: 'Albums', statsHours: 'When you listen', statsPlayTop: 'Play your most played',
  statsEmpty: 'No listening yet', statsEmptySub: 'Once you play some music you will see how much, what and when here.',
  statsError: 'Statistics could not be read', statsErrorSub: 'stats.json is damaged; nothing new will be saved until it is fixed.',
  statsPeriod: { mes: m => `in ${m}`, anio: a => `in ${a}`, siempre: () => 'since you started' },
  statsTimes: n => `${n} ${n === 1 ? 'play' : 'plays'}`,
  statsHoursPeak: (desde, hasta) => `Mostly between ${desde} and ${hasta}`,
  statsUnit: { h: 'h', min: 'min', menos: 'under 1 min' },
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
  .then(datos => { estadisticas = datos ?? { meses: {}, meta: {} }; })
  .catch(error => {
    estadisticas = null;
    console.error('No se pudieron leer las estadísticas', error);
  })
  .finally(() => { if (currentView === 'stats') renderEstadisticas(); });

const claveMes = fecha => `${fecha.getFullYear()}-${String(fecha.getMonth() + 1).padStart(2, '0')}`;

function mesEstadisticas(fecha) {
  const clave = claveMes(fecha);
  return estadisticas.meses[clave] ??= { pistas: {}, dias: {}, horas: Array(24).fill(0) };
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
  estadisticasSucias = true;

  // 30 s, o la mitad si la canción es más corta: el mismo criterio que
  // Spotify para dar una escucha por buena.
  const umbral = Math.min(30, (pista.duration || audio.duration || 60) / 2);
  if (!escucha.contada && escucha.segundos >= umbral) {
    escucha.contada = true;
    cuenta[0]++;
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
function mesesDelPeriodo(periodo, hoy = new Date()) {
  const todas = Object.keys(estadisticas.meses).sort();
  if (periodo === 'mes') return todas.filter(clave => clave === claveMes(hoy));
  if (periodo === 'anio') return todas.filter(clave => clave.startsWith(`${hoy.getFullYear()}-`));
  return todas;
}

function agregarEstadisticas(claves) {
  const pistas = new Map();
  const horas = Array(24).fill(0);
  for (const clave of claves) {
    const mes = estadisticas.meses[clave];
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

function barras(contenedor, valores, etiquetas, destacada = -1) {
  const maximo = Math.max(...valores, 1);
  contenedor.replaceChildren(...valores.map((valor, i) => {
    const barra = document.createElement('div');
    barra.className = 'stats-barra';
    barra.classList.toggle('actual', i === destacada);
    barra.style.setProperty('--alto', valor / maximo);
    barra.title = `${etiquetas[i].titulo}: ${duracionEscuchada(valor)}`;
    barra.innerHTML = `<span class="stats-barra-relleno"></span><span class="stats-barra-etiqueta">${esc(etiquetas[i].corta)}</span>`;
    return barra;
  }));
  contenedor.setAttribute('role', 'img');
  contenedor.setAttribute('aria-label', valores.map((v, i) => `${etiquetas[i].titulo}: ${duracionEscuchada(v)}`).join('; '));
}

function pintarActividad(claves, periodo) {
  const hoy = new Date();
  const contenedor = $('statsActividad');
  const segundosMes = clave => Object.values(estadisticas.meses[clave]?.dias ?? {}).reduce((a, b) => a + b, 0);
  const nombreMes = new Intl.DateTimeFormat(LANG, { month: 'short' });
  const nombreMesLargo = new Intl.DateTimeFormat(LANG, { month: 'long', year: 'numeric' });
  if (periodo === 'mes') {
    const dias = estadisticas.meses[claveMes(hoy)]?.dias ?? {};
    const total = new Date(hoy.getFullYear(), hoy.getMonth() + 1, 0).getDate();
    const numeros = Array.from({ length: total }, (_, i) => i + 1);
    // Una etiqueta cada cinco días: las 31 no caben en una ventana estrecha.
    barras(contenedor, numeros.map(d => dias[d] || 0),
      numeros.map(d => ({ titulo: String(d), corta: d === 1 || d % 5 === 0 ? String(d) : '' })), hoy.getDate() - 1);
    return;
  }
  if (periodo === 'anio') {
    const meses = Array.from({ length: 12 }, (_, m) => new Date(hoy.getFullYear(), m, 1));
    barras(contenedor, meses.map(f => segundosMes(claveMes(f))),
      meses.map(f => ({ titulo: nombreMesLargo.format(f), corta: nombreMes.format(f).replace('.', '') })), hoy.getMonth());
    return;
  }
  // Siempre: por meses mientras quepan; con más de dos años, por años.
  const primero = claves[0] ? new Date(Number(claves[0].slice(0, 4)), Number(claves[0].slice(5)) - 1, 1) : hoy;
  const meses = [];
  for (const f = new Date(primero); f <= hoy; f.setMonth(f.getMonth() + 1)) meses.push(new Date(f));
  if (meses.length <= 24) {
    barras(contenedor, meses.map(f => segundosMes(claveMes(f))),
      meses.map(f => ({ titulo: nombreMesLargo.format(f), corta: f.getMonth() === 0 || meses.length <= 12 ? nombreMes.format(f).replace('.', '') : '' })),
      meses.length - 1);
    return;
  }
  const anios = [...new Set(meses.map(f => f.getFullYear()))];
  barras(contenedor, anios.map(a => claves.filter(c => c.startsWith(`${a}-`)).reduce((s, c) => s + segundosMes(c), 0)),
    anios.map(a => ({ titulo: String(a), corta: String(a) })), anios.length - 1);
}

function itemEstadistica({ portada, redonda, titulo, detalle, veces, accion }) {
  const item = document.createElement('li');
  const boton = document.createElement('button');
  boton.type = 'button';
  boton.className = 'stats-item';
  boton.disabled = !accion;
  const inicial = (titulo[0] || '?').toUpperCase();
  boton.innerHTML = `<span class="stats-item-rango"></span>
    <span class="stats-item-arte${redonda ? ' redonda' : ''}">${portada ? `<img src="${esc(portada)}" loading="lazy" alt="">` : esc(inicial)}</span>
    <span class="stats-item-texto"><span class="stats-item-titulo"></span><span class="stats-item-detalle"></span></span>
    <span class="stats-item-veces"></span>`;
  boton.querySelector('.stats-item-titulo').textContent = titulo;
  boton.querySelector('.stats-item-detalle').textContent = detalle;
  boton.querySelector('.stats-item-veces').textContent = T.statsTimes(veces);
  boton.querySelector('img')?.addEventListener('error', evento => { evento.target.replaceWith(inicial); });
  if (accion) boton.addEventListener('click', accion);
  item.appendChild(boton);
  return item;
}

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
  const claves = mesesDelPeriodo(periodoEstadisticas);
  const datos = agregarEstadisticas(claves);
  const hayDatos = datos.segundos > 0;
  contenido.hidden = !hayDatos;
  vacio.classList.toggle('show', !hayDatos);
  $('statsEmptyTitle').textContent = T.statsEmpty;
  $('statsEmptySub').textContent = T.statsEmptySub;
  if (!hayDatos) return;

  const hoy = new Date();
  const nombrePeriodo = {
    mes: () => new Intl.DateTimeFormat(LANG, { month: 'long' }).format(hoy),
    anio: () => String(hoy.getFullYear()),
    siempre: () => '',
  }[periodoEstadisticas]();
  $('statsTotal').textContent = duracionEscuchada(datos.segundos);
  $('statsSub').textContent = T.statsPeriod[periodoEstadisticas](nombrePeriodo);
  const numero = new Intl.NumberFormat(LANG).format;
  for (const [id, valor] of [['statsPlays', datos.reproducciones], ['statsSongs', datos.canciones.length],
    ['statsArtists', datos.artistas.length], ['statsStreak', rachaEstadisticas()]]) {
    $(id).textContent = numero(valor);
  }

  const reproducibles = datos.canciones.filter(fila => fila.enBiblioteca).map(fila => fila.enBiblioteca);
  $('statsPlayBtn').disabled = !reproducibles.length;
  $('statsPlayBtn').onclick = () => playTracklist(reproducibles.slice(0, 50), 0);

  pintarActividad(claves, periodoEstadisticas);

  $('statsTop').replaceChildren(...datos.canciones.slice(0, 10).map(fila => itemEstadistica({
    portada: fila.cover, titulo: fila.title, detalle: fila.artist, veces: fila.n,
    accion: fila.enBiblioteca && (() => {
      const indice = reproducibles.indexOf(fila.enBiblioteca);
      playTracklist(reproducibles, indice);
    }),
  })));

  $('statsArtistas').replaceChildren(...datos.artistas.slice(0, 6).map(grupo => {
    const pistas = library.filter(pista => (pista.artist || '—') === grupo.nombre);
    const item = itemEstadistica({
      redonda: true, titulo: grupo.nombre, detalle: duracionEscuchada(grupo.s), veces: grupo.n,
      accion: pistas.length && (() => showArtistDetail({ name: grupo.nombre, count: pistas.length, tracks: pistas })),
    });
    const arte = item.querySelector('.stats-item-arte');
    arte.dataset.artista = grupo.nombre;
    pintarFotoArtista(arte, grupo.nombre);
    return item;
  }));

  $('statsAlbumes').replaceChildren(...datos.albumes.slice(0, 6).map(grupo => {
    const { album, albumArtist } = grupo.fila;
    const pistas = library.filter(pista => pista.album === album && (pista.album_artist || pista.artist || '—') === albumArtist);
    return itemEstadistica({
      portada: grupo.cover, titulo: album, detalle: albumArtist, veces: grupo.n,
      accion: pistas.length && (() => showAlbumDetail({
        name: album, artist: albumArtist, cover: pistas.map(portadaPista).find(Boolean) || '', tracks: pistas,
      })),
    });
  }));

  const hora = h => new Intl.DateTimeFormat(LANG, { hour: 'numeric' }).format(new Date(2000, 0, 1, h));
  barras($('statsHoras'), datos.horas,
    datos.horas.map((_, h) => ({ titulo: hora(h), corta: h % 6 === 0 ? hora(h) : '' })), -1);
  // La franja de tres horas con más escucha: una hora suelta es demasiado
  // ruidosa con pocos datos.
  let mejor = 0;
  for (let h = 1; h < 24; h++) {
    const suma = i => datos.horas[i] + datos.horas[(i + 1) % 24] + datos.horas[(i + 2) % 24];
    if (suma(h) > suma(mejor)) mejor = h;
  }
  $('statsHorasResumen').textContent = T.statsHoursPeak(hora(mejor), hora((mejor + 3) % 24));
}

$('view-stats').querySelectorAll('[data-periodo]').forEach(boton => boton.addEventListener('click', () => {
  periodoEstadisticas = boton.dataset.periodo;
  renderEstadisticas();
}));

function traducirEstadisticas() {
  for (const [id, clave] of Object.entries({
    statsTitle: 'stats', statsPeriodMes: 'statsMonth', statsPeriodAnio: 'statsYear', statsPeriodSiempre: 'statsAll',
    statsListenedLabel: 'statsListened', statsPlaysLabel: 'statsPlays', statsSongsLabel: 'statsSongs',
    statsArtistsLabel: 'statsArtists', statsStreakLabel: 'statsStreak', statsActivityTitle: 'statsActivity',
    statsTopTitle: 'statsTopSongs', statsArtistsTitle: 'statsArtists', statsAlbumsTitle: 'statsTopAlbums',
    statsHoursTitle: 'statsHours', statsPlayLabel: 'statsPlayTop',
  })) $(id).textContent = T[clave];
}
