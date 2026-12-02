package com.amp39.player.utils;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import com.amp39.player.data.model.Song;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Busca la letra de una canción, en este orden:
 *   1. la que el usuario guardó en la app,
 *   2. un archivo .lrc con el mismo nombre junto a la canción,
 *   3. la letra embebida en las etiquetas del archivo de audio.
 */
public final class LyricsLoader {

    public enum Source { SAVED, SIDECAR, TAG }

    public static final class Result {
        public final String raw;
        public final Source source;
        public final boolean synced;
        public final List<LrcParser.Line> lines;

        Result(String raw, Source source) {
            this.raw = raw;
            this.source = source;
            List<LrcParser.Line> timed = LrcParser.parseSynced(raw);
            this.synced = timed.size() >= 2;
            this.lines = synced ? timed : LrcParser.parsePlain(raw);
        }
    }

    public interface Callback {
        /** result = null si no se encontró letra. Llega en el hilo principal. */
        void onLoaded(Result result);
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_TEXT_BYTES = 512 * 1024;

    private LyricsLoader() {}

    public static void load(Context ctx, Song song, Callback callback) {
        final Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            Result r = null;
            try { r = loadSync(app, song); } catch (Exception ignored) {}
            final Result result = r;
            MAIN.post(() -> callback.onLoaded(result));
        });
    }

    private static Result loadSync(Context ctx, Song song) {
        String raw = readSaved(ctx, song.getId());
        if (raw != null) return new Result(raw, Source.SAVED);

        raw = readSidecar(ctx, song);
        if (raw != null) return new Result(raw, Source.SIDECAR);

        raw = TagWriter.readLyrics(ctx, song.getPath(), MediaStoreAccess.ioTarget(song));
        if (raw != null) return new Result(raw, Source.TAG);
        return null;
    }

    // ── Letra guardada por el usuario ─────────────────────────────────────────

    private static File savedFile(Context ctx, long songId) {
        File dir = new File(ctx.getFilesDir(), "lyrics");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, songId + ".txt");
    }

    public static String readSaved(Context ctx, long songId) {
        File f = savedFile(ctx, songId);
        if (!f.isFile()) return null;
        try (InputStream in = new java.io.FileInputStream(f)) {
            return decode(readLimited(in));
        } catch (Exception e) {
            return null;
        }
    }

    /** Guarda (o, si el texto está vacío, borra) la letra del usuario. */
    public static void saveUserLyrics(Context ctx, long songId, String text) {
        File f = savedFile(ctx, songId);
        try {
            if (text == null || text.trim().isEmpty()) {
                f.delete();
                return;
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }

    // ── Archivo .lrc junto a la canción ───────────────────────────────────────

    private static String readSidecar(Context ctx, Song song) {
        String path = song.getPath();
        if (path == null) return null;
        try {
            return path.startsWith("content://") ? readSidecarSaf(ctx, path) : readSidecarFile(path);
        } catch (Exception e) {
            return null;
        }
    }

    private static String readSidecarFile(String path) throws Exception {
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        String base = dot > slash ? path.substring(0, dot) : path;
        for (String ext : new String[]{".lrc", ".LRC"}) {
            File f = new File(base + ext);
            if (f.isFile() && f.canRead()) {
                try (InputStream in = new java.io.FileInputStream(f)) {
                    return decode(readLimited(in));
                }
            }
        }
        return null;
    }

    /** En una carpeta elegida con el selector (SAF) hay que listar la carpeta para hallar el .lrc. */
    private static String readSidecarSaf(Context ctx, String path) throws Exception {
        Uri docUri = Uri.parse(path);
        String docId = DocumentsContract.getDocumentId(docUri);
        String treeId = DocumentsContract.getTreeDocumentId(docUri);
        Uri treeUri = DocumentsContract.buildTreeDocumentUri(docUri.getAuthority(), treeId);

        int slash = docId.lastIndexOf('/');
        String parentId = slash > 0 ? docId.substring(0, slash)
                : docId.substring(0, docId.indexOf(':') + 1);
        String fileName = docId.substring(Math.max(slash, docId.indexOf(':')) + 1);
        int dot = fileName.lastIndexOf('.');
        String wanted = (dot > 0 ? fileName.substring(0, dot) : fileName) + ".lrc";

        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        String lrcDocId = null;
        try (Cursor c = ctx.getContentResolver().query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(1);
                if (name != null && name.equalsIgnoreCase(wanted)) { lrcDocId = c.getString(0); break; }
            }
        }
        if (lrcDocId == null) return null;
        Uri lrcUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, lrcDocId);
        try (InputStream in = ctx.getContentResolver().openInputStream(lrcUri)) {
            return in == null ? null : decode(readLimited(in));
        }
    }

    // ── Lectura de texto ──────────────────────────────────────────────────────

    private static byte[] readLimited(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
            if (bos.size() > MAX_TEXT_BYTES) break;   // una letra no pesa tanto
        }
        return bos.toByteArray();
    }

    /** UTF-8 y, si hay caracteres inválidos, ISO-8859-1 (muchos .lrc antiguos usan esa). */
    private static String decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        int start = (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF) ? 3 : 0;   // quitar BOM
        String text = new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') >= 0) {
            text = new String(bytes, start, bytes.length - start, StandardCharsets.ISO_8859_1);
        }
        return text.trim().isEmpty() ? null : text;
    }
}
