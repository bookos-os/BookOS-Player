'use strict';

// ── Temporizador de apagado ────────────────────────────────────────────────
// Para la música pasado un tiempo o al terminar la canción. No se guarda en
// el estado: un temporizador que sobreviviera a cerrar la app pararía la
// música a destiempo la próxima vez.

Object.assign(TRADUCCIONES.es, {
  sleepTimer: 'Temporizador', sleepOff: 'Desactivar temporizador', sleepEndOfTrack: 'Al terminar la canción',
  sleepMinutes: n => n === 60 ? '1 hora' : `${n} minutos`,
  sleepLeft: n => `${n} min`, sleepTrack: 'Esta canción',
  sleepSet: texto => `La música se parará: ${texto.toLowerCase()}`, sleepCancelled: 'Temporizador desactivado',
});
Object.assign(TRADUCCIONES.en, {
  sleepTimer: 'Sleep timer', sleepOff: 'Turn off timer', sleepEndOfTrack: 'End of song',
  sleepMinutes: n => n === 60 ? '1 hour' : `${n} minutes`,
  sleepLeft: n => `${n} min`, sleepTrack: 'This song',
  sleepSet: texto => `Music will stop: ${texto.toLowerCase()}`, sleepCancelled: 'Sleep timer off',
});

const MINUTOS_TEMPORIZADOR = [15, 30, 45, 60, 90];
// El último medio minuto baja el volumen poco a poco: un corte en seco
// despierta justo a quien se estaba durmiendo.
const FUNDIDO_TEMPORIZADOR = 30_000;

// null | { tipo: 'minutos', fin } | { tipo: 'pista' }
let temporizador = null;
let avisoTemporizador;
let fundidoTemporizador;
let fundiendoTemporizador = false;

const menuTemporizador = document.createElement('div');
menuTemporizador.id = 'sleepMenu';
menuTemporizador.className = 'toolbar-menu';
menuTemporizador.popover = 'auto';
menuTemporizador.setAttribute('role', 'group');
app.appendChild(menuTemporizador);

function pintarMenuTemporizador() {
  const opciones = [
    ...MINUTOS_TEMPORIZADOR.map(minutos => [T.sleepMinutes(minutos), () => activarTemporizador({ tipo: 'minutos', fin: Date.now() + minutos * 60_000 })]),
    [T.sleepEndOfTrack, () => activarTemporizador({ tipo: 'pista' })],
  ];
  if (temporizador) opciones.push([T.sleepOff, () => desactivarTemporizador(true)]);
  menuTemporizador.setAttribute('aria-label', T.sleepTimer);
  menuTemporizador.replaceChildren(...opciones.map(([texto, accion]) => {
    const boton = document.createElement('button');
    boton.type = 'button';
    boton.className = 'btn-action';
    boton.textContent = texto;
    boton.addEventListener('click', () => {
      menuTemporizador.hidePopover();
      accion();
      if (temporizador) mostrarAvisoCtx(T.sleepSet(texto));
    });
    return boton;
  }));
}

function pintarBotonTemporizador() {
  const boton = $('sleepBtn');
  const restante = temporizador?.tipo === 'minutos' ? Math.max(1, Math.ceil((temporizador.fin - Date.now()) / 60_000)) : 0;
  const etiqueta = !temporizador ? '' : temporizador.tipo === 'pista' ? T.sleepTrack : T.sleepLeft(restante);
  boton.classList.toggle('active', !!temporizador);
  $('sleepLabel').textContent = etiqueta;
  boton.title = etiqueta ? `${T.sleepTimer}: ${etiqueta}` : T.sleepTimer;
  boton.setAttribute('aria-label', boton.title);
}

function activarTemporizador(nuevo) {
  desactivarTemporizador(false);
  temporizador = nuevo;
  if (nuevo.tipo === 'minutos') {
    fundidoTemporizador = setTimeout(fundirYParar, Math.max(0, nuevo.fin - Date.now() - FUNDIDO_TEMPORIZADOR));
    // La etiqueta cuenta minutos: refrescarla cada segundo no cambiaría nada.
    avisoTemporizador = setInterval(pintarBotonTemporizador, 15_000);
  }
  pintarBotonTemporizador();
}

function desactivarTemporizador(avisar) {
  clearTimeout(fundidoTemporizador);
  clearInterval(avisoTemporizador);
  if (fundiendoTemporizador) {
    fundiendoTemporizador = false;
    cancelRamp(audio);
    setLevel(audio, playbackLevel(state.queue[state.current_index]));
  }
  temporizador = null;
  pintarBotonTemporizador();
  if (avisar) mostrarAvisoCtx(T.sleepCancelled);
}

function fundirYParar() {
  if (audio.paused) { pararPorTemporizador(); return; }
  fundiendoTemporizador = true;
  rampVolume(audio, audio.volume, 0, Math.max(0, temporizador.fin - Date.now()));
  fundidoTemporizador = setTimeout(pararPorTemporizador, Math.max(0, temporizador.fin - Date.now()));
}

function pararPorTemporizador() {
  fundiendoTemporizador = false;
  cancelRamp(audio);
  audio.pause();
  // El nivel vuelve a su sitio ya en pausa: al darle a reproducir por la
  // mañana no tiene que sonar en silencio.
  setLevel(audio, playbackLevel(state.queue[state.current_index]));
  desactivarTemporizador(false);
}

// La llama el 'ended' de la pista actual antes de pasar a la siguiente.
function pararAlTerminarPista() {
  if (temporizador?.tipo !== 'pista') return false;
  pararPorTemporizador();
  return true;
}

// Con «al terminar la canción» no se funde con la siguiente: el crossfade
// empezaría a sonar la próxima justo cuando hay que parar.
const temporizadorBloqueaFundido = () => temporizador?.tipo === 'pista';

$('sleepBtn').addEventListener('click', () => {
  if (menuTemporizador.matches(':popover-open')) { menuTemporizador.hidePopover(); return; }
  pintarMenuTemporizador();
  const inmersivo = $('immersive');
  (inmersivo.classList.contains('active') ? inmersivo : app).appendChild(menuTemporizador);
  menuTemporizador.showPopover();
  const caja = $('sleepBtn').getBoundingClientRect();
  menuTemporizador.style.left = Math.max(8, Math.min(caja.right - menuTemporizador.offsetWidth, innerWidth - menuTemporizador.offsetWidth - 8)) + 'px';
  menuTemporizador.style.top = Math.max(8, Math.min(caja.bottom + 6, innerHeight - menuTemporizador.offsetHeight - 8)) + 'px';
  menuTemporizador.querySelector('button')?.focus();
});
menuTemporizador.addEventListener('toggle', () => {
  $('sleepBtn').setAttribute('aria-expanded', String(menuTemporizador.matches(':popover-open')));
});
menuTemporizador.addEventListener('keydown', evento => {
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(evento.key)) return;
  evento.preventDefault();
  const botones = [...menuTemporizador.querySelectorAll('button')];
  const indice = botones.indexOf(document.activeElement);
  const siguiente = evento.key === 'Home' ? 0 : evento.key === 'End' ? botones.length - 1
    : (indice + (evento.key === 'ArrowDown' ? 1 : -1) + botones.length) % botones.length;
  botones[siguiente].focus();
});

function traducirTemporizador() {
  pintarBotonTemporizador();
}
