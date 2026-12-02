package com.amp39.player.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.history.PlayHistory;
import com.amp39.player.data.history.PlayHistoryStore;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.ui.player.PlayerActivity;
import com.amp39.player.ui.theme.DynamicBottomSheet;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.amp39.player.utils.ActivityTransitions;
import com.amp39.player.utils.PlayerManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Historial completo, de lo más reciente a lo más antiguo. */
public class HistoryBottomSheet extends DynamicBottomSheet {

    private static final int MAX_SHOWN = 200;

    private final Map<Long, Song> library = new HashMap<>();
    private List<PlayHistory.Entry> entries = new ArrayList<>();
    private HomeAdapter adapter;
    private View empty;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        empty = view.findViewById(R.id.tvHistoryEmpty);
        adapter = new HomeAdapter(R.layout.item_history);
        ((RecyclerView) view.findViewById(R.id.rvHistory)).setAdapter(adapter);

        PlayHistoryStore store = PlayHistoryStore.get(requireContext());
        MusicRepository.getInstance(requireContext()).getAllSongs()
                .observe(getViewLifecycleOwner(), songs -> {
                    library.clear();
                    if (songs != null) for (Song s : songs) library.put(s.getId(), s);
                    render();
                });
        store.getEntries().observe(getViewLifecycleOwner(), list -> {
            entries = list;
            render();
        });
        view.findViewById(R.id.btnClearHistory).setOnClickListener(v ->
                new DynamicDialogBuilder(requireContext())
                        .setTitle(R.string.history_title)
                        .setMessage(R.string.history_clear_msg)
                        .setPositiveButton(R.string.history_clear, (d, w) -> store.clear())
                        .setNegativeButton(R.string.cancel, null)
                        .show());
    }

    private void render() {
        long now = System.currentTimeMillis();
        List<HomeAdapter.Card> cards = new ArrayList<>();
        List<Song> queue = new ArrayList<>();
        for (int i = entries.size() - 1; i >= 0 && cards.size() < MAX_SHOWN; i--) {
            PlayHistory.Entry entry = entries.get(i);
            Song song = library.get(entry.songId);
            if (song == null) continue;
            if (!queue.contains(song)) queue.add(song);
            cards.add(new HomeAdapter.Card(song, song.getDisplayTitle(), song.getArtist(),
                    TimeAgo.format(now, entry.time), () -> play(song, queue)));
        }
        adapter.submit(cards);
        empty.setVisibility(cards.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void play(Song song, List<Song> queue) {
        PlayerManager pm = PlayerManager.getInstance();
        Song current = pm.getCurrentSongValue();
        if (current == null || current.getId() != song.getId()) {
            pm.playSong(song, new ArrayList<>(queue));
        }
        dismiss();
    }
}
