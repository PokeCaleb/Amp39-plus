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
    private static volatile String initError = null;

    private DownloadEngine() {}

    // ── Inicialización ────────────────────────────────────────────────────────

    /** Prepara yt-dlp y ffmpeg. La primera vez extrae archivos y tarda unos segundos. */
    public static synchronized void init(Context ctx) {
        if (ready) return;
        Context app = ctx.getApplicationContext();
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
    }

    public static boolean isReady() { return ready; }

    public static String getInitError() { return initError; }

    // ── Información del enlace ────────────────────────────────────────────────

    public static Info fetchInfo(Context ctx, String url) throws Exception {
        init(ctx);
        if (!ready) throw new IllegalStateException(initError != null ? initError : "Motor no iniciado");
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        request.addOption("--dump-single-json");
        request.addOption("--no-warnings");
        request.addOption("--flat-playlist");
        YoutubeDLResponse response = YoutubeDL.getInstance().execute(request);
        JSONObject json = new JSONObject(response.getOut());

        Info info = new Info();
        info.title = json.optString("title", url);
        info.uploader = json.optString("uploader", json.optString("channel", ""));
        info.durationSeconds = (long) json.optDouble("duration", 0);
        info.thumbnail = json.optString("thumbnail", "");
        info.isPlaylist = "playlist".equals(json.optString("_type"));
        return info;
    }

    // ── Descarga ──────────────────────────────────────────────────────────────

    private static YoutubeDLRequest buildRequest(DownloadItem item, File workDir) {
        DownloadOptions o = item.options;
        YoutubeDLRequest r = new YoutubeDLRequest(item.url);

        r.addOption("-o", new File(workDir, "%(title).150B.%(ext)s").getAbsolutePath());
        r.addOption("--windows-filenames");   // evita caracteres que dan problemas en nombres de archivo
        r.addOption("--no-mtime");
        r.addOption("-N", "4");               // fragmentos en paralelo
        r.addOption(o.playlist ? "--yes-playlist" : "--no-playlist");
        if (o.rateLimit != null && !o.rateLimit.isEmpty()) r.addOption("--limit-rate", o.rateLimit);

        if (!item.video) {
            r.addOption("-f", "bestaudio/best");
            r.addOption("-x");
            r.addOption("--audio-format", o.audioFormat);
            r.addOption("--audio-quality", o.audioQuality);
            if (o.embedMetadata) r.addOption("--embed-metadata");
            // La carátula solo se incrusta en formatos que lo admiten sin herramientas extra.
            if (o.embedThumbnail && ("mp3".equals(o.audioFormat) || "m4a".equals(o.audioFormat))) {
                r.addOption("--embed-thumbnail");
                r.addOption("--convert-thumbnails", "jpg");
            }
        } else {
            String h = o.maxHeight > 0 ? "[height<=" + o.maxHeight + "]" : "";
            r.addOption("-f", "bv*" + h + "+ba/b" + h);
            r.addOption("--merge-output-format", o.container);
            if (o.embedMetadata) r.addOption("--embed-metadata");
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
                           Progress progress) throws Exception {
        init(ctx);
        if (!ready) throw new IllegalStateException(initError != null ? initError : "Motor no iniciado");
        YoutubeDLRequest request = buildRequest(item, workDir);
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
