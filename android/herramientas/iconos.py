#!/usr/bin/env python3
"""Convierte los iconos de BookOS en VectorDrawable.

Muchos usan <mask>, que VectorDrawable no tiene, así que no se traducen
elemento a elemento: se renderiza cada SVG con rsvg-convert y se calca el
contorno del alfa. Uso: python3 herramientas/iconos.py <carpeta svg>
"""
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image

# 32 px por unidad de la rejilla de 24: con la tolerancia de abajo el error
# queda en 0,011 unidades, medio píxel incluso a 200 dp.
LADO = 768
TOLERANCIA = 0.35

# Lo que no está aquí (repetir una, quitar de lista, tendencia) conserva su
# dibujo anterior: el juego no tiene equivalente que diga lo mismo.
ICONOS = {
    "add": "mas", "album": "musica-circulo", "album_relleno": "musica-circulo",
    "arrow_back": "flecha-izquierda", "bar_chart": "grafico-barras", "bedtime": "dormir",
    "check": "comprobar", "chevron_right": "chevron-derecha", "close": "cerrar",
    "cloud_download": "nube-bajar", "computer": "portatil", "content_copy": "copiar",
    "dark_mode": "luna", "delete": "papelera", "download": "descargar", "drag_handle": "menu",
    "edit": "editar", "equalizer": "ecualizador", "error": "aviso-circulo",
    "favorite": "corazon-contorno", "favorite_relleno": "corazon", "folder": "carpeta",
    "fullscreen": "expandir", "headphones": "auriculares", "home": "inicio",
    "home_relleno": "inicio", "info": "informacion", "keyboard_arrow_down": "chevron-abajo",
    "library_music": "biblioteca", "library_music_relleno": "biblioteca",
    "lyrics": "mensaje-texto", "more_horiz": "mas-opciones", "more_vert": "mas-opciones-vertical",
    "music_note": "musica", "new_releases": "destellos", "open_in_new": "abrir-externo",
    "palette": "paleta", "pause_relleno": "pausa", "person": "usuario",
    "person_relleno": "usuario", "play_arrow": "reproducir", "play_arrow_relleno": "reproducir",
    "playlist_add": "lista-mas", "push_pin": "fijar", "qr_code_scanner": "codigo-qr",
    "queue_music": "lista", "queue_play_next": "lista-cola", "refresh": "actualizar",
    "repeat": "repetir", "schedule": "reloj", "search": "buscar", "settings": "engranaje",
    "share": "compartir", "shuffle": "aleatorio", "skip_next_relleno": "siguiente",
    "skip_previous_relleno": "anterior", "system_update": "descargar-circulo",
    "timer": "temporizador", "tune": "ajustes-horizontal", "upload": "subir",
    "videocam": "video", "volume_down": "volumen--bajo", "volume_up": "volumen--alto",
}


def contornos(a, nivel):
    """Marching squares con interpolación: devuelve los bucles cerrados."""
    a = np.pad(a, 1)
    dentro = a >= nivel
    casos = (dentro[:-1, :-1] * 8 + dentro[:-1, 1:] * 4 + dentro[1:, 1:] * 2 + dentro[1:, :-1]).astype(int)
    # Aristas de cada celda (arriba, derecha, abajo, izquierda), con el interior a un lado fijo.
    tabla = {1: ["LB"], 2: ["BR"], 3: ["LR"], 4: ["RT"], 5: ["LT", "RB"], 6: ["BT"], 7: ["LT"],
             8: ["TL"], 9: ["TB"], 10: ["TR", "BL"], 11: ["TR"], 12: ["RL"], 13: ["RB"], 14: ["BL"]}
    siguiente = {}
    for y, x in zip(*np.nonzero((casos > 0) & (casos < 15))):
        arista = {"T": ("h", y, x), "B": ("h", y + 1, x), "L": ("v", y, x), "R": ("v", y, x + 1)}
        for de, hasta in tabla[casos[y, x]]:
            siguiente[arista[de]] = arista[hasta]

    def punto(clave):
        tipo, y, x = clave
        y2, x2 = (y, x + 1) if tipo == "h" else (y + 1, x)
        t = (nivel - a[y, x]) / (a[y2, x2] - a[y, x])
        # -0.5: centro del píxel a coordenada continua, descontado el relleno.
        return (x + t * (x2 - x) - 0.5, y + t * (y2 - y) - 0.5)

    while siguiente:
        inicio, clave = next(iter(siguiente.items()))
        bucle = [punto(inicio)]
        del siguiente[inicio]
        while clave != inicio:
            bucle.append(punto(clave))
            clave = siguiente.pop(clave)
        yield np.array(bucle)


def simplificar(p):
    """Douglas-Peucker sobre un bucle, partido por el punto más lejano al primero."""
    lejos = int(np.argmax(((p - p[0]) ** 2).sum(1)))
    cerrado = np.vstack([p, p[:1]])
    queda = {0, lejos, len(p)}
    pila = [(0, lejos), (lejos, len(p))]
    while pila:
        i, j = pila.pop()
        if j - i < 2:
            continue
        a, d = cerrado[i], cerrado[j] - cerrado[i]
        v = cerrado[i + 1:j] - a
        dist = np.abs(d[0] * v[:, 1] - d[1] * v[:, 0]) / (np.hypot(*d) or 1)
        k = int(np.argmax(dist))
        if dist[k] > TOLERANCIA:
            queda.add(i + 1 + k)
            pila += [(i, i + 1 + k), (i + 1 + k, j)]
    return cerrado[sorted(queda - {len(p)})]


def trazado(alfa, nivel):
    partes = []
    for bucle in contornos(alfa, nivel):
        puntos = simplificar(bucle) * 24 / LADO
        if len(puntos) < 3:
            continue
        partes.append("M" + "L".join(f"{x:.2f},{y:.2f}" for x, y in puntos) + "Z")
    return "".join(partes)


def convertir(svg):
    png = subprocess.run(["rsvg-convert", "-w", str(LADO), "-h", str(LADO), svg],
                         capture_output=True, check=True).stdout
    import io
    alfa = np.asarray(Image.open(io.BytesIO(png)).convert("RGBA"))[:, :, 3] / 255
    capas = []
    # Algunos llevan una segunda capa al 50 % («hay algo detrás»): va aparte.
    medio = ((alfa > 0.4) & (alfa < 0.6)).sum() > alfa.size * 0.005
    if medio:
        capas.append((0.5, trazado(alfa, 0.25)))
        capas.append((1.0, trazado(alfa, 0.75)))
    else:
        capas.append((1.0, trazado(alfa, 0.5)))
    xml = ['<?xml version="1.0" encoding="utf-8"?>',
           f"<!-- Generado por herramientas/iconos.py desde {Path(svg).name.replace("--", "-")}: no editar a mano. -->",
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    android:width="24dp" android:height="24dp"',
           '    android:viewportWidth="24" android:viewportHeight="24">']
    for opacidad, d in capas:
        extra = f' android:fillAlpha="{opacidad}"' if opacidad < 1 else ""
        xml.append(f'  <path android:fillColor="@android:color/white" android:fillType="evenOdd"{extra}\n'
                   f'      android:pathData="{d}"/>')
    return "\n".join(xml + ["</vector>", ""])


if __name__ == "__main__":
    origen = Path(sys.argv[1])
    destino = Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
    for nombre, icono in ICONOS.items():
        (destino / f"ic_{nombre}.xml").write_text(convertir(str(origen / f"{icono}.svg")))
    print(len(ICONOS), "iconos")
