package com.amp39.player.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.history.PlayHistory;
import com.amp39.player.data.history.PlayHistoryStore;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.databinding.FragmentHomeBinding;
import com.amp39.player.ui.common.HorizontalSwipeGuard;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.folders.FoldersActivity;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.amp39.player.utils.FolderPrefs;
import com.amp39.player.utils.PlayerManager;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Sección Inicio: mezclas, historial, las más escuchadas, lo nuevo y un resumen. */
public class HomeFragment extends SectionFragment {

    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final int ROW_SIZE = 20;
    private static final int MIX_SIZE = 30;
    private static final int FORGOTTEN_DAYS = 14;
    /** Periodos de "Más escuchadas", en días (0 = siempre). */
    private static final int[] PERIODS = {1, 7, 30, 0};
    private static final String[] PERIOD_LABELS = {"1 día", "7 días", "30 días", "Siempre"};
    private static final String STATE_PERIOD = "home_period";

    private static final class Row {
        View root;
        TextView empty;
        RecyclerView list;
        HomeAdapter adapter;
    }

    private FragmentHomeBinding binding;
    private List<Song> songs = new ArrayList<>();
    private List<PlayHistory.Entry> history = new ArrayList<>();
    private final Map<Long, Song> byId = new HashMap<>();
    private Row mixes, recent, top, added, forgotten, artists;
    private int period = 1;
    private boolean libraryLoaded;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null) period = savedInstanceState.getInt(STATE_PERIOD, 1);
        libraryLoaded = false;

        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != R.id.action_shutdown) return false;
            confirmShutdown();
            return true;
        });
        binding.btnChooseFolder.setOnClickListener(v -> openScreen(FoldersActivity.class));

        mixes = addRow(R.string.home_mixes, R.drawable.ic_shuffle, R.layout.item_home_mix);
        recent = addRow(R.string.home_recent, R.drawable.ic_history, R.layout.item_home_song);
        top = addRow(R.string.home_top, R.drawable.ic_equalizer, R.layout.item_home_song);
        added = addRow(R.string.home_added, R.drawable.ic_add, R.layout.item_home_song);
        forgotten = addRow(R.string.home_forgotten, R.drawable.ic_restore, R.layout.item_home_song);
        artists = addRow(R.string.home_artists, R.drawable.ic_music_note, R.layout.item_home_artist);
        setupHistoryHeader();
        setupPeriodChips();
        TextView note = forgotten.root.findViewById(R.id.sectionSubtitle);
        note.setText(R.string.home_forgotten_desc);
        note.setVisibility(View.VISIBLE);

        MusicRepository.getInstance(requireContext()).getAllSongs()
                .observe(getViewLifecycleOwner(), list -> {
                    songs = list != null ? list : new ArrayList<>();
                    byId.clear();
                    for (Song s : songs) byId.put(s.getId(), s);
                    libraryLoaded = true;
                    scheduleRender();
                });
        PlayHistoryStore.get(requireContext()).getEntries()
                .observe(getViewLifecycleOwner(), entries -> {
                    history = entries;
                    scheduleRender();
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        // Una carpeta recién elegida se escanea una vez para mostrar sus canciones.
        String folder = FolderPrefs.getUri(requireContext(), FolderPrefs.Kind.LIBRARY);
        if (folder != null) {
            MusicRepository.getInstance(requireContext()).scanIfNeeded(folder);
        }
        scheduleRender();   // actualiza los "hace 5 min"
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PERIOD, period);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private Row addRow(@StringRes int title, @DrawableRes int icon, @LayoutRes int itemLayout) {
        Row row = new Row();
        row.root = getLayoutInflater()
                .inflate(R.layout.item_home_section, binding.homeSections, false);
        ((TextView) row.root.findViewById(R.id.sectionTitle)).setText(title);
        ((ImageView) row.root.findViewById(R.id.sectionIcon)).setImageResource(icon);
        row.empty = row.root.findViewById(R.id.sectionEmpty);
        row.list = row.root.findViewById(R.id.sectionList);
        row.adapter = new HomeAdapter(itemLayout);
        row.list.setAdapter(row.adapter);
        row.list.setItemAnimator(null);
        HorizontalSwipeGuard.wrap(row.list);
        binding.homeSections.addView(row.root);
        return row;
    }

    private void setupHistoryHeader() {
        View header = recent.root.findViewById(R.id.sectionHeader);
        recent.root.findViewById(R.id.sectionMore).setVisibility(View.VISIBLE);
        header.setContentDescription(getString(R.string.history_title));
        header.setOnClickListener(v -> new HistoryBottomSheet()
                .show(requireActivity().getSupportFragmentManager(), "history"));
    }

    private void setupPeriodChips() {
        View scroll = top.root.findViewById(R.id.sectionChipsScroll);
        ChipGroup group = top.root.findViewById(R.id.sectionChips);
        scroll.setVisibility(View.VISIBLE);
        for (int i = 0; i < PERIODS.length; i++) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_home_chip, group, false);
            chip.setId(View.generateViewId());
            chip.setText(PERIOD_LABELS[i]);
            chip.setChecked(i == period);
            final int index = i;
            chip.setOnClickListener(v -> {
                period = index;
                render();
            });
            group.addView(chip);
        }
        HorizontalSwipeGuard.wrap(scroll);
    }

    // ── Contenido ─────────────────────────────────────────────────────────────

    private final Runnable renderRunnable = this::render;

    /** Junta varias emisiones seguidas (biblioteca, historial, onResume) en un solo dibujado. */
    private void scheduleRender() {
        if (binding == null) return;
        View root = binding.getRoot();
        root.removeCallbacks(renderRunnable);
        root.post(renderRunnable);
    }

    private void render() {
        if (binding == null || !libraryLoaded) return;
        boolean empty = songs.isEmpty();
        binding.cardEmptyLibrary.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.homeSections.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.cardSummary.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        long now = System.currentTimeMillis();

        List<PlayHistory.Stat> recentStats = PlayHistory.recent(history);
        List<Song> recentSongs = songsOf(recentStats, MIX_SIZE);
        List<Song> newest = new ArrayList<>(songs);
        newest.sort((a, b) -> Long.compare(millis(b.getDateAdded()), millis(a.getDateAdded())));
        newest = first(newest, MIX_SIZE);

        renderMixes(now, recentSongs, newest);

        List<HomeAdapter.Card> cards = new ArrayList<>();
        for (PlayHistory.Stat stat : recentStats) {
            Song song = byId.get(stat.songId);
            if (song == null) continue;
            cards.add(songCard(song, TimeAgo.format(now, stat.lastTime), recentSongs));
            if (cards.size() == ROW_SIZE) break;
        }
        show(recent, cards, R.string.home_empty_history);

        long since = PERIODS[period] == 0 ? Long.MIN_VALUE : now - PERIODS[period] * DAY_MS;
        show(top, statCards(PlayHistory.top(history, since)),
                PERIODS[period] == 0 ? R.string.home_empty_history : R.string.home_empty_period);

        cards = new ArrayList<>();
        for (Song song : first(newest, ROW_SIZE)) {
            long date = millis(song.getDateAdded());
            cards.add(songCard(song, date > 0 ? TimeAgo.format(now, date) : null, newest));
        }
        show(added, cards, R.string.home_empty_history);

        List<PlayHistory.Stat> old =
                PlayHistory.forgotten(history, now - FORGOTTEN_DAYS * DAY_MS);
        cards = statCards(old);
        forgotten.root.setVisibility(cards.isEmpty() ? View.GONE : View.VISIBLE);
        forgotten.adapter.submit(cards);

        renderArtists(recentStats);
        renderSummary(now);
    }

    private void renderMixes(long now, List<Song> recentSongs, List<Song> newest) {
        // La mezcla recomendada cambia una vez al día, no cada vez que se mira.
        Random daily = new Random(now / DAY_MS);
        LinkedHashMap<Long, Song> picks = new LinkedHashMap<>();
        for (Song s : songsOf(PlayHistory.top(history, now - 30 * DAY_MS), MIX_SIZE / 2)) {
            picks.put(s.getId(), s);
        }
        List<Song> favorites = new ArrayList<>();
        for (Song s : songs) if (s.isFavorite()) favorites.add(s);
        List<Song> shuffledFavorites = new ArrayList<>(favorites);
        Collections.shuffle(shuffledFavorites, daily);
        for (Song s : first(shuffledFavorites, MIX_SIZE / 4)) picks.put(s.getId(), s);
        List<Song> everything = new ArrayList<>(songs);
        Collections.shuffle(everything, daily);
        for (Song s : everything) {
            if (picks.size() >= MIX_SIZE) break;
            picks.put(s.getId(), s);
        }
        List<Song> recommended = new ArrayList<>(picks.values());
        Collections.shuffle(recommended, daily);

        List<HomeAdapter.Card> cards = new ArrayList<>();
        addMix(cards, "Recomendado", recommended, false);
        addMix(cards, "Todo aleatorio", everything, true);
        addMix(cards, "Tus favoritas", favorites, false);
        addMix(cards, "Pistas recientes", recentSongs, false);
        addMix(cards, "Recién llegadas", newest, false);
        show(mixes, cards, R.string.home_empty_history);
    }

    private void addMix(List<HomeAdapter.Card> cards, String title, List<Song> list,
                        boolean reshuffle) {
        if (list.isEmpty()) return;
        Song cover = list.get(0);
        cards.add(new HomeAdapter.Card(cover, title, cover.getDisplayTitle(),
                "▶ " + list.size(), () -> {
            List<Song> queue = new ArrayList<>(list);
            if (reshuffle) Collections.shuffle(queue);
            // Una mezcla siempre empieza desde el principio.
            PlayerManager.getInstance().playSong(queue.get(0), queue);
        }));
    }

    private void renderArtists(List<PlayHistory.Stat> recentStats) {
        Map<String, Song> latest = new LinkedHashMap<>();
        for (PlayHistory.Stat stat : recentStats) {
            Song song = byId.get(stat.songId);
            if (song == null || isUnknown(song.getArtist())) continue;
            if (!latest.containsKey(song.getArtist())) latest.put(song.getArtist(), song);
            if (latest.size() == ROW_SIZE) break;
        }
        List<HomeAdapter.Card> cards = new ArrayList<>();
        for (Map.Entry<String, Song> entry : latest.entrySet()) {
            String name = entry.getKey();
            cards.add(new HomeAdapter.Card(entry.getValue(), name, null, null, () -> {
                List<Song> byArtist = new ArrayList<>();
                for (Song s : songs) if (name.equals(s.getArtist())) byArtist.add(s);
                if (!byArtist.isEmpty()) playAndOpen(byArtist.get(0), byArtist);
            }));
        }
        show(artists, cards, R.string.home_empty_history);
    }

    private void renderSummary(long now) {
        int favorites = 0;
        long total = 0;
        for (Song s : songs) {
            if (s.isFavorite()) favorites++;
            total += Math.max(0, s.getDuration());
        }
        StringBuilder text = new StringBuilder();
        text.append(songs.size()).append(" canciones · ").append(favorites).append(" favoritas");
        long minutes = total / 60_000;
        if (minutes > 0) {
            text.append('\n').append(minutes / 60).append(" h ").append(minutes % 60)
                    .append(" min de música");
        }
        text.append('\n').append(PlayHistory.countSince(history, now - 7 * DAY_MS))
                .append(" reproducciones en los últimos 7 días");
        Map<String, Integer> plays = new HashMap<>();
        String favoriteArtist = null;
        int most = 0;
        for (PlayHistory.Entry entry : history) {
            Song song = byId.get(entry.songId);
            if (song == null || isUnknown(song.getArtist())) continue;
            int count = plays.merge(song.getArtist(), 1, Integer::sum);
            if (count > most) {
                most = count;
                favoriteArtist = song.getArtist();
            }
        }
        if (favoriteArtist != null) text.append("\nArtista que más escuchas: ").append(favoriteArtist);
        binding.tvSummary.setText(text);
    }

    private List<HomeAdapter.Card> statCards(List<PlayHistory.Stat> stats) {
        List<Song> queue = songsOf(stats, ROW_SIZE);
        List<HomeAdapter.Card> cards = new ArrayList<>();
        for (PlayHistory.Stat stat : stats) {
            Song song = byId.get(stat.songId);
            if (song == null) continue;
            cards.add(songCard(song, "▶ " + stat.plays, queue));
            if (cards.size() == ROW_SIZE) break;
        }
        return cards;
    }

    private HomeAdapter.Card songCard(Song song, String badge, List<Song> queue) {
        return new HomeAdapter.Card(song, song.getDisplayTitle(), song.getArtist(), badge,
                () -> playAndOpen(song, queue));
    }

    private void show(Row row, List<HomeAdapter.Card> cards, @StringRes int emptyText) {
        row.adapter.submit(cards);
        row.empty.setText(emptyText);
        row.empty.setVisibility(cards.isEmpty() ? View.VISIBLE : View.GONE);
        row.list.setVisibility(cards.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Las canciones de esos registros que siguen en la biblioteca. */
    private List<Song> songsOf(List<PlayHistory.Stat> stats, int limit) {
        List<Song> result = new ArrayList<>();
        for (PlayHistory.Stat stat : stats) {
            Song song = byId.get(stat.songId);
            if (song != null) result.add(song);
            if (result.size() == limit) break;
        }
        return result;
    }

    private static List<Song> first(List<Song> list, int limit) {
        return new ArrayList<>(list.subList(0, Math.min(limit, list.size())));
    }

    /** MediaStore guarda las fechas en segundos y las carpetas en milisegundos. */
    private static long millis(long date) {
        return date > 0 && date < 100_000_000_000L ? date * 1000 : date;
    }

    private static boolean isUnknown(String artist) {
        return artist.trim().isEmpty() || artist.equalsIgnoreCase("Artista desconocido")
                || artist.equalsIgnoreCase("<unknown>");
    }

    private void confirmShutdown() {
        new DynamicDialogBuilder(requireContext())
                .setTitle(R.string.shutdown_title)
                .setMessage(R.string.shutdown_message)
                .setPositiveButton(R.string.shutdown_confirm,
                        (d, w) -> PlayerManager.getInstance().shutdownApp(requireActivity()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
