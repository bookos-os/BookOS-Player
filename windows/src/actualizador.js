'use strict';

let actualizacionDisponible = null;
let actualizando = false;
let comprobandoActualizacion = false;
let versionInstalada = '';
let versionOmitida = null;
// Lo que pinta la cabecera de Ajustes. La comprobación silenciosa del arranque
// no cuenta como error visible: un fallo de red al abrir no merece un aviso rojo.
let errorComprobacion = false;
let ultimaComprobacion = null;

function traducirActualizador() {
  $('settingsUpdatesLabel').textContent = T.updates;
  $('settingsUpdatesHelp').textContent = T.updatesHelp;
  $('updateVersionLabel').textContent = T.updateInstalledVersion;
  $('checkUpdatesBtn').textContent = T.updateCheckBtn;
  $('autoCheckUpdatesLabel').textContent = T.updateAutoCheck;
  $('autoCheckUpdatesHelp').textContent = T.updateAutoCheckHelp;
  $('updateDialogTitle').textContent = T.updateAvailable;
  $('updateLaterBtn').textContent = T.updateLater;
  $('updateInstallBtn').textContent = actualizando ? T.updateInstallBtn : ($('updateError').hidden ? T.updateInstallBtn : T.youtubeRetry);
  $('settingsInstallUpdateBtn').textContent = T.updateInstallBtn;
  pintarEstadoActualizacion();
}

function estadoActualizador() {
  if (actualizando) return 'instalando';
  if (comprobandoActualizacion) return 'comprobando';
  if (actualizacionDisponible) return 'disponible';
  if (errorComprobacion) return 'error';
  return ultimaComprobacion ? 'al-dia' : 'reposo';
}

function pintarEstadoActualizacion() {
  const pill = $('updateIndicatorBtn');
  const instalarBtn = $('settingsInstallUpdateBtn');
  const estado = estadoActualizador();
  $('updateHero').dataset.estado = estado;

  const titulares = {
    reposo: T.updateInstalledVersion,
    comprobando: T.updateChecking,
    'al-dia': T.updateUpToDate,
    disponible: actualizacionDisponible && T.updateAvailableTitle(actualizacionDisponible.version),
    error: T.updateCheckError,
    instalando: T.updateDownloading,
  };
  $('updateVersionLabel').textContent = titulares[estado];
  const hora = ultimaComprobacion?.toLocaleTimeString(LANG, { hour: '2-digit', minute: '2-digit' });
  $('updateVersionValue').textContent = [
    versionInstalada && `BookOS Player v${versionInstalada}`,
    hora && T.updateLastCheck(hora),
  ].filter(Boolean).join(' · ') || '—';

  if (actualizacionDisponible) {
    pill.hidden = false;
    if (!actualizando) {
      $('updateIndicatorLabel').textContent = T.updatePill(actualizacionDisponible.version);
    }
    instalarBtn.hidden = false;
    instalarBtn.disabled = actualizando;
  } else {
    pill.hidden = true;
    instalarBtn.hidden = true;
  }
  // Con una versión esperando, instalar es la única acción: volver a buscar
  // al lado competía con ella. Sin versión, buscar es la principal.
  $('checkUpdatesBtn').hidden = Boolean(actualizacionDisponible);
  $('checkUpdatesBtn').classList.add('accent');
  $('checkUpdatesBtn').disabled = comprobandoActualizacion || actualizando;
}

function abrirDialogoActualizacion() {
  if (!actualizacionDisponible) return;
  const { version, actual, notas } = actualizacionDisponible;
  $('updateVersionBadge').textContent = `v${actual || versionInstalada} → v${version}`;
  $('updateDialogSub').textContent = T.updateAvailableSub(version);

  const cajaNotas = $('updateNotes');
  pintarNotas(cajaNotas, notas || '');
  cajaNotas.hidden = !cajaNotas.childElementCount;

  const avisoDescargas = $('updateDownloadsWarn');
  const activas = typeof descargasYoutube !== 'undefined' ? descargasYoutube.size : 0;
  avisoDescargas.textContent = activas ? T.updateDownloadsWarn(activas) : '';
  avisoDescargas.hidden = !activas;

  if (!actualizando) {
    $('updateProgressWrap').hidden = true;
    $('updateError').hidden = true;
    $('updateError').textContent = '';
    $('updateInstallBtn').disabled = false;
    $('updateInstallBtn').textContent = T.updateInstallBtn;
    $('updateLaterBtn').disabled = false;
  }
  const dialogo = $('updateDialog');
  if (!dialogo.open) dialogo.showModal();
}

// Las notas de la versión son el texto de latest.json (el mismo que la
// descripción de la release en GitHub), así que se escriben en Markdown:
// títulos, listas, negrita, cursiva, código, citas y separadores. Solo ese
// subconjunto, construido con nodos y nunca con innerHTML: el texto viene
// de la red. Los enlaces se quedan en su texto porque abrirlos navegaría la
// propia ventana de la app.
//
// Las notas antiguas eran una novedad por línea sin marcas; si no hay
// ninguna marca de bloque se pintan como lista, que es como se escribieron.
function pintarNotas(caja, texto) {
  const lineas = texto.replace(/\r/g, '').split('\n');
  const hayBloques = lineas.some(linea => /^\s*(#{1,3}\s|[-*•]\s|\d+[.)]\s|>|---+\s*$)/.test(linea));
  const fuente = hayBloques ? lineas : lineas.filter(l => l.trim()).map(l => `- ${l.trim()}`);
  const bloques = [];
  let parrafo = [];
  let lista = null;
  const cerrar = () => {
    if (parrafo.length) bloques.push(conTexto('p', parrafo.join(' ')));
    parrafo = [];
    lista = null;
  };
  for (const cruda of fuente) {
    const linea = cruda.trim();
    let m;
    if (!linea) { cerrar(); continue; }
    if ((m = linea.match(/^(#{1,3})\s+(.*)$/))) { cerrar(); bloques.push(conTexto(`h${m[1].length + 2}`, m[2])); continue; }
    if (/^---+$/.test(linea)) { cerrar(); bloques.push(document.createElement('hr')); continue; }
    if ((m = linea.match(/^>\s?(.*)$/))) { cerrar(); bloques.push(conTexto('blockquote', m[1])); continue; }
    const vineta = linea.match(/^[-*•]\s+(.*)$/);
    const numero = linea.match(/^\d+[.)]\s+(.*)$/);
    if (vineta || numero) {
      if (parrafo.length) { bloques.push(conTexto('p', parrafo.join(' '))); parrafo = []; }
      const tipo = vineta ? 'ul' : 'ol';
      if (!lista || lista.tagName.toLowerCase() !== tipo) { lista = document.createElement(tipo); bloques.push(lista); }
      lista.append(conTexto('li', (vineta || numero)[1]));
      continue;
    }
    lista = null;
    parrafo.push(linea);
  }
  cerrar();
  if (bloques.length && !/^H[345]$/.test(bloques[0].tagName)) bloques.unshift(conTexto('h4', T.updateNotesTitle));
  caja.replaceChildren(...bloques);
}

function conTexto(etiqueta, texto) {
  const nodo = document.createElement(etiqueta);
  // **negrita**, *cursiva* o _cursiva_, `código` y [texto](url) → texto.
  for (const trozo of texto.split(/(\*\*[^*]+\*\*|`[^`]+`|\*[^*\s][^*]*\*|_[^_\s][^_]*_|\[[^\]]+\]\([^)]*\))/)) {
    if (!trozo) continue;
    let m;
    if ((m = trozo.match(/^\*\*(.+)\*\*$/))) nodo.append(Object.assign(document.createElement('strong'), { textContent: m[1] }));
    else if ((m = trozo.match(/^`(.+)`$/))) nodo.append(Object.assign(document.createElement('code'), { textContent: m[1] }));
    else if ((m = trozo.match(/^[*_](.+)[*_]$/))) nodo.append(Object.assign(document.createElement('em'), { textContent: m[1] }));
    else if ((m = trozo.match(/^\[(.+)\]\(.*\)$/))) nodo.append(m[1]);
    else nodo.append(trozo);
  }
  return nodo;
}

async function buscarActualizacion({ silencioso = false } = {}) {
  if (comprobandoActualizacion || actualizando) return null;
  comprobandoActualizacion = true;
  errorComprobacion = false;
  pintarEstadoActualizacion();
  try {
    const info = await invoke('buscar_actualizacion');
    actualizacionDisponible = info || null;
    ultimaComprobacion = new Date();
    if (info && silencioso && versionOmitida !== info.version && !document.querySelector('dialog[open]')) {
      abrirDialogoActualizacion();
    }
    return info || null;
  } catch (error) {
    console.warn('No se pudo comprobar si hay actualizaciones', error);
    errorComprobacion = !silencioso;
    return null;
  } finally {
    comprobandoActualizacion = false;
    pintarEstadoActualizacion();
  }
}

function fijarProgresoActualizacion(porcentaje, texto) {
  const barra = $('updateProgressBar');
  const pct = $('updateProgressPct');
  if (porcentaje === null) {
    barra.removeAttribute('aria-valuenow');
    barra.dataset.indeterminate = 'true';
    barra.firstElementChild.style.removeProperty('width');
    pct.textContent = '';
  } else {
    barra.setAttribute('aria-valuenow', porcentaje);
    delete barra.dataset.indeterminate;
    barra.firstElementChild.style.width = `${porcentaje}%`;
    pct.textContent = `${porcentaje} %`;
  }
  $('updateProgressText').textContent = texto;
  invoke('progreso_barra_tareas', { porcentaje: porcentaje ?? 0 }).catch(() => { });
}

async function instalarActualizacion() {
  if (!actualizacionDisponible || actualizando) return;
  actualizando = true;
  $('updateInstallBtn').disabled = true;
  $('updateInstallBtn').textContent = T.updateDownloading;
  $('updateLaterBtn').disabled = true;
  $('updateProgressWrap').hidden = false;
  $('updateError').hidden = true;
  $('updateError').textContent = '';
  fijarProgresoActualizacion(null, T.updatePreparing);
  pintarEstadoActualizacion();

  try {
    guardarPosicion();
    await flushState();

    let ultimoProgreso = '';
    const progreso = new window.__TAURI__.core.Channel(avance => {
      if (!avance) return;
      if (avance.fase === 'preparando') {
        fijarProgresoActualizacion(null, T.updatePreparing);
      } else if (avance.fase === 'descargando') {
        const pct = avance.total ? Math.min(100, Math.floor((avance.bytes / avance.total) * 100)) : null;
        const detalle = avance.total
          ? `${T.updateDownloading} · ${pct} % (${formatearEspacio(avance.bytes)} / ${formatearEspacio(avance.total)})`
          : `${T.updateDownloading} (${formatearEspacio(avance.bytes)})`;
        fijarProgresoActualizacion(pct, detalle);
        const etiqueta = pct !== null ? T.updatePillProgress(pct) : T.updateDownloading;
        if (etiqueta !== ultimoProgreso) {
          ultimoProgreso = etiqueta;
          $('updateIndicatorLabel').textContent = etiqueta;
        }
      } else if (avance.fase === 'instalando') {
        if (typeof audio !== 'undefined' && !audio.paused) audio.pause();
        fijarProgresoActualizacion(100, T.updateInstalling);
        $('updateIndicatorLabel').textContent = T.updateInstalling;
      }
    });

    await invoke('instalar_actualizacion', { progreso });
  } catch (error) {
    console.warn('No se pudo instalar la actualización', error);
    actualizando = false;
    invoke('progreso_barra_tareas', { porcentaje: null }).catch(() => { });
    $('updateProgressWrap').hidden = true;
    $('updateError').textContent = T.updateInstallError;
    $('updateError').hidden = false;
    $('updateInstallBtn').disabled = false;
    $('updateInstallBtn').textContent = T.youtubeRetry;
    $('updateLaterBtn').disabled = false;
    pintarEstadoActualizacion();
  }
}

$('updateIndicatorBtn').addEventListener('click', abrirDialogoActualizacion);
$('settingsInstallUpdateBtn').addEventListener('click', abrirDialogoActualizacion);
$('checkUpdatesBtn').addEventListener('click', () => buscarActualizacion({ silencioso: false }));
$('updateInstallBtn').addEventListener('click', instalarActualizacion);
$('updateLaterBtn').addEventListener('click', () => {
  if (actualizando) return;
  if (actualizacionDisponible) versionOmitida = actualizacionDisponible.version;
  $('updateDialog').close();
});
$('updateDialog').addEventListener('cancel', evento => {
  if (actualizando) {
    evento.preventDefault();
    return;
  }
  if (actualizacionDisponible) versionOmitida = actualizacionDisponible.version;
});
$('autoCheckUpdatesToggle').addEventListener('change', evento => {
  state.auto_check_updates = evento.target.checked;
  saveState();
});

async function iniciarActualizador() {
  $('autoCheckUpdatesToggle').checked = state.auto_check_updates !== false;
  versionInstalada = await invoke('version_app').catch(() => '');
  pintarEstadoActualizacion();
  setTimeout(() => {
    if (state.auto_check_updates !== false && navigator.onLine) {
      buscarActualizacion({ silencioso: true });
    }
  }, 2500);
}
