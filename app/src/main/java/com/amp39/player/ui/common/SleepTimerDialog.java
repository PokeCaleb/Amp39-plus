package com.amp39.player.ui.common;

import android.content.Context;
import android.widget.Toast;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.amp39.player.R;
import com.amp39.player.utils.PlayerManager;
import java.util.ArrayList;
import java.util.List;

/** Elegir (o cancelar) el temporizador de apagado de la música. */
public final class SleepTimerDialog {

    private static final int[] MINUTES = {5, 10, 15, 30, 45, 60, 90};

    private SleepTimerDialog() {}

    public static void show(Context ctx) {
        final PlayerManager pm = PlayerManager.getInstance();
        Long remaining = pm.getSleepRemaining().getValue();
        final boolean active = remaining != null && remaining != -1L;

        final List<String> labels = new ArrayList<>();
        for (int m : MINUTES) labels.add(ctx.getString(R.string.sleep_minutes, m));
        labels.add(ctx.getString(R.string.sleep_end_of_track));
        if (active) labels.add(ctx.getString(R.string.sleep_cancel));

        String title = ctx.getString(R.string.sleep_title);
        if (active) {
            title += "\n" + (remaining == -2L
                    ? ctx.getString(R.string.sleep_active_end_of_track)
                    : ctx.getString(R.string.sleep_active_remaining, format(remaining)));
        }

        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle(title)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which < MINUTES.length) {
                        pm.startSleepTimer(MINUTES[which]);
                        Toast.makeText(ctx.getApplicationContext(),
                                ctx.getString(R.string.sleep_set, MINUTES[which]),
                                Toast.LENGTH_SHORT).show();
                    } else if (which == MINUTES.length) {
                        pm.startSleepAtEndOfTrack();
                        Toast.makeText(ctx.getApplicationContext(),
                                R.string.sleep_set_end_of_track, Toast.LENGTH_SHORT).show();
                    } else {
                        pm.cancelSleepTimer();
                        Toast.makeText(ctx.getApplicationContext(),
                                R.string.sleep_cancelled, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String format(long ms) {
        long totalSeconds = Math.max(0L, ms / 1000L);
        long h = totalSeconds / 3600L;
        long m = (totalSeconds % 3600L) / 60L;
        long s = totalSeconds % 60L;
        return h > 0 ? String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.getDefault(), "%d:%02d", m, s);
    }
}
