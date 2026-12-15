package de.adrian.licht;

/**
 * Erkennt echtes Schütteln: mehrere kräftige Ausschläge HIN und HER auf derselben Achse
 * kurz hintereinander. Die Schwerkraft wird herausgefiltert.
 *
 * Warum Gehen/Laufen/Springen nicht auslöst: Nach unten kann ein Körper höchstens mit
 * Erdbeschleunigung (9,81 m/s²) fallen. Der Schwellwert liegt immer darüber und muss in
 * BEIDE Richtungen überschritten werden – das schafft nur die Hand beim Schütteln.
 */
final class ShakeDetector {
    static final int NEEDED_PEAKS = 4;        // = 2x hin und her
    static final long MIN_GAP_MS = 50;        // schneller geht keine Hand
    static final long MAX_GAP_MS = 350;       // sonst ist es kein zusammenhängendes Schütteln
    static final long WINDOW_MS = 1200;
    static final long COOLDOWN_MS = 1500;
    private static final float ALPHA = 0.85f;  // Tiefpass für die Schwerkraft

    private final float[] gravity = new float[3];
    private boolean initialized = false;
    private float threshold;

    private int count = 0;
    private int axis = -1;
    private int lastSign = 0;
    private long firstPeak = 0;
    private long lastPeak = 0;
    private long lastShake = -COOLDOWN_MS;

    ShakeDetector(float thresholdMs2) {
        this.threshold = thresholdMs2;
    }

    void setThreshold(float thresholdMs2) {
        this.threshold = thresholdMs2;
    }

    /** @return true, wenn gerade ein Schütteln erkannt wurde. */
    boolean onSample(float x, float y, float z, long timeMs) {
        if (!initialized) {
            gravity[0] = x; gravity[1] = y; gravity[2] = z;
            initialized = true;
            return false;
        }
        gravity[0] = ALPHA * gravity[0] + (1 - ALPHA) * x;
        gravity[1] = ALPHA * gravity[1] + (1 - ALPHA) * y;
        gravity[2] = ALPHA * gravity[2] + (1 - ALPHA) * z;
        float[] lin = {x - gravity[0], y - gravity[1], z - gravity[2]};

        if (count > 0 && timeMs - lastPeak > MAX_GAP_MS) count = 0;

        if (count == 0) {
            int ax = 0;
            for (int i = 1; i < 3; i++) if (Math.abs(lin[i]) > Math.abs(lin[ax])) ax = i;
            if (Math.abs(lin[ax]) < threshold) return false;
            axis = ax;
            lastSign = lin[ax] > 0 ? 1 : -1;
            count = 1;
            firstPeak = lastPeak = timeMs;
            return false;
        }

        float v = lin[axis];
        if (Math.abs(v) < threshold) return false;
        int sign = v > 0 ? 1 : -1;
        if (sign == lastSign) {          // derselbe Ausschlag dauert noch an
            lastPeak = timeMs;
            return false;
        }
        if (timeMs - lastPeak < MIN_GAP_MS) return false;

        count++;
        lastSign = sign;
        lastPeak = timeMs;

        if (count >= NEEDED_PEAKS) {
            boolean inWindow = timeMs - firstPeak <= WINDOW_MS;
            count = 0;
            if (inWindow && timeMs - lastShake > COOLDOWN_MS) {
                lastShake = timeMs;
                return true;
            }
        }
        return false;
    }
}
