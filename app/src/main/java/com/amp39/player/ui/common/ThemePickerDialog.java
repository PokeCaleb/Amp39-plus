package com.amp39.player.ui.common;

import android.app.Activity;
import android.content.Intent;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.amp39.player.R;
import com.amp39.player.ui.main.MainActivity;
import com.amp39.player.utils.ThemeManager;
import java.util.List;

/** Elegir el tema de color de la app. */
public final class ThemePickerDialog {

    private ThemePickerDialog() {}

    public static void show(Activity activity) {
        final List<String> keys = ThemeManager.availableKeys();
        String[] labels = new String[keys.size()];
        int checked = 0;
        String current = ThemeManager.getKey(activity);
        for (int i = 0; i < keys.size(); i++) {
            labels[i] = activity.getString(ThemeManager.labelRes(keys.get(i)));
            if (keys.get(i).equals(current)) checked = i;
        }
        new com.amp39.player.ui.theme.DynamicDialogBuilder(activity)
                .setTitle(R.string.theme_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    String chosen = keys.get(which);
                    d.dismiss();
                    if (!chosen.equals(ThemeManager.getKey(activity))) {
                        ThemeManager.setKey(activity, chosen);
                        restart(activity);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Vuelve a abrir la app desde cero, directamente en Ajustes, para aplicar el tema. No se usa
     * recreate(): así las secciones se construyen de nuevo en vez de restaurar su estado anterior.
     * La música no se interrumpe porque suena en el servicio.
     */
    private static void restart(Activity activity) {
        Intent intent = new Intent(activity, MainActivity.class)
                .putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
