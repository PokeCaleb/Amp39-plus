package com.amp39.player.data.history;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Historial de reproducción: qué canción se escuchó y cuándo. Es Java puro (sin Android)
 * para que las consultas de la pantalla de Inicio se puedan probar por separado.
 */
public final class PlayHistory {

    /** Tope de registros guardados; al superarlo se descartan los más antiguos. */
    public static final int MAX_ENTRIES = 3000;

    public static final class Entry {
        public final long songId;
        public final long time;

        public Entry(long songId, long time) {
            this.songId = songId;
            this.time = time;
        }
    }

    /** Resumen de una canción dentro de un periodo. */
    public static final class Stat {
        public final long songId;
        public int plays;
        public long lastTime;

        Stat(long songId) { this.songId = songId; }
    }

    private PlayHistory() {}

    /** Los registros van del más antiguo al más nuevo, uno por línea: "id,fecha". */
    public static List<Entry> parse(String text) {
        List<Entry> entries = new ArrayList<>();
        if (text == null || text.isEmpty()) return entries;
        for (String line : text.split("\n")) {
            int comma = line.indexOf(',');
            if (comma <= 0) continue;
            try {
                entries.add(new Entry(Long.parseLong(line.substring(0, comma)),
                        Long.parseLong(line.substring(comma + 1))));
            } catch (NumberFormatException ignored) {
                // Una línea dañada no debe borrar el resto del historial.
            }
        }
        return entries;
    }

    public static String serialize(List<Entry> entries) {
        StringBuilder out = new StringBuilder();
        for (Entry e : entries) out.append(e.songId).append(',').append(e.time).append('\n');
        return out.toString();
    }

    public static List<Entry> add(List<Entry> entries, long songId, long time) {
        List<Entry> result = new ArrayList<>(entries);
        result.add(new Entry(songId, time));
        if (result.size() > MAX_ENTRIES) {
            result = new ArrayList<>(result.subList(result.size() - MAX_ENTRIES, result.size()));
        }
        return result;
    }

    /** Canciones distintas, de la escuchada más recientemente a la más antigua. */
    public static List<Stat> recent(List<Entry> entries) {
        Map<Long, Stat> stats = new LinkedHashMap<>();
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            Stat s = stats.get(e.songId);
            if (s == null) {
                s = new Stat(e.songId);
                s.lastTime = e.time;
                stats.put(e.songId, s);
            }
            s.plays++;
        }
        return new ArrayList<>(stats.values());
    }

    /** Las más escuchadas desde {@code since}; en empate gana la más reciente. */
    public static List<Stat> top(List<Entry> entries, long since) {
        Map<Long, Stat> stats = new HashMap<>();
        for (Entry e : entries) {
            if (e.time < since) continue;
            Stat s = stats.get(e.songId);
            if (s == null) {
                s = new Stat(e.songId);
                stats.put(e.songId, s);
            }
            s.plays++;
            s.lastTime = Math.max(s.lastTime, e.time);
        }
        List<Stat> result = new ArrayList<>(stats.values());
        result.sort((a, b) -> a.plays != b.plays
                ? Integer.compare(b.plays, a.plays) : Long.compare(b.lastTime, a.lastTime));
        return result;
    }

    /** Canciones que no se escuchan desde antes de {@code before}, las más queridas primero. */
    public static List<Stat> forgotten(List<Entry> entries, long before) {
        List<Stat> result = new ArrayList<>();
        for (Stat s : top(entries, Long.MIN_VALUE)) {
            if (s.lastTime < before) result.add(s);
        }
        return result;
    }

    /** Cantidad de reproducciones desde {@code since}. */
    public static int countSince(List<Entry> entries, long since) {
        int count = 0;
        for (Entry e : entries) if (e.time >= since) count++;
        return count;
    }
}
