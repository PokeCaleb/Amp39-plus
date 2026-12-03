package com.amp39.player.downloads;

import android.content.Context;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONObject;

/**
 * Envoltorio de yt-dlp (biblioteca youtubedl-android, la misma que usa Seal) y ffmpeg.
 * Todo lo que toca la biblioteca está aquí para que el resto de la app no dependa de ella.
 */
public final class DownloadEngine {

    public interface Progress {
        void onProgress(float percent, long etaSeconds, String line);
    }

    /** Datos básicos de un enlace, para la vista previa. */
    public static final class Info {
        public String title;
        public String uploader;
        public long durationSeconds;
        public String thumbnail;
        public boolean isPlaylist;
    }

    private static volatile boolean ready = false;
    private static volatile boolean aria2Ready = false;
    private static volatile String initError = null;
    /** Caché de yt-dlp (reproductor de YouTube ya analizado): evita repetir ese trabajo en cada descarga. */
    private static volatile File cacheDir;
    private static volatile Context appContext;
    private static volatile String jsRuntimeArg;       // "quickjs:/ruta/libqjs.so" o "" si no aplica
    private static volatile boolean jsRuntimeResolved = false;

    private DownloadEngine() {}

    // ── Inicialización ────────────────────────────────────────────────────────

    /** Prepara yt-dlp y ffmpeg. La primera vez extrae archivos y tarda unos segundos. */
    public static synchronized void init(Context ctx) {
        if (ready) return;
        Context app = ctx.getApplicationContext();
        appContext = app;
        cacheDir = new File(app.getCacheDir(), "ytdlp");
        //noinspection ResultOfMethodCallIgnored
        cacheDir.mkdirs();
        try {
            YoutubeDL.getInstance().init(app);
        } catch (Exception e) {
            initError = "No se pudo iniciar yt-dlp: " + e.getMessage();
            return;
        }
        try {
            FFmpeg.getInstance().init(app);
        } catch (Exception e) {
            // Sin ffmpeg no se puede convertir audio ni unir video y audio.
            initError = "No se pudo iniciar ffmpeg: " + e.getMessage();
            return;
        }
        initError = null;
        ready = true;
        // aria2c es opcional: por reflexión, así un fallo aquí nunca impide descargar.
        try {
            Class<?> c = Class.forName("com.yausername.aria2c.Aria2c");
            Object inst = c.getMethod("getInstance").invoke(null);
            c.getMethod("init", Context.class).invoke(inst, app);
            aria2Ready = true;
        } catch (Throwable t) {
            aria2Ready = false;
        }
    }

    public static boolean isAria2Ready() { return aria2Ready; }

    /** Diagnóstico: carpetas y tamaños de la caché de yt-dlp (para saber si guarda el análisis de JS). */
    public static String cacheSummary() {
        File d = cacheDir;
        if (d == null || !d.isDirectory()) return "(sin carpeta)";
        StringBuilder sb = new StringBuilder();
        File[] subs = d.listFiles();
        if (subs == null || subs.length == 0) return "(vacía)";
        for (File s : subs) {
            long size = 0; int n = 0;
            java.util.ArrayDeque<File> st = new java.util.ArrayDeque<>();
            st.push(s);
            while (!st.isEmpty()) {
                File f = st.pop();
                File[] k = f.listFiles();
                if (k == null) { size += f.length(); n++; } else for (File c : k) st.push(c);
            }
            sb.append(s.getName()).append('=').append(n).append(" arch/").append(size / 1024).append(" KB; ");
        }
        return sb.toString();
    }

    /**
     * YouTube exige ejecutar JavaScript para obtener los enlaces de descarga. Sin un motor de
     * JavaScript rápido, yt-dlp usa su intérprete propio (muy lento en el teléfono) o descarga
     * frenado. La biblioteca trae QuickJS (libqjs.so): si existe y esta versión de yt-dlp
     * admite --js-runtimes (desde 2025.11.12), se le indica explícitamente.
     */
    private static String jsRuntime() {
        if (jsRuntimeResolved) return jsRuntimeArg;
        synchronized (DownloadEngine.class) {
            if (jsRuntimeResolved) return jsRuntimeArg;
            String arg = "";
            try {
                Context app = appContext;
                File qjs = new File(app.getApplicationInfo().nativeLibraryDir, "libqjs.so");
                if (qjs.isFile() && versionAtLeast(app, 2025, 11, 12)) {
                    arg = "quickjs:" + qjs.getAbsolutePath();
                }
            } catch (Throwable ignored) {}
            jsRuntimeArg = arg;
            jsRuntimeResolved = true;
            return arg;
        }
    }

    /** Compara la versión de yt-dlp (AAAA.MM.DD...) sin depender de la firma exacta de la biblioteca. */
    private static boolean versionAtLeast(Context app, int y, int m, int d) {
        try {
            Object inst = YoutubeDL.getInstance();
            String v = null;
            for (Method me : YoutubeDL.class.getMethods()) {
                if (me.getName().equals("version") && me.getParameterTypes().length == 1) {
                    Object r = me.invoke(inst, app);
                    v = r != null ? r.toString() : null;
                    break;
                }
            }
            if (v == null) return false;
            java.util.regex.Matcher mt = java.util.regex.Pattern.compile("(\\d{4})\\.(\\d{1,2})\\.(\\d{1,2})").matcher(v);
            if (!mt.find()) return false;
            long have = Integer.parseInt(mt.group(1)) * 10000L + Integer.parseInt(mt.group(2)) * 100L + Integer.parseInt(mt.group(3));
            return have >= y * 10000L + m * 100L + d;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Tras actualizar yt-dlp se vuelve a comprobar si admite --js-runtimes. */
    private static void forgetJsRuntime() { jsRuntimeResolved = false; }

    public static boolean isReady() { return ready; }

    public static String getInitError() { return initError; }

    // ── Información del enlace ────────────────────────────────────────────────

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CountDownLatch>
            analyzing = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Si ese enlace se está analizando ahora mismo, espera a que termine (máx. maxMs). Así una
     * descarga pedida con el análisis a medias no repite los ~20 s de JavaScript: usa su resultado.
     */
    public static void awaitAnalysis(String url, long maxMs) {
        java.util.concurrent.CountDownLatch l = url == null ? null : analyzing.get(url);
        if (l == null) return;
        try { l.await(maxMs, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    public static Info fetchInfo(Context ctx, String url) throws Exception {
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        analyzing.put(url, latch);
        try {
            return fetchInfoImpl(ctx, url);
        } finally {
            analyzing.remove(url, latch);
            latch.countDown();
        }
    }

    private static Info fetchInfoImpl(Context ctx, String url) throws Exception {
        init(ctx);
        if (!ready) throw new IllegalStateException(initError != null ? initError : "Motor no iniciado");
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        request.addOption("--dump-single-json");
        request.addOption("--no-warnings");
        request.addOption("--flat-playlist");
        if (cacheDir != null) request.addOption("--cache-dir", cacheDir.getAbsolutePath());
        String jsFetch = jsRuntime();
        if (!jsFetch.isEmpty()) request.addOption("--js-runtimes", jsFetch);
        // Un video dentro de una lista se analiza solo, salvo que se hayan pedido listas completas.
        if (!DownloadPrefs.playlist(ctx)) request.addOption("--no-playlist");
        YoutubeDLResponse response = YoutubeDL.getInstance().execute(request);
        String out = response.getOut();
        JSONObject json = new JSONObject(out);

        Info info = new Info();
        info.title = json.optString("title", url);
        info.uploader = json.optString("uploader", json.optString("channel", ""));
        info.durationSeconds = (long) json.optDouble("duration", 0);
        info.thumbnail = json.optString("thumbnail", "");
        info.isPlaylist = "playlist".equals(json.optString("_type"));
        // El análisis completo se guarda: la descarga lo reutiliza y se salta el segundo análisis.
        if (!info.isPlaylist && out.length() < 8_000_000) saveInfo(ctx, url, out);
        return info;
    }

    // ── Análisis guardado ─────────────────────────────────────────────────────

    private static final long INFO_MAX_AGE_MS = 20 * 60 * 1000L;   // los enlaces de descarga caducan

    private static File infoFile(Context ctx, String url) {
        File dir = new File(ctx.getApplicationContext().getCacheDir(), "ytdlp-info");
        String name;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(url.getBytes("UTF-8"))) sb.append(String.format("%02x", b));
            name = sb.toString();
        } catch (Exception e) {
            name = Integer.toHexString(url.hashCode());
        }
        return new File(dir, name + ".json");
    }

    private static void saveInfo(Context ctx, String url, String json) {
        try {
            File f = infoFile(ctx, url);
            File dir = f.getParentFile();
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File[] old = dir.listFiles();      // limpieza de análisis viejos
            if (old != null) for (File o : old) {
                if (System.currentTimeMillis() - o.lastModified() > INFO_MAX_AGE_MS) o.delete();
            }
            try (java.io.OutputStreamWriter w = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(f), "UTF-8")) {
                w.write(json);
            }
        } catch (Exception ignored) {}
    }

    /** El análisis guardado de ese enlace si es reciente y sirve para esa descarga; si no, null. */
    private static File freshInfo(Context ctx, DownloadItem item) {
        if (item.options.playlist) return null;
        File f = infoFile(ctx, item.url);
        if (!f.isFile() || f.length() == 0) return null;
        return System.currentTimeMillis() - f.lastModified() <= INFO_MAX_AGE_MS ? f : null;
    }

    public static boolean hasFreshInfo(Context ctx, DownloadItem item) { return freshInfo(ctx, item) != null; }

    /** Miniatura de YouTube conocida solo con el enlace (sin esperar al análisis); null si no es YouTube. */
    public static String guessThumbnail(String url) {
        if (url == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?:youtu\\.be/|youtube\\.com/(?:watch\\?(?:[^#]*&)?v=|shorts/|embed/|live/))([A-Za-z0-9_-]{11})")
                .matcher(url);
        return m.find() ? "https://i.ytimg.com/vi/" + m.group(1) + "/hqdefault.jpg" : null;
    }

    // ── Descarga ──────────────────────────────────────────────────────────────

    private static YoutubeDLRequest buildRequest(DownloadItem item, File workDir, boolean aria2,
                                                 File info, boolean noJs) {
        DownloadOptions o = item.options;
        // Con análisis guardado no se vuelve a analizar el enlace: se descarga directo.
        YoutubeDLRequest r = info != null ? new YoutubeDLRequest(new ArrayList<String>())
                : new YoutubeDLRequest(item.url);
        if (info != null) r.addOption("--load-info-json", info.getAbsolutePath());

        r.addOption("-o", new File(workDir, "%(title).150B.%(ext)s").getAbsolutePath());
        r.addOption("--windows-filenames");   // evita caracteres que dan problemas en nombres de archivo
        r.addOption("--no-mtime");
        r.addOption("-N", "8");               // fragmentos en paralelo (descarga nativa)
        // Si YouTube frena la velocidad, yt-dlp vuelve a pedir el enlace en vez de seguir lento.
        r.addOption("--throttled-rate", "100K");
        String js = jsRuntime();
        if (!js.isEmpty()) r.addOption("--js-runtimes", js);
        // (Desactivado: android_vr solo da formato 18 con video.) Cliente que entrega el audio sin resolver el desafío de JavaScript
        // (en el teléfono eso tarda ~20 s). Si falla, el siguiente intento usa el normal.
        if (noJs) r.addOption("--extractor-args", "youtube:player_client=android_vr");
        // Con caché, el análisis del reproductor de YouTube se hace una vez y se reutiliza.
        if (cacheDir != null) r.addOption("--cache-dir", cacheDir.getAbsolutePath());
        if (aria2) {
            r.addOption("--downloader", "libaria2c.so");
            r.addOption("--downloader-args", "aria2c:-c -j 8 -x 8 -s 8 -k 1M --summary-interval=1");
        }
        // La miniatura se descarga siempre: se muestra en la lista y sirve de carátula en la app.
        r.addOption("--write-thumbnail");
        r.addOption("--convert-thumbnails", "jpg");
        r.addOption(o.playlist ? "--yes-playlist" : "--no-playlist");
        if (o.rateLimit != null && !o.rateLimit.isEmpty()) r.addOption("--limit-rate", o.rateLimit);

        if (!item.video) {
            // Se elige un audio que ya venga en el formato pedido: así ffmpeg solo lo copia a un
            // contenedor nuevo (instantáneo) en vez de recodificarlo (lento). M4A y Opus son los
            // formatos nativos de YouTube.
            String pick;
            if ("m4a".equals(o.audioFormat)) pick = "bestaudio[ext=m4a]/bestaudio/best";
            else if ("opus".equals(o.audioFormat)) pick = "bestaudio[acodec=opus]/bestaudio/best";
            else pick = "bestaudio/best";
            r.addOption("-f", pick);
            r.addOption("-x");
            r.addOption("--audio-format", o.audioFormat);
            r.addOption("--audio-quality", o.audioQuality);
            if (o.embedMetadata) r.addOption("--embed-metadata");
            // Incrustar solo funciona (sin herramientas extra) en MP3 y M4A; en los demás formatos
            // la carátula queda guardada aparte y la app la usa igual (ver DownloadService).
            if (o.embedThumbnail && ("mp3".equals(o.audioFormat) || "m4a".equals(o.audioFormat))) {
                r.addOption("--embed-thumbnail");
            }
        } else {
            String h = o.maxHeight > 0 ? "[height<=" + o.maxHeight + "]" : "";
            r.addOption("-f", "bv*" + h + "+ba/b" + h);
            r.addOption("--merge-output-format", o.container);
            if (o.embedMetadata) r.addOption("--embed-metadata");
            if (o.embedThumbnail && ("mp4".equals(o.container) || "mkv".equals(o.container))) {
                r.addOption("--embed-thumbnail");
            }
            if (o.subtitles) {
                r.addOption("--write-subs");
                r.addOption("--write-auto-subs");
                r.addOption("--sub-langs", o.subLangs);
                r.addOption("--embed-subs");
            }
        }
        return r;
    }

    /** Descarga a {@code workDir}. Bloquea hasta terminar; usar en un hilo de trabajo. */
    public static void run(Context ctx, DownloadItem item, String processId, File workDir,
                           boolean aria2, boolean reuseInfo, boolean noJs, Progress progress) throws Exception {
        init(ctx);
        if (!ready) throw new IllegalStateException(initError != null ? initError : "Motor no iniciado");
        YoutubeDLRequest request = buildRequest(item, workDir, aria2 && aria2Ready,
                reuseInfo ? freshInfo(ctx, item) : null, noJs);
        YoutubeDL.getInstance().execute(request, processId,
                (percent, eta, line) -> {
                    progress.onProgress(percent, eta, line);
                    return kotlin.Unit.INSTANCE;
                });
    }

    public static void cancel(String processId) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId);
        } catch (Exception ignored) {}
    }

    private static final Set<String> AUDIO_EXT = new HashSet<>(Arrays.asList(
            "mp3", "m4a", "opus", "flac", "wav", "ogg", "aac"));
    private static final Set<String> VIDEO_EXT = new HashSet<>(Arrays.asList("mp4", "mkv", "webm"));

    /** Los archivos finales de la descarga (sin carátulas sueltas, subtítulos ni temporales). */
    public static List<File> collectOutputs(File workDir, boolean video) {
        List<File> out = new ArrayList<>();
        File[] files = workDir.listFiles();
        if (files == null) return out;
        Arrays.sort(files);
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName().toLowerCase(Locale.ROOT);
            int dot = name.lastIndexOf('.');
            if (dot < 0) continue;
            String ext = name.substring(dot + 1);
            if (video ? VIDEO_EXT.contains(ext) : AUDIO_EXT.contains(ext)) out.add(f);
        }
        return out;
    }

    private static final Set<String> IMAGE_EXT = new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "webp"));

    /**
     * La miniatura descargada para {@code base} (nombre del archivo sin extensión). Con
     * {@code settled} solo se aceptan archivos que ya no se están escribiendo.
     * Si no hay una con ese nombre, devuelve cualquier imagen de la carpeta (descargas de un solo archivo).
     */
    public static File findThumbnail(File workDir, String base, boolean settled) {
        File[] files = workDir.listFiles();
        if (files == null) return null;
        Arrays.sort(files);
        File any = null, exact = null;
        long now = System.currentTimeMillis();
        for (File f : files) {
            if (!f.isFile() || f.length() == 0) continue;
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            if (dot < 0 || !IMAGE_EXT.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT))) continue;
            if (settled && now - f.lastModified() < 600) continue;
            if (any == null || name.toLowerCase(Locale.ROOT).endsWith(".jpg")) any = f;
            if (base != null && name.substring(0, dot).equals(base)) exact = f;
        }
        return exact != null ? exact : any;
    }

    // ── Actualizar yt-dlp ─────────────────────────────────────────────────────

    /**
     * Actualiza yt-dlp (los sitios cambian a menudo y la versión incluida envejece). Se hace por
     * reflexión para no depender del nombre exacto del tipo del canal de actualización.
     */
    public static String updateYtDlp(Context ctx, boolean nightly) throws Exception {
        init(ctx);
        Object instance = YoutubeDL.getInstance();
        for (Method m : YoutubeDL.class.getMethods()) {
            Class<?>[] types = m.getParameterTypes();
            if (!m.getName().equals("updateYoutubeDL") || types.length != 2
                    || !types[0].isAssignableFrom(Context.class)) continue;
            Object channel = findChannel(types[1], nightly);
            try {
                Object result = m.invoke(instance, ctx.getApplicationContext(), channel);
                forgetJsRuntime();
                return String.valueOf(result);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                throw new Exception(cause.getMessage() != null ? cause.getMessage() : cause.toString());
            }
        }
        throw new NoSuchMethodException("La biblioteca no ofrece actualización de yt-dlp");
    }

    private static Object findChannel(Class<?> type, boolean nightly) throws Exception {
        String wanted = nightly ? "NIGHTLY" : "STABLE";
        Object[] constants = type.getEnumConstants();
        if (constants != null) {
            for (Object c : constants) if (c.toString().toUpperCase(Locale.ROOT).contains(wanted)) return c;
        }
        for (Field f : type.getFields()) {
            if (f.getName().toUpperCase(Locale.ROOT).contains(wanted)
                    && type.isAssignableFrom(f.getType())) return f.get(null);
        }
        throw new NoSuchFieldException("No se encontró el canal " + wanted);
    }
}
