package com.amp39.player.ui.theme;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.palette.graphics.Palette;

import com.amp39.player.data.model.Song;
import com.amp39.player.ui.songs.SongsAdapter;
import com.amp39.player.utils.CoverSignatureManager;
import com.amp39.player.utils.PlayerManager;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

import java.util.List;

/**
 * Fuente única del color de la carátula que está sonando, compartida por todas las
 * pantallas. Publica null cuando hay que usar los colores del tema elegido (opción
 * desactivada, nada sonando o canción sin carátula). Se usa solo desde el hilo principal.
 */
public final class DynamicColorSource {

    private static final String PREFS = "dynamic_colors_prefs";
    private static final String KEY_ENABLED = "enabled";

    private static DynamicColorSource instance;

    private final Context context;
    private final SharedPreferences prefs;
    private final MutableLiveData<Integer> seed = new MutableLiveData<>(null);
    private Song song;
    private String loadedKey;
    private int generation;
    private CustomTarget<Bitmap> target;

    public static DynamicColorSource get(Context ctx) {
        if (instance == null) instance = new DynamicColorSource(ctx.getApplicationContext());
        return instance;
    }

    private DynamicColorSource(Context appContext) {
        context = appContext;
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        PlayerManager.getInstance().getCurrentSong().observeForever(current -> {
            song = current;
            refresh();
        });
        CoverSignatureManager.getInstance(appContext).getInvalidationEvent().observeForever(id -> {
            if (id != null && song != null && song.getId() == id) refresh();
        });
    }

    public LiveData<Integer> getSeed() { return seed; }

    public boolean isEnabled() { return prefs.getBoolean(KEY_ENABLED, true); }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        loadedKey = null;
        refresh();
    }

    private void refresh() {
        if (!isEnabled() || song == null) {
            cancelLoad();
            loadedKey = null;
            publish(null);
            return;
        }
        Object signature = CoverSignatureManager.getInstance(context).signatureFor(song.getId());
        String key = song.getId() + "|" + song.getCustomCoverPath() + "|" + signature.hashCode();
        if (key.equals(loadedKey)) return;
        cancelLoad();
        loadedKey = key;
        final int request = generation;
        target = new CustomTarget<Bitmap>(128, 128) {
            @Override
            public void onResourceReady(@NonNull Bitmap bitmap,
                                        @Nullable Transition<? super Bitmap> transition) {
                if (request != generation) return;
                // La copia es necesaria: Glide puede reutilizar el bitmap original.
                Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (copy == null) { publish(null); return; }
                Palette.from(copy).clearFilters().generate(palette -> {
                    if (request == generation) publish(pick(palette));
                });
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (request == generation) publish(null);
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) { }
        };
        Glide.with(context).asBitmap()
                .load(SongsAdapter.resolveCoverSource(song))
                .signature(CoverSignatureManager.getInstance(context).signatureFor(song.getId()))
                .into(target);
    }

    private void cancelLoad() {
        generation++;
        if (target != null) {
            Glide.with(context).clear(target);
            target = null;
        }
    }

    private static Integer pick(Palette palette) {
        if (palette == null) return null;
        List<Palette.Swatch> swatches = palette.getSwatches();
        int[] colors = new int[swatches.size()];
        int[] populations = new int[swatches.size()];
        for (int i = 0; i < swatches.size(); i++) {
            colors[i] = swatches.get(i).getRgb();
            populations[i] = swatches.get(i).getPopulation();
        }
        int index = DynamicPalette.pickSeed(colors, populations);
        return index < 0 ? null : colors[index];
    }

    private void publish(Integer value) {
        Integer old = seed.getValue();
        if (value == null ? old != null : !value.equals(old)) seed.setValue(value);
    }
}
