package com.amp39.player.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.ui.theme.DynamicTheme;
import com.amp39.player.utils.ActivityTransitions;
import com.amp39.player.utils.PlayerManager;

import java.util.ArrayList;
import java.util.List;

/** Base de las secciones de la barra de navegación. */
public abstract class SectionFragment extends Fragment {

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // La sección puede crearse después de que la pantalla ya tomó los colores.
        view.post(() -> DynamicTheme.refresh(view));
    }

    /** Abre otra pantalla con la transición habitual. */
    protected void openScreen(Class<?> screen) {
        openIntent(new Intent(requireContext(), screen));
    }

    protected void openIntent(Intent intent) {
        startActivity(intent);
        ActivityTransitions.forward(requireActivity());
    }

    /**
     * Toca una canción: solo la reproduce dentro de {@code queue}. El reproductor completo
     * se abre únicamente tocando el mini player.
     */
    protected void playAndOpen(Song song, List<Song> queue) {
        PlayerManager pm = PlayerManager.getInstance();
        Song current = pm.getCurrentSongValue();
        if (current == null || current.getId() != song.getId()) {
            pm.playSong(song, new ArrayList<>(queue));
        } else if (!pm.isPlaying()) {
            pm.togglePlayPause();
        }
    }

    /** Los avisos se muestran por encima del reproductor pequeño. */
    protected View snackbarHost() {
        View host = requireActivity().findViewById(R.id.snackHost);
        return host != null ? host : requireView();
    }
}
