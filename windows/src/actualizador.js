'use strict';

let actualizacionDisponible = null;
let actualizando = false;
let comprobandoActualizacion = false;
let versionInstalada = '';
let versionOmitida = null;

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

function pintarEstadoActualizacion() {
  const pill = $('updateIndicatorBtn');
  const instalarBtn = $('settingsInstallUpdateBtn');
  const estado = $('updateSettingsStatus');
  if (versionInstalada) $('updateVersionValue').textContent = `v${versionInstalada}`;

  if (actualizacionDisponible) {
    pill.hidden = false;
    if (!actualizando) {
      $('updateIndicatorLabel').textContent = T.updatePill(actualizacionDisponible.version);
    }
    instalarBtn.hidden = false;
    instalarBtn.disabled = actualizando;
    if (!comprobandoActualizacion) {
      estado.textContent = T.updateAvailableSub(actualizacionDisponible.version);
    }
  } else {
    pill.hidden = true;
    instalarBtn.hidden = true;
  }
  $('checkUpdatesBtn').disabled = comprobandoActualizacion || actualizando;
}

function abrirDialogoActualizacion() {
  if (!actualizacionDisponible) return;
  const { version, actual, notas } = actualizacionDisponible;
  $('updateVersionBadge').textContent = `v${actual || versionInstalada} → v${version}`;
  $('updateDialogSub').textContent = T.updateAvailableSub(version);

  const cajaNotas = $('updateNotes');
  const textoNotas = (notas || '').trim();
  cajaNotas.textContent = textoNotas;
  cajaNotas.hidden = !textoNotas;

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

async function buscarActualizacion({ silencioso = false } = {}) {
  if (comprobandoActualizacion || actualizando) return null;
  comprobandoActualizacion = true;
  $('updateSettingsStatus').textContent = T.updateChecking;
  pintarEstadoActualizacion();
  try {
    const info = await invoke('buscar_actualizacion');
    actualizacionDisponible = info || null;
    if (info) {
      $('updateSettingsStatus').textContent = T.updateAvailableSub(info.version);
      if (silencioso && versionOmitida !== info.version && !document.querySelector('dialog[open]')) {
        abrirDialogoActualizacion();
      }
    } else {
      $('updateSettingsStatus').textContent = silencioso ? '' : T.updateUpToDate;
    }
    return info || null;
  } catch (error) {
    console.warn('No se pudo comprobar si hay actualizaciones', error);
    $('updateSettingsStatus').textContent = silencioso ? '' : T.updateCheckError;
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
}

async function instalarActualizacion() {
  if (!actualizacionDisponible || actualizando) return;
  actualizando = true;
  $('updateInstallBtn').disabled = true;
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
