package com.amp39.player.utils;

import android.content.Context;
import android.content.SharedPreferences;
import com.amp39.player.audio.EqualizerDsp;

/**
 * Ajustes del ecualizador y del refuerzo de graves. La pantalla los cambia y
 * {@link com.amp39.player.audio.EqualizerAudioProcessor} los lee mientras suena la música.
 */
public final class EqualizerManager {

    private static final EqualizerManager INSTANCE = new EqualizerManager();

    public static EqualizerManager getInstance() { return INSTANCE; }

    private static final String PREFS = "equalizer_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_LEVELS = "band_levels";
    private static final String KEY_BASS = "bass_strength";
    private static final String KEY_PRESET = "preset";

    private static final int MIN_LEVEL = -1500;        // milibelios (1 dB = 100)
    private static final int MAX_LEVEL = 1500;
    private static final float MAX_BASS_DB = 10f;
    private static final int BANDS = EqualizerDsp.BAND_HZ.length;

    private static final String[] PRESET_NAMES = {
            "Normal", "Classical", "Dance", "Flat", "Folk",
            "Heavy Metal", "Hip Hop", "Jazz", "Pop", "Rock"};
    /** Ganancia de cada banda en dB, en el mismo orden que los nombres. */
    private static final int[][] PRESET_DB = {
            {3, 0, 0, 0, 3}, {5, 3, -2, 4, 4}, {6, 0, 2, 4, 1}, {0, 0, 0, 0, 0}, {3, 0, 0, 2, -1},
            {4, 1, 9, 3, 0}, {5, 3, 0, 1, 3}, {4, 2, -2, 2, 5}, {-1, 2, 5, 1, -2}, {5, 3, -1, 3, 5}};

    private Context appContext;
    private volatile EqualizerDsp.Settings settings =
            new EqualizerDsp.Settings(false, new float[BANDS], 0f);

    private EqualizerManager() {}

    /** Carga los ajustes guardados. */
    public synchronized void init(Context ctx) {
        if (appContext != null) return;
        appContext = ctx.getApplicationContext();
        refresh();
    }

    /** Copia vigente de los ajustes (se puede llamar desde el hilo de audio). */
    public EqualizerDsp.Settings getSettings() { return settings; }

    private synchronized void refresh() {
        float[] db = new float[BANDS];
        for (int i = 0; i < BANDS; i++) db[i] = getBandLevel(i) / 100f;
        settings = new EqualizerDsp.Settings(isEnabled(), db,
                MAX_BASS_DB * getBassStrength() / 1000f);
    }

    // ── Estado general ────────────────────────────────────────────────────────

    public boolean isAvailable() { return appContext != null; }

    public boolean isEnabled() { return prefs().getBoolean(KEY_ENABLED, false); }

    public synchronized void setEnabled(boolean on) {
        prefs().edit().putBoolean(KEY_ENABLED, on).apply();
        refresh();
    }

    // ── Bandas ────────────────────────────────────────────────────────────────

    public int getBandCount() { return BANDS; }

    public int getMinLevel() { return MIN_LEVEL; }

    public int getMaxLevel() { return MAX_LEVEL; }

    /** Frecuencia central de la banda, en Hz. */
    public int getCenterFreqHz(int band) { return EqualizerDsp.BAND_HZ[band]; }

    public synchronized int getBandLevel(int band) { return loadLevels()[band]; }

    public synchronized void setBandLevel(int band, int levelMillibels) {
        int[] levels = loadLevels();
        levels[band] = clampLevel(levelMillibels);
        saveLevels(levels, -1);   // ajuste manual = "personalizado"
    }

    private int[] loadLevels() {
        int[] levels = new int[BANDS];
        String saved = prefs().getString(KEY_LEVELS, "");
        String[] parts = saved == null || saved.isEmpty() ? new String[0] : saved.split(",");
        if (parts.length != BANDS) return levels;
        for (int i = 0; i < BANDS; i++) {
            try { levels[i] = clampLevel(Integer.parseInt(parts[i].trim())); }
            catch (NumberFormatException ignored) {}
        }
        return levels;
    }

    private void saveLevels(int[] levels, int preset) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < levels.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(levels[i]);
        }
        prefs().edit().putString(KEY_LEVELS, sb.toString()).putInt(KEY_PRESET, preset).apply();
        refresh();
    }

    private static int clampLevel(int level) {
        return Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
    }

    // ── Preajustes ────────────────────────────────────────────────────────────

    public int getPresetCount() { return PRESET_NAMES.length; }

    public String getPresetName(int index) { return PRESET_NAMES[index]; }

    /** Índice del preajuste activo, o -1 si es personalizado. */
    public int getCurrentPreset() { return prefs().getInt(KEY_PRESET, -1); }

    public synchronized void usePreset(int index) {
        if (index < 0 || index >= PRESET_DB.length) return;
        int[] levels = new int[BANDS];
        for (int i = 0; i < BANDS; i++) levels[i] = PRESET_DB[index][i] * 100;
        saveLevels(levels, index);
    }

    // ── Refuerzo de graves ────────────────────────────────────────────────────

    public boolean isBassSupported() { return true; }

    /** 0 a 1000. */
    public int getBassStrength() { return prefs().getInt(KEY_BASS, 0); }

    public synchronized void setBassStrength(int strength) {
        prefs().edit().putInt(KEY_BASS, Math.max(0, Math.min(1000, strength))).apply();
        refresh();
    }

    // ── Restablecer ───────────────────────────────────────────────────────────

    public synchronized void reset() {
        saveLevels(new int[BANDS], -1);
        setBassStrength(0);
    }

    private SharedPreferences prefs() {
        return appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
