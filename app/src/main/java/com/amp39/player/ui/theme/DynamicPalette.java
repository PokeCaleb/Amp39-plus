package com.amp39.player.ui.theme;

/**
 * Colores de la interfaz. {@link #fromSeed} los deriva de un color de la carátula,
 * limitando saturación y luminosidad para que el texto siempre se lea.
 * Es Java puro (sin clases de Android).
 */
public final class DynamicPalette {

    public final int background, card, cardActive, bar, chipActive, accent, onAccent,
            text, textSecondary;

    DynamicPalette(int background, int card, int cardActive, int bar, int chipActive,
                   int accent, int onAccent, int text, int textSecondary) {
        this.background = background;
        this.card = card;
        this.cardActive = cardActive;
        this.bar = bar;
        this.chipActive = chipActive;
        this.accent = accent;
        this.onAccent = onAccent;
        this.text = text;
        this.textSecondary = textSecondary;
    }

    /** Paleta oscura a partir del color elegido en la carátula. */
    public static DynamicPalette fromSeed(int rgb) {
        float[] hsl = toHsl(rgb);
        float h = hsl[0];
        float s = hsl[1];
        // Una carátula en blanco y negro no debe teñirse de un color inventado.
        boolean gray = s < 0.10f;
        float surface = gray ? s : Math.min(s, 0.24f);
        float accentSat = gray ? s : clamp(s, 0.35f, 0.65f);
        return new DynamicPalette(
                fromHsl(h, surface, 0.085f),
                fromHsl(h, surface, 0.135f),
                fromHsl(h, surface, 0.215f),
                fromHsl(h, surface, 0.185f),
                fromHsl(h, surface, 0.265f),
                fromHsl(h, accentSat, 0.74f),
                fromHsl(h, Math.min(accentSat, 0.40f), 0.10f),
                fromHsl(h, Math.min(surface, 0.12f), 0.93f),
                fromHsl(h, Math.min(surface, 0.12f), 0.76f));
    }

    /** Mezcla dos paletas (t de 0 a 1) para la transición entre canciones. */
    public static DynamicPalette blend(DynamicPalette a, DynamicPalette b, float t) {
        return new DynamicPalette(
                mix(a.background, b.background, t), mix(a.card, b.card, t),
                mix(a.cardActive, b.cardActive, t), mix(a.bar, b.bar, t),
                mix(a.chipActive, b.chipActive, t), mix(a.accent, b.accent, t),
                mix(a.onAccent, b.onAccent, t), mix(a.text, b.text, t),
                mix(a.textSecondary, b.textSecondary, t));
    }

    public static int mix(int a, int b, float t) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int from = (a >>> shift) & 0xFF;
            int to = (b >>> shift) & 0xFF;
            result |= Math.round(from + (to - from) * t) << shift;
        }
        return result;
    }

    static float[] toHsl(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        float d = max - min;
        if (d == 0f) return new float[]{0f, 0f, l};
        float s = d / (1f - Math.abs(2f * l - 1f));
        float h;
        if (max == r) h = ((g - b) / d) % 6f;
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        h *= 60f;
        if (h < 0f) h += 360f;
        return new float[]{h, Math.min(s, 1f), l};
    }

    private static int fromHsl(float h, float s, float l) {
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c / 2f;
        float r, g, b;
        if (h < 60f)       { r = c; g = x; b = 0; }
        else if (h < 120f) { r = x; g = c; b = 0; }
        else if (h < 180f) { r = 0; g = c; b = x; }
        else if (h < 240f) { r = 0; g = x; b = c; }
        else if (h < 300f) { r = x; g = 0; b = c; }
        else               { r = c; g = 0; b = x; }
        return 0xFF000000
                | (Math.round((r + m) * 255f) << 16)
                | (Math.round((g + m) * 255f) << 8)
                | Math.round((b + m) * 255f);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Elige el color representativo entre los detectados en la carátula: pesa el área
     * que ocupa y su viveza, e ignora casi negros y casi blancos (bordes y bandas).
     *
     * @return el índice elegido, o -1 si no hay colores.
     */
    public static int pickSeed(int[] colors, int[] populations) {
        int best = -1;
        float bestScore = -1f;
        int largest = -1;
        for (int i = 0; i < colors.length; i++) {
            if (largest < 0 || populations[i] > populations[largest]) largest = i;
            float[] hsl = toHsl(colors[i]);
            if (hsl[2] < 0.12f || hsl[2] > 0.90f) continue;
            float score = populations[i] * (0.15f + hsl[1]);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best >= 0 ? best : largest;
    }
}
