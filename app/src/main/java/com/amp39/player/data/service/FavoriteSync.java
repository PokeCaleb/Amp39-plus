package com.amp39.player.data.service;

import android.content.Context;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.AppDatabase;
import com.amp39.player.data.repository.SongDao;
import com.amp39.player.ui.widget.PlayerWidgetProvider;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Punto único para marcar o quitar favoritos desde fuera de las pantallas (widget y
 * notificación) y para avisar a quien muestre el estado del corazón (widget, notificación).
 */
public final class FavoriteSync {

    public interface Listener { void onChanged(long songId, boolean favorite); }
    public interface Result { void onResult(boolean favorite); }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private FavoriteSync() {}

    public static void add(Listener l) { LISTENERS.addIfAbsent(l); }

    public static void remove(Listener l) { LISTENERS.remove(l); }

    /** Se llama cuando cambia el favorito de una canción, venga de donde venga el cambio. */
    public static void notifyChanged(Context ctx, long songId, boolean favorite) {
        try { PlayerWidgetProvider.onFavoriteChanged(ctx, songId, favorite); } catch (Exception ignored) {}
        for (Listener l : LISTENERS) l.onChanged(songId, favorite);
    }

    /** Invierte el favorito de la canción (lee el valor real en la base de datos). */
    public static void toggleAsync(Context ctx, long songId) {
        if (songId <= 0) return;
        final Context app = ctx.getApplicationContext();
        IO.execute(() -> {
            try {
                SongDao dao = AppDatabase.getInstance(app).songDao();
                Song s = dao.getSongById(songId);
                if (s == null) return;
                boolean now = !s.isFavorite();
                dao.setFavoriteWithOrder(songId, now, now ? System.currentTimeMillis() : 0L);
                notifyChanged(app, songId, now);
            } catch (Exception ignored) {}
        });
    }

    /** Lee en segundo plano si la canción es favorita (el resultado llega en ese mismo hilo). */
    public static void queryAsync(Context ctx, long songId, Result cb) {
        if (songId <= 0) return;
        final Context app = ctx.getApplicationContext();
        IO.execute(() -> {
            try {
                Song s = AppDatabase.getInstance(app).songDao().getSongById(songId);
                if (s != null) cb.onResult(s.isFavorite());
            } catch (Exception ignored) {}
        });
    }
}
