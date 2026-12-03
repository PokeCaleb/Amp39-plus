package com.amp39.player.ui.playlists;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.amp39.player.ui.common.BaseActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.amp39.player.R;
import com.amp39.player.data.model.PlaylistWithSongs;
import com.amp39.player.data.model.Song;
import com.amp39.player.databinding.ActivityPlaylistDetailBinding;
import com.amp39.player.ui.player.PlayerActivity;
import com.amp39.player.utils.ActivityTransitions;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.ViewAnimUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PlaylistDetailActivity extends BaseActivity
        implements PlaylistSongsAdapter.Listener {
    private final com.amp39.player.ui.common.SongActions songActions =
            new com.amp39.player.ui.common.SongActions(this, new com.amp39.player.ui.common.SongActions.Host() {
                @Override public boolean isAlive() { return binding != null; }
                @Override public android.view.View snackbarAnchor() { return binding.getRoot(); }
                @Override public void deleteSong(com.amp39.player.data.model.Song song, boolean deleteFile,
                        com.amp39.player.data.repository.MusicRepository.Callback<Boolean> cb) {
                    viewModel.deleteSong(song, deleteFile, cb);
                }
                @Override public void updateCustomTitle(com.amp39.player.data.model.Song song,
                        String newTitle, boolean writeToFile) {
                    viewModel.updateCustomTitle(song, newTitle, PlaylistDetailActivity.this, writeToFile);
                }
                @Override public void updateSongCover(com.amp39.player.data.model.Song song,
                        String coverUri, boolean writeToFile,
                        com.amp39.player.data.repository.MusicRepository.CoverUpdateCallback cb) {
                    viewModel.updateSongCover(song, coverUri, writeToFile, cb);
                }
                @Override public void invalidateCover(long songId) { adapter.invalidateCover(PlaylistDetailActivity.this, songId); }
            });


    public static final String EXTRA_PLAYLIST_ID = "playlist_id";

    private ActivityPlaylistDetailBinding binding;
    private PlaylistDetailViewModel viewModel;
    private PlaylistSongsAdapter adapter;
    private ItemTouchHelper itemTouchHelper;
    private long playlistId;
    private PlaylistWithSongs currentPlaylist;

    private boolean reorderMode = false;
    // True while ItemTouchHelper is actively dragging — blocks LiveData updates
    private boolean isDragging = false;

    private final ActivityResultLauncher<String> coverPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null && currentPlaylist != null)
                    viewModel.updatePlaylistCover(currentPlaylist.playlist, uri.toString());
            });

    @Override
    protected boolean usesDynamicColors() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        songActions.restoreState(savedInstanceState);
        binding = ActivityPlaylistDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        playlistId = getIntent().getLongExtra(EXTRA_PLAYLIST_ID, -1);
        if (playlistId == -1) { finish(); return; }

        // Do NOT call setSupportActionBar — it hijacks menu item clicks.
        // Handle navigation and menu directly on the toolbar object.
        binding.toolbar.setNavigationOnClickListener(v -> {
            finish();
            ActivityTransitions.back(this);
        });

        viewModel = new ViewModelProvider(this,
                new PlaylistDetailViewModelFactory(getApplication(), playlistId))
                .get(PlaylistDetailViewModel.class);

        setupAdapter();
        setupDragAndDrop();
        observeViewModel();
        setupButtons();
        setupMenu();
        observeCurrentSong();
        observeMiniPlayer();
        observeCoverInvalidation();
    }

    // ── Adapter ───────────────────────────────────────────────────────────────

    private void setupAdapter() {
        adapter = new PlaylistSongsAdapter(this);
        binding.rvPlaylistSongs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvPlaylistSongs.setAdapter(adapter);
        binding.rvPlaylistSongs.setHasFixedSize(false);
        com.amp39.player.ui.common.LocateButton.attach(this, binding.rvPlaylistSongs,
                binding.fabLocate, id -> {
                    List<Song> shown = adapter.getSongs();
                    for (int i = 0; i < shown.size(); i++) {
                        if (shown.get(i).getId() == id) return i;
                    }
                    return -1;
                });

        Song playing = PlayerManager.getInstance().getCurrentSongValue();
        if (playing != null) adapter.setCurrentlyPlayingId(playing.getId());
    }

    // ── Drag & Drop ───────────────────────────────────────────────────────────

    private void setupDragAndDrop() {
        ItemTouchHelper.Callback callback = new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {

            @Override
            public boolean isLongPressDragEnabled() { return false; }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                int fromPos = from.getBindingAdapterPosition();
                int toPos   = to.getBindingAdapterPosition();
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) return false;
                isDragging = true;
                adapter.moveItem(fromPos, toPos);   // mutates internal list + notifyItemMoved
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) {}

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                isDragging = false;
                // Persist final order to DB
                List<Long> orderedIds = new ArrayList<>();
                for (Song s : adapter.getSongs()) orderedIds.add(s.getId());
                viewModel.reorderSongs(playlistId, orderedIds);
            }
        };

        itemTouchHelper = new ItemTouchHelper(callback);
        itemTouchHelper.attachToRecyclerView(binding.rvPlaylistSongs);
    }

    // ── ViewModel observation ─────────────────────────────────────────────────

    private void observeViewModel() {
        viewModel.getPlaylist().observe(this, pws -> {
            if (pws == null) return;
            currentPlaylist = pws;
            binding.tvPlaylistName.setText(pws.playlist.getName());

            List<Song> junctionSongs = pws.songs != null ? pws.songs : new ArrayList<>();
            Object coverSource = null;
            String sig = "default";
            boolean hasCustomCover = pws.playlist.getCoverPath() != null;
            if (hasCustomCover) {
                Object[] resolved = PlaylistsAdapter.resolvePlaylistCoverSourceAndSignature(
                        pws.playlist.getCoverPath());
                coverSource = resolved[0];
                sig = (String) resolved[1];
            } else if (!junctionSongs.isEmpty()) {
                // FIX: usar la primera canción REAL según su posición (ver
                // PlaylistWithSongs#getFirstSongByPosition) — junctionSongs.get(0)
                // no tiene garantía de reflejar el orden real de la lista, así que
                // la portada automática podía "cambiar sola" al agregar una canción
                // nueva (Room reordena internamente esa lista sin avisar).
                com.amp39.player.data.model.Song first = pws.getFirstSongByPosition();
                coverSource = com.amp39.player.ui.songs.SongsAdapter.resolveCoverSource(first);
                sig = first.getId() + ":" + (first.getCustomCoverPath() != null
                        ? first.getCustomCoverPath() : "");
            }
            Glide.with(this).load(coverSource)
                    .signature(new com.bumptech.glide.signature.ObjectKey(sig))
                    .placeholder(R.drawable.ic_default_album_art)
                    .error(R.drawable.ic_default_album_art)
                    .centerCrop()
                    .into(binding.ivPlaylistHeader);

            android.view.MenuItem removeCoverItem =
                    binding.toolbar.getMenu().findItem(R.id.action_remove_cover);
            if (removeCoverItem != null) removeCoverItem.setVisible(hasCustomCover);
        });

        viewModel.getDirectSongs().observe(this, songs -> {
            // Never overwrite the adapter while the user is dragging
            if (isDragging) return;

            if (songs == null) songs = new ArrayList<>();
            int count = songs.size();
            binding.tvSongCount.setText(count == 1 ? "1 canción" : count + " canciones");

            adapter.setSongs(songs);   // replaces internal list and notifyDataSetChanged

            Song playing = PlayerManager.getInstance().getCurrentSongValue();
            if (playing != null) adapter.setCurrentlyPlayingId(playing.getId());

            if (currentPlaylist != null) currentPlaylist.songs = songs;
            // Si esta lista es la que suena, la cola sigue el nuevo orden sin cortar la canción.
            PlayerManager.getInstance().syncPlaylistOrder(playlistId, songs);
            binding.btnPlayAll.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            binding.btnShuffleAll.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        });
    }

    // ── Buttons & menus ───────────────────────────────────────────────────────

    private void setupButtons() {
        binding.fabAddSongs.setOnClickListener(v ->
                AddSongsToPlaylistBottomSheet.newInstance(playlistId)
                        .show(getSupportFragmentManager(), "add_songs"));

        binding.btnPlayAll.setOnClickListener(v -> {
            List<Song> list = adapter.getSongs();
            if (!list.isEmpty()) {
                PlayerManager.getInstance().playPlaylist(playlistId, list.get(0), list);
            }
        });

        binding.btnShuffleAll.setOnClickListener(v -> {
            List<Song> shuffled = new ArrayList<>(adapter.getSongs());
            if (!shuffled.isEmpty()) {
                Collections.shuffle(shuffled);
                PlayerManager.getInstance().playPlaylist(playlistId, shuffled.get(0), shuffled);
            }
        });
    }

    private void setupMenu() {
        binding.toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_rename)        { showRenameDialog();   return true; }
            if (id == R.id.action_delete)        { showDeleteDialog();   return true; }
            if (id == R.id.action_reorder)       { enterReorderMode();   return true; }
            if (id == R.id.action_change_cover)  { coverPickerLauncher.launch("image/*"); return true; }
            if (id == R.id.action_remove_cover)  { removePlaylistCover(); return true; }
            return false;
        });

        // Botón palomita para confirmar el reorden — visible solo en modo reorder
        binding.fabConfirmReorder.setOnClickListener(v -> exitReorderMode());
    }

    /**
     * Quita la portada personalizada de la playlist — vuelve a mostrarse
     * automáticamente la carátula de la primera canción de la lista.
     */
    private void removePlaylistCover() {
        if (currentPlaylist == null || currentPlaylist.playlist.getCoverPath() == null) return;
        viewModel.removePlaylistCover(currentPlaylist.playlist);
    }

    private void enterReorderMode() {
        reorderMode = true;
        adapter.setShowDragHandles(true);
        binding.fabAddSongs.setVisibility(View.GONE);
        binding.fabConfirmReorder.setVisibility(View.VISIBLE);
        com.google.android.material.snackbar.Snackbar.make(
                binding.getRoot(), "Arrastra ≡ para reordenar", 
                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
    }

    private void exitReorderMode() {
        reorderMode = false;
        adapter.setShowDragHandles(false);
        binding.fabConfirmReorder.setVisibility(View.GONE);
        binding.fabAddSongs.setVisibility(View.VISIBLE);
        // Persistir el orden final
        List<Long> orderedIds = new ArrayList<>();
        for (Song s : adapter.getSongs()) orderedIds.add(s.getId());
        viewModel.reorderSongs(playlistId, orderedIds);
        com.google.android.material.snackbar.Snackbar.make(
                binding.getRoot(), "Orden guardado", 
                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
    }

    private void showRenameDialog() {
        if (currentPlaylist == null) return;
        TextInputLayout inputLayout = new TextInputLayout(this);
        inputLayout.setHint("Nuevo nombre");
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        EditText editText = new TextInputEditText(inputLayout.getContext());
        editText.setText(currentPlaylist.playlist.getName());
        inputLayout.addView(editText);
        int p = (int)(16 * getResources().getDisplayMetrics().density);
        inputLayout.setPadding(p, p / 2, p, 0);

        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle("Renombrar lista")
                .setView(inputLayout)
                .setPositiveButton(getString(R.string.confirm), (d, w) -> {
                    String name = editText.getText() != null
                            ? editText.getText().toString().trim() : "";
                    if (!name.isEmpty()) viewModel.renamePlaylist(currentPlaylist.playlist, name);
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void showDeleteDialog() {
        if (currentPlaylist == null) return;
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle("¿Eliminar lista?")
                .setMessage("Se eliminará \"" + currentPlaylist.playlist.getName() + "\"")
                .setPositiveButton("Eliminar", (d, w) -> {
                    viewModel.deletePlaylist(currentPlaylist.playlist);
                    finish();
                    ActivityTransitions.back(this);
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    // ── PlaylistSongsAdapter.Listener ─────────────────────────────────────────

    @Override
    public void onSongClick(Song song, int position) {
        PlayerManager pm = PlayerManager.getInstance();
        Song currentlyPlaying = pm.getCurrentSongValue();
        if (currentlyPlaying != null && currentlyPlaying.getId() == song.getId()) {
            if (!pm.isPlaying()) pm.togglePlayPause();
            return;
        }
        List<Song> list = adapter.getSongs();
        if (!list.isEmpty()) {
            pm.playPlaylist(playlistId, song, new ArrayList<>(list));
        }
    }

    @Override
    public void onMoreClick(Song song, int position) {
        String[] options = {
            getString(R.string.queue_play_next),
            getString(R.string.queue_add_to_end),
            "Agregar a lista",
            "Cambiar carátula",
            "Cambiar nombre",
            "Eliminar canción",
            "Quitar de la lista"
        };
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle(song.getDisplayTitle())
                .setItems(options, (d, w) -> {
                    if (w == 0) songActions.playNext(song);
                    else if (w == 1) songActions.addToQueue(song);
                    else if (w == 2) AddToPlaylistBottomSheet.newInstance(song)
                            .show(getSupportFragmentManager(), "add");
                    else if (w == 3) songActions.pickCover(song);
                    else if (w == 4) songActions.showRenameDialog(song);
                    else if (w == 5) songActions.showDeleteDialog(song);
                    else viewModel.removeSong(playlistId, song.getId());
                }).show();
    }

    @Override
    public void onFavoriteClick(Song song, boolean newState) { viewModel.setFavorite(song, newState); }

    @Override
    public void onDragStart(RecyclerView.ViewHolder holder) {
        itemTouchHelper.startDrag(holder);
    }

    // ── Other observers ───────────────────────────────────────────────────────

    private void observeCurrentSong() {
        PlayerManager.getInstance().getCurrentSong().observe(this, song -> {
            long id = song != null ? song.getId() : -1;
            adapter.setCurrentlyPlayingId(id);
        });
    }

    /**
     * FIX: si la carátula de una canción cambia desde OTRA pantalla (por ejemplo
     * desde el reproductor, al estar escuchando una canción de esta misma lista),
     * antes esta lista nunca se enteraba — el cambio se veía en todas partes
     * menos aquí. CoverSignatureManager ahora emite un evento global cada vez
     * que se invalida una carátula, sin importar quién lo hizo.
     */
    private void observeCoverInvalidation() {
        com.amp39.player.utils.CoverSignatureManager.getInstance(this).getInvalidationEvent()
                .observe(this, songId -> {
                    if (songId != null) adapter.notifyCoverChanged(songId);
                });
    }

    private void observeMiniPlayer() {
        PlayerManager pm = PlayerManager.getInstance();
        pm.getCurrentSong().observe(this, song -> {
            if (song == null) { com.amp39.player.utils.ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, false); return; }
            com.amp39.player.utils.ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, true);
            binding.tvMiniTitle.setText(song.getDisplayTitle()); // FIX: mostraba el título original, no el personalizado
            binding.tvMiniArtist.setText(song.getArtist());
            com.amp39.player.ui.common.CoverLoader.loadKeepingCurrent(binding.ivMiniCover, song);
        });
        pm.getIsPlaying().observe(this, playing ->
                binding.btnMiniPlayPause.setImageResource(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play));
        com.amp39.player.ui.common.MiniPlayerSwipe.attach(binding.miniPlayer, () -> {
            startActivity(new Intent(this, PlayerActivity.class));
            ActivityTransitions.forward(this);
        }, binding.ivMiniCover, binding.tvMiniTitle, binding.tvMiniArtist);
        binding.btnMiniPlayPause.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.togglePlayPause(); });
        binding.btnMiniNext.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playNext(); });
        binding.btnMiniPrevious.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playPrevious(); });
    }

    private final android.os.Handler miniProgressHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable miniProgressRunnable = new Runnable() {
        @Override public void run() {
            if (binding != null && binding.miniPlayer.getVisibility() == View.VISIBLE) {
                long dur = PlayerManager.getInstance().getDuration();
                long pos = PlayerManager.getInstance().getPositionMs();
                if (dur > 0) binding.miniPlayerProgress.setProgress((int) ((pos * 1000L) / dur));
            }
            miniProgressHandler.postDelayed(this, 500);
        }
    };

    private void startMiniProgressUpdater() {
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        miniProgressHandler.post(miniProgressRunnable);
    }

    @Override
    protected void onSaveInstanceState(android.os.Bundle outState) {
        super.onSaveInstanceState(outState);
        songActions.saveState(outState);
    }

    // El sondeo del progreso solo corre mientras la pantalla es visible (onStart..onStop).
    @Override
    protected void onStart() {
        super.onStart();
        startMiniProgressUpdater();
    }

    @Override
    protected void onStop() {
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        super.onDestroy();
        binding = null;
    }
}
