package com.amp39.player.ui.common;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Envuelve una fila que se desliza de lado (carruseles, filtros) para que ese gesto mueva
 * la fila y no cambie de sección. El gesto vertical sigue desplazando la pantalla.
 */
public class HorizontalSwipeGuard extends FrameLayout {

    private final int slop;
    private float startX;
    private float startY;

    public HorizontalSwipeGuard(Context context) {
        super(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /** Coloca un guardián alrededor de {@code row} sin cambiar su posición. */
    public static void wrap(View row) {
        ViewGroup parent = (ViewGroup) row.getParent();
        if (parent == null || parent instanceof HorizontalSwipeGuard) return;
        int index = parent.indexOfChild(row);
        ViewGroup.LayoutParams params = row.getLayoutParams();
        parent.removeViewAt(index);
        HorizontalSwipeGuard guard = new HorizontalSwipeGuard(row.getContext());
        guard.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        parent.addView(guard, index, params);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            startX = event.getX();
            startY = event.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(event.getX() - startX);
            float dy = Math.abs(event.getY() - startY);
            if (dy > slop && dy > dx) getParent().requestDisallowInterceptTouchEvent(false);
        }
        return false;
    }
}
