package com.amp39.player.ui.home;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.databinding.ActivityCollectionBinding;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.common.CoverLoader;
import com.amp39.player.ui.common.LocateButton;
import com.amp39.player.ui.common.MiniPlayerSwipe;
import com.amp39.player.ui.common.SongActions;
import com.amp39.player.ui.playlists.AddToPlaylistBottomSheet;
import com.amp39.player.ui.playlists.PlaylistSongsAdapter;
import com.amp39.player.ui.player.PlayerActivity;
import com.amp39.player.utils.ActivityTransitions;
import com.amp39.player.utils.CoverSignatureManager;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.ViewAnimUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lista de canciones armada por Inicio (una mezcla, un artista, "Más escuchadas"...). Se ve y
 * se usa como una lista de reproducción, pero no se guarda: es solo para ver y reproducir.
 */
public class CollectionActivity extends BaseActivity implements PlaylistSongsAdapter.Listener {

    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_KIND = "kind";

    /** Canciones de la lista que se va a abrir (se entregan por memoria, pueden ser miles). */
    private static List<Song> pending;

    public static void open(Activity from, String kind, String title, List<Song> songs) {
        if (songs == null || songs.isEmpty()) return;
        pending = new ArrayList<>(songs);
        Intent intent = new Intent(from, CollectionActivity.class)
                .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_KIND, kind);
        from.startActivity(intent);
        ActivityTransitions.forward(from);
    }

    private ActivityCollectionBinding binding;
    private PlaylistSongsAdapter adapter;
    private final List<Song> songs = new ArrayList<>();
    private MusicRepository repository;

    private final SongActions songActions = new SongActions(this, new SongActions.Host() {
        @Override public boolean isAlive() { return binding != null; }
        @Override public View snackbarAnchor() { return binding.getRoot(); }
        @Override public void deleteSong(Song song, boolean deleteFile,
                                         MusicRepository.Callback<Boolean> cb) {
            repository.deleteSong(song, deleteFile, cb);
        }
        @Override public void updateCustomTitle(Song song, String newTitle, boolean writeToFile) {
            repository.updateCustomTitle(song, newTitle, CollectionActivity.this, writeToFile,
                    new com.amp39.player.utils.TagWriter.Result() {
                        @Override public void onSuccess() {}
                        @Override public void onError(String msg) {
                            android.widget.Toast.makeText(CollectionActivity.this, msg,
                                    android.widget.Toast.LENGTH_LONG).show();
                        }
                    });
        }
        @Override public void updateSongCover(Song song, String coverUri, boolean writeToFile,
                                              MusicRepository.CoverUpdateCallback cb) {
            repository.updateSongCover(song, coverUri, writeToFile, cb);
        }
        @Override public void invalidateCover(long songId) {
            adapter.invalidateCover(CollectionActivity.this, songId);
        }
    });

    @Override
    protected boolean usesDynamicColors() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        songActions.restoreState(savedInstanceState);
        if (pending == null || pending.isEmpty()) { finish(); return; }
        songs.addAll(pending);

        binding = ActivityCollectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = MusicRepository.getInstance(this);

        binding.tvName.setText(getIntent().getStringExtra(EXTRA_TITLE));
        String kind = getIntent().getStringExtra(EXTRA_KIND);
        binding.tvKind.setText(kind != null ? kind : "LISTA");
        binding.toolbar.setNavigationOnClickListener(v -> {
            finish();
            ActivityTransitions.back(this);
        });

        adapter = new PlaylistSongsAdapter(this);
        binding.rvCollection.setLayoutManager(new LinearLayoutManager(this));
        binding.rvCollection.setAdapter(adapter);
        binding.rvCollection.setItemAnimator(null);
        LocateButton.attach(this, binding.rvCollection, binding.fabLocate, id -> {
            List<Song> shown = adapter.getSongs();
            for (int i = 0; i < shown.size(); i++) if (shown.get(i).getId() == id) return i;
            return -1;
        });
        showSongs();

        binding.btnPlayAll.setOnClickListener(v -> {
            if (!songs.isEmpty()) PlayerManager.getInstance().playSong(songs.get(0), new ArrayList<>(songs));
        });
        binding.btnShuffleAll.setOnClickListener(v -> {
            if (songs.isEmpty()) return;
            List<Song> shuffled = new ArrayList<>(songs);
            Collections.shuffle(shuffled);
            PlayerManager.getInstance().playSong(shuffled.get(0), shuffled);
        });

        // La biblioteca puede cambiar (favoritos, nombres, carátulas, canciones borradas).
        repository.getAllSongs().observe(this, all -> {
            if (all == null) return;
            Map<Long, Song> byId = new HashMap<>();
            for (Song s : all) byId.put(s.getId(), s);
            List<Song> updated = new ArrayList<>();
            for (Song s : songs) {
                Song fresh = byId.get(s.getId());
                if (fresh != null) updated.add(fresh);
            }
            songs.clear();
            songs.addAll(updated);
            showSongs();
            if (songs.isEmpty()) finish();
        });
        PlayerManager.getInstance().getCurrentSong().observe(this, song ->
                adapter.setCurrentlyPlayingId(song != null ? song.getId() : -1));
        CoverSignatureManager.getInstance(this).getInvalidationEvent().observe(this, id -> {
            if (id != null) adapter.notifyCoverChanged(id);
        });
        setupMiniPlayer();
    }

    private void showSongs() {
        adapter.setSongs(songs);
        int n = songs.size();
        binding.tvSongCount.setText(n == 1 ? "1 canción" : n + " canciones");
        if (!songs.isEmpty()) CoverLoader.load(binding.ivHeader, songs.get(0));
    }

    // ── Lista ─────────────────────────────────────────────────────────────────

    @Override
    public void onSongClick(Song song, int position) {
        PlayerManager pm = PlayerManager.getInstance();
        Song current = pm.getCurrentSongValue();
        if (current != null && current.getId() == song.getId()) {
            if (!pm.isPlaying()) pm.togglePlayPause();
            return;
        }
        pm.playSong(song, new ArrayList<>(songs));
    }

    @Override
    public void onMoreClick(Song song, int position) {
        String[] options = {
                getString(R.string.queue_play_next),
                getString(R.string.queue_add_to_end),
                "Agregar a lista",
                "Cambiar carátula",
                "Cambiar nombre",
                "Eliminar canción"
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
                    else songActions.showDeleteDialog(song);
                }).show();
    }

    @Override
    public void onFavoriteClick(Song song, boolean newState) { repository.setFavorite(song, newState); }

    @Override
    public void onDragStart(RecyclerView.ViewHolder holder) { /* no se reordena */ }

    // ── Mini player ───────────────────────────────────────────────────────────

    private void setupMiniPlayer() {
        PlayerManager pm = PlayerManager.getInstance();
        pm.getCurrentSong().observe(this, song -> {
            if (song == null) { ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, false); return; }
            ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, true);
            binding.tvMiniTitle.setText(song.getDisplayTitle());
            binding.tvMiniArtist.setText(song.getArtist());
            CoverLoader.loadKeepingCurrent(binding.ivMiniCover, song);
        });
        pm.getIsPlaying().observe(this, playing ->
                binding.btnMiniPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play));
        MiniPlayerSwipe.attach(binding.miniPlayer, () -> {
            startActivity(new Intent(this, PlayerActivity.class));
            ActivityTransitions.forward(this);
        }, binding.ivMiniCover, binding.tvMiniTitle, binding.tvMiniArtist);
        binding.btnMiniPlayPause.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.togglePlayPause(); });
        binding.btnMiniNext.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playNext(); });
        binding.btnMiniPrevious.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playPrevious(); });
    }

    private final android.os.Handler progressHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable progressRunnable = new Runnable() {
        @Override public void run() {
            if (binding != null && binding.miniPlayer.getVisibility() == View.VISIBLE) {
                long dur = PlayerManager.getInstance().getDuration();
                long pos = PlayerManager.getInstance().getPositionMs();
                if (dur > 0) binding.miniPlayerProgress.setProgress((int) ((pos * 1000L) / dur));
            }
            progressHandler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        progressHandler.removeCallbacks(progressRunnable);
        progressHandler.post(progressRunnable);
    }

    @Override
    protected void onStop() {
        progressHandler.removeCallbacks(progressRunnable);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        songActions.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        progressHandler.removeCallbacks(progressRunnable);
        super.onDestroy();
        binding = null;
    }
}
