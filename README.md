# Amp39

Reproductor de música local para Android, con cola, ecualizador, temas, widget, letras y edición de etiquetas.

## Dos variantes

| Variante | Qué hace | Dónde se distribuye |
|---|---|---|
| **play** | Solo reproduce música que ya tienes en tu teléfono. No incluye ninguna función de descarga. | Google Play |
| **full** | Todo lo anterior y además descarga música y videos desde enlaces (yt-dlp, como Seal). | GitHub (código abierto) |

Son el mismo proyecto: el código de descargas vive únicamente en `app/src/full`, y la variante `play` no
contiene el motor, ni sus bibliotecas, ni el permiso de Internet.

## Compilar

Abre la carpeta en Android Studio y elige la variante en **Build > Select Build Variant**
(`playDebug`, `fullDebug`, `playRelease`, `fullRelease`), o desde la terminal:

```
./gradlew assemblePlayDebug      # reproductor sin descargas
./gradlew assembleFullDebug      # reproductor con descargas
```

La variante `full` usa `applicationIdSuffix ".full"`, así que se puede instalar junto a la de Play.

## Licencia

Amp39 es software libre bajo la **GNU General Public License v3.0** (ver `LICENSE`).

La variante `full` incorpora `youtubedl-android` (GPL-3.0), `yt-dlp` y FFmpeg. El diseño de las descargas
se inspira en [Seal](https://github.com/JunkFood02/Seal), que también es GPL-3.0.
Amp39 no usa el nombre ni el logotipo de Seal.

Las etiquetas de audio se leen y escriben con [JAudioTagger](https://www.jthink.net/jaudiotagger/) (LGPL).

## Aviso

Amp39 no incluye ni distribuye contenido. Cada persona es responsable de lo que descarga: respeta los derechos
de autor, las leyes de tu país y las condiciones de cada sitio.
