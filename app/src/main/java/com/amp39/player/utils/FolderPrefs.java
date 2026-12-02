package com.amp39.player.utils;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.ui.main.MainActivity;

/**
 * Las tres carpetas de Amp39 (elegidas con el selector del sistema, SAF):
 *   LIBRARY          — donde se buscan las canciones que ya tienes ("Mi música")
 *   MUSIC_DOWNLOADS  — donde se guardarán las canciones descargadas
 *   VIDEO_DOWNLOADS  — donde se guardarán los videos descargados
 * Guarda además si ya se mostró el tutorial inicial.
 *
 * LIBRARY usa las mismas claves que ya usaba la pantalla principal, así que ambas siempre coinciden.
 */
public final class FolderPrefs {

    public enum Kind { LIBRARY, MUSIC_DOWNLOADS, VIDEO_DOWNLOADS }

    private static final String KEY_MUSIC_URI = "download_music_uri";
    private static final String KEY_MUSIC_NAME = "download_music_name";
    private static final String KEY_VIDEO_URI = "download_video_uri";
    private static final String KEY_VIDEO_NAME = "download_video_name";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_RIGHTS_ACK = "downloads_rights_ack";

    private FolderPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
    }

    private static String uriKey(Kind k) {
        switch (k) {
            case MUSIC_DOWNLOADS: return KEY_MUSIC_URI;
            case VIDEO_DOWNLOADS: return KEY_VIDEO_URI;
            default:              return MainActivity.KEY_FOLDER_URI;
        }
    }

    private static String nameKey(Kind k) {
        switch (k) {
            case MUSIC_DOWNLOADS: return KEY_MUSIC_NAME;
            case VIDEO_DOWNLOADS: return KEY_VIDEO_NAME;
            default:              return MainActivity.KEY_FOLDER_NAME;
        }
    }

    public static String getUri(Context ctx, Kind k) { return prefs(ctx).getString(uriKey(k), null); }

    public static String getName(Context ctx, Kind k) {
        String uri = getUri(ctx, k);
        return uri == null ? null : prefs(ctx).getString(nameKey(k), null);
    }

    public static boolean isSet(Context ctx, Kind k) { return getUri(ctx, k) != null; }

    /** true si las dos carpetas son la misma. */
    public static boolean isSame(Context ctx, Kind a, Kind b) {
        String x = getUri(ctx, a);
        return x != null && x.equals(getUri(ctx, b));
    }

    /** Guarda la carpeta elegida y conserva el permiso de lectura y escritura. */
    public static void set(Context ctx, Kind kind, Uri uri) {
        takePermission(ctx, uri);
        prefs(ctx).edit()
                .putString(uriKey(kind), uri.toString())
                .putString(nameKey(kind), friendlyName(uri))
                .apply();
        // Carpeta de música elegida: se escanea una vez y las canciones "quitadas" de la app
        // pueden volver a aparecer.
        if (kind == Kind.LIBRARY) {
            MusicRepository repository = MusicRepository.getInstance(ctx);
            repository.clearExcluded();
            repository.forgetFirstScan();
        }
    }

    /** Usa para {@code to} la misma carpeta que ya está elegida en {@code from}. */
    public static void copy(Context ctx, Kind to, Kind from) {
        String uri = getUri(ctx, from);
        if (uri == null) return;
        prefs(ctx).edit()
                .putString(uriKey(to), uri)
                .putString(nameKey(to), prefs(ctx).getString(nameKey(from), ""))
                .apply();
    }

    private static void takePermission(Context ctx, Uri uri) {
        // Lectura + escritura persistentes: escribir etiquetas y guardar descargas lo necesita.
        try {
            ctx.getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            try {
                ctx.getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {}
        }
    }

    /** Nombre legible: "Music/Amp39", "Almacenamiento interno" o "... (tarjeta SD)". */
    public static String friendlyName(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);   // p. ej. "primary:Music/Amp39"
            int colon = docId.indexOf(':');
            String volume = colon >= 0 ? docId.substring(0, colon) : docId;
            String path = colon >= 0 ? docId.substring(colon + 1) : "";
            boolean internal = "primary".equalsIgnoreCase(volume);
            if (path.isEmpty()) return internal ? "Almacenamiento interno" : "Tarjeta SD";
            return internal ? path : path + " (tarjeta SD)";
        } catch (Exception e) {
            String last = treeUri.getLastPathSegment();
            return last != null ? last : "Carpeta seleccionada";
        }
    }

    // ── Tutorial inicial y aviso de derechos ──────────────────────────────────

    public static boolean isOnboardingDone(Context ctx) { return prefs(ctx).getBoolean(KEY_ONBOARDING_DONE, false); }

    public static void setOnboardingDone(Context ctx, boolean done) {
        prefs(ctx).edit().putBoolean(KEY_ONBOARDING_DONE, done).apply();
    }

    public static boolean isRightsAcknowledged(Context ctx) { return prefs(ctx).getBoolean(KEY_RIGHTS_ACK, false); }

    public static void setRightsAcknowledged(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_RIGHTS_ACK, true).apply();
    }
}
