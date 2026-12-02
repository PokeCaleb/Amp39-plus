package com.amp39.player.utils;

import android.content.Context;
import android.widget.Toast;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;

/**
 * Al cambiar (o restablecer) el nombre de una canción, pregunta si el cambio también debe
 * escribirse en las etiquetas del archivo de audio original o quedarse solo dentro de la app.
 * Igual que CoverWriteConfirm, pero para el título. Si el sistema necesita permiso para
 * tocar el archivo (Android 11+), se pide justo después de que el usuario elija "Sí".
 *
 * Para .opus se salta el diálogo: la librería de etiquetas no lo soporta.
 */
public final class TitleWriteConfirm {

    private TitleWriteConfirm() {}

    public interface Decision {
        /** writeToFile = true solo si el usuario dijo "Sí" y (si hizo falta) concedió el permiso. */
        void onDecision(boolean writeToFile);
    }

    public static void ask(Context ctx, MediaStoreRequests requests, Song song, Decision callback) {
        if (TagWriter.isOpus(song.getPath())) {
            callback.onDecision(false);
            return;
        }
        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle(R.string.title_write_title)
                .setMessage(R.string.title_write_message)
                .setPositiveButton(R.string.title_write_yes, (d, w) ->
                        requests.requestWrite(song, granted -> {
                            if (!granted) {
                                Toast.makeText(ctx.getApplicationContext(),
                                        R.string.title_write_no_permission,
                                        Toast.LENGTH_LONG).show();
                            }
                            callback.onDecision(granted);
                        }))
                .setNegativeButton(R.string.title_write_no, (d, w) -> callback.onDecision(false))
                .setNeutralButton(R.string.cancel, null)
                .show();
    }
}
