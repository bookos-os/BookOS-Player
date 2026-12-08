'use strict';

function traducirMovil() {
  for (const [id, clave] of Object.entries({
    mobileLinkLabel: 'mobileLink', mobileLinkHelp: 'mobileLinkHelp', mobileLinkBtn: 'mobileLinkBtn',
    mobileLinkTitle: 'mobileLinkBtn', mobileLinkSteps: 'mobileLinkSteps', mobileLinkRenew: 'mobileLinkRenew',
    mobileLinkClose: 'mobileLinkClose',
  })) $(id).textContent = T[clave];
  $('mobileLinkQr').setAttribute('aria-label', T.mobileLinkQr);
}

function pintarVinculo(info) {
  // El SVG lo genera el crate qrcode a partir de un texto nuestro: no lleva
  // nada que venga de fuera.
  $('mobileLinkQr').innerHTML = info.qr;
  $('mobileLinkCode').textContent = info.codigo;
  $('mobileLinkAddress').textContent = info.direccion
    ? T.mobileLinkAddress(info.direccion, info.puerto)
    : T.mobileLinkNoNetwork;
  $('mobileLinkError').hidden = !info.error;
  $('mobileLinkError').textContent = info.error ? T.mobileLinkError : '';
}

$('mobileLinkBtn').addEventListener('click', async () => {
  try {
    pintarVinculo(await invoke('vinculo_movil'));
    $('mobileLink').showModal();
  } catch (error) {
    console.warn('No se pudo preparar el vínculo con el móvil', error);
    mostrarAvisoCtx(T.mobileLinkError);
  }
});

$('mobileLinkRenew').addEventListener('click', async () => {
  try {
    pintarVinculo(await invoke('renovar_vinculo_movil'));
    $('mobileLinkAddress').textContent = T.mobileLinkRenewed;
  } catch (error) {
    console.warn('No se pudo renovar el código del móvil', error);
  }
});
