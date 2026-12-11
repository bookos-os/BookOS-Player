# Comprobaciones de reproducción

Compilación y análisis estático, desde este directorio:

```sh
./gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
./gradlew assembleRelease
```

Las pruebas de dispositivo usan `Instrumentation` del sistema, sin dependencias
adicionales. Instala el APK debug y el APK de `app/build/outputs/apk/androidTest/debug/`
en un emulador. No las ejecutes sobre una biblioteca personal: la prueba del
fundido sustituye la cola por dos tonos generados en la caché. Los ajustes del
fundido se restauran al terminar.

```sh
adb shell am instrument -w com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo pausa com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo foco com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo persistencia com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo transferencia com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo red com.bookos.player.debug.test/com.bookos.player.PruebaFundido
```

El fundido normal debe indicar `Cambio de pista=true` e interrupción de `0 ms`.
En pausa y foco deben aparecer `silenciado=true` y `reanudado=true`; el tiempo
de interrupción en modo foco incluye la pausa provocada por la prueba.
`persistencia` comprueba canción, favorito, lista y posición después de recargar
el archivo de estado. `transferencia` compara el descargador real con una y dos
conexiones a un servidor local que retrasa cada respuesta 150 ms y verifica el
contenido recibido; sus tiempos no representan el Wi-Fi del usuario.

`red` necesita Internet: reproduce un vídeo público en el servicio nativo y
comprueba que la posición avance. No necesita cuenta de Google. El APK optimizado se comprobó abriendo el mismo audio mediante el flujo de
archivos externos de la actividad. Tras instalar el APK release:

```sh
adb shell am start -n com.bookos.player/com.bookos.player.MainActivity -a android.intent.action.VIEW -d bookos-youtube://jNQXAC9IVRw
adb shell dumpsys media_session
```

La sesión de `com.bookos.player` debe pasar a `PLAYING`, con audio en el búfer,
velocidad `1.0` y sin error. Esta prueba abre una URI interna sin los metadatos
de una lista, por lo que la carátula y el título estarán vacíos.

El acceso a Google y las listas privadas necesitan comprobarse con una cuenta
real. La carga de la página de acceso y una prueba de audio público no validan
esa autenticación. Las pistas restringidas que el extractor no pueda abrir
muestran un error de reproducción.


## Descargas y listas vinculadas

En un emulador con el APK debug y su instrumentación instalados:

```sh
adb shell am instrument -w -e modo descarga com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo cola_descargas com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo lista_publica com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo rangos com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo velocidad_rangos com.bookos.player.debug.test/com.bookos.player.PruebaFundido
adb shell am instrument -w -e modo caratulas com.bookos.player.debug.test/com.bookos.player.PruebaFundido
```

`descarga` guarda un audio público, envía la actividad al fondo, verifica que
una segunda solicitud no repita el archivo y comprueba la reproducción desde
una URI local. `cola_descargas` reconstruye el gestor y comprueba que recupera
la cola sin duplicados. `lista_publica` lee una lista real y comprueba que su
vinculación conserva la canción que ya había en la lista local; las descargas
se encolan en un contexto de prueba que no inicia el servicio.

`rangos` usa un servidor local y verifica el contenido de tres bloques, la
respuesta completa de un servidor que ignora rangos, la cancelación y el rechazo
de bloques truncados, desplazados o con un tamaño total cambiante.
`velocidad_rangos` descarga un audio público completo con el descargador real,
separa el tiempo de extracción y elimina únicamente su archivo de prueba.
`velocidad_youtube` añade una comparación de los primeros 1 MB con y sin
cabecera Range sobre la misma URL, en orden normal/rango/rango/normal.
En el emulador Android 17 se midieron 598 KB en 20,5 s y 631 KB en 20,3 s sin
rango; el primer MB por rango tardó 382 y 105 ms. El descargador por bloques
guardó después 3.433.755 bytes en 1.609 ms, con 4.346 ms de extracción previa.
Son medidas de esa conexión, no una velocidad garantizada para el móvil.

`caratulas` sirve una imagen con 200 ms de latencia local: seis solicitudes
simultáneas en distintos tamaños deben hacer una única petición. Recrea el
cargador para verificar la lectura desde disco sin red, reutiliza la imagen
grande para una miniatura y comprueba la recuperación de una caché corrupta.
En Android 17: carga inicial de 214 ms y reapertura desde disco de 3 ms; en
Android 8: 385 y 10 ms. Son tiempos de una imagen y un servidor de prueba.

En la interfaz, tocar o mantener pulsada la carátula del reproductor abre las
acciones de la canción. Mantener pulsada una portada de álbum, artista en la
búsqueda o lista abre las acciones sobre todas sus canciones; el toque corto
conserva la navegación. Se comprobó el menú del reproductor con ambos gestos y
se añadió y quitó un favorito desde él en el emulador.

La pausa conserva las canciones terminadas, la cola y el archivo parcial.
La reanudación continúa desde el último byte si itag, tamaño y modificación
siguen identificando el mismo audio; si el origen cambió, empieza de nuevo.
Un archivo parcial nunca se ofrece para reproducir. Los archivos se guardan en la carpeta de la aplicación y se
conservan al actualizar el APK.

Para comprobar el acceso sin red se desactivaron Wi-Fi y datos **solo en el
emulador**, se cerró el proceso y se abrió `bookos-youtube://jNQXAC9IVRw`.
La sesión llegó a `PLAYING`, avanzó hasta 12 s de 19 s y conservó la carátula,
con `Active default network: none`. Después se restauraron ambas conexiones.
La cola de 49 canciones también se conservó pausada tras reiniciar la app, y
el botón Reanudar volvió a iniciar el servicio en primer plano.


## Listas y estados de la interfaz

`reanudacion_youtube` en la instrumentación pausa una descarga real después de
1 MB, reconstruye el gestor desde disco y comprueba que continúa desde ese byte.
También comprueba la cancelación de una canción pendiente. `rangos` verifica la
reanudación del contenido con un servidor local en Android 8 y 17.
`persistencia` conserva los metadatos de canciones remotas, evita duplicados al
añadirlas a listas y guarda la fecha y el resultado de sincronización.

La lista Prueba_UX se creó desde el reproductor en el emulador y se añadieron
dos canciones con el selector de la propia lista; el recuento pasó de una a tres.
El selector distingue las listas que ya contienen la canción. La confirmación
se comprobó también sobre el reproductor a pantalla completa.

La sincronización de Prueba_enlace se comprobó en pantalla con su fecha relativa
y «0 canciones añadidas» al repetir la lectura de la misma lista. En Descargas,
cancelar la canción activa redujo la cola de 48 a 47 y pasó a la siguiente.
Después se dejó el servicio de descargas detenido y la cola pausada.


## Selección, búsqueda y cola reversible

Los tests de `ListasInteraccionTest` comprueban búsqueda sin acentos, orden sin
mutar el original y restauración sin duplicar ni perder incorporaciones posteriores.
El modo `cola_reversible` de la instrumentación usa cuatro WAV propios y la
MediaSession real: quita, mueve y vacía pendientes, deshace cada operación y
comprueba que mantiene una canción añadida después. Restaura la cola anterior
al terminar y borra únicamente sus WAV de prueba.

En Android 8 se comprobó la selección de dos canciones y la creación de la
playlist Multiseleccion con ambas. Se filtró por BBNO, se ordenó por título y se
quitó y recuperó una canción mediante Deshacer. El gesto hacia arriba abrió la
cola sobre el reproductor. La verificación usa un emulador por software porque
KVM fallaba al arrancar; no es una medida de rendimiento del móvil.

También se comprobó arrastrar una canción de la cola y recuperar su posición
con Deshacer. La hoja se abre expandida para mantener visible la confirmación.
La prueba visual de deslizar para quitar y después deshacer queda pendiente:
el último intento automatizado no encontró el reproductor tras reiniciar el
emulador. La retirada y restauración en la MediaSession sí están comprobadas
por `cola_reversible`.
