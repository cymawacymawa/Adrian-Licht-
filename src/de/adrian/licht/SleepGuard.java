package de.adrian.licht;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Schlaf-Modus für Handys ohne Spar-Sensor:
 * Liegt das Handy eine Weile still, darf der Prozessor schlafen. Bewegungs-Sensoren, die das
 * Handy wecken können (Hochnehmen, Kippen, …), holen die App wieder zurück.
 */
final class SleepGuard {

    interface Callback {
        /** Ein Weck-Sensor hat ausgelöst. */
        void onWake(String byWhom);
    }

    static final long STILL_MS = 3 * 60_000L;     // so lange still -> schlafen
    private static final float MOTION_DELTA = 0.6f;  // m/s² Änderung zwischen zwei Messungen = Bewegung

    /** Weck-Sensoren: Significant Motion, Tilt, Pick Up, Orientierung, Samsung "Wake Up Motion". */
    private static final int[] WAKE_TYPES = {17, 22, 25, 27, 65590};

    private final SensorManager sm;
    private final Callback cb;
    private final List<Sensor> continuous = new ArrayList<>();
    private final List<Sensor> oneShot = new ArrayList<>();

    private boolean armed = false;
    private long armTime = 0;
    /** Erste Meldungen direkt nach dem Scharfschalten ignorieren (manche Sensoren melden sofort ihren Zustand). */
    private static final long ARM_GRACE_MS = 1500;
    private long lastMotion = SystemClock.elapsedRealtime();
    private float px, py, pz;
    private boolean hasPrev = false;

    private final SensorEventListener listener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            fire(e.sensor);
        }
        @Override public void onAccuracyChanged(Sensor s, int a) {}
    };

    private final TriggerEventListener trigger = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent e) {
            fire(e.sensor);
        }
    };

    SleepGuard(SensorManager sm, Callback cb) {
        this.sm = sm;
        this.cb = cb;
        if (sm == null) return;
        for (Sensor s : sm.getSensorList(Sensor.TYPE_ALL)) {
            if (!s.isWakeUpSensor()) continue;
            boolean wanted = false;
            for (int t : WAKE_TYPES) if (s.getType() == t) wanted = true;
            if (!wanted) continue;
            if (s.getReportingMode() == Sensor.REPORTING_MODE_ONE_SHOT) oneShot.add(s);
            else continuous.add(s);
        }
    }

    boolean available() {
        return !continuous.isEmpty() || !oneShot.isEmpty();
    }

    /** Namen der gefundenen Weck-Sensoren (für die Anzeige). */
    String sensorNames() {
        StringBuilder sb = new StringBuilder();
        for (Sensor s : oneShot) sb.append(sb.length() > 0 ? ", " : "").append(s.getName());
        for (Sensor s : continuous) sb.append(sb.length() > 0 ? ", " : "").append(s.getName());
        return sb.toString();
    }

    /** Mit jeder Beschleunigungs-Messung aufrufen: merkt sich, wann zuletzt Bewegung war. */
    void onAccel(float x, float y, float z) {
        if (hasPrev) {
            float dx = x - px, dy = y - py, dz = z - pz;
            if (dx * dx + dy * dy + dz * dz > MOTION_DELTA * MOTION_DELTA) {
                lastMotion = SystemClock.elapsedRealtime();
            }
        }
        px = x; py = y; pz = z;
        hasPrev = true;
    }

    void noteMotion() {
        lastMotion = SystemClock.elapsedRealtime();
    }

    boolean movedWithin(long ms) {
        return SystemClock.elapsedRealtime() - lastMotion < ms;
    }

    boolean isStill() {
        return SystemClock.elapsedRealtime() - lastMotion >= STILL_MS;
    }

    /** Weck-Sensoren scharf schalten (vor dem Einschlafen). */
    void arm() {
        if (armed || sm == null) return;
        for (Sensor s : continuous) {
            try {
                sm.registerListener(listener, s, SensorManager.SENSOR_DELAY_NORMAL);
            } catch (Exception ignored) {
            }
        }
        for (Sensor s : oneShot) {
            try {
                sm.requestTriggerSensor(trigger, s);
            } catch (Exception ignored) {
            }
        }
        armTime = SystemClock.elapsedRealtime();
        armed = true;
    }

    /** Weck-Sensoren abschalten (nach dem Aufwachen). */
    void disarm() {
        if (!armed || sm == null) return;
        try { sm.unregisterListener(listener); } catch (Exception ignored) {}
        for (Sensor s : oneShot) {
            try { sm.cancelTriggerSensor(trigger, s); } catch (Exception ignored) {}
        }
        armed = false;
    }

    private void fire(Sensor s) {
        if (!armed) return;
        if (s.getReportingMode() != Sensor.REPORTING_MODE_ONE_SHOT
                && SystemClock.elapsedRealtime() - armTime < ARM_GRACE_MS) return;
        noteMotion();
        cb.onWake(s.getName());
    }
}
