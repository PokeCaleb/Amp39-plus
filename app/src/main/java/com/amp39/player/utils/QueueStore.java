package com.amp39.player.utils;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/**
 * Guarda la cola de reproducción (ids, canción actual, posición, aleatorio y repetición) para
 * poder retomar donde se quedó al volver a abrir la app. Solo guarda ids: las canciones se
 * vuelven a leer de la base al restaurar, así que si alguna ya no existe simplemente se omite.
 */
public final class QueueStore {

    private static final String PREFS = "queue_state";
    private static final String KEY_IDS = "ids";
    private static final String KEY_INDEX = "index";
    private static final String KEY_POS = "position_ms";
    private static final String KEY_SHUFFLE = "shuffle";
    private static final String KEY_REPEAT = "repeat";

    private QueueStore() {}

    public static final class Saved {
        public final List<Long> ids;
        public final int index;
        public final long positionMs;
        public final boolean shuffle;
        public final int repeat;

        Saved(List<Long> ids, int index, long positionMs, boolean shuffle, int repeat) {
            this.ids = ids;
            this.index = index;
            this.positionMs = positionMs;
            this.shuffle = shuffle;
            this.repeat = repeat;
        }
    }

    public static void save(Context ctx, List<Long> ids, int index, long positionMs,
                            boolean shuffle, int repeat) {
        StringBuilder sb = new StringBuilder(ids.size() * 8);
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        prefs(ctx).edit()
                .putString(KEY_IDS, sb.toString())
                .putInt(KEY_INDEX, index)
                .putLong(KEY_POS, Math.max(0L, positionMs))
                .putBoolean(KEY_SHUFFLE, shuffle)
                .putInt(KEY_REPEAT, repeat)
                .apply();
    }

    /** Devuelve null si no hay nada guardado. */
    public static Saved load(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String raw = p.getString(KEY_IDS, "");
        if (raw == null || raw.isEmpty()) return null;
        List<Long> ids = new ArrayList<>();
        for (String part : raw.split(",")) {
            try { ids.add(Long.parseLong(part.trim())); } catch (NumberFormatException ignored) {}
        }
        if (ids.isEmpty()) return null;
        return new Saved(ids, p.getInt(KEY_INDEX, 0), p.getLong(KEY_POS, 0L),
                p.getBoolean(KEY_SHUFFLE, false), p.getInt(KEY_REPEAT, 0));
    }

    public static void clear(Context ctx) {
        prefs(ctx).edit().clear().apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
