package com.amp39.player.ui.common;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.ui.songs.SongsAdapter;
import com.amp39.player.utils.CoverSignatureManager;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.FitCenter;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;

/**
 * Carátulas de las listas y del reproductor pequeño: se muestran completas (sin
 * recorte) dentro de un espacio fijo, con las esquinas redondeadas sobre la imagen.
 */
public final class CoverLoader {

    private static final int CORNER_DP = 8;

    private CoverLoader() {}

    /**
     * Cancela la carga de una fila que se recicla. Al cerrarse la pantalla las listas reciclan
     * sus filas cuando ya está destruida: Glide lanza un error si se le llama en ese momento
     * y no hace falta, porque cancela solo todas las cargas de esa pantalla.
     */
    public static void clear(ImageView view) {
        Context context = view.getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                if (((Activity) context).isDestroyed()) return;
                break;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        view.setTag(R.id.cover_key, null);
        Glide.with(view.getContext()).clear(view);
    }

    /** Fila de una lista: si la fila ya muestra esa carátula, no se vuelve a cargar (sin parpadeo). */
    public static void load(ImageView view, Song song) { load(view, song, false); }

    /**
     * Reproductor pequeño: mientras llega la nueva carátula se queda la anterior en vez de
     * mostrar un instante la imagen por defecto.
     */
    public static void loadKeepingCurrent(ImageView view, Song song) { load(view, song, true); }

    private static void load(ImageView view, Song song, boolean keepCurrent) {
        Object signature = CoverSignatureManager.getInstance(view.getContext())
                .signatureFor(song.getId());
        String key = song.getId() + "|" + song.getCustomCoverPath() + "|" + signature;
        if (key.equals(view.getTag(R.id.cover_key)) && view.getDrawable() != null) return;
        view.setTag(R.id.cover_key, key);

        android.graphics.drawable.Drawable current = keepCurrent ? view.getDrawable() : null;
        if (!keepCurrent) {
            Glide.with(view).clear(view);
            view.setImageResource(R.drawable.ic_default_album_art);
        }
        // El tamaño sale del layout para que el radio de las esquinas sea siempre el mismo.
        ViewGroup.LayoutParams size = view.getLayoutParams();
        int radius = Math.round(CORNER_DP * view.getResources().getDisplayMetrics().density);
        Glide.with(view)
                .load(SongsAdapter.resolveCoverSource(song))
                .signature(CoverSignatureManager.getInstance(view.getContext())
                        .signatureFor(song.getId()))
                .override(size.width, size.height)
                .transform(new FitCenter(), new RoundedCorners(radius))
                .placeholder(current != null ? current
                        : view.getResources().getDrawable(R.drawable.ic_default_album_art, null))
                .error(R.drawable.ic_default_album_art)
                .dontAnimate()
                .into(view);
    }
}
