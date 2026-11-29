# Echo Music TV

Reproductor musical para Android TV / Google TV, compañero de Echo Music Desktop
(https://github.com/EchoMusicApp/Desktop). Licencia GPL-3.0 (ver LICENSE).

Kotlin · Jetpack Compose (foundation + material3, foco propio para D-pad) · Media3/ExoPlayer + MediaSession ·
Room · DataStore · NewPipeExtractor (streams) · LRCLIB (letras).

## Compilar el APK
Requisitos: Android Studio Ladybug+ (o JDK 17 + Android SDK 35) y acceso a google(), mavenCentral() y jitpack.io.

    ./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (firmado con la clave debug)
    ./gradlew assembleDebug        # alternativa

## Instalar en la TV
    adb connect IP_DE_LA_TV:5555
    adb install -r app/build/outputs/apk/release/app-release.apk

## Actualizar
Compila el nuevo APK y vuelve a ejecutar `adb install -r` (misma firma y applicationId: se conservan datos).
Si cambias de clave de firma hay que desinstalar antes y se pierden los datos locales.

## Echo Connect
Implementa el protocolo de internal/lansync/server.go del Desktop: mDNS `_echomusic._tcp.`, HTTP/JSON en el
puerto 45870, emparejamiento por código de 6 dígitos (en ambos sentidos), /v1/sync, /v1/control, /v1/handoff,
/v1/episodes/sync. La TV se anuncia con platform=android.
Los favoritos de la TV viajan como la playlist local «Favoritos (Echo Music TV)» (el protocolo no tiene campo de favoritos).

## Mando
Flechas = mover foco · OK = seleccionar · OK largo = menú de la canción · Atrás = volver ·
teclas multimedia (play/pausa, siguiente, anterior, avance/retroceso ±10 s) funcionan en todas las pantallas.
