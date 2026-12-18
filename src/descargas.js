'use strict';

function traducirDescargas() {
  for (const [id, clave] of Object.entries({
    downloadsNavLabel: 'downloads', downloadsTitle: 'downloads', downloadsSubtitle: 'downloadsSubtitle',
    downloadsClear: 'downloadsClear', openDownloadsBtn: 'downloadsOpen', downloadsActiveTitle: 'downloadsActive',
    downloadsQueuedTitle: 'downloadsQueued', downloadsHistoryTitle: 'downloadsHistory',
    downloadsEmptyTitle: 'downloadsEmpty', downloadsEmptyDetail: 'downloadsEmptyDetail',
  })) $(id).textContent = T[clave];
  pintarTransferenciasYoutube();
}

function crearFilaDescarga(entrada) {
  const fila = document.createElement('article');
  fila.className = 'download-card';
  fila.dataset.downloadId = entrada.id;
  fila.innerHTML = `<div class="download-art">${miniaturaFila(entrada)}</div>
    <div class="download-copy"><h3></h3><p class="download-artist"></p></div>
    <span class="download-state"></span>
    <div class="download-progress" role="progressbar"><span></span></div>
    <p class="download-detail"></p><button class="btn-action download-retry" type="button" hidden></button>
    <button class="btn-action download-cancel" type="button" hidden></button>`;
  fila.querySelector('h3').textContent = entrada.title || entrada.id;
  fila.querySelector('.download-artist').textContent = entrada.artist || '—';
  fila.querySelector('.download-progress').setAttribute('aria-label', entrada.title || entrada.id);
  fila.querySelector('.download-retry').addEventListener('click', () => {
    const trabajo = historialDescargasYoutube.get(entrada.id);
    if (!trabajo) return;
    descargarPistaYoutube(trabajo.entrada, trabajo.cuenta)
      .catch(error => mostrarAvisoCtx(T.youtubeErrors[error] || T.youtubeErrors.descarga));
  });
  fila.querySelector('.download-cancel').addEventListener('click', async () => {
    try {
      if (await descargasYoutube.get(entrada.id)?.cancelar()) mostrarAvisoCtx(T.youtubeCancelledJob);
    } catch (error) {
      mostrarAvisoCtx(T.youtubeErrors[error] || T.youtubeErrors.descarga);
    }
  });
  return fila;
}

function pintarPaginaDescargas() {
  if (currentView !== 'downloads') return;
  const trabajos = [...descargasYoutube.values()];
  const activas = trabajos.filter(trabajo => trabajo.avance.fase !== 'cola');
  const cola = trabajos.filter(trabajo => trabajo.avance.fase === 'cola');
  const historial = [...historialDescargasYoutube.values()].reverse();
  const fallidas = historial.filter(trabajo => trabajo.estado === 'error').length;
  const resumen = T.downloadsSummary(activas.length, cola.length, historial.length - fallidas, fallidas);
  if ($('downloadsSummary').textContent !== resumen) $('downloadsSummary').textContent = resumen;
  $('downloadsSummary').hidden = !trabajos.length && !historial.length;
  $('downloadsEmpty').hidden = !!(trabajos.length || historial.length);
  $('downloadsClear').disabled = !historial.length;
  $('downloadsPause').textContent = descargasYoutubePausadas ? T.youtubeResumeQueue : T.youtubePauseQueue;
  $('downloadsPause').disabled = !trabajos.length && !descargasYoutubePausadas;
  const filas = new Map([...document.querySelectorAll('[data-download-id]')].map(fila => [fila.dataset.downloadId, fila]));
  for (const [nombre, grupo] of [['Active', activas], ['Queued', cola], ['History', historial]]) {
    const contenedor = $('downloads' + nombre);
    $('downloads' + nombre + 'Section').hidden = !grupo.length;
    for (const [indice, trabajo] of grupo.entries()) {
      const { entrada, avance, estado } = trabajo;
      const fila = filas.get(entrada.id) || crearFilaDescarga(entrada);
      filas.delete(entrada.id);
      // Conservar el nodo evita perder el foco de un botón con cada aviso de progreso.
      if (contenedor.children[indice] !== fila) contenedor.insertBefore(fila, contenedor.children[indice] || null);
      fila.dataset.state = estado || avance.fase;
      const porcentaje = estado === 'completada' ? 100 : avance ? porcentajeDescarga(avance) : null;
      fila.querySelector('.download-state').textContent = estado === 'completada' ? T.downloadsDone
        : estado === 'error' ? T.downloadsFailed : textoDescarga(avance);
      const barra = fila.querySelector('.download-progress');
      barra.hidden = !!estado || avance?.fase === 'cola';
      if (porcentaje === null) {
        barra.removeAttribute('aria-valuenow');
        barra.dataset.indeterminate = 'true';
        barra.firstElementChild.style.removeProperty('width');
      } else {
        barra.setAttribute('aria-valuenow', porcentaje);
        barra.setAttribute('aria-valuemin', '0');
        barra.setAttribute('aria-valuemax', '100');
        delete barra.dataset.indeterminate;
        barra.firstElementChild.style.width = porcentaje + '%';
      }
      fila.querySelector('.download-detail').textContent = estado === 'error'
        ? T.youtubeErrors[trabajo.error] || T.youtubeErrors.descarga
        : avance?.total ? `${formatearEspacio(avance.bytes)} / ${formatearEspacio(avance.total)}` : '';
      const reintentar = fila.querySelector('.download-retry');
      reintentar.hidden = estado !== 'error';
      reintentar.textContent = T.youtubeRetry;
      const cancelar = fila.querySelector('.download-cancel');
      cancelar.hidden = !!estado;
      cancelar.textContent = T.youtubeCancelJob;
    }
  }
  for (const fila of filas.values()) fila.remove();
}

$('downloadsPause').addEventListener('click', () => {
  descargasYoutubePausadas = !descargasYoutubePausadas;
  saveState();
  ejecutarDescargasYoutube();
  pintarPaginaDescargas();
});

$('downloadsClear').addEventListener('click', () => {
  historialDescargasYoutube.clear();
  pintarPaginaDescargas();
});
