[README (1).md](https://github.com/user-attachments/files/35778536/README.1.md)
# Amp39+

Amp39+ es un reproductor de música local para Android. Reproduce las canciones que ya tienes en tu teléfono y, en esta versión (`full`), también te deja descargar audio y video desde un enlace y guardarlo en las carpetas que tú elijas.

No incluye ni distribuye contenido. Solo reproduce lo que tienes y descarga lo que tú le indicas.

> Este documento describe únicamente la versión `full`, la que incluye la sección de descargas.

---

## Índice

1. [Qué es y para quién](#qué-es-y-para-quién)
2. [Requisitos](#requisitos)
3. [Primer inicio](#primer-inicio)
4. [Pantallas y funciones](#pantallas-y-funciones)
   - [Inicio](#inicio)
   - [Canciones](#canciones)
   - [Listas de reproducción](#listas-de-reproducción)
   - [Favoritos](#favoritos)
   - [Descargas](#descargas)
   - [Historial de descargas](#historial-de-descargas)
   - [Ajustes de descarga](#ajustes-de-descarga)
   - [Reproductor](#reproductor)
   - [Cola de reproducción](#cola-de-reproducción)
   - [Letras](#letras)
   - [Ecualizador](#ecualizador)
   - [Ajustes](#ajustes)
   - [Carpetas](#carpetas)
   - [Respaldo](#respaldo)
   - [Widget](#widget)
5. [Tecnologías](#tecnologías)
6. [Compilación](#compilación)
7. [Uso responsable](#uso-responsable)
8. [Licencias de terceros](#licencias-de-terceros)

---

## Qué es y para quién

Amp39+ está pensado para quien guarda su música en archivos y quiere un reproductor rápido, sin cuentas ni anuncios, con un diseño cuidado y control sobre sus carpetas. La versión `full` añade un gestor de descargas basado en yt-dlp para conseguir audio o video a partir de un enlace.

Lo que lo distingue:

- Tu biblioteca se actualiza solo cuando tú lo pides, así sabes siempre cuándo se agregan canciones.
- Varios temas de color, incluido uno que toma los colores de la carátula.
- Gestos pensados para el uso con una mano, como deslizar hacia arriba o hacia abajo para cambiar de canción.
- Descargas con historial propio, miniaturas y carátulas incrustadas en el archivo.

## Requisitos

- Android 8.0 (API 26) o superior.
- Permiso para acceder a las carpetas que elijas (se usa el selector de carpetas de Android, no se pide acceso a todo el almacenamiento).
- Conexión a internet, solo para descargar contenido y buscar letras.

## Primer inicio

La primera vez que abres la app aparece una guía corta, de menos de un minuto, que te ayuda a elegir tres carpetas:

1. **Mi música:** donde Amp39+ busca las canciones que ya tienes.
2. **Descargas de música:** donde se guardará el audio que descargues.
3. **Descargas de video:** donde se guardarán los videos.

Puedes omitir la guía y configurar todo después en **Ajustes > Carpetas**. Tras elegir tu carpeta de música, la app hace un primer escaneo automático. A partir de ahí, la biblioteca solo se actualiza cuando tú lo indicas.

![Onboarding](docs/img/onboarding.png)

*Espacio para la captura de la guía de bienvenida. Descripción sugerida: explica las tres carpetas y permite elegirlas paso a paso.*

---

## Pantallas y funciones

Cada sección incluye un espacio para la imagen de la pantalla. Guarda las capturas en `docs/img/` con el nombre que aparece en cada imagen y se mostrarán solas.

### Inicio

La pantalla principal resume tu actividad de escucha. Mientras carga, muestra bloques de espera en lugar de dejar la pantalla vacía.

- **Mezclas:** listas generadas a partir de tu biblioteca y tus hábitos.
- **Escuchado recientemente** y **Más escuchadas**.
- **Añadido recientemente:** las últimas canciones que entraron a tu biblioteca.
- **Recuerdos perdidos:** canciones que llevas más de dos semanas sin escuchar.
- **Artistas recientes.**
- **Tu resumen:** un balance de lo que escuchaste en distintos periodos.
- **Historial de reproducción:** se abre desde el encabezado de la pantalla y se puede borrar.

Al tocar cualquiera de estas listas se abre su propia pantalla, que funciona como una lista de reproducción: ves todas las canciones, las reproduces y usas sus mismas opciones.

![Inicio](docs/img/inicio.png)

*Espacio para la captura de Inicio. Descripción sugerida: secciones de mezclas, recientes y resumen de escucha.*

![Coleccion](docs/img/coleccion.png)

*Espacio para la captura de una colección abierta desde Inicio.*

### Canciones

Todas las canciones de tu biblioteca en una sola lista.

- **Búsqueda** por título o artista.
- **Orden y filtro:** todas, añadidas recientemente, modificadas recientemente, reproducidas recientemente, más reproducidas y por artista.
- **Actualización manual:** desliza hacia abajo para volver a revisar la carpeta. Si encuentra canciones nuevas, la lista sube sola al inicio para que las veas. Se indica cuántas canciones nuevas se agregaron.
- **Botón de ubicar:** aparece cuando la canción que suena no está a la vista y te lleva hasta ella. Está disponible en cualquier lista de canciones.
- **Opciones por canción:** reproducir a continuación, agregar a la cola, agregar a una lista, favoritos, cambiar nombre, cambiar carátula y eliminar.
  - Al cambiar el nombre, la app pregunta si también quieres guardarlo en la etiqueta del archivo original.
  - Al eliminar, puedes elegir entre quitarla solo de la app o borrar el archivo del dispositivo, con confirmación.

![Canciones](docs/img/canciones.png)

*Espacio para la captura de la lista de canciones. Descripción sugerida: búsqueda, filtros y botón para ubicar la canción actual.*

### Listas de reproducción

- Crea, renombra y elimina listas.
- Cambia la carátula de cada lista.
- Agrega canciones desde una hoja de selección que permite buscar.
- Reordena arrastrando. El cambio también se aplica a la cola cuando estás reproduciendo esa lista.
- Quita canciones con el menú de cada una.

![Listas](docs/img/listas.png)

*Espacio para la captura de las listas de reproducción.*

![Lista detalle](docs/img/lista-detalle.png)

*Espacio para la captura del detalle de una lista, con el reordenamiento.*

### Favoritos

Las canciones que marcas con el corazón se juntan aquí. Tiene las mismas opciones que la lista principal y su propio botón para ubicar la canción actual.

![Favoritos](docs/img/favoritos.png)

*Espacio para la captura de Favoritos.*

### Descargas

Esta es la sección que distingue a la versión `full`.

1. Pega o escribe el enlace del video o de la canción. El botón **Pegar** toma el enlace del portapapeles.
2. La app analiza el enlace automáticamente poco después de pegarlo y muestra una vista previa con título, autor, duración y miniatura. También puedes usar el botón **Analizar enlace**.
3. Elige **Audio** o **Video**.
4. Pulsa **Descargar**. El archivo se guarda en la carpeta que configuraste para ese tipo.

Detalles que conviene conocer:

- **Cola de descargas:** puedes añadir varias y se procesan en segundo plano, con una notificación de progreso. Hay un botón para cancelar una o todas.
- **Progreso en vivo:** cada descarga muestra su miniatura, estado (en cola, descargando, procesando, completada, fallida o cancelada) y porcentaje.
- **Reintentar:** una descarga fallida se puede volver a intentar con un toque.
- **Carátula siempre presente:** la miniatura se descarga con el archivo y se usa como carátula en la app para todos los formatos. En MP3 y M4A, además, se incrusta dentro del archivo.
- **Descargas recientes:** la pantalla muestra solo las últimas tres. El resto está en el historial.
- **Aviso de derechos:** antes de la primera descarga se muestra un recordatorio sobre derechos de autor y leyes locales.

![Descargas](docs/img/descargas.png)

*Espacio para la captura de la pantalla de Descargas. Descripción sugerida: campo de enlace, vista previa, selector de audio o video y últimas tres descargas.*

### Historial de descargas

Se abre desde el botón **Historial de descargas** de la pantalla anterior. Muestra todo lo que has descargado.

- **Filtro** entre Audio y Video.
- **Búsqueda por nombre**, igual que en la lista de canciones.
- **Opciones por elemento:**
  - **Eliminar:** lo quita del historial. El archivo descargado no se borra.
  - **Compartir:** envía el archivo a otra app.
  - **Copiar enlace:** copia la dirección de donde se descargó.
- **Borrar historial:** limpia las descargas terminadas, fallidas y canceladas, sin tocar los archivos.
- Botón para volver a la pantalla anterior.

![Historial descargas](docs/img/historial-descargas.png)

*Espacio para la captura del historial. Descripción sugerida: lista completa con filtro, búsqueda y menú de opciones.*

### Ajustes de descarga

**Audio**

- Formato de audio y calidad.
- Incrustar carátula.
- Incrustar datos como título y artista.

**Video**

- Calidad máxima.
- Formato del contenedor.
- Subtítulos incrustados y sus idiomas (por ejemplo, `es.*,en.*`).

**General**

- Descargar listas completas cuando el enlace sea una lista de reproducción.
- Límite de velocidad.
- **Descarga acelerada:** usa varias conexiones a la vez mediante aria2c. Si falla, reintenta sin ella.
- Número de descargas simultáneas.

**Motor (yt-dlp)**

- **Actualizar yt-dlp:** los sitios cambian con frecuencia. Si una descarga empieza a fallar, actualizar suele resolverlo.
- **Usar la versión nocturna:** la más reciente, aunque menos probada.

Un detalle de rendimiento: para M4A y Opus la app pide a YouTube un audio que ya viene en ese formato, de modo que no hace falta recodificarlo. Aun así, la primera fase de cada descarga de YouTube puede tardar unos segundos porque hay que resolver un desafío de JavaScript. Si analizas el enlace antes de descargar, ese trabajo se hace una sola vez y la descarga lo reutiliza.

![Ajustes descarga](docs/img/ajustes-descarga.png)

*Espacio para la captura de los ajustes de descarga.*

### Reproductor

La pantalla de reproducción completa y el mini reproductor que acompaña al resto de la app.

- Carátula grande, título, artista y barra de progreso.
- Reproducir y pausar, anterior y siguiente.
- **Aleatorio** y **repetición** (desactivada, toda la lista o una canción).
- **Deslizamiento vertical:** desliza hacia arriba o hacia abajo para pasar a la canción siguiente o anterior. Mientras arrastras ves la canción que viene, como en un desplazamiento normal.
- **Mini reproductor:** tocarlo reproduce o pausa, y deslizarlo hacia arriba o hacia abajo cambia de canción con una vista previa y una pequeña vibración al confirmar.
- **Temporizador de apagado:** pausa la música tras un tiempo elegido o al terminar la canción actual.
- Reproducción en segundo plano con controles en la notificación y la pantalla de bloqueo.
- **Colores según la carátula:** la interfaz toma los tonos de la imagen de la canción.

![Reproductor](docs/img/reproductor.png)

*Espacio para la captura del reproductor. Descripción sugerida: carátula, controles y gesto de deslizamiento.*

![Mini reproductor](docs/img/mini-reproductor.png)

*Espacio para la captura del mini reproductor durante un deslizamiento.*

![Temporizador](docs/img/temporizador.png)

*Espacio para la captura del temporizador de apagado.*

### Cola de reproducción

- Toca una canción para saltar a ella.
- Arrastra el asa para reordenar.
- Desliza para quitar una canción de la cola.
- Desde cualquier canción puedes elegir **Reproducir a continuación** o **Agregar a la cola**.

![Cola](docs/img/cola.png)

*Espacio para la captura de la cola de reproducción.*

### Letras

La app busca la letra de la canción en este orden:

1. La que hayas guardado tú dentro de la app.
2. Un archivo `.lrc` con el mismo nombre junto a la canción.
3. La etiqueta del propio archivo de audio.

Admite texto simple y formato `.lrc`. Si la letra está sincronizada, se resalta la línea que va sonando. Puedes pegar o editar una letra y quitar la guardada cuando quieras.

![Letras](docs/img/letras.png)

*Espacio para la captura de la letra sincronizada.*

### Ecualizador

- Activar o desactivar el ecualizador.
- Preajustes y modo personalizado.
- Refuerzo de graves.
- Botón para restablecer.

Si el dispositivo no admite ecualizador, la pantalla lo indica.

![Ecualizador](docs/img/ecualizador.png)

*Espacio para la captura del ecualizador.*

### Ajustes

Reúne la personalización y el resto de la configuración.

- **Tema de color:** Turquesa, Negro (AMOLED), Rosa, Violeta, Azul y Dinámico (colores del sistema).
- **Colores según la carátula**, que se puede activar o desactivar.
- **Ecualizador.**
- **Carpetas.**
- **Respaldo.**
- **Acerca de y licencias:** versión y licencias de código abierto.
- **Apagar:** detiene la música y cierra la app por completo.

![Ajustes](docs/img/ajustes.png)

*Espacio para la captura de Ajustes.*

![Temas](docs/img/temas.png)

*Espacio para la captura del selector de temas.*

### Carpetas

Aquí cambias en cualquier momento las tres ubicaciones: música, descargas de música y descargas de video. La pantalla da recomendaciones y avisos:

- Usar la misma carpeta para la biblioteca y las descargas de música hace que lo descargado aparezca solo en tu biblioteca.
- Si eliges otra carpeta para las descargas de música, esas canciones no se verán en la biblioteca.
- Guardar los videos en la carpeta de música los mezcla con tus canciones, por lo que se pide confirmación.

![Carpetas](docs/img/carpetas.png)

*Espacio para la captura de la pantalla de carpetas.*

### Respaldo

Permite exportar y restaurar los datos que viven únicamente en la app:

- Listas de reproducción, con su orden y canciones.
- Favoritos.
- Nombres personalizados.
- Carátulas cambiadas, tanto de canciones como de listas.

Si desinstalas sin hacer un respaldo, esos datos se pierden. Los nombres que guardaste también en la etiqueta del archivo de audio sí sobreviven.

![Respaldo](docs/img/respaldo.png)

*Espacio para la captura de la pantalla de respaldo.*

### Widget

Un widget para la pantalla de inicio con carátula, anterior, reproducir o pausar y siguiente. Al tocarlo se abre la app.

![Widget](docs/img/widget.png)

*Espacio para la captura del widget.*

---

## Tecnologías

- **Lenguaje:** Java, con diseños en XML y ViewBinding.
- **Interfaz:** Material Design 3, navegación con ViewPager2.
- **Reproducción:** Media3 / ExoPlayer con servicio en primer plano.
- **Datos:** Room y LiveData; acceso a archivos mediante el Storage Access Framework.
- **Imágenes:** Glide.
- **Descargas (solo `full`):** yt-dlp mediante youtubedl-android, con ffmpeg para el procesamiento y aria2c para la descarga acelerada.

La app tiene dos variantes: `play`, sin descargas, y `full`, con ellas. Este documento cubre la segunda.

## Compilación

1. Abre el proyecto en Android Studio.
2. Elige la variante de compilación `fullDebug` (o `fullRelease`).
3. Ejecuta en un dispositivo o emulador con Android 8.0 o superior.

## Uso responsable

Tú decides qué descargar y eres responsable de ello. Respeta los derechos de autor, las leyes de tu país y las condiciones de los sitios de donde obtengas contenido. Amp39+ es software libre y no incluye ni distribuye contenido: solo descarga lo que tú indicas.

## Licencias de terceros

La app incluye software de código abierto, entre otros:

- [yt-dlp](https://github.com/yt-dlp/yt-dlp) (licencia Unlicense).
- [youtubedl-android](https://github.com/yausername/youtubedl-android).
- Media3 / ExoPlayer, Room, Glide y Material Components.

La lista completa y sus licencias están en **Ajustes > Acerca de y licencias**.
