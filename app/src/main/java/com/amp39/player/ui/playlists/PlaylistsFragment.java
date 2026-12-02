package com.amp39.player.ui.playlists;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.model.Playlist;
import com.amp39.player.data.model.PlaylistWithSongs;
import com.amp39.player.databinding.FragmentPlaylistsBinding;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/** Sección Listas de reproducción. */
public class PlaylistsFragment extends SectionFragment
        implements PlaylistsAdapter.OnPlaylistClickListener {

    private FragmentPlaylistsBinding binding;
    private PlaylistsAdapter adapter;
    private PlaylistsViewModel viewModel;
    private Playlist pendingCoverPlaylist;
    // True mientras se arrastra una lista: evita que LiveData pise el reordenamiento.
    private boolean isDragging = false;

    private final ActivityResultLauncher<String> coverPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null && pendingCoverPlaylist != null && viewModel != null) {
                    try {
                        requireContext().getContentResolver().takePersistableUriPermission(uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignored) {}
                    viewModel.updatePlaylistCover(pendingCoverPlaylist, uri.toString());
                    pendingCoverPlaylist = null;
                }
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPlaylistsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(PlaylistsViewModel.class);
        setupAdapter();
        viewModel.getPlaylists().observe(getViewLifecycleOwner(), playlists -> {
            if (isDragging) return;
            adapter.setItems(playlists != null ? playlists : new ArrayList<>());
            boolean empty = playlists == null || playlists.isEmpty();
            binding.rvPlaylists.setVisibility(empty ? View.GONE : View.VISIBLE);
            binding.tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        });
        binding.fabCreatePlaylist.setOnClickListener(v -> showCreatePlaylistDialog());
    }

    @Override
    public void onDestroyView() {
        binding.rvPlaylists.setAdapter(null);
        binding = null;
        isDragging = false;
        super.onDestroyView();
    }

    private void setupAdapter() {
        adapter = new PlaylistsAdapter(this);
        binding.rvPlaylists.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(requireContext(), 2));
        binding.rvPlaylists.setAdapter(adapter);
        setupDragAndDrop();
    }

    /**
     * Arrastrar y soltar para reordenar playlists: mantener presionada una
     * tarjeta la activa (isLongPressDragEnabled = true, sin necesidad de un
     * modo de reordenar separado ni un ícono de agarre), y se puede soltar en
     * cualquier posición de la grilla (arriba/abajo/izquierda/derecha).
     */
    private void setupDragAndDrop() {
        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN
                        | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {

            @Override
            public boolean isLongPressDragEnabled() { return true; }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int fromPos = from.getBindingAdapterPosition();
                int toPos   = to.getBindingAdapterPosition();
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) return false;
                isDragging = true;
                adapter.moveItem(fromPos, toPos);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) {}

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                isDragging = false;
                // Persistir el orden final
                List<Long> orderedIds = new ArrayList<>();
                for (PlaylistWithSongs pws : adapter.getItems()) orderedIds.add(pws.playlist.getId());
                viewModel.reorderPlaylists(orderedIds);
            }
        };

        new ItemTouchHelper(callback).attachToRecyclerView(binding.rvPlaylists);
    }

    private void showCreatePlaylistDialog() {
        TextInputLayout inputLayout = new TextInputLayout(requireContext());
        inputLayout.setHint(getString(R.string.new_playlist_hint));
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        EditText editText = new TextInputEditText(inputLayout.getContext());
        inputLayout.addView(editText);
        int padding = (int)(16 * getResources().getDisplayMetrics().density);
        inputLayout.setPadding(padding, padding / 2, padding, 0);

        new DynamicDialogBuilder(requireContext())
                .setTitle(getString(R.string.create_playlist))
                .setView(inputLayout)
                .setPositiveButton(getString(R.string.confirm), (dialog, which) -> {
                    String name = editText.getText() != null ? editText.getText().toString().trim() : "";
                    if (!name.isEmpty()) viewModel.createPlaylist(name);
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    @Override
    public void onPlaylistClick(PlaylistWithSongs playlistWithSongs) {
        Intent intent = new Intent(requireContext(), PlaylistDetailActivity.class);
        intent.putExtra(PlaylistDetailActivity.EXTRA_PLAYLIST_ID, playlistWithSongs.playlist.getId());
        openIntent(intent);
    }

    @Override
    public void onMoreClick(PlaylistWithSongs playlistWithSongs) {
        boolean hasCustomCover = playlistWithSongs.playlist.getCoverPath() != null;
        java.util.List<String> options = new java.util.ArrayList<>();
        options.add("Cambiar portada");
        if (hasCustomCover) options.add("Quitar portada personalizada");
        options.add(getString(R.string.delete_playlist));

        new DynamicDialogBuilder(requireContext())
                .setTitle(playlistWithSongs.playlist.getName())
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    String selected = options.get(which);
                    if (selected.equals("Cambiar portada")) {
                        pendingCoverPlaylist = playlistWithSongs.playlist;
                        coverPickerLauncher.launch("image/*");
                    } else if (selected.equals("Quitar portada personalizada")) {
                        // Vuelve a mostrarse automáticamente la carátula de la primera canción.
                        viewModel.removePlaylistCover(playlistWithSongs.playlist);
                    } else {
                        new DynamicDialogBuilder(requireContext())
                                .setTitle("¿Eliminar lista?")
                                .setMessage("Se eliminará \"" + playlistWithSongs.playlist.getName() + "\"")
                                .setPositiveButton("Eliminar",
                                        (d, w) -> viewModel.deletePlaylist(playlistWithSongs.playlist))
                                .setNegativeButton(getString(R.string.cancel), null)
                                .show();
                    }
                }).show();
    }
}
