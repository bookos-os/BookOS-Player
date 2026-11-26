'use strict';

function portadaPista(pista) {
  return pista.cover || pista.artwork || '';
}

function portadaLista(lista) {
  return lista.cover || lista.youtube?.artwork || lista.youtube?.entries?.find(pista => pista.artwork)?.artwork || '';
}

function marcarExplicita(fila, pista) {
  if (!pista.explicit) return;
  const marca = document.createElement('span');
  marca.className = 'tr-explicit';
  marca.title = T.explicit;
  marca.setAttribute('role', 'img');
  marca.setAttribute('aria-label', T.explicit);
  marca.appendChild($('explicitoIcon').content.cloneNode(true));
  // Dentro del texto del título (ver ponerTitulo en main.js).
  (fila.querySelector('.tr-track-name') ?? fila.querySelector('.tr-title')).prepend(marca);
}

function marcarTipoYoutube(fila, pista) {
  if (!pista.tipo_youtube) return;
  const video = pista.tipo_youtube === 'video';
  const etiqueta = video ? T.ytVideo : T.ytSong;
  const marca = document.createElement('span');
  marca.className = 'tr-media-type';
  marca.title = etiqueta;
  marca.setAttribute('role', 'img');
  marca.setAttribute('aria-label', etiqueta);
  marca.appendChild($(video ? 'tipoVideoIcon' : 'tipoCancionIcon').content.cloneNode(true));
  fila.querySelector('.tr-title-wrap').appendChild(marca);
}

function mostrarPortada(imagen, sustituto, portada) {
  const pintar = visible => {
    imagen.style.display = visible ? 'block' : 'none';
    sustituto.style.display = visible ? 'none' : 'flex';
  };
  imagen.onerror = () => pintar(false);
  if (portada) imagen.src = portada;
  else imagen.removeAttribute('src');
  pintar(!!portada);
}

let cacheFotosArtistas = new Map();
try {
  cacheFotosArtistas = new Map(JSON.parse(localStorage.getItem('fotos-artistas-youtube') || '[]'));
} catch (error) {
  console.warn('No se pudo recuperar la caché de fotos de artistas', error);
}
const fotosArtistasPendientes = new Map();
const fotosArtistasLocales = new Map();
const colaFotosArtistas = [];
let consultasArtistasActivas = 0;

function consultarFotosArtistas() {
  while (consultasArtistasActivas < 2 && colaFotosArtistas.length) {
    consultasArtistasActivas++;
    colaFotosArtistas.shift()();
  }
}

function fotoArtista(nombre) {
  if (fotosArtistasLocales.has(nombre)) return Promise.resolve(fotosArtistasLocales.get(nombre));
  const cache = cacheFotosArtistas.get(nombre);
  if (fotosArtistasPendientes.has(nombre)) return fotosArtistasPendientes.get(nombre);
  const consulta = new Promise(resolver => {
    colaFotosArtistas.push(async () => {
      try {
        if (!state.online_artist_art) {
          resolver(null);
          return;
        }
        const consultarRed = navigator.onLine && (!cache || !!cache.url || cache.hasta <= Date.now());
        const ruta = await invoke('foto_artista_youtube', {
          nombre, idioma: LANG, consultarRed,
          urlPrevia: cache?.hasta > Date.now() ? cache.url ?? null : null,
        });
        if (ruta) {
          const url = convertFileSrc(ruta);
          fotosArtistasLocales.set(nombre, url);
          resolver(url);
          return;
        }
        resolver(null);
        if (!consultarRed) return;
        cacheFotosArtistas.delete(nombre);
        cacheFotosArtistas.set(nombre, { hasta: Date.now() + 86_400_000 });
        if (cacheFotosArtistas.size > 400) cacheFotosArtistas.delete(cacheFotosArtistas.keys().next().value);
        try {
          localStorage.setItem('fotos-artistas-youtube', JSON.stringify([...cacheFotosArtistas]));
        } catch (error) {
          console.warn('No se pudo guardar la caché de fotos de artistas', error);
        }
      } catch (error) {
        console.warn('No se pudo consultar la foto de un artista', error);
        resolver(null);
      } finally {
        fotosArtistasPendientes.delete(nombre);
        consultasArtistasActivas--;
        consultarFotosArtistas();
      }
    });
  });
  fotosArtistasPendientes.set(nombre, consulta);
  consultarFotosArtistas();
  return consulta;
}

async function pintarFotoArtista(nodo, nombre) {
  if (!state.online_artist_art || nombre === '—') return;
  const url = await fotoArtista(nombre);
  if (!url || !state.online_artist_art || !nodo.isConnected || nodo.dataset.artista !== nombre) return;
  const imagen = new Image();
  imagen.alt = '';
  imagen.onload = () => {
    if (state.online_artist_art && nodo.dataset.artista === nombre) nodo.replaceChildren(imagen);
  };
  imagen.onerror = () => fotosArtistasLocales.delete(nombre);
  imagen.src = url;
}

const observarFotosArtistas = new IntersectionObserver(entradas => {
  for (const entrada of entradas) {
    if (!entrada.isIntersecting) continue;
    observarFotosArtistas.unobserve(entrada.target);
    pintarFotoArtista(entrada.target, entrada.target.dataset.artista);
  }
}, { rootMargin: '120px' });
