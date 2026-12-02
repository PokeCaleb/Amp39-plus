package com.amp39.player.ui.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.amp39.player.ui.common.BaseActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;

/** Ventana emergente con esquinas amplias y los colores de la pantalla actual. */
public class DynamicDialogBuilder extends MaterialAlertDialogBuilder {

    private static final int CORNER_DP = 28;

    private final DynamicTheme theme;

    public DynamicDialogBuilder(@NonNull Context context) {
        super(context);
        BaseActivity activity = DynamicTheme.activityOf(context);
        theme = activity != null ? activity.getDynamicTheme() : null;
    }

    @NonNull
    @Override
    public AlertDialog create() {
        Drawable background = getBackground();
        if (theme != null && background instanceof MaterialShapeDrawable) {
            MaterialShapeDrawable shape = (MaterialShapeDrawable) background;
            shape.setFillColor(ColorStateList.valueOf(theme.palette().card));
            shape.setCornerSize(
                    CORNER_DP * getContext().getResources().getDisplayMetrics().density);
        }
        AlertDialog dialog = super.create();
        Window window = dialog.getWindow();
        if (theme != null && window != null) {
            View decor = window.getDecorView();
            // Las filas de las listas se crean al dibujar: se pintan justo antes.
            decor.getViewTreeObserver().addOnPreDrawListener(() -> {
                theme.paintDialog(decor);
                return true;
            });
        }
        return dialog;
    }
}
