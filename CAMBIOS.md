# Cambios aplicados a Amp39 (auditoría)

Revisión estática; **no se compiló** (sin SDK de Android). Compila en Android Studio y prueba antes de usar.

## 1. TagWriter (pérdida de datos en audio)
- Respaldo del original + copia de trabajo; se verifica que el resultado se pueda leer.
- Se escribe sobre el original y se comprueba el tamaño; si falla, **se restaura** el original.
  Si ni eso funciona, el respaldo queda en `files/tag_recovery` y se avisa la ruta.
- Archivos temporales únicos y operaciones serializadas (adiós al `audio_edit.ext` compartido).
- Se comprueba espacio libre. Formatos no soportados se rechazan (antes caían a `.mp3`).
- No edita archivos dentro de los datos privados de la app.

## 2. Escaneo / datos (MusicRepository, DAOs)
- El escaneo ya **no borra favoritos ni canciones con título personalizado**.
- Solo limpia si el escaneo terminó completo (un listado parcial ya no vacía la biblioteca).
- Todas las escrituras del escaneo van en **una transacción**; borrado por lotes de 500.
- Metadatos de MediaStore por nombre de archivo exacto + carpeta (antes `LIKE '%…%'`).
  Se reutilizan los metadatos si el archivo no cambió.
- Colisión de IDs SAF: se usa un ID alternativo de 64 bits. (El esquema de IDs NO cambió, para no invalidar tus datos.)
- Portadas: decodificación con submuestreo y captura de `OutOfMemoryError`; copia atómica y validada;
  ya no se crean portadas de 0 bytes ni se pisa una portada buena si falla la copia.
- `excludedSongIds` ahora es persistente (se limpia al elegir una carpeta nueva).
- Borrar canción: se quita de todas las playlists, se renumeran posiciones, y solo se borran
  archivos dentro de almacenamiento del usuario / `covers/`.
- Playlists: posición = MAX+1, renumeración al quitar, reorden en transacción, se borra la portada al eliminar la lista.
- Búsqueda: `%`, `_` y `\` se tratan como texto literal.
- El repositorio pide la base vigente en cada uso (ya no retiene una instancia cerrada).

## 3. Respaldo / restauración (BackupManager)
- Extracción a carpeta temporal; nombres de portada validados (**sin path traversal**), límites de tamaño.
- Validación de la base: versión (rechaza respaldos de versiones más nuevas), `integrity_check` y tablas.
- Todas las rutas de portada de la base se reescriben a `covers/` (o NULL).
- Intercambio con respaldo del estado anterior y **reversión** si falla. Si el ZIP es inválido, la app no se toca.
- Exportación: el volcado del WAL ahora se verifica (usaba `execSQL` con un PRAGMA que devuelve filas),
  el archivo queda "pendiente" hasta terminar y se elimina si falla.
- Cierre ordenado tras restaurar.

## 4. Manifest / servicio
- `dataExtractionRules` y `fullBackupContent` ahora **sí** están referenciados.
- Eliminados `FileProvider`, `file_paths.xml` y `READ_MEDIA_IMAGES` (sin uso).
- `MusicService.onConnect`: solo acepta esta app o controladores de confianza del sistema.
- Se pide `POST_NOTIFICATIONS` (Android 13+). Canal de notificación unificado.

## 5. Estabilidad
- `getTitle/Artist/Album` null-safe (crashes en adaptadores y filtros).
- Crash de `requireActivity()` en el bottom sheet de crear lista.
- Fugas de `Activity` en ViewModels/repositorio; callbacks protegidos en PlayerActivity.
- `PlayerManager`: manejo de `onPlayerError` (aviso + salta a la siguiente), `removeFromQueue`
  al borrar, resincronización de la cola si el proceso se recreó, posición conservada al cambiar portada.
- Polling del mini-reproductor solo entre `onStart` y `onStop`.
- Carpeta SAF: permiso persistente de lectura+escritura; ya no exige permiso de audio si hay carpeta;
  aviso si se perdió el acceso a la carpeta.
- El selector de carátula sobrevive a la recreación de la Activity.

## 6. Repo / build
- `.gitignore` nuevo. ProGuard: reglas para jaudiotagger, sin el keep global de media3.

## 7. Android 11+ (MediaStore) y confirmación al renombrar
- Nuevas clases: `MediaStoreAccess` (URI del archivo, comprobación de permiso), `MediaStoreRequests`
  (lanza `createWriteRequest` / `createDeleteRequest`) y `TitleWriteConfirm` (diálogo Sí / No / Cancelar).
- Renombrar y restablecer nombre: ahora **preguntan** si también se escribe en el archivo; el cambio
  en la app se guarda siempre. Se omite en `.opus`.
- Carátula: si eliges escribir en el archivo, se pide el permiso del sistema cuando hace falta.
- Borrar archivo (canciones de MediaStore, Android 11+): el sistema muestra su confirmación y borra el
  archivo; solo si se confirma se quita la canción de la app. Si se rechaza no se toca nada.
- `TagWriter` lee y escribe por el URI de MediaStore cuando corresponde (la extensión se toma de la ruta).
- Sin permiso, el cambio queda solo en la app y se avisa.

## 8. Calidad de código (duplicación)
- Nuevo paquete `ui/common`: `SongActions` (borrar, renombrar y cambiar carátula de una canción, con el
  estado del selector de carátula) y `SongDialogs` (diálogos de renombrar y borrar).
- `SongsActivity`, `PlaylistDetailActivity` y `FavoritesActivity` ya no tienen su propia copia: cada una
  declara un `SongActions` con un `Host` pequeño (su ViewModel, su adaptador y su vista raíz).
- `PlayerActivity` usa los mismos diálogos y conserva su lógica propia de actualizar la pantalla.
- Textos de esas acciones movidos a `strings.xml` (prefijos `song_*` y `title_write_*`).
- Cambio visible mínimo: en el reproductor el botón ahora dice "Restablecer original" (como en las listas).

## 9. Botón de apagado
- Botón **Apagar** en la barra superior de la pantalla principal (con confirmación) y botón **Apagar**
  en la notificación de reproducción (comando personalizado de la sesión). Ambos detienen la música,
  quitan la notificación y cierran el proceso.
- Nuevos: `ic_power.xml`, `menu_main.xml`, textos `shutdown_*`, `PlayerManager.shutdownApp()`.

## 11. Etapa 1 — API 36, marca y licencias
- `targetSdk 36` (requisito de Google Play), `versionCode 2`, `versionName 1.1.0`. `compileSdk` y el plugin de
  Gradle NO se tocaron a propósito (para no romper la compilación); ver "Pendiente".
- `BaseActivity` (nueva): todas las pantallas la heredan. Aplica márgenes del sistema (obligatorio en API 35+,
  donde el contenido se dibuja bajo las barras) y el tema elegido.
- Marca: se eliminó el arte con personaje (logo y fondo del splash anteriores), el ícono PNG con marca de agua
  y los PNG de ícono antiguos. Nuevo ícono adaptable vectorial (con capa monocromática para íconos temáticos).
  Colores y tema con nombres propios (`brand_*`, `Theme.Amp39`, `Amp39App`).
  (El paquete, el `applicationId` y la base de datos se renombraron después: ver sección 17.)
- "Acerca de y licencias" (menú de la pantalla principal) con los avisos de código abierto y LGPL de JAudioTagger.

## 12. Etapa 2 — Cola, recordar cola y temporizador
- Pantalla **Cola** (botón en la barra del reproductor): ver, tocar para saltar, arrastrar para reordenar,
  quitar con botón o deslizando. "Reproducir a continuación" y "Agregar a la cola" en las opciones de cada canción.
- La cola, la canción actual, la posición, el modo aleatorio y la repetición se guardan (`QueueStore`) y se
  recuperan al abrir la app (en pausa). Las canciones borradas se omiten.
- **Temporizador de apagado**: 5 a 90 minutos o "al terminar la canción", con fundido de salida de 10 s.

## 13. Etapa 3 — Ecualizador y temas
- **Ecualizador** (bandas, preajustes del dispositivo, refuerzo de graves) enganchado a la sesión de audio de
  ExoPlayer; los ajustes se guardan y se reaplican. Menú de la pantalla principal y del reproductor.
- **Temas**: los layouts ya no usan colores fijos sino los del tema. Turquesa, Negro (AMOLED), Rosa, Violeta,
  Azul y Dinámico (colores del sistema, Android 12+). Menú de la pantalla principal -> Tema.
  Se eliminó `values-night/themes.xml` (duplicaba el tema).

## 14. Etapa 4 — Widget y letras
- **Widget** de pantalla de inicio: carátula, título, artista y anterior / reproducir-pausa / siguiente.
- **Letras**: busca la guardada en la app, un `.lrc` junto a la canción y la etiqueta del archivo. Se
  sincroniza si tiene tiempos (resalta la línea actual y permite tocar para saltar). Se puede pegar o editar.

## 15. Ajustes
- Ecualizador, Tema y Acerca de y licencias pasaron a la pantalla de **Ajustes** como tarjetas (mismo estilo que
  "Respaldo de datos") y se quitaron del menú de la pantalla principal, que ahora solo tiene Apagar.
- El ecualizador ya no está en el menú del reproductor: solo se abre desde Ajustes.

## 16. Logo de la app
- Ícono del launcher: logo propio (Image Asset). Se regeneraron las capas con el triángulo transparente:
  primer plano (`ic_launcher_foreground.webp`), **monocromo** para el ícono temático de Android 13
  (`ic_launcher_monochrome.webp`, antes era la imagen opaca completa) y fondo en degradado
  (`ic_launcher_background.xml`, antes era la cuadrícula verde por defecto).
- Se usa también en: notificación (`ic_notification.xml`, silueta del logo), "Acerca de", widget (cuando no
  hay carátula; `drawable-nodpi/logo_amp39.png`) y la referencia del tema de splash.
- Se eliminaron el vector `ic_launcher_foreground.xml` (anterior) y `widget_ic_note.xml`.

## 17. Cambio de nombre a Amp39
- La carpeta del proyecto ahora es `Amp39` y el paquete pasó de `com.miku.player` a `com.amp39.player`
  (incluye `namespace` y `applicationId`). Se renombraron también la base de datos (`amp39.db`), el canal de
  notificación (`amp39_playback`), la sesión multimedia (`Amp39Session`) y `rootProject.name`.
- **Como el `applicationId` cambió, Android la instala como una app distinta** (no hereda los datos de la anterior).
  Haz un respaldo desde la versión vieja y restáuralo en la nueva; los respaldos antiguos se siguen aceptando.
- Se eliminó un directorio basura (`app/src/main/{java/...`) que había en el proyecto.

## 18. Carpetas, tutorial inicial y Descargas
- **Ajustes -> Carpetas** (`FoldersActivity`): "Mi música" (la misma carpeta que elige la pantalla principal),
  "Descargas de música" y "Descargas de video". Sugiere usar la misma carpeta de música para las canciones
  descargadas y una carpeta distinta para los videos; avisa si se van a mezclar.
- **Tutorial de primer inicio** (`OnboardingActivity`), antes de mostrar la app: explica las tres carpetas y deja
  elegirlas. Se puede omitir en cualquier momento; antes de salir muestra dónde encontrarlas (Ajustes -> Carpetas).
- **Descargas** (`DownloadsActivity`, botón en la pantalla principal): enlace, audio o video, carpeta de destino
  y aviso de derechos la primera vez. El **motor de descarga todavía no está incluido** (ver "Pendiente").
- Almacenamiento de las carpetas: `FolderPrefs`.

## 19. Dos variantes (play y full) y motor de descargas
- El proyecto tiene dos variantes de compilación: **play** (solo reproductor, para Google Play) y **full**
  (con descargas, para GitHub, código abierto). `applicationId` de full: `com.amp39.player.full`.
- Todo lo de descargas está en `app/src/full`: motor (yt-dlp + ffmpeg vía youtubedl-android 0.18.1), cola,
  servicio en primer plano con notificación y botón cancelar, guardado en la carpeta elegida (SAF), pantalla
  Descargas (enlace, vista previa, audio o video, lista con progreso, recibir enlaces con "Compartir") y
  Ajustes de descarga (formato y calidad de audio y video, carátula, metadatos, subtítulos, listas, límite de
  velocidad, descargas simultáneas, actualizar yt-dlp).
- La variante play no tiene el motor, sus bibliotecas ni el permiso de Internet. Las pantallas compartidas
  (Carpetas, tutorial, Ajustes, principal) muestran solo lo que corresponde a cada variante (`Features`).
- Se añadieron `LICENSE` (GPL-3.0) y `README.md`.

## Pendiente / decisiones tuyas
- Android 10 y anteriores: editar/borrar archivos de otras apps por ruta sigue sin manejarse
  (Android 10 usa `RecoverableSecurityException`; Android 9 e inferiores requieren `WRITE_EXTERNAL_STORAGE`).
- `compileSdk`/plugin de Gradle: sigues en `compileSdk 34` y AGP 8.3.0. Conviene subirlos con el
  "AGP Upgrade Assistant" de Android Studio antes de publicar. Probar a fondo en Android 15/16 (márgenes, botón atrás).
- Antes de publicar: ícono definitivo, política de privacidad,
  revisar la licencia LGPL de JAudioTagger y que no haya otros recursos con derechos de terceros.
- Limpia el repo: `git rm -r --cached .gradle .idea app/build build local.properties`
  (los APK ya están en el historial; si el repo es público, considera reescribirlo).

## Para verificar en dispositivo
1. Editar título/carátula en MP3, M4A y FLAC (SAF y MediaStore) y reiniciar el teléfono antes de editar.
2. Restaurar un respaldo válido, uno corrupto y uno renombrado a .zip.
3. Controles Bluetooth / pantalla de bloqueo (por el filtro `isTrusted()`).
4. Quitar la canción en reproducción (siguiente, última, única).
5. Notificación de reproducción en Android 13+.

- Si las descargas de música van a una carpeta distinta de "Mi música", la biblioteca solo escanea una carpeta,
  así que no las mostraría; hoy la app lo advierte. Hacer que escanee ambas carpetas se hará con el motor.
- **Probar en un teléfono, variante `fullDebug`:** la primera vez yt-dlp tarda unos segundos en prepararse. La
  integración con la biblioteca de descargas se escribió sin poder compilarla aquí; si algún nombre de su API
  difiere, el error aparecerá solo al compilar `full`, no `play`.
- Si al compilar `full` aparece un error de clases duplicadas de Kotlin (`kotlin-stdlib-jdk7/jdk8`), hay que
  excluir esos dos módulos de la dependencia de youtubedl-android.
- Verificar que las bibliotecas nativas de la variante `full` cumplan la alineación de 16 KB si algún día se
  publica fuera de GitHub con objetivo Android 15 o superior.
