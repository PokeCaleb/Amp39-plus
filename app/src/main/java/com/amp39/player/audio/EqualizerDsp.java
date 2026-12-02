package com.amp39.player.audio;

/**
 * Matemáticas del ecualizador (sin dependencias de Android): cinco filtros de campana, un filtro
 * de graves y un limitador que evita la distorsión cuando se suben mucho las bandas.
 * Los coeficientes siguen las fórmulas "Audio EQ Cookbook" de Robert Bristow-Johnson.
 */
public final class EqualizerDsp {

    /** Frecuencia central de cada banda, en Hz. */
    public static final int[] BAND_HZ = {60, 230, 910, 3600, 14000};
    private static final double BAND_Q = 0.7;
    private static final double BASS_HZ = 110;
    private static final float CEILING = 32767f;

    /** Ajustes inmutables: la pantalla crea una copia nueva con cada cambio. */
    public static final class Settings {
        public final boolean enabled;
        private final float[] bandDb;
        private final float bassDb;

        public Settings(boolean enabled, float[] bandDb, float bassDb) {
            this.enabled = enabled;
            this.bandDb = bandDb.clone();
            this.bassDb = bassDb;
        }
    }

    private final int channels;
    private final int sampleRate;
    private final float releaseStep;
    private double[][] coefficients = new double[0][];   // {b0, b1, b2, a1, a2} por filtro
    private double[][][] state;                          // [canal][filtro][2]
    private float limiterGain = 1f;

    public EqualizerDsp(int sampleRate, int channels) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        // El limitador recupera el volumen en unos 200 ms.
        this.releaseStep = (float) (1.0 - Math.exp(-1.0 / (0.2 * sampleRate)));
        this.state = new double[channels][BAND_HZ.length + 1][2];
    }

    public void apply(Settings s) {
        double[][] c = new double[BAND_HZ.length + 1][];
        for (int i = 0; i < BAND_HZ.length; i++) c[i] = peaking(BAND_HZ[i], s.bandDb[i]);
        c[BAND_HZ.length] = lowShelf(BASS_HZ, s.bassDb);
        coefficients = c;
    }

    /** Procesa un cuadro (una muestra por canal), modificándolo. */
    public void processFrame(float[] frame) {
        float peak = 0f;
        for (int ch = 0; ch < channels; ch++) {
            double x = frame[ch];
            for (int f = 0; f < coefficients.length; f++) {
                double[] k = coefficients[f];
                if (k == null) continue;
                double[] z = state[ch][f];
                double y = k[0] * x + z[0];
                z[0] = k[1] * x - k[3] * y + z[1];
                z[1] = k[2] * x - k[4] * y;
                x = y;
            }
            frame[ch] = (float) x;
            peak = Math.max(peak, Math.abs(frame[ch]));
        }
        limiterGain += (1f - limiterGain) * releaseStep;
        if (peak * limiterGain > CEILING) limiterGain = CEILING / peak;
        for (int ch = 0; ch < channels; ch++) frame[ch] *= limiterGain;
    }

    /** null = el filtro no hace nada (0 dB o frecuencia demasiado alta para este audio). */
    private double[] peaking(double hz, double db) {
        if (db == 0 || hz >= sampleRate * 0.45) return null;
        double a = Math.pow(10, db / 40);
        double w = 2 * Math.PI * hz / sampleRate;
        double alpha = Math.sin(w) / (2 * BAND_Q);
        double cos = Math.cos(w);
        double a0 = 1 + alpha / a;
        return new double[]{(1 + alpha * a) / a0, -2 * cos / a0, (1 - alpha * a) / a0,
                -2 * cos / a0, (1 - alpha / a) / a0};
    }

    private double[] lowShelf(double hz, double db) {
        if (db == 0 || hz >= sampleRate * 0.45) return null;
        double a = Math.pow(10, db / 40);
        double w = 2 * Math.PI * hz / sampleRate;
        double cos = Math.cos(w);
        double beta = 2 * Math.sqrt(a) * (Math.sin(w) / 2 * Math.sqrt(2));
        double a0 = (a + 1) + (a - 1) * cos + beta;
        return new double[]{
                a * ((a + 1) - (a - 1) * cos + beta) / a0,
                2 * a * ((a - 1) - (a + 1) * cos) / a0,
                a * ((a + 1) - (a - 1) * cos - beta) / a0,
                -2 * ((a - 1) + (a + 1) * cos) / a0,
                ((a + 1) + (a - 1) * cos - beta) / a0};
    }
}
