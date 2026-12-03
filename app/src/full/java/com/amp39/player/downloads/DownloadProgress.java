package com.amp39.player.downloads;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calcula el avance total de una descarga a partir de las líneas de yt-dlp. Un video suele bajar
 * dos archivos (video y audio), cada uno de 0 a 100 %, y después se unen: aquí se combinan en
 * una sola barra que nunca retrocede.
 */
final class DownloadProgress {

    private static final Pattern FORMATS = Pattern.compile("Downloading \\d+ format\\(s\\):\\s*(\\S+)");
    private static final Pattern ITEM = Pattern.compile("^\\[download\\] Downloading (?:item|video) (\\d+) of (\\d+)");
    private static final Pattern ARIA = Pattern.compile("\\[#\\w+\\s[^\\]]*?\\((\\d+)%\\)");
    private static final Pattern PERCENT = Pattern.compile("^\\[download\\]\\s+(\\d+(?:\\.\\d+)?)%");
    private static final Pattern AUXILIARY = Pattern.compile(
            "\\.(vtt|srt|ass|lrc|ttml|srv\\d|json3?|jpe?g|png|webp)$");
    private static final String[] POST_PROCESSORS = {
            "[Merger]", "[ExtractAudio]", "[Metadata]", "[EmbedSubtitle]", "[EmbedThumbnail]",
            "[ThumbnailsConvertor]", "[VideoConvertor]", "[VideoRemuxer]", "[Fixup", "[MoveFiles]"};

    private int parts = 1;          // archivos que forman el elemento actual
    private int part = 0;           // cuál se está descargando
    private int item = 1;           // posición dentro de una lista de reproducción
    private int items = 1;
    private boolean auxiliary;      // subtítulos o miniaturas: no cuentan para la barra
    private boolean processing;
    private int percent;

    void update(String line) {
        if (line == null) return;
        String l = line.trim();
        Matcher m = ITEM.matcher(l);
        if (m.find()) {
            item = Integer.parseInt(m.group(1));
            items = Math.max(1, Integer.parseInt(m.group(2)));
            parts = 1;
            part = 0;
            processing = false;
            return;
        }
        m = FORMATS.matcher(l);
        if (m.find()) {
            parts = m.group(1).split("\\+").length;
            part = 0;
            return;
        }
        if (l.startsWith("[download] Destination:")) {
            auxiliary = isAuxiliaryFile(l);
            if (!auxiliary) part++;
            processing = false;
            return;
        }
        m = ARIA.matcher(l);
        if (m.find() && !auxiliary) {
            double current = Math.min(100, Double.parseDouble(m.group(1))) / 100.0;
            int index = Math.min(Math.max(part, 1), parts);
            double ofItem = (index - 1 + current) / parts;
            double total = (Math.min(item, items) - 1 + ofItem) / items * 100;
            percent = Math.max(percent, (int) Math.min(99, total));
            processing = false;
            return;
        }
        m = PERCENT.matcher(l);
        if (m.find()) {
            if (auxiliary) return;
            double current = Math.min(100, Double.parseDouble(m.group(1))) / 100.0;
            int index = Math.min(Math.max(part, 1), parts);
            double ofItem = (index - 1 + current) / parts;
            double total = (Math.min(item, items) - 1 + ofItem) / items * 100;
            // Se reserva el 100 % para cuando el archivo ya está guardado.
            percent = Math.max(percent, (int) Math.min(99, total));
            processing = false;
            return;
        }
        for (String prefix : POST_PROCESSORS) {
            if (l.startsWith(prefix)) { processing = true; return; }
        }
    }

    static boolean isAuxiliaryFile(String line) {
        return line != null && AUXILIARY.matcher(line.trim().toLowerCase(Locale.ROOT)).find();
    }

    int percent() { return percent; }

    /** Vuelve a empezar (reintento del mismo elemento con otro descargador). */
    void reset() {
        parts = 1; part = 0; item = 1; items = 1;
        auxiliary = false; processing = false; percent = 0;
    }

    boolean isProcessing() { return processing; }
}
