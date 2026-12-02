package com.amp39.player.data.history;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/**
 * Anota una canción en el historial cuando de verdad se escuchó: 15 segundos, o la mitad
 * si es más corta. Saltar canciones rápidamente no cuenta.
 */
public final class PlayTracker implements Player.Listener {

    private static final long MIN_LISTEN_MS = 15_000;

    private final Context context;
    private final Player player;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long listenedMs;
    private long startedAt = -1;
    private boolean counted;

    private final Runnable check = this::count;

    public PlayTracker(Context context, Player player) {
        this.context = context.getApplicationContext();
        this.player = player;
    }

    @Override
    public void onMediaItemTransition(MediaItem item, int reason) {
        handler.removeCallbacks(check);
        listenedMs = 0;
        startedAt = -1;
        counted = false;
        if (player.isPlaying()) resume();
    }

    @Override
    public void onIsPlayingChanged(boolean playing) {
        if (playing) resume(); else pause();
    }

    public void release() { handler.removeCallbacks(check); }

    private void resume() {
        if (counted) return;
        handler.removeCallbacks(check);
        if (startedAt < 0) startedAt = SystemClock.elapsedRealtime();
        long elapsed = listenedMs + SystemClock.elapsedRealtime() - startedAt;
        handler.postDelayed(check, Math.max(0, threshold() - elapsed));
    }

    private void pause() {
        handler.removeCallbacks(check);
        if (startedAt >= 0) listenedMs += SystemClock.elapsedRealtime() - startedAt;
        startedAt = -1;
    }

    private long threshold() {
        long duration = player.getDuration();
        return duration > 0 ? Math.min(MIN_LISTEN_MS, duration / 2) : MIN_LISTEN_MS;
    }

    private void count() {
        MediaItem item = player.getCurrentMediaItem();
        if (counted || item == null) return;
        counted = true;
        try {
            PlayHistoryStore.get(context).record(Long.parseLong(item.mediaId));
        } catch (NumberFormatException ignored) {}
    }
}
