package com.amp39.player.downloads;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Cola de descargas compartida entre la pantalla y el servicio. */
public final class DownloadQueue {

    private static final DownloadQueue INSTANCE = new DownloadQueue();

    public static DownloadQueue getInstance() { return INSTANCE; }

    private final List<DownloadItem> items = new ArrayList<>();   // la más reciente primero
    private final MutableLiveData<List<DownloadItem>> live = new MutableLiveData<>(new ArrayList<>());
    private final AtomicLong ids = new AtomicLong(1);

    private DownloadQueue() {}

    public LiveData<List<DownloadItem>> getItems() { return live; }

    // ── Historial ─────────────────────────────────────────────────────────────

    private static final String PREFS = "download_history";
    private static final String KEY_ITEMS = "items";
    private static final int MAX_HISTORY = 500;
    private boolean loaded = false;

    /** Recupera el historial guardado. Solo actúa la primera vez en cada proceso. */
    public void load(Context ctx) {
        synchronized (this) {
            if (loaded) return;
            loaded = true;
            String raw = prefs(ctx).getString(KEY_ITEMS, "[]");
            try {
                JSONArray array = new JSONArray(raw);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    DownloadItem item = new DownloadItem(ids.getAndIncrement(), o.getString("url"),
                            o.getBoolean("video"), DownloadPrefs.snapshot(ctx));
                    item.title = o.optString("title", item.url);
                    item.date = o.optLong("date", 0L);
                    item.fileUri = o.has("file") ? o.getString("file") : null;
                    item.thumbnail = o.has("thumb") ? o.getString("thumb") : null;
                    // Una miniatura temporal que ya no existe no se puede mostrar.
                    if (item.thumbnail != null && item.thumbnail.startsWith("/")
                            && !new java.io.File(item.thumbnail).exists()) item.thumbnail = null;
                    item.status = DownloadItem.Status.valueOf(o.getString("status"));
                    item.error = o.has("error") ? o.getString("error") : null;
                    // Si la app se cerró a media descarga, queda como fallida (se puede reintentar).
                    if (item.isActive()) {
                        item.status = DownloadItem.Status.FAILED;
                        item.error = "La app se cerró antes de terminar.";
                    }
                    items.add(item);
                }
            } catch (JSONException | IllegalArgumentException e) {
                Log.w("DownloadQueue", "No se pudo leer el historial", e);
            }
        }
        publish();
    }

    /** Guarda la lista (la más reciente primero). */
    public synchronized void save(Context ctx) {
        JSONArray array = new JSONArray();
        try {
            for (int i = 0; i < items.size() && i < MAX_HISTORY; i++) {
                DownloadItem item = items.get(i);
                JSONObject o = new JSONObject();
                o.put("url", item.url);
                o.put("video", item.video);
                o.put("title", item.title);
                o.put("date", item.date);
                o.put("status", item.status.name());
                if (item.error != null) o.put("error", item.error);
                if (item.thumbnail != null) o.put("thumb", item.thumbnail);
                if (item.fileUri != null) o.put("file", item.fileUri);
                array.put(o);
            }
        } catch (JSONException e) {
            Log.w("DownloadQueue", "No se pudo guardar el historial", e);
            return;
        }
        prefs(ctx).edit().putString(KEY_ITEMS, array.toString()).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Añade una descarga con los ajustes actuales y arranca el servicio. */
    public DownloadItem enqueue(Context ctx, String url, boolean video) {
        return enqueue(ctx, url, video, null, null);
    }

    /** Igual, pero con el título y la miniatura que ya se conocen por la vista previa. */
    public DownloadItem enqueue(Context ctx, String url, boolean video, String title, String thumbnail) {
        load(ctx);
        DownloadItem item;
        synchronized (this) {
            item = new DownloadItem(ids.getAndIncrement(), url, video, DownloadPrefs.snapshot(ctx));
            if (title != null && !title.isEmpty()) item.title = title;
            if (thumbnail != null && !thumbnail.isEmpty()) item.thumbnail = thumbnail;
            // La miniatura de YouTube se conoce al instante con solo el enlace.
            else item.thumbnail = DownloadEngine.guessThumbnail(url);
            items.add(0, item);
        }
        save(ctx);
        publish();
        DownloadService.start(ctx);
        return item;
    }

    /** La descarga pendiente más antigua; la marca como en curso. Null si no hay. */
    public synchronized DownloadItem nextQueued() {
        for (int i = items.size() - 1; i >= 0; i--) {
            DownloadItem it = items.get(i);
            if (it.status == DownloadItem.Status.QUEUED) {
                it.status = DownloadItem.Status.DOWNLOADING;
                return it;
            }
        }
        return null;
    }

    public synchronized boolean hasActive() {
        for (DownloadItem it : items) if (it.isActive()) return true;
        return false;
    }

    /** true si ese intento fue cancelado o reemplazado por un reintento. */
    public synchronized boolean isStopped(DownloadItem item, int attempt) {
        return item.attempt != attempt || item.cancelRequested;
    }

    /** Cambia el estado solo si el intento sigue vigente (atómico frente a cancel y retry). */
    public synchronized boolean setStatusIfRunning(DownloadItem item, int attempt,
                                                   DownloadItem.Status status) {
        if (isStopped(item, attempt)) return false;
        item.status = status;
        if (!item.isActive()) item.date = System.currentTimeMillis();
        return true;
    }

    public void cancel(Context ctx, long id) {
        DownloadItem target = null;
        synchronized (this) {
            for (DownloadItem it : items) if (it.id == id) { target = it; break; }
            if (target == null || target.isFinished()) return;
            target.cancelRequested = true;
            target.status = DownloadItem.Status.CANCELED;
            target.date = System.currentTimeMillis();
        }
        save(ctx);
        if (target.processId != null) DownloadEngine.cancel(target.processId);
        publish();
    }

    public void cancelAll(Context ctx) {
        List<Long> toCancel = new ArrayList<>();
        synchronized (this) {
            for (DownloadItem it : items) if (it.isActive()) toCancel.add(it.id);
        }
        for (long id : toCancel) cancel(ctx, id);
    }

    public void retry(Context ctx, long id) {
        synchronized (this) {
            for (DownloadItem it : items) {
                if (it.id == id && (it.status == DownloadItem.Status.FAILED
                        || it.status == DownloadItem.Status.CANCELED)) {
                    it.attempt++;
                    it.cancelRequested = false;
                    it.error = null;
                    it.progress = 0;
                    it.etaSeconds = -1;
                    it.status = DownloadItem.Status.QUEUED;
                }
            }
        }
        save(ctx);
        publish();
        DownloadService.start(ctx);
    }

    /** Quita una descarga del historial (cancelándola si seguía en curso). No borra el archivo. */
    public void remove(Context ctx, long id) {
        cancel(ctx, id);       // no hace nada si ya terminó
        synchronized (this) {
            Iterator<DownloadItem> iterator = items.iterator();
            while (iterator.hasNext()) if (iterator.next().id == id) { iterator.remove(); break; }
        }
        save(ctx);
        publish();
    }

    /** Borra el historial (no toca los archivos descargados). */
    public void clearFinished(Context ctx) {
        synchronized (this) {
            Iterator<DownloadItem> iterator = items.iterator();
            while (iterator.hasNext()) if (iterator.next().isFinished()) iterator.remove();
        }
        save(ctx);
        publish();
    }

    public void publish() {
        List<DownloadItem> copy;
        synchronized (this) { copy = new ArrayList<>(items); }
        live.postValue(copy);
    }
}
