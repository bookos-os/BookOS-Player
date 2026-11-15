// Gesto atrás con dos dedos (HIG §14) y sus alternativas de teclado y ratón.
// WebKitGTK entrega el deslizamiento del panel táctil como eventos wheel.
const RECORRIDO = 300;
const DESPLAZAMIENTO_PAGINA = 28;
const FIN_SIN_EVENTOS = 140;
const INERCIA_TRAS_COMPLETAR = 800;
const INERCIA_TRAS_CANCELAR = 450;

const contenido = document.getElementById('mainContent');
const tarjetaAtras = document.createElement('div');
tarjetaAtras.className = 'back-card';
tarjetaAtras.hidden = true;
tarjetaAtras.setAttribute('aria-hidden', 'true');
const tituloAtras = document.createElement('span');
tarjetaAtras.append(tituloAtras);
contenido.append(tarjetaAtras);

// 'libre': aún sin decidir eje · 'vertical': scroll normal todo el tramo ·
// 'horizontal': el gesto es nuestro · 'inercia': se ignora hasta ignorarHasta.
let eje = 'libre';
let acumX = 0;
let acumY = 0;
let progreso = 0;
let ignorarHasta = 0;
let temporizadorFin = 0;
let fotograma = 0;

const resistencia = x => (x < 1 ? x : Math.min(1.06, 1 + Math.log1p(x - 1) * 0.15));

function pintar() {
  fotograma = 0;
  const p = resistencia(progreso);
  tarjetaAtras.style.transform = `translateX(${(p - 1) * 100}%)`;
  const vista = contenido.querySelector('.view.active');
  if (vista) vista.style.transform = `translateX(${Math.min(p, 1) * DESPLAZAMIENTO_PAGINA}px)`;
}

// Se espera con un temporizador y no con `finished`: si la animación se
// cancela o el webview no pinta, la navegación no debe quedarse colgada.
function animar(elemento, desde, hasta, ms, opciones = {}) {
  elemento.animate([{ transform: desde }, { transform: hasta }], {
    duration: ms, easing: 'cubic-bezier(.22, 1, .36, 1)', ...opciones,
  });
  return new Promise(resolver => setTimeout(resolver, ms));
}

function limpiar() {
  tarjetaAtras.hidden = true;
  tarjetaAtras.style.transform = '';
  contenido.querySelector('.view.active')?.style.removeProperty('transform');
  progreso = 0;
}

async function terminarTramo() {
  const completa = eje === 'horizontal' && progreso > 0.5;
  const habia = eje === 'horizontal';
  eje = 'inercia';
  acumX = acumY = 0;
  ignorarHasta = performance.now() + (completa ? INERCIA_TRAS_COMPLETAR : INERCIA_TRAS_CANCELAR);
  if (!habia) { eje = 'libre'; return; }
  const vista = contenido.querySelector('.view.active');
  const desde = `translateX(${(resistencia(progreso) - 1) * 100}%)`;
  if (reducedMotion()) {
    limpiar();
    if (completa) volverAtras();
  } else if (completa) {
    await animar(tarjetaAtras, desde, 'translateX(0)', 320);
    tarjetaAtras.style.transform = 'translateX(0)';
    vista?.style.removeProperty('transform');
    volverAtras();
    tarjetaAtras.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 140 });
    await new Promise(resolver => setTimeout(resolver, 140));
    limpiar();
  } else {
    await animar(tarjetaAtras, desde, 'translateX(-100%)', 220);
    limpiar();
  }
  eje = 'libre';
}

function listaParaGesto() {
  return pilaNavegacion.length > 0 && !document.querySelector('dialog[open]') &&
    !document.getElementById('immersive')?.classList.contains('active');
}

contenido.addEventListener('wheel', evento => {
  if (evento.ctrlKey) return;
  const ahora = performance.now();
  clearTimeout(temporizadorFin);
  // WebKitGTK cierra el gesto con un evento 0,0; si no llega, 140 ms sin eventos.
  if (evento.deltaX === 0 && evento.deltaY === 0) { terminarTramo(); return; }
  temporizadorFin = setTimeout(terminarTramo, FIN_SIN_EVENTOS);
  if (eje === 'inercia') {
    if (ahora < ignorarHasta) return;
    eje = 'libre';
  }
  const yaHorizontal = eje === 'horizontal';
  if (eje === 'libre') {
    acumX += evento.deltaX;
    acumY += evento.deltaY;
    // 8 px verticales antes de armar → es scroll, el tramo entero.
    if (Math.abs(acumY) >= 8 && Math.abs(acumX) < 16) { eje = 'vertical'; return; }
    if (Math.abs(acumX) >= 16 && Math.abs(acumX) >= 2 * Math.abs(acumY)) {
      if (acumX >= 0 || !listaParaGesto()) { eje = 'vertical'; return; }
      eje = 'horizontal';
      tituloAtras.textContent = nombreUbicacion(pilaNavegacion.at(-1));
      tarjetaAtras.hidden = reducedMotion();
    } else return;
  }
  if (eje !== 'horizontal') return;
  evento.preventDefault();
  if (yaHorizontal) acumX += evento.deltaX;
  progreso = Math.max(0, -acumX / RECORRIDO);
  if (!reducedMotion() && !fotograma) fotograma = requestAnimationFrame(pintar);
}, { passive: false });

document.addEventListener('keydown', evento => {
  if (!evento.altKey || evento.key !== 'ArrowLeft') return;
  evento.preventDefault();
  volverAtras();
});
document.addEventListener('mouseup', evento => {
  if (evento.button === 3) volverAtras();
});
