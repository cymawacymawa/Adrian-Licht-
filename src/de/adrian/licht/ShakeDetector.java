package de.adrian.licht;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Erkennt Schütteln – egal in welche Richtung und wie das Handy gehalten wird.
 *
 * Betrachtet ein gleitendes Zeitfenster (0,6 s) der Beschleunigung OHNE Schwerkraft:
 *  1. Ein großer Teil der Messungen muss kräftig sein (nicht nur ein einzelner Stoß),
 *  2. die Bewegung muss mehrfach die Richtung wechseln (hin – her – hin),
 *  3. in BEIDE Richtungen muss es kräftig sein.
 * Gehen, Laufen, Springen, Hinlegen oder Hochheben erfüllen das nicht gleichzeitig.
 *
 * Funktioniert auch mit wenigen Messungen pro Sekunde (z.B. bei ausgeschaltetem Bildschirm).
 */
final class ShakeDetector {
    static final long WINDOW_MS = 700;
    static final long MIN_SPAN_MS = 250;
    static final int MIN_SAMPLES = 4;
    static final float ACTIVE_FRACTION = 0.35f;   // Anteil kräftiger Messungen im Fenster
    static final int NEEDED_REVERSALS = 3;        // hin -> her -> hin -> her
    static final long MAX_REVERSAL_GAP_MS = 230;  // so schnell schüttelt eine Hand, Schritte sind langsamer
    static final long REARM_QUIET_MS = 500;       // nach dem Auslösen erst wieder scharf, wenn kurz Ruhe ist
    static final float GRAVITY_CALM = 2.5f;       // Schwerkraft nur messen, wenn |a| nahe 9,81 ist
    static final float WEAK_SIDE = 0.55f;         // die schwächere Richtung darf etwas schwächer sein
    static final long COOLDOWN_MS = 700;
    static final long FUSED_GRAVITY_MAX_AGE_MS = 200;
    private static final float ALPHA = 0.85f;     // Tiefpass, falls kein Schwerkraft-Sensor da ist
    private static final int CAP = 128;

    private float threshold;

    private final float[] gravity = new float[3];
    private boolean gravityInit = false;
    private final float[] fusedGravity = new float[3];
    private long fusedGravityTime = Long.MIN_VALUE / 2;

    // Ringpuffer der letzten Messungen
    private final long[] ts = new long[CAP];
    private final float[] lx = new float[CAP], ly = new float[CAP], lz = new float[CAP];
    private int head = 0, size = 0;

    private long lastShake = Long.MIN_VALUE / 2;
    private boolean armed = true;
    private long lastActive = Long.MIN_VALUE / 2;
    private float progress = 0f;

    ShakeDetector(float thresholdMs2) {
        this.threshold = thresholdMs2;
    }

    void setThreshold(float thresholdMs2) {
        this.threshold = thresholdMs2;
    }

    /**
     * Für die Anzeige in der App: Beschleunigungssensor, ~30 Messungen pro Sekunde, sofort liefern.
     * (Bewusst ohne Schwerkraft-Sensor – der nutzt meist das stromhungrige Gyroskop.)
     */
    static void register(SensorManager sm, SensorEventListener l) {
        if (sm == null) return;
        Sensor acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc != null) sm.registerListener(l, acc, 33_333, 0);
    }

    /**
     * Sucht einen Beschleunigungssensor, der den Prozessor selbst wecken kann ("Wake-up").
     * Manche Handys haben ihn nur als "unkalibrierte" Variante – die reicht fürs Schütteln auch,
     * weil die Schwerkraft/Abweichung sowieso herausgerechnet wird.
     */
    static Sensor findWakeupAccelerometer(SensorManager sm) {
        if (sm == null) return null;
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true);
        if (s != null) return s;
        for (Sensor c : sm.getSensorList(Sensor.TYPE_ACCELEROMETER)) if (c.isWakeUpSensor()) return c;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER_UNCALIBRATED, true);
            if (s != null) return s;
            for (Sensor c : sm.getSensorList(Sensor.TYPE_ACCELEROMETER_UNCALIBRATED)) if (c.isWakeUpSensor()) return c;
        }
        return null;
    }

    static boolean isAccelerometer(Sensor s) {
        int t = s.getType();
        return t == Sensor.TYPE_ACCELEROMETER
                || (android.os.Build.VERSION.SDK_INT >= 26 && t == Sensor.TYPE_ACCELEROMETER_UNCALIBRATED);
    }

    /** Verarbeitet ein Sensor-Ereignis. @return true, wenn ein Schütteln erkannt wurde. */
    boolean onEvent(SensorEvent e) {
        long t = e.timestamp / 1_000_000L;   // Messzeitpunkt, nicht Ankunftszeit
        if (e.sensor.getType() == Sensor.TYPE_GRAVITY) {
            onGravity(e.values[0], e.values[1], e.values[2], t);
            return false;
        }
        if (!isAccelerometer(e.sensor)) return false;
        return onSample(e.values[0], e.values[1], e.values[2], t);
    }

    /** Wie nah die aktuelle Bewegung an einem Schütteln ist (0..1) – für die Anzeige. */
    float progress() {
        return progress;
    }

    /** Werte vom Schwerkraft-Sensor (genauer, auch wenn das Handy gedreht wird). */
    void onGravity(float gx, float gy, float gz, long timeMs) {
        fusedGravity[0] = gx; fusedGravity[1] = gy; fusedGravity[2] = gz;
        fusedGravityTime = timeMs;
    }

    /** @return true, wenn gerade ein Schütteln erkannt wurde. */
    boolean onSample(float x, float y, float z, long timeMs) {
        // --- Schwerkraft entfernen ---
        if (!gravityInit) {
            gravity[0] = x; gravity[1] = y; gravity[2] = z;
            gravityInit = true;
        } else if (Math.abs(Math.sqrt(x * x + y * y + z * z) - 9.81) < GRAVITY_CALM) {
            gravity[0] = ALPHA * gravity[0] + (1 - ALPHA) * x;
            gravity[1] = ALPHA * gravity[1] + (1 - ALPHA) * y;
            gravity[2] = ALPHA * gravity[2] + (1 - ALPHA) * z;
        }
        float[] g = (timeMs - fusedGravityTime <= FUSED_GRAVITY_MAX_AGE_MS) ? fusedGravity : gravity;
        float ax = x - g[0], ay = y - g[1], az = z - g[2];
        add(timeMs, ax, ay, az);
        float weakT = threshold * WEAK_SIDE;
        if (ax * ax + ay * ay + az * az >= weakT * weakT) lastActive = timeMs;
        if (!armed && timeMs - lastActive >= REARM_QUIET_MS && timeMs - lastShake > COOLDOWN_MS) armed = true;

        // --- altes aus dem Fenster werfen ---
        while (size > 0 && timeMs - ts[idx(0)] > WINDOW_MS) { head = (head + 1) % CAP; size--; }
        progress = 0f;
        if (size < MIN_SAMPLES) return false;
        long span = timeMs - ts[idx(0)];

        // --- 1. Anteil kräftiger Messungen + Hauptrichtung ---
        float t2 = threshold * threshold;
        int active = 0;
        float px = 0, py = 0, pz = 0;     // Hauptrichtung (Vorzeichen-bereinigt aufsummiert)
        int ref = -1;
        for (int i = 0; i < size; i++) {
            int k = idx(i);
            float m2 = lx[k] * lx[k] + ly[k] * ly[k] + lz[k] * lz[k];
            if (m2 < t2) continue;
            active++;
            if (ref < 0) ref = k;
            float d = lx[k] * lx[ref] + ly[k] * ly[ref] + lz[k] * lz[ref];
            float s = d >= 0 ? 1 : -1;
            px += s * lx[k]; py += s * ly[k]; pz += s * lz[k];
        }
        float fraction = active / (float) size;
        float pn = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (active == 0 || pn < 1e-3f) return false;
        px /= pn; py /= pn; pz /= pn;

        // --- 2. Richtungswechsel entlang der Hauptrichtung, 3. Stärke in beide Richtungen ---
        int reversals = 0, lastSign = 0;
        long lastRev = Long.MIN_VALUE / 2, lastStrongT = 0;
        float maxPos = 0, maxNeg = 0;
        float weak = threshold * WEAK_SIDE;
        for (int i = 0; i < size; i++) {
            int k = idx(i);
            float d = lx[k] * px + ly[k] * py + lz[k] * pz;
            if (d > maxPos) maxPos = d;
            if (-d > maxNeg) maxNeg = -d;
            if (Math.abs(d) < weak) continue;
            int s = d > 0 ? 1 : -1;
            if (lastSign != 0 && s != lastSign) {
                // Abstand zum vorigen Richtungswechsel zu groß -> neu zählen
                if (reversals > 0 && ts[k] - lastRev > MAX_REVERSAL_GAP_MS) reversals = 0;
                // Zwischen zwei Ausschlägen zu lange nichts -> kein zusammenhängendes Schütteln
                if (ts[k] - lastStrongT > MAX_REVERSAL_GAP_MS) reversals = 0;
                else reversals++;
                lastRev = ts[k];
            }
            lastSign = s;
            lastStrongT = ts[k];
        }
        float strong = Math.max(maxPos, maxNeg), weaker = Math.min(maxPos, maxNeg);
        boolean bothSides = strong >= threshold && weaker >= weak;

        progress = Math.min(1f, fraction / ACTIVE_FRACTION) * 0.5f
                + Math.min(1f, reversals / (float) NEEDED_REVERSALS) * 0.5f;
        if (!bothSides) progress = Math.min(progress, 0.6f);
        if (!armed) progress = 0f;

        if (span >= MIN_SPAN_MS && fraction >= ACTIVE_FRACTION
                && reversals >= NEEDED_REVERSALS && bothSides
                && armed) {
            lastShake = timeMs;
            armed = false;
            size = 0;           // Fenster leeren, damit nicht direkt nochmal ausgelöst wird
            progress = 1f;
            return true;
        }
        return false;
    }

    private void add(long t, float x, float y, float z) {
        int k = (head + size) % CAP;
        if (size == CAP) { head = (head + 1) % CAP; size--; k = (head + size) % CAP; }
        ts[k] = t; lx[k] = x; ly[k] = y; lz[k] = z;
        size++;
    }

    /** Index des i-ten Elements ab dem ältesten noch gültigen. */
    private int idx(int i) {
        return (head + i) % CAP;
    }
}
