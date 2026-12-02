package com.amp39.player.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lee letras con tiempos en formato LRC: "[mm:ss.xx] texto" (admite varias marcas por línea). */
public final class LrcParser {

    public static final class Line {
        public final long timeMs;
        public final String text;

        public Line(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    private static final Pattern TIME_TAG =
            Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET_TAG =
            Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>");

    private LrcParser() {}

    /** Líneas con tiempo, ordenadas. Lista vacía si el texto no tiene marcas de tiempo. */
    public static List<Line> parseSynced(String raw) {
        List<Line> out = new ArrayList<>();
        if (raw == null) return out;

        long offset = 0L;
        Matcher om = OFFSET_TAG.matcher(raw);
        if (om.find()) {
            try { offset = Long.parseLong(om.group(1)); } catch (NumberFormatException ignored) {}
        }

        for (String line : raw.split("\\r?\\n")) {
            Matcher m = TIME_TAG.matcher(line);
            List<Long> times = new ArrayList<>();
            int lastEnd = 0;
            while (m.find() && m.start() == lastEnd) {
                times.add(toMs(m.group(1), m.group(2), m.group(3)));
                lastEnd = m.end();
            }
            if (times.isEmpty()) continue;
            String text = WORD_TAG.matcher(line.substring(lastEnd)).replaceAll("").trim();
            for (long t : times) out.add(new Line(Math.max(0L, t - offset), text));
        }
        Collections.sort(out, new Comparator<Line>() {
            @Override public int compare(Line a, Line b) { return Long.compare(a.timeMs, b.timeMs); }
        });
        return out;
    }

    /** Texto sin tiempos: una Line por renglón (timeMs = -1). */
    public static List<Line> parsePlain(String raw) {
        List<Line> out = new ArrayList<>();
        if (raw == null) return out;
        for (String line : raw.split("\\r?\\n")) {
            out.add(new Line(-1L, TIME_TAG.matcher(line).replaceAll("").trim()));
        }
        return out;
    }

    private static long toMs(String min, String sec, String frac) {
        long ms = Long.parseLong(min) * 60_000L + Long.parseLong(sec) * 1000L;
        if (frac != null && !frac.isEmpty()) {
            long f = Long.parseLong(frac);
            // 2 dígitos = centésimas, 3 = milésimas, 1 = décimas
            ms += frac.length() == 1 ? f * 100L : frac.length() == 2 ? f * 10L : f;
        }
        return ms;
    }
}
