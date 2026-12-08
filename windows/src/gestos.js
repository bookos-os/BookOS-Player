// WebKitGTK entrega el deslizamiento de dos dedos como eventos wheel.
const RECORRIDO = 240;
const UMBRAL_ATRAS = .45;
const FIN_SIN_EVENTOS = 160;
const contenido = $('mainContent');
const tarjetaAtras = document.createElement('div');
tarjetaAtras.className = 'back-card';
tarjetaAtras.hidden = true;
tarjetaAtras.setAttribute('aria-hidden', 'true');
tarjetaAtras.innerHTML = '<svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d="M15.5303 4.21967C15.8232 4.51256 15.8232 4.98744 15.5303 5.28033L8.81066 12L15.5303 18.7197C15.8232 19.0126 15.8232 19.4874 15.5303 19.7803C15.2374 20.0732 14.7626 20.0732 14.4697 19.7803L7.21967 12.5303C6.92678 12.2374 6.92678 11.7626 7.21967 11.4697L14.4697 4.21967C14.7626 3.92678 15.2374 3.92678 15.5303 4.21967Z"/></svg><span></span>';
const tituloAtras = tarjetaAtras.querySelector('span');
contenido.append(tarjetaAtras);

let eje = 'libre';
let acumX = 0;
let acumY = 0;
let progreso = 0;
let velocidad = 0;
let ultimaMuestra = 0;
let temporizadorFin = 0;
let fotograma = 0;
let vistaGesto = null;

function vuelveDeCategoria() {
  return currentView === 'settings' && categoriaAjustes && !ajustesAnchos.matches;
}

function destinoGesto() {
  return pilaNavegacion.findLast(destino => destino.tipo !== 'lista' || state.playlists.some(lista => lista.id === destino.id));
}

function listaParaGesto() {
  return (destinoGesto() || vuelveDeCategoria()) && !document.querySelector('dialog[open], [popover]:popover-open')
    && !$('ctx').classList.contains('active')
    && !$('modalBack').classList.contains('active')
    && !$('immersive').classList.contains('active');
}

function volverPorGesto() {
  if (!listaParaGesto()) return;
  if (vuelveDeCategoria()) mostrarCategoriaAjustes(null);
  else volverAtras();
}

function pintarGesto() {
  fotograma = 0;
  const p = Math.min(1, progreso);
  tarjetaAtras.style.transform = reducedMotion() ? 'translateY(-50%)'
    : `translate(${(1 - p) * -70}px, -50%) scale(${.94 + p * .06})`;
  tarjetaAtras.style.opacity = Math.min(1, p * 3);
  tarjetaAtras.dataset.ready = String(progreso >= UMBRAL_ATRAS);
  if (!reducedMotion()) vistaGesto.style.transform = `translateX(${p * 36}px)`;
}

function limpiarGesto() {
  cancelAnimationFrame(fotograma);
  fotograma = 0;
  tarjetaAtras.hidden = true;
  tarjetaAtras.style.transform = '';
  tarjetaAtras.style.opacity = '';
  vistaGesto?.style.removeProperty('transform');
  vistaGesto = null;
}

function reiniciarGesto() {
  eje = 'libre';
  acumX = acumY = progreso = velocidad = ultimaMuestra = 0;
}

function esperarReposo() {
  clearTimeout(temporizadorFin);
  temporizadorFin = setTimeout(() => {
    if (eje === 'inercia') reiniciarGesto();
  }, FIN_SIN_EVENTOS);
}

async function terminarTramo() {
  // Los eventos 0,0 y la inercia pueden llegar durante la animación. Solo
  // el tramo horizontal que inició la vuelta puede consumir el historial.
  if (eje !== 'horizontal') return;
  clearTimeout(temporizadorFin);
  cancelAnimationFrame(fotograma);
  pintarGesto();
  eje = 'terminando';
  const completa = progreso >= UMBRAL_ATRAS || (progreso >= .2 && velocidad > .65);
  const vista = vistaGesto;
  if (!reducedMotion()) {
    const duracion = completa ? 180 : 160;
    tarjetaAtras.animate([
      { transform: tarjetaAtras.style.transform, opacity: tarjetaAtras.style.opacity },
      { transform: `translate(${completa ? 12 : -70}px, -50%) scale(${completa ? 1.03 : .94})`, opacity: 0 },
    ], { duration: duracion, easing: 'cubic-bezier(.2,0,0,1)' });
    vista.animate([{ transform: vista.style.transform }, { transform: 'translateX(0)' }], {
      duration: duracion, easing: 'cubic-bezier(.2,0,0,1)',
    });
    await new Promise(resolver => setTimeout(resolver, duracion));
  }
  limpiarGesto();
  if (completa && vista === contenido.querySelector('.view.active')) volverPorGesto();
  eje = 'inercia';
  esperarReposo();
}

function hayScrollHorizontal(elemento, delta) {
  for (let nodo = elemento; nodo && nodo !== contenido; nodo = nodo.parentElement) {
    if (nodo.scrollWidth <= nodo.clientWidth || !['auto', 'scroll'].includes(getComputedStyle(nodo).overflowX)) continue;
    if (delta < 0 ? nodo.scrollLeft > 0 : nodo.scrollLeft + nodo.clientWidth < nodo.scrollWidth - 1) return true;
  }
  return false;
}

contenido.addEventListener('wheel', evento => {
  if (evento.ctrlKey || evento.shiftKey) return;
  const escala = evento.deltaMode === 1 ? 16 : evento.deltaMode === 2 ? contenido.clientWidth : 1;
  const dx = evento.deltaX * escala;
  const dy = evento.deltaY * escala;
  if (eje === 'terminando' || eje === 'inercia') {
    // Una rueda vertical nueva sigue funcionando; la cola horizontal del
    // mismo deslizamiento se descarta hasta que haya 160 ms de silencio.
    if (eje === 'inercia' && Math.abs(dy) > Math.abs(dx) * 2) reiniciarGesto();
    else {
      if (dx) evento.preventDefault();
      if (eje === 'inercia') esperarReposo();
      return;
    }
  }
  clearTimeout(temporizadorFin);
  if (!dx && !dy) {
    if (eje === 'horizontal') terminarTramo();
    else reiniciarGesto();
    return;
  }
  temporizadorFin = setTimeout(() => {
    if (eje === 'horizontal') terminarTramo();
    else reiniciarGesto();
  }, FIN_SIN_EVENTOS);
  const ahora = performance.now();
  const yaHorizontal = eje === 'horizontal';
  if (eje === 'libre') {
    acumX += dx;
    acumY += dy;
    if (Math.abs(acumY) >= 10 && Math.abs(acumY) >= Math.abs(acumX)) { eje = 'vertical'; return; }
    if (Math.abs(acumX) < 14 || Math.abs(acumX) < Math.abs(acumY) * 1.5) return;
    if (acumX >= 0 || !listaParaGesto() || evento.target.closest('input, select, textarea, [contenteditable]')
        || hayScrollHorizontal(evento.target, dx)) { eje = 'vertical'; return; }
    eje = 'horizontal';
    vistaGesto = contenido.querySelector('.view.active');
    tituloAtras.textContent = vuelveDeCategoria() ? T.settings : nombreUbicacion(destinoGesto());
    tarjetaAtras.hidden = false;
  }
  if (eje !== 'horizontal') return;
  evento.preventDefault();
  if (yaHorizontal) acumX += dx;
  velocidad = velocidad * .6 + (-dx / Math.max(8, ultimaMuestra ? ahora - ultimaMuestra : 16)) * .4;
  ultimaMuestra = ahora;
  progreso = Math.max(0, -acumX / RECORRIDO);
  if (!fotograma) fotograma = requestAnimationFrame(pintarGesto);
}, { passive: false });

document.addEventListener('keydown', evento => {
  if (evento.defaultPrevented || !evento.altKey || evento.key !== 'ArrowLeft' || !listaParaGesto()) return;
  evento.preventDefault();
  volverPorGesto();
});
document.addEventListener('mouseup', evento => {
  if (evento.button !== 3 || !listaParaGesto()) return;
  evento.preventDefault();
  volverPorGesto();
});
document.addEventListener('auxclick', evento => {
  if (evento.button === 3) evento.preventDefault();
});
