# Discord en Android

Activa **Compartir actividad** en los ajustes de BookOS. La app de Discord debe
estar instalada y tener la sesión iniciada. BookOS usa la conexión directa del
Social SDK para mostrar el título, el artista, el progreso y, si está disponible,
una portada pública. La actividad se retira cuando dejas de reproducir o
desactivas el ajuste.

## Compilación

Usa el AAR oficial de **Discord Social SDK 1.10 o posterior** con Prefab. Discord
lo distribuye desde el portal de desarrolladores. Se necesita el Application ID
público de BookOS, además del NDK y CMake. El AAR se guarda fuera del repositorio.

Guarda el archivo como `~/.config/bookos-player/discord_partner_sdk.aar`. El
script usa el ID público de BookOS. Puedes indicar otra ruta absoluta con
`BOOKOS_DISCORD_ANDROID_AAR`.

Para obtener un APK firmado de prueba desde `android/`:

```bash
./publicar-android.sh --solo-compilar
```

El script compila `assembleDiscordRelease` y verifica la firma y las bibliotecas
de Discord dentro del APK. Sin `--solo-compilar` sube ese mismo APK a GitHub.
Para desarrollo sin el AAR se puede usar `./gradlew :app:assembleDebug`.

## Comprobación en un móvil

- Activa el ajuste con Discord instalado y una sesión iniciada. Reproduce una
  canción y comprueba desde otra cuenta el título, el artista y el progreso.
- Cambia de pista, desplaza la reproducción y bloquea el móvil. Comprueba que se
  actualiza al escuchar y se retira al pausar o desactivar el ajuste.
- Prueba con Discord sin sesión y, luego, con la sesión iniciada. La publicación
  debe recuperarse cuando la app de Discord pueda recibir la actividad.
- Comprueba que los archivos locales no comparten su ruta ni una portada privada.

[Guía de Rich Presence sin autenticación](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence#rich-presence-without-authentication)
