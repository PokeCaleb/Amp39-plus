package com.amp39.player.ui.songs;

import com.amp39.player.data.history.PlayHistory;
import com.amp39.player.data.model.Song;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Formas de ordenar la lista de canciones. */
public final class SongOrder {

    // El número es el que se guarda: los tres primeros son los de siempre.
    public static final int ALL = 0;
    public static final int RECENT_ADDED = 1;
    public static final int RECENT_MODIFIED = 2;
    public static final int RECENT_PLAYED = 3;
    public static final int MOST_PLAYED = 4;
    public static final int ARTIST = 5;

    public static final String[] LABELS = {
            "Todas",
            "Agregadas recientemente",
            "Modificadas recientemente",
            "Escuchadas recientemente",
            "Más escuchadas",
            "Por artista"
    };

    private SongOrder() {}

    public static boolean usesHistory(int order) {
        return order == RECENT_PLAYED || order == MOST_PLAYED;
    }

    public static void sort(List<Song> songs, int order, List<PlayHistory.Entry> history) {
        // Por el título que se ve, así una canción renombrada cambia de lugar.
        Comparator<Song> byTitle = Comparator.comparing(s -> s.getDisplayTitle().toLowerCase());
        Comparator<Song> comparator;
        switch (order) {
            case RECENT_ADDED:
                comparator = (a, b) -> Long.compare(b.getDateAdded(), a.getDateAdded());
                break;
            case RECENT_MODIFIED:
                comparator = (a, b) -> Long.compare(b.getDateModified(), a.getDateModified());
                break;
            case RECENT_PLAYED:
                comparator = byRank(PlayHistory.recent(history), byTitle);
                break;
            case MOST_PLAYED:
                comparator = byRank(PlayHistory.top(history, Long.MIN_VALUE), byTitle);
                break;
            case ARTIST:
                Comparator<Song> byArtist =
                        Comparator.comparing(s -> s.getArtist().toLowerCase());
                comparator = byArtist.thenComparing(byTitle);
                break;
            case ALL:
            default:
                comparator = byTitle;
                break;
        }
        songs.sort(comparator);
    }

    /** Primero las del historial, en su orden; las nunca escuchadas van al final. */
    private static Comparator<Song> byRank(List<PlayHistory.Stat> stats, Comparator<Song> rest) {
        Map<Long, Integer> rank = new HashMap<>();
        for (int i = 0; i < stats.size(); i++) rank.put(stats.get(i).songId, i);
        Comparator<Song> ranked = Comparator.comparingInt(
                s -> rank.getOrDefault(s.getId(), Integer.MAX_VALUE));
        return ranked.thenComparing(rest);
    }
}
