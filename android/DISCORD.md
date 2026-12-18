# Discord en Android

Ajustes → Discord permite vincular la cuenta mediante la pantalla de autorización
oficial de Discord, sin introducir IDs ni copiar tokens. Mientras suena música, el
servicio de reproducción muestra la actividad **Escuchando** con título,
artista, progreso y una portada pública si está disponible. Discord determina
cómo dibuja su icono y su tarjeta. El código no suplanta Spotify, no lee la sesión
personal de Discord, y no sube portadas de archivos. Sin portada pública, se omite
la imagen. El APK normal sigue funcionando sin integración.

## Compilación del mantenedor

1. Activa Social SDK y **Public Client** para la aplicación BookOS Player en el
   [Portal de Discord](https://discord.com/developers/applications). Confirma el
   uso de Rich Presence para este reproductor antes de distribuir. Registra
   `discord-APP_ID:/authorize/callback` en la lista de Redirects de OAuth2 con
   el identificador público de BookOS. No incluyas Client Secret en el APK.
2. Descarga el **AAR oficial para Android** de esa aplicación. Hace falta la
   variante con Prefab que contiene headers/librerías, y un SDK de Android
   compatible con el proyecto, NDK y CMake. El AAR no está en este repositorio.
3. Desde `android/`:

   ```bash
   export BOOKOS_DISCORD_APP_ID='ID_PUBLICO_DE_BOOKOS_PLAYER'
   export BOOKOS_DISCORD_ANDROID_AAR='/ruta/discord_partner_sdk.aar'
   ./gradlew :app:assembleDiscordDebug :app:testDiscordDebugUnitTest
   ```

   Los equivalentes son `-PbookosDiscordAppId=...` y
   `-PbookosDiscordSdkAar=...`. Para distribuir usa `assembleDiscordRelease`
   con la firma normal. Solo se empaquetan las ABI que trae el AAR. Sin ambas
   variables de compilación se ejecuta `assembleDebug` sin Discord, como antes.

El manifiesto de la variante añade la actividad OAuth del SDK, sin permisos nuevos
de micrófono, Bluetooth o voz. Ya existe INTERNET para la reproducción en red.
Se solicita solamente `openid sdk.social_layer_presence`. La credencial de
renovación se cifra autenticadamente con Android Keystore y se guarda fuera de
las copias de seguridad; no va a los logs ni a la actividad de reproducción.
Cancelar o desvincular borra la tarjeta. Si Discord no confirma la revocación
remota, retira **BookOS Player** de Aplicaciones autorizadas en Discord.

## Validación de publicación con dos cuentas

- Instala el APK Discord en Android con y sin la app de Discord. Al pulsar
  Iniciar sesión debe abrir Discord o el navegador; cancela una vez y luego autoriza.
- Con la otra cuenta, verifica título, artista, portada pública y progreso al
  iniciar, cambiar pista, buscar dentro de la pista y reanudar. Prueba una
  canción local: debe compartir solo texto y tiempos, nunca su ruta o portada
  privada. Confirma la apariencia del icono nativo.
- Pausa, detén, bloquea el móvil y envía el reproductor a segundo plano. La
  presencia debe mantenerse si sigue sonando y retirarse si paras.
- Reinicia BookOS Player y reproduce sin volver a iniciar sesión. Desvincula
  con y sin red y revisa que no vuelva a iniciar al reiniciar. En la variante
  estándar, no debe poder abrirse el callback de Discord.
- En el APK final, revisa el manifiesto combinado para detectar permisos que la
  biblioteca pueda haber añadido. Valida en un dispositivo real y desde la
  segunda cuenta antes de presentar la función como disponible.

[Guía oficial: vinculación en Android](https://docs.discord.com/developers/discord-social-sdk/development-guides/account-linking-on-mobile)
· [Guía oficial: Rich Presence](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence)
