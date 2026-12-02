package com.amp39.player.data.history;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.util.ArrayList;
import java.util.List;

/** Guarda el historial en el teléfono y avisa a las pantallas cuando cambia. */
public final class PlayHistoryStore {

    private static final String PREFS = "play_history";
    private static final String KEY = "entries";

    private static PlayHistoryStore instance;

    private final SharedPreferences prefs;
    private final MutableLiveData<List<PlayHistory.Entry>> entries = new MutableLiveData<>();

    private PlayHistoryStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        entries.setValue(PlayHistory.parse(prefs.getString(KEY, "")));
    }

    /** Solo desde el hilo principal. */
    public static PlayHistoryStore get(Context context) {
        if (instance == null) instance = new PlayHistoryStore(context);
        return instance;
    }

    public LiveData<List<PlayHistory.Entry>> getEntries() { return entries; }

    public void record(long songId) {
        List<PlayHistory.Entry> current = entries.getValue();
        save(PlayHistory.add(current != null ? current : new ArrayList<>(),
                songId, System.currentTimeMillis()));
    }

    public void clear() { save(new ArrayList<>()); }

    private void save(List<PlayHistory.Entry> list) {
        entries.setValue(list);
        prefs.edit().putString(KEY, PlayHistory.serialize(list)).apply();
    }
}
