package com.amp39.player.downloads;

import android.content.Context;
import android.content.SharedPreferences;

/** Ajustes de descarga (equivalentes a los de Seal). Se guardan en preferencias. */
public final class DownloadPrefs {

    private static final String PREFS = "download_prefs";

    public static final String[] AUDIO_FORMATS = {"mp3", "m4a", "opus", "flac", "wav"};
    /** Calidad de audio de yt-dlp: 0 = la mejor; luego tasas de bits. */
    public static final String[] AUDIO_QUALITIES = {"0", "192K", "128K", "96K"};
    /** Altura máxima del video (0 = la mejor disponible). */
    public static final int[] VIDEO_HEIGHTS = {0, 2160, 1440, 1080, 720, 480, 360};
    public static final String[] CONTAINERS = {"mp4", "mkv", "webm"};
    /** Límite de velocidad ("" = sin límite). */
    public static final String[] RATE_LIMITS = {"", "10M", "5M", "2M", "1M", "500K"};
    public static final int[] CONCURRENT = {1, 2, 3};

    private DownloadPrefs() {}

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ── Última elección de tipo ──
    public static boolean lastWasVideo(Context c) { return p(c).getBoolean("last_video", false); }
    public static void setLastWasVideo(Context c, boolean v) { p(c).edit().putBoolean("last_video", v).apply(); }

    // ── Audio ──
    public static String audioFormat(Context c) { return p(c).getString("audio_format", "mp3"); }
    public static void setAudioFormat(Context c, String v) { p(c).edit().putString("audio_format", v).apply(); }
    public static String audioQuality(Context c) { return p(c).getString("audio_quality", "0"); }
    public static void setAudioQuality(Context c, String v) { p(c).edit().putString("audio_quality", v).apply(); }
    public static boolean embedThumbnail(Context c) { return p(c).getBoolean("embed_thumbnail", true); }
    public static void setEmbedThumbnail(Context c, boolean v) { p(c).edit().putBoolean("embed_thumbnail", v).apply(); }
    public static boolean embedMetadata(Context c) { return p(c).getBoolean("embed_metadata", true); }
    public static void setEmbedMetadata(Context c, boolean v) { p(c).edit().putBoolean("embed_metadata", v).apply(); }

    // ── Video ──
    public static int videoMaxHeight(Context c) { return p(c).getInt("video_max_height", 0); }
    public static void setVideoMaxHeight(Context c, int v) { p(c).edit().putInt("video_max_height", v).apply(); }
    public static String container(Context c) { return p(c).getString("container", "mp4"); }
    public static void setContainer(Context c, String v) { p(c).edit().putString("container", v).apply(); }
    public static boolean subtitles(Context c) { return p(c).getBoolean("subtitles", false); }
    public static void setSubtitles(Context c, boolean v) { p(c).edit().putBoolean("subtitles", v).apply(); }
    public static String subtitleLangs(Context c) { return p(c).getString("sub_langs", "es.*,en.*"); }
    public static void setSubtitleLangs(Context c, String v) { p(c).edit().putString("sub_langs", v).apply(); }

    // ── General ──
    public static boolean playlist(Context c) { return p(c).getBoolean("playlist", false); }
    public static void setPlaylist(Context c, boolean v) { p(c).edit().putBoolean("playlist", v).apply(); }
    public static String rateLimit(Context c) { return p(c).getString("rate_limit", ""); }
    public static void setRateLimit(Context c, String v) { p(c).edit().putString("rate_limit", v).apply(); }
    public static int concurrent(Context c) { return p(c).getInt("concurrent", 2); }
    public static void setConcurrent(Context c, int v) { p(c).edit().putInt("concurrent", v).apply(); }
    /** Descarga acelerada con aria2c (varias conexiones). Si falla, se reintenta sin ella. */
    public static boolean fastDownload(Context c) { return p(c).getBoolean("fast_download", true); }
    public static void setFastDownload(Context c, boolean v) { p(c).edit().putBoolean("fast_download", v).apply(); }
    public static boolean nightlyUpdates(Context c) { return p(c).getBoolean("nightly", false); }
    public static void setNightlyUpdates(Context c, boolean v) { p(c).edit().putBoolean("nightly", v).apply(); }

    /** Copia fija de los ajustes: cada descarga usa los que había al añadirla a la cola. */
    public static DownloadOptions snapshot(Context c) {
        return new DownloadOptions(audioFormat(c), audioQuality(c), embedThumbnail(c), embedMetadata(c),
                videoMaxHeight(c), container(c), subtitles(c), subtitleLangs(c), playlist(c), rateLimit(c));
    }
}
