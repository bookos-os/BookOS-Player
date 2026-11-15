import sys
from pathlib import Path
from urllib.request import urlopen

limite = 5 * 1024 * 1024
with urlopen(sys.argv[1], timeout=8) as respuesta:
    datos = respuesta.read(limite + 1)

destino = Path(sys.argv[2])
if datos.startswith(b"\xff\xd8\xff"):
    extension = "jpg"
elif datos.startswith(b"\x89PNG\r\n\x1a\n"):
    extension = "png"
elif datos.startswith(b"RIFF") and datos[8:12] == b"WEBP":
    extension = "webp"
else:
    sys.exit("La respuesta no contiene una imagen compatible")
if len(datos) > limite or (destino.suffix == ".jpg" and extension != "jpg"):
    sys.exit("La imagen supera el límite o tiene otro formato")

if not destino.suffix:
    destino = destino.with_suffix("." + extension)
destino.write_bytes(datos)
