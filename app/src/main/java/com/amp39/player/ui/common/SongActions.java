package com.amp39.player.ui.common;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import com.google.android.material.snackbar.Snackbar;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.utils.CoverWriteConfirm;
import com.amp39.player.utils.MediaStoreAccess;
import com.amp39.player.utils.MediaStoreRequests;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.TitleWriteConfirm;
import java.util.function.Supplier;

/**
 * Acciones sobre UNA canción que antes estaban copiadas en SongsActivity,
 * PlaylistDetailActivity y FavoritesActivity: borrar, renombrar y cambiar carátula.
 *
 * Cada pantalla crea una instancia como CAMPO (registra launchers de resultado, así que debe
 * existir antes de que la Activity pase a STARTED) y le da un {@link Host} con lo único que
 * cambia entre pantallas: su ViewModel, su adaptador y su vista raíz.
 *
 *     private final SongActions songActions = new SongActions(this, new SongActions.Host() { ... });
 *
 * Además la pantalla debe llamar a {@link #restoreState(Bundle)} en onCreate y a
 * {@link #saveState(Bundle)} en onSaveInstanceState (para no perder la canción pendiente del
 * selector de carátula si la Activity se recrea).
 */
public class SongActions {

    public interface Host {
        /** false cuando la pantalla ya se cerró (no se debe tocar la interfaz). */
        boolean isAlive();
        /** Vista donde anclar el Snackbar. */
        View snackbarAnchor();
        void deleteSong(Song song, boolean deleteFile, MusicRepository.Callback<Boolean> cb);
        void updateCustomTitle(Song song, String newTitle, boolean writeToFile);
        void updateSongCover(Song song, String coverUri, boolean writeToFile,
                             MusicRepository.CoverUpdateCallback cb);
        /** Refresca la carátula de esa canción en la lista de la pantalla. */
        void invalidateCover(long songId);
    }

    private static final String STATE_PENDING_COVER = "pending_cover_song_id";

    private final Supplier<Context> context;
    private final Host host;
    private final MediaStoreRequests mediaRequests;
    private final ActivityResultLauncher<String> coverPicker;
    private Song pendingCoverSong;
    private long pendingCoverSongId = -1L;

    public SongActions(ComponentActivity activity, Host host) {
        this(activity, () -> activity, host);
    }

    public static SongActions forFragment(Fragment fragment, Host host) {
        return new SongActions(fragment, fragment::requireContext, host);
    }

    private SongActions(ActivityResultCaller caller, Supplier<Context> context, Host host) {
        this.context = context;
        this.host = host;
        this.mediaRequests = new MediaStoreRequests(caller, context);
        this.coverPicker = caller.registerForActivityResult(
                new ActivityResultContracts.GetContent(), this::onCoverPicked);
    }

    // ── Estado (rotación / poca memoria) ───────────────────────────────────────

    public void saveState(Bundle outState) {
        outState.putLong(STATE_PENDING_COVER, pendingCoverSongId);
    }

    public void restoreState(Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            pendingCoverSongId = savedInstanceState.getLong(STATE_PENDING_COVER, -1L);
        }
    }

    // ── Carátula ───────────────────────────────────────────────────────────────

    public void pickCover(Song song) {
        pendingCoverSong = song;
        pendingCoverSongId = song.getId();
        coverPicker.launch("image/*");
    }

    private void onCoverPicked(Uri uri) {
        if (uri == null) return;
        if (pendingCoverSong != null) {
            handlePickedCover(pendingCoverSong, uri);
            return;
        }
        // La Activity se recreó mientras se elegía la imagen: se recupera la canción por id.
        if (pendingCoverSongId == -1L) return;
        MusicRepository.getInstance(context.get()).getSongByIdAsync(pendingCoverSongId, s -> {
            if (s != null && host.isAlive()) handlePickedCover(s, uri);
        });
    }

    private void handlePickedCover(final Song songRef, final Uri uri) {
        try {
            context.get().getContentResolver().takePersistableUriPermission(uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}

        // 1. Invalidar Glide ya para que la lista refleje el cambio visual.
        host.invalidateCover(songRef.getId());

        // 2. Preguntar si también debe escribirse en el archivo original (se salta en .opus).
        CoverWriteConfirm.ask(context.get(), mediaRequests, songRef, writeToFile ->
                host.updateSongCover(songRef, uri.toString(), writeToFile, (songId, localPath) -> {
                    host.invalidateCover(songId);
                    Song playing = PlayerManager.getInstance().getCurrentSongValue();
                    if (playing != null && playing.getId() == songId) {
                        songRef.setCustomCoverPath(localPath);
                        PlayerManager.getInstance().updateCurrentSongCover(songRef);
                    }
                }));
    }

    // ── Cola ───────────────────────────────────────────────────────────────────

    /** "Reproducir a continuación". */
    public void playNext(Song song) {
        PlayerManager.getInstance().addNext(song);
        snack(R.string.queue_added_next);
    }

    /** "Agregar a la cola" (al final). */
    public void addToQueue(Song song) {
        PlayerManager.getInstance().addToEnd(song);
        snack(R.string.queue_added_end);
    }

    // ── Renombrar ──────────────────────────────────────────────────────────────

    public void showRenameDialog(Song song) {
        SongDialogs.showRename(context.get(), song, newName ->
                TitleWriteConfirm.ask(context.get(), mediaRequests, song, writeToFile -> {
                    host.updateCustomTitle(song, newName, writeToFile);
                    syncPlayerManagerTitle(song, newName);
                }));
    }

    /**
     * Si la canción renombrada es la que suena ahora, refresca de inmediato el MediaItem activo;
     * si no, la notificación / pantalla de bloqueo mostraría el nombre viejo hasta el siguiente
     * cambio de canción.
     */
    private void syncPlayerManagerTitle(Song song, String newTitle) {
        PlayerManager pm = PlayerManager.getInstance();
        Song playing = pm.getCurrentSongValue();
        if (playing != null && playing.getId() == song.getId()) {
            song.setCustomTitle(newTitle);
            pm.updateCurrentSongMetadata(song);
        }
    }

    // ── Borrar ─────────────────────────────────────────────────────────────────

    public void showDeleteDialog(Song song) {
        SongDialogs.showDelete(context.get(), song, new SongDialogs.DeleteListener() {
            @Override public void onRemoveFromApp() { deleteSong(song, false); }
            @Override public void onDeleteFile()    { deleteSong(song, true); }
        });
    }

    public void deleteSong(Song song, boolean deleteFile) {
        // Android 11+: para archivos de MediaStore el sistema pide su propia confirmación y es
        // él quien borra el archivo; solo después se quita la canción de la app.
        if (deleteFile && MediaStoreAccess.needsUserGrant(song)) {
            mediaRequests.requestDelete(song, deleted -> {
                if (!host.isAlive()) return;
                if (!deleted) {
                    snack(R.string.song_file_not_deleted);
                    return;
                }
                PlayerManager.getInstance().removeFromQueue(song.getId());
                host.deleteSong(song, false, success -> snack(R.string.song_file_deleted));
            });
            return;
        }
        // Quita la canción de la cola; si sonaba, pasa a la siguiente (o se detiene).
        PlayerManager.getInstance().removeFromQueue(song.getId());
        host.deleteSong(song, deleteFile, success -> {
            int msg = deleteFile
                    ? (success ? R.string.song_file_deleted : R.string.song_removed_file_failed)
                    : R.string.song_removed_from_app;
            snack(msg);
        });
    }

    private void snack(int messageRes) {
        if (!host.isAlive()) return; // la pantalla ya se cerró
        Snackbar.make(host.snackbarAnchor(), messageRes, Snackbar.LENGTH_SHORT).show();
    }
}
