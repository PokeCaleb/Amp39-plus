package com.amp39.player.ui.common;

import android.content.Context;
import android.widget.EditText;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;

/** Diálogos reutilizables sobre una canción. Solo construyen la interfaz; no tocan datos. */
public final class SongDialogs {

    private SongDialogs() {}

    public interface RenameListener {
        /** newName = texto nuevo; null = "Restablecer original". */
        void onRename(String newName);
    }

    public interface DeleteListener {
        void onRemoveFromApp();
        void onDeleteFile();
    }

    public static void showRename(Context ctx, Song song, RenameListener listener) {
        TextInputLayout inputLayout = new TextInputLayout(ctx);
        inputLayout.setHint(ctx.getString(R.string.song_rename_hint));
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        EditText editText = new TextInputEditText(inputLayout.getContext());
        editText.setText(song.getDisplayTitle());
        editText.selectAll();
        inputLayout.addView(editText);
        int p = (int) (16 * ctx.getResources().getDisplayMetrics().density);
        inputLayout.setPadding(p, p / 2, p, 0);

        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle(R.string.song_rename_title)
                .setView(inputLayout)
                .setPositiveButton(R.string.song_rename_save, (d, w) -> {
                    String newName = editText.getText() != null
                            ? editText.getText().toString().trim() : "";
                    if (newName.isEmpty() || newName.equals(song.getDisplayTitle())) return;
                    listener.onRename(newName);
                })
                .setNeutralButton(R.string.song_rename_reset, (d, w) -> listener.onRename(null))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Elegir entre quitar la canción de la app o borrar también el archivo (con 2.ª confirmación). */
    public static void showDelete(Context ctx, Song song, DeleteListener listener) {
        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle(R.string.song_delete_title)
                .setMessage(ctx.getString(R.string.song_delete_choose, song.getDisplayTitle()))
                .setPositiveButton(R.string.song_delete_file_btn, (d, w) ->
                        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                                .setTitle(R.string.song_delete_confirm_title)
                                .setMessage(R.string.song_delete_confirm_msg)
                                .setPositiveButton(R.string.song_delete_confirm_btn,
                                        (d2, w2) -> listener.onDeleteFile())
                                .setNegativeButton(R.string.cancel, null)
                                .show())
                .setNeutralButton(R.string.song_remove_from_app, (d, w) -> listener.onRemoveFromApp())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
