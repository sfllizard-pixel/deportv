# DeporTV 0.1.0

App para Android TV (Xiaomi Mi Box 4K). Lee la API de Xtream Codes de tu IPTV y te enseña el deporte de los próximos días, ordenado por relevancia (primero fútbol, luego F1 y MotoGP).

## Instalar en la Mi Box
1. En la Mi Box instala **Downloader** (de AFTVnews) o **Send Files to TV** desde Google Play.
2. Ve a Ajustes → Preferencias del dispositivo → Seguridad y restricciones → **Fuentes desconocidas** y activa la app del paso 1.
3. Pasa `DeporTV-0.1.0.apk` a la Mi Box e instálala. Puedes hacerlo con Send Files to TV desde el móvil, con un pendrive o descargándola con Downloader si la subes a GitHub o Drive.
4. Abre DeporTV y mete el servidor (con el puerto), el usuario y la contraseña, los mismos que en TiviMate.

La primera vez tarda un poco, porque descarga la lista de canales y la guía. Después todo queda guardado en la tele y la app abre al instante. La guía se actualiza sola en segundo plano (por defecto cada 12 horas; se cambia en Ajustes) y la lista de canales como mucho una vez al día.

## Uso
- **Portada**: el evento más importante en grande y debajo varias filas: En directo, Fútbol hoy, Motor, Mañana, Otros deportes y Aplicaciones.
- **Canales**: lista estilo IPTV clásico, con las categorías a la izquierda y los canales a la derecha mostrando lo que echan ahora y después. En el reproductor, ▲▼ hace zapping dentro de la categoría. Mantén pulsado OK sobre un canal para añadirlo a ★ Favoritos; tus favoritos salen también en la portada.
- **Escudos**: en los partidos de fútbol, la portada muestra los escudos de los dos equipos. Salen de las listas públicas de equipos de ESPN (LaLiga, Hypermotion, Champions, Europa y Conference League, Premier, Serie A, Bundesliga, Ligue 1, Portugal, Países Bajos, Arabia Saudí y Copa del Rey); se guardan en la tele y se renuevan una vez por semana. Si un nombre del EPG no se reconoce, la tarjeta sale sin escudo en vez de con uno equivocado.
- **Programación**: parrilla de hoy y los 3 días siguientes, con filtros por deporte.
- **Reproductor**: ▲▼ cambia entre los canales que emiten el evento (FHD, 4K, otro operador). OK muestra la información. Si un canal falla, la app prueba primero en HLS y después salta sola al siguiente canal.
- **Ajustes**:
  - Equipos favoritos: salen siempre arriba.
  - Reproductor externo (VLC o MX Player).
  - Formato TS o HLS.
  - Categorías de canales que se analizan. Por defecto se detectan solas.

## Modo launcher (opcional)
1. Ajustes de DeporTV → Modo launcher → Activado.
2. Para que el botón Home abra DeporTV hay que desactivar el launcher de Google por ADB, desde un PC en la misma red:
   - Activa las Opciones de desarrollador en la Mi Box: pulsa 7 veces sobre "Compilación" y luego activa "Depuración USB".
   - Ejecuta:
     ```
     adb connect IP_DE_LA_MIBOX:5555
     adb shell pm disable-user --user 0 com.google.android.tvlauncher
     ```
3. Para volver al launcher original:
   ```
   adb shell pm enable com.google.android.tvlauncher
   ```

Los Ajustes de Android siguen accesibles desde Ajustes de DeporTV → "Ajustes de Android".

## Actualizaciones
Desde la 0.2.0, DeporTV mira al abrirse `updates/latest.json` de este repositorio (y, si no existe, la última GitHub Release). Si la hay, te lo avisa, descarga el APK y lo instala encima, así que no pierdes los ajustes. La primera vez Android te pedirá que permitas a DeporTV instalar apps. También puedes buscar actualizaciones a mano desde Ajustes.

Para publicar una versión nueva:
1. Sube `versionCode` y `versionName` en `app/build.gradle.kts`.
2. Compila el APK firmado y cópialo a `updates/DeporTV-X.Y.Z.apk`.
3. Actualiza `updates/latest.json` con la versión nueva y haz push.

Opcional: si añades los secrets de firma (ver `.github/workflows/release.yml`), al subir un tag `vX.Y.Z` la Action compila el APK y publica una Release.

La clave de firma no está en el repositorio. Guárdala bien: sin ella no se puede actualizar encima de la versión instalada.

## Compilar
Necesitas el JDK 17 o superior y el Android SDK 35. Ejecuta `gradle assembleRelease`. Los tests están en `gradle testDebugUnitTest` (parser del EPG y motor de relevancia).
