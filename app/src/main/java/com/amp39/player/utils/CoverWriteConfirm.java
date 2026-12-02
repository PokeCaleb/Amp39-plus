package com.amp39.player.utils;

import android.content.Context;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Diálogo reutilizable: al cambiar la carátula de una canción, pregunta si el
 * cambio debe escribirse también en el archivo de audio original, o solo
 * guardarse dentro de la app.
 *
 * Para archivos .opus se salta el diálogo directamente y se aplica "solo
 * app" — ya sabemos que la librería de tags (JAudioTagger) no soporta ese
 * formato, así que preguntar sería ofrecer una opción garantizada a fallar.
 */
public final class CoverWriteConfirm {

    private CoverWriteConfirm() {}

    public interface DecisionCallback {
        /** writeToFile = true si el usuario eligió "Sí" (escribir también en el archivo). */
        void onDecision(boolean writeToFile);
    }

    /**
     * Igual que {@link #ask(Context, String, DecisionCallback)}, pero además, si el usuario
     * elige "Sí" y el sistema exige permiso para modificar el archivo (Android 11+), lo pide.
     */
    public static void ask(Context ctx, MediaStoreRequests requests,
                           com.amp39.player.data.model.Song song, DecisionCallback callback) {
        ask(ctx, song.getPath(), writeToFile -> {
            if (!writeToFile) {
                callback.onDecision(false);
                return;
            }
            requests.requestWrite(song, granted -> {
                if (!granted) {
                    android.widget.Toast.makeText(ctx.getApplicationContext(),
                            "Sin permiso para modificar el archivo: la carátula se guardó solo en la app",
                            android.widget.Toast.LENGTH_LONG).show();
                }
                callback.onDecision(granted);
            });
        });
    }

    public static void ask(Context ctx, String songPath, DecisionCallback callback) {
        if (TagWriter.isOpus(songPath)) {
            callback.onDecision(false);
            return;
        }
        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle("Cambiar carátula")
                .setMessage("¿Quiere realizar el cambio en el archivo original?\n\n"
                        + "Sí: se cambia dentro de la app y en el archivo de audio.\n"
                        + "No: se cambia solo dentro de la app, el archivo original no se toca.")
                .setPositiveButton("Sí", (d, w) -> callback.onDecision(true))
                .setNegativeButton("No", (d, w) -> callback.onDecision(false))
                .setCancelable(false)
                .show();
    }
}
