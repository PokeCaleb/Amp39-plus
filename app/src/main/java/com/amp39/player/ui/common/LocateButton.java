package com.amp39.player.ui.common;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.data.model.Song;
import com.amp39.player.utils.PlayerManager;

import java.util.function.LongToIntFunction;

/**
 * Botón "ir a la canción que suena" para cualquier lista de canciones. Aparece solo cuando
 * la canción actual está en la lista y no se ve en pantalla; al tocarlo, la lista se desplaza
 * hasta ella y la deja centrada.
 */
public final class LocateButton {

    private LocateButton() {}

    /** {@code findPosition}: posición de la canción con ese id en la lista mostrada, o -1. */
    public static void attach(LifecycleOwner owner, RecyclerView list, View button,
                              LongToIntFunction findPosition) {
        final Runnable refresh = () -> update(list, button, findPosition);

        PlayerManager.getInstance().getCurrentSong().observe(owner, s -> refresh.run());
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) { refresh.run(); }
        });
        // Cambios en el contenido (filtros, reordenar, recargar la biblioteca).
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) refresh.run();   // solo si cambió el tamaño
        });
        if (list.getAdapter() != null) {
            list.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override public void onChanged() { list.post(refresh); }
                @Override public void onItemRangeInserted(int s, int c) { list.post(refresh); }
                @Override public void onItemRangeRemoved(int s, int c) { list.post(refresh); }
                @Override public void onItemRangeMoved(int a, int b, int c) { list.post(refresh); }
            });
        }

        button.setOnClickListener(v -> {
            Song cur = PlayerManager.getInstance().getCurrentSongValue();
            if (cur == null) return;
            int pos = findPosition.applyAsInt(cur.getId());
            if (pos >= 0) scrollTo(list, pos);
        });
        button.setVisibility(View.GONE);
        button.setAlpha(0f);
        list.post(refresh);
    }

    private static void update(RecyclerView list, View button, LongToIntFunction find) {
        Song cur = PlayerManager.getInstance().getCurrentSongValue();
        int pos = cur != null ? find.applyAsInt(cur.getId()) : -1;
        boolean show = pos >= 0 && !isVisible(list, pos);
        Object last = button.getTag(com.amp39.player.R.id.dynamic_theme_listener);
        // Se llama en cada desplazamiento: solo se anima cuando el estado realmente cambia.
        if (last instanceof Boolean && (Boolean) last == show) return;
        button.setTag(com.amp39.player.R.id.dynamic_theme_listener, show);
        if (show) {
            if (button.getVisibility() != View.VISIBLE) {
                button.setVisibility(View.VISIBLE);
                button.setScaleX(0.6f);
                button.setScaleY(0.6f);
            }
            button.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160)
                    .withEndAction(null).start();
        } else if (button.getVisibility() == View.VISIBLE) {
            button.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(140)
                    .withEndAction(() -> {
                        // Podría haber vuelto a mostrarse mientras se animaba.
                        if (button.getAlpha() == 0f) button.setVisibility(View.GONE);
                    }).start();
        }
    }

    private static boolean isVisible(RecyclerView list, int pos) {
        RecyclerView.LayoutManager lm = list.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) return false;
        LinearLayoutManager l = (LinearLayoutManager) lm;
        int first = l.findFirstCompletelyVisibleItemPosition();
        int last = l.findLastCompletelyVisibleItemPosition();
        return first != RecyclerView.NO_POSITION && pos >= first && pos <= last;
    }

    private static void scrollTo(RecyclerView list, int pos) {
        RecyclerView.LayoutManager lm = list.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager)) { list.scrollToPosition(pos); return; }
        LinearLayoutManager l = (LinearLayoutManager) lm;
        int count = l.getItemCount();
        int first = l.findFirstVisibleItemPosition();
        // Si está muy lejos, se acerca de golpe y el último tramo se anima.
        if (first != RecyclerView.NO_POSITION && Math.abs(pos - first) > 20) {
            int near = pos > first ? Math.max(0, pos - 10) : Math.min(count - 1, pos + 10);
            l.scrollToPositionWithOffset(near, 0);
        }
        final Context ctx = list.getContext();
        LinearSmoothScroller scroller = new LinearSmoothScroller(ctx) {
            @Override
            public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd, int snap) {
                // Centrar la fila en la lista.
                return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2);
            }
            @Override
            protected float calculateSpeedPerPixel(DisplayMetrics dm) {
                return 60f / dm.densityDpi;
            }
        };
        scroller.setTargetPosition(pos);
        l.startSmoothScroll(scroller);
    }
}
