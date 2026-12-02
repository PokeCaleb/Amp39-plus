package com.amp39.player.ui.favorites;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.databinding.FragmentFavoritesBinding;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.common.SongActions;
import com.amp39.player.ui.playlists.AddToPlaylistBottomSheet;
import com.amp39.player.ui.songs.SongsAdapter;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.amp39.player.utils.CoverSignatureManager;
import com.amp39.player.utils.PlayerManager;

import java.util.ArrayList;
import java.util.List;

/** Sección Favoritos. */
public class FavoritesFragment extends SectionFragment implements SongsAdapter.OnSongClickListener {

    private final SongActions songActions = SongActions.forFragment(this, new SongActions.Host() {
        @Override public boolean isAlive() { return binding != null; }
        @Override public View snackbarAnchor() { return snackbarHost(); }
        @Override public void deleteSong(Song song, boolean deleteFile,
                MusicRepository.Callback<Boolean> cb) {
            viewModel.deleteSong(song, deleteFile, cb);
        }
        @Override public void updateCustomTitle(Song song, String newTitle, boolean writeToFile) {
            viewModel.updateCustomTitle(song, newTitle, requireActivity(), writeToFile);
        }
        @Override public void updateSongCover(Song song, String coverUri, boolean writeToFile,
                MusicRepository.CoverUpdateCallback cb) {
            viewModel.updateSongCover(song, coverUri, writeToFile, cb);
        }
        @Override public void invalidateCover(long songId) {
            if (binding != null) adapter.invalidateCover(requireContext(), songId);
        }
    });

    private FragmentFavoritesBinding binding;
    private SongsAdapter adapter;
    private FavoritesViewModel viewModel;
    private List<Song> currentSongs = new ArrayList<>();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        songActions.restoreState(savedInstanceState);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFavoritesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(FavoritesViewModel.class);

        adapter = new SongsAdapter(this);
        // Al quitar el corazón se escribe en la base y la lista se actualiza sola.
        adapter.setFavoriteListener((song, newState) -> viewModel.setFavorite(song, newState));
        binding.rvFavorites.setAdapter(adapter);
        binding.rvFavorites.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvFavorites.setHasFixedSize(true);

        binding.btnSongCount.setOnClickListener(v -> binding.rvFavorites.scrollToPosition(0));
        com.amp39.player.ui.common.LocateButton.attach(getViewLifecycleOwner(), binding.rvFavorites,
                binding.fabLocate, id -> {
                    List<Song> shown = adapter.getCurrentList();
                    for (int i = 0; i < shown.size(); i++) {
                        if (shown.get(i).getId() == id) return i;
                    }
                    return -1;
                });

        viewModel.getFavorites().observe(getViewLifecycleOwner(), songs -> {
            currentSongs = songs != null ? songs : new ArrayList<>();
            adapter.submitList(new ArrayList<>(currentSongs));
            Song playing = PlayerManager.getInstance().getCurrentSongValue();
            if (playing != null) adapter.setCurrentlyPlayingId(playing.getId());
            boolean empty = currentSongs.isEmpty();
            binding.rvFavorites.setVisibility(empty ? View.GONE : View.VISIBLE);
            binding.tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            binding.countBar.setVisibility(empty ? View.GONE : View.VISIBLE);
            binding.btnSongCount.setText(
                    getString(R.string.songs_count, currentSongs.size()));
        });
        PlayerManager.getInstance().getCurrentSong().observe(getViewLifecycleOwner(), song ->
                adapter.setCurrentlyPlayingId(song != null ? song.getId() : -1));
        CoverSignatureManager.getInstance(requireContext()).getInvalidationEvent()
                .observe(getViewLifecycleOwner(), songId -> {
                    if (songId != null) adapter.notifyCoverChanged(songId);
                });
    }

    @Override
    public void onDestroyView() {
        binding.rvFavorites.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onSongClick(Song song, int position) {
        List<Song> shown = adapter.getCurrentList();
        playAndOpen(song, shown.isEmpty() ? currentSongs : shown);
    }

    @Override
    public void onMoreClick(Song song, int position) {
        String[] options = {
            getString(R.string.queue_play_next),
            getString(R.string.queue_add_to_end),
            getString(R.string.add_to_playlist),
            getString(R.string.change_cover),
            "Cambiar nombre",
            "Eliminar canción"
        };
        new DynamicDialogBuilder(requireContext())
                .setTitle(song.getDisplayTitle())
                .setItems(options, (d, w) -> {
                    if (w == 0) songActions.playNext(song);
                    else if (w == 1) songActions.addToQueue(song);
                    else if (w == 2) AddToPlaylistBottomSheet.newInstance(song)
                            .show(requireActivity().getSupportFragmentManager(), "add");
                    else if (w == 3) songActions.pickCover(song);
                    else if (w == 4) songActions.showRenameDialog(song);
                    else songActions.showDeleteDialog(song);
                }).show();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        songActions.saveState(outState);
    }
}
