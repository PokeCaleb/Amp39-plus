package com.amp39.player.ui.songs;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.history.PlayHistory;
import com.amp39.player.data.history.PlayHistoryStore;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.databinding.FragmentSongsBinding;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.common.SongActions;
import com.amp39.player.ui.main.MainActivity;
import com.amp39.player.ui.playlists.AddToPlaylistBottomSheet;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.amp39.player.utils.CoverSignatureManager;
import com.amp39.player.utils.PlayerManager;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Sección Canciones: todas las canciones, con búsqueda, orden y actualización. */
public class SongsFragment extends SectionFragment implements SongsAdapter.OnSongClickListener {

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
            if (binding == null) return;
            adapter.invalidateCover(requireContext(), songId);
            searchAdapter.notifyCoverChanged(songId);
        }
    });

    private static final String KEY_SORT_MODE = "songs_sort_mode";
    private static final String STATE_SEARCHING = "songs_searching";

    private FragmentSongsBinding binding;
    private SongsAdapter adapter;
    private SongsAdapter searchAdapter;
    private OnBackPressedCallback closeSearchOnBack;
    private SongsViewModel viewModel;
    private boolean scrollTopPending = false;   // tras actualizar y encontrar canciones nuevas
    private List<Song> allSongs = new ArrayList<>();   // full unfiltered+sorted list
    private String currentQuery = "";
    private int currentSort = SongOrder.ALL;
    private List<PlayHistory.Entry> history = new ArrayList<>();
    /** Carpeta de la que ya se avisó que se perdió el acceso. */
    private String warnedFolder;
    private boolean permissionAsked;
    private LiveData<Song> playingSong;
    /** Distinto de null mientras la búsqueda se está cerrando. */
    private Runnable closingSearch;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (binding == null) return;
                if (granted) viewModel.scanIfNeeded(folderUri()); else showPermissionDenied();
            });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        songActions.restoreState(savedInstanceState);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSongsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(SongsViewModel.class);
        warnedFolder = null;
        closingSearch = null;

        currentQuery = "";
        setupAdapters();
        setupSearch(savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_SEARCHING));
        setupSortBar();
        setupRefresh();
        observeViewModel();
        observeCurrentSong();
        observeCurrentSongCoverUpdates();
        observeCoverInvalidation();
        // Primer escaneo ya, para que Inicio tenga canciones que mostrar.
        if (folderUri() != null) checkPermissionAndLoad();
    }

    @Override
    public void onResume() {
        super.onResume();
        closeSearchOnBack.setEnabled(isSearching());
        Song playing = PlayerManager.getInstance().getCurrentSongValue();
        if (playing != null) adapter.setCurrentlyPlayingId(playing.getId());
        // Comprueba el acceso; solo escanea si la carpeta es nueva.
        checkPermissionAndLoad();
    }

    @Override
    public void onPause() {
        // El botón Atrás solo cierra la búsqueda cuando esta sección está a la vista.
        closeSearchOnBack.setEnabled(false);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        binding.rvSearch.setAdapter(null);
        binding.rvSongs.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    private void observeCoverInvalidation() {
        CoverSignatureManager.getInstance(requireContext()).getInvalidationEvent()
                .observe(getViewLifecycleOwner(), songId -> {
                    if (songId == null) return;
                    adapter.notifyCoverChanged(songId);
                    searchAdapter.notifyCoverChanged(songId);
                });
    }

    private void setupAdapters() {
        adapter = newAdapter(binding.rvSongs);
        searchAdapter = newAdapter(binding.rvSearch);
        com.amp39.player.ui.common.LocateButton.attach(getViewLifecycleOwner(), binding.rvSongs,
                binding.fabLocate, id -> {
                    List<Song> shown = adapter.getCurrentList();
                    for (int i = 0; i < shown.size(); i++) {
                        if (shown.get(i).getId() == id) return i;
                    }
                    return -1;
                });
    }

    private SongsAdapter newAdapter(RecyclerView list) {
        SongsAdapter created = new SongsAdapter(this);
        created.setFavoriteListener((song, newState) -> viewModel.setFavorite(song, newState));
        list.setAdapter(created);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setHasFixedSize(true);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        Song playing = PlayerManager.getInstance().getCurrentSongValue();
        if (playing != null) created.setCurrentlyPlayingId(playing.getId());
        return created;
    }

    // ── Búsqueda ──────────────────────────────────────────────────────────────

    private void setupSearch(boolean open) {
        closeSearchOnBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() { closeSearch(); }
        };
        requireActivity().getOnBackPressedDispatcher()
                .addCallback(getViewLifecycleOwner(), closeSearchOnBack);

        // La misma lupa abre y cierra la búsqueda.
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != R.id.action_search) return false;
            if (isSearching()) closeSearch(); else openSearch();
            return true;
        });
        binding.etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                currentQuery = s.toString();
                applySearch();
            }
            public void afterTextChanged(Editable s) {}
        });
        // Botón "X": limpia el texto para escribir otra búsqueda.
        binding.tilSearch.setEndIconOnClickListener(v -> binding.etSearch.setText(""));
        if (open) binding.searchPanel.setVisibility(View.VISIBLE);
    }

    private boolean isSearching() {
        return binding.searchPanel.getVisibility() == View.VISIBLE && closingSearch == null;
    }

    private void openSearch() {
        View panel = binding.searchPanel;
        panel.animate().cancel();
        closingSearch = null;
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f);
        panel.setTranslationY(-24 * getResources().getDisplayMetrics().density);
        panel.animate().alpha(1f).translationY(0f).setDuration(200).start();
        closeSearchOnBack.setEnabled(true);
        binding.swipeRefresh.setEnabled(false);
        binding.etSearch.requestFocus();
        binding.etSearch.post(() -> {
            if (binding != null) keyboard().showSoftInput(binding.etSearch, 0);
        });
        applySearch();
    }

    private void closeSearch() {
        View panel = binding.searchPanel;
        keyboard().hideSoftInputFromWindow(panel.getWindowToken(), 0);
        binding.etSearch.clearFocus();
        closeSearchOnBack.setEnabled(false);
        binding.swipeRefresh.setEnabled(true);
        // Un corazón marcado en los resultados debe verse también en la lista.
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        closingSearch = () -> {
            if (binding == null) return;
            closingSearch = null;
            binding.searchPanel.setVisibility(View.GONE);
            binding.etSearch.setText("");
        };
        panel.animate().cancel();
        panel.animate().alpha(0f)
                .translationY(-24 * getResources().getDisplayMetrics().density)
                .setDuration(160)
                .withEndAction(closingSearch)
                .start();
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private void applySearch() {
        if (binding == null) return;
        String query = currentQuery.toLowerCase().trim();
        List<Song> found = new ArrayList<>();
        if (!query.isEmpty()) {
            for (Song s : allSongs) {
                // Se busca por el título que se ve (incluye los nombres cambiados) y el artista.
                if (s.getDisplayTitle().toLowerCase().contains(query)
                        || s.getArtist().toLowerCase().contains(query)) {
                    found.add(s);
                }
            }
            SongOrder.sort(found, SongOrder.ALL, history);
        }
        binding.tvSearchMessage.setText(query.isEmpty()
                ? R.string.search_prompt : R.string.search_no_results);
        binding.tvSearchMessage.setVisibility(found.isEmpty() ? View.VISIBLE : View.GONE);
        searchAdapter.submitList(found, () -> {
            Song playing = PlayerManager.getInstance().getCurrentSongValue();
            if (playing != null) searchAdapter.setCurrentlyPlayingId(playing.getId());
        });
    }

    // ── Orden ─────────────────────────────────────────────────────────────────

    private void setupSortBar() {
        currentSort = prefs().getInt(KEY_SORT_MODE, SongOrder.ALL);
        if (currentSort < 0 || currentSort >= SongOrder.LABELS.length) currentSort = SongOrder.ALL;
        binding.tvSortLabel.setText(SongOrder.LABELS[currentSort]);
        binding.btnSongCount.setText(getString(R.string.songs_count, 0));
        binding.btnSongCount.setOnClickListener(v -> binding.rvSongs.scrollToPosition(0));
        binding.btnFilter.setOnClickListener(v -> showSortDialog());
        PlayHistoryStore.get(requireContext()).getEntries()
                .observe(getViewLifecycleOwner(), entries -> {
                    history = entries;
                    if (SongOrder.usesHistory(currentSort)) applySort(false);
                });
    }

    private void showSortDialog() {
        new DynamicDialogBuilder(requireContext())
                .setTitle(R.string.filter_title)
                .setSingleChoiceItems(SongOrder.LABELS, currentSort, (dialog, which) -> {
                    dialog.dismiss();
                    if (binding == null || which == currentSort) return;
                    currentSort = which;
                    prefs().edit().putInt(KEY_SORT_MODE, which).apply();
                    binding.tvSortLabel.setText(SongOrder.LABELS[which]);
                    applySort(true);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void applySort(boolean scrollToTop) {
        if (binding == null) return;
        List<Song> sorted = new ArrayList<>(allSongs);
        SongOrder.sort(sorted, currentSort, history);
        binding.btnSongCount.setText(getString(R.string.songs_count, sorted.size()));
        adapter.submitList(sorted, () -> {
            Song playing = PlayerManager.getInstance().getCurrentSongValue();
            if (playing != null) adapter.setCurrentlyPlayingId(playing.getId());
            if (scrollToTop && binding != null) {
                // post() garantiza que el RecyclerView ya procesó la nueva lista.
                binding.rvSongs.post(() -> {
                    if (binding != null) binding.rvSongs.scrollToPosition(0);
                });
            }
        });
    }

    // ── Actualizar deslizando ─────────────────────────────────────────────────

    private void setupRefresh() {
        // Solo se activa cuando la lista ya está hasta arriba.
        binding.swipeRefresh.setOnChildScrollUpCallback(
                (parent, child) -> binding != null && binding.rvSongs.canScrollVertically(-1));
        binding.swipeRefresh.setOnRefreshListener(() -> {
            // Primero se pregunta; la animación vuelve a aparecer mientras se revisa.
            binding.swipeRefresh.setRefreshing(false);
            askRescan();
        });
    }

    private void askRescan() {
        String folderName = prefs().getString(MainActivity.KEY_FOLDER_NAME, null);
        String message = folderUri() != null && folderName != null
                ? getString(R.string.refresh_msg_folder, folderName)
                : getString(R.string.refresh_msg_phone);
        new DynamicDialogBuilder(requireContext())
                .setTitle(R.string.refresh_title)
                .setMessage(message)
                .setPositiveButton(R.string.refresh_confirm, (d, w) -> rescan())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void rescan() {
        if (binding == null) return;
        String folder = folderUri();
        if (folder == null && !hasAudioPermission()) {
            permissionAsked = false;
            checkPermissionAndLoad();
            return;
        }
        if (folder != null && !hasFolderPermission(folder)) {
            showFolderAccessLost();
            return;
        }
        Set<Long> before = new HashSet<>();
        for (Song s : allSongs) before.add(s.getId());
        binding.swipeRefresh.setRefreshing(true);
        View screen = binding.getRoot();
        viewModel.scanFolder(folder, found -> screen.post(() -> {
            if (binding == null || binding.getRoot() != screen || !isAdded()) return;
            binding.swipeRefresh.setRefreshing(false);
            int added = 0;
            for (Song s : found) if (!before.contains(s.getId())) added++;
            String result = added == 0 ? getString(R.string.refresh_done_none)
                    : added == 1 ? getString(R.string.refresh_done_one)
                    : getString(R.string.refresh_done_many, added);
            Snackbar.make(snackbarHost(), result, Snackbar.LENGTH_LONG).show();
            if (added > 0) {
                // Con canciones nuevas, la lista vuelve al inicio para que se vean enseguida.
                scrollTopPending = true;
                applySort(true);
                binding.getRoot().postDelayed(() -> scrollTopPending = false, 2500);
            }
        }));
    }

    private void observeViewModel() {
        viewModel.getSongs().observe(getViewLifecycleOwner(), songs -> {
            allSongs = songs != null ? songs : new ArrayList<>();
            // Justo después de una actualización con novedades, la lista llega aquí y se sube al inicio.
            applySort(scrollTopPending);
            if (isSearching()) applySearch();
        });
    }

    /** Si cambia la carátula de la canción activa, se recarga su fila. */
    private void observeCurrentSongCoverUpdates() {
        PlayerManager.getInstance().getCurrentSong().observe(getViewLifecycleOwner(), playing -> {
            if (playingSong != null) playingSong.removeObservers(getViewLifecycleOwner());
            if (playing == null) return;
            playingSong = viewModel.getSongByIdLive(playing.getId());
            playingSong.observe(getViewLifecycleOwner(), updated -> {
                if (updated == null) return;
                // Este observador también se dispara al cambiar de canción y al marcar un
                // favorito (cambia la fila de la base de datos). Solo se recarga la carátula
                // si de verdad cambió: si no, la fila parpadeaba con cada cambio.
                for (Song s : allSongs) {
                    if (s.getId() == updated.getId()) {
                        if (java.util.Objects.equals(s.getCustomCoverPath(), updated.getCustomCoverPath())) return;
                        s.setCustomCoverPath(updated.getCustomCoverPath());
                        break;
                    }
                }
                adapter.invalidateCover(requireContext(), updated.getId());
                searchAdapter.notifyCoverChanged(updated.getId());
            });
        });
    }

    private void observeCurrentSong() {
        PlayerManager.getInstance().getCurrentSong().observe(getViewLifecycleOwner(), song -> {
            long id = song != null ? song.getId() : -1;
            adapter.setCurrentlyPlayingId(id);
            searchAdapter.setCurrentlyPlayingId(id);
        });
    }

    private SharedPreferences prefs() {
        return requireContext().getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
    }

    private String folderUri() { return prefs().getString(MainActivity.KEY_FOLDER_URI, null); }

    private void checkPermissionAndLoad() {
        String folder = folderUri();
        // Con una carpeta elegida (SAF) el acceso lo da el selector de carpetas.
        if (folder != null) {
            if (hasFolderPermission(folder)) {
                viewModel.scanIfNeeded(folder);
            } else if (!folder.equals(warnedFolder)) {
                warnedFolder = folder;
                showFolderAccessLost();
            }
            return;
        }
        if (hasAudioPermission()) {
            viewModel.scanIfNeeded(null);
        } else if (!permissionAsked) {
            // Una sola vez: al cerrar el diálogo del sistema se vuelve a pasar por onResume.
            permissionAsked = true;
            permissionLauncher.launch(audioPermission());
        }
    }

    private static String audioPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), audioPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showFolderAccessLost() {
        // La biblioteca guardada se sigue mostrando; no se re-escanea.
        Snackbar.make(snackbarHost(),
                "Se perdió el acceso a la carpeta de música. Vuelve a elegirla en Ajustes → Carpetas.",
                Snackbar.LENGTH_INDEFINITE)
                .setAction("Entendido", v -> {}).show();
    }

    private boolean hasFolderPermission(String folderUri) {
        Uri target = Uri.parse(folderUri);
        for (android.content.UriPermission p
                : requireContext().getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(target) && p.isReadPermission()) return true;
        }
        return false;
    }

    @Override
    public void onSongClick(Song song, int position) {
        // La cola es la lista que se está viendo: los resultados o la lista completa.
        List<Song> shown = (isSearching() ? searchAdapter : adapter).getCurrentList();
        playAndOpen(song, shown.isEmpty() ? allSongs : shown);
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
        if (binding != null) outState.putBoolean(STATE_SEARCHING, isSearching());
    }

    private void showPermissionDenied() {
        Snackbar.make(snackbarHost(), getString(R.string.permission_required), Snackbar.LENGTH_LONG)
                .setAction(getString(R.string.grant_permission), v -> {
                    permissionAsked = false;
                    checkPermissionAndLoad();
                }).show();
    }
}
