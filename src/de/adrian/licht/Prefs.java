package de.adrian.licht;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String NAME = "adrian_licht";
    static final String KEY_SHAKE = "shake_enabled";
    static final String KEY_SENS = "sensitivity";
    static final String KEY_VIB = "vibration_enabled";
    static final String KEY_VIB_STRENGTH = "vibration_strength";
    static final String[] VIB_LABELS = {"Sanft", "Mittel", "Stark", "Sehr stark", "Maximal", "Extrem 💥"};
    static final int DEFAULT_VIB = 4;

    // Licht
    static final String KEY_AUTO_OFF = "auto_off";
    static final int[] AUTO_OFF_MIN = {0, 1, 2, 5, 10, 15, 30};   // 0 = nie
    static final int DEFAULT_AUTO_OFF = 3;                        // 5 Minuten

    // Schutz
    static final String KEY_POCKET = "pocket_guard";
    static final String KEY_BATTERY = "battery_guard";
    static final int BATTERY_LIMIT = 15;
    static final String KEY_SCREEN_OFF = "work_screen_off";
    static final String KEY_SMART_SLEEP = "smart_sleep";
    static final String KEY_SLEEP_MS = "sleep_ms_total";
    static final String KEY_WAKE_COUNT = "sleep_wake_count";
    static final String KEY_WAKE_BY = "sleep_last_wake_by";

    // Sound
    static final String KEY_SOUND = "sound_enabled";
    static final String KEY_SOUND_VOL = "sound_volume";

    // Zähler
    static final String KEY_COUNT = "shake_count";
    static final int DEFAULT_SENS = 2;
    /**
     * Mindest-Beschleunigung pro Schüttel-Ausschlag in m/s² (ohne Schwerkraft),
     * Index = Empfindlichkeit (0 = schwer, 4 = sehr leicht).
     */
    static final float[] THRESHOLDS = {19f, 16f, 12.8f, 12f, 11.5f};
    static final String[] SENS_LABELS = {"Sehr fest", "Fest", "Normal", "Leicht", "Sehr leicht"};

    private Prefs() {}

    static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static boolean shakeEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_SHAKE, true);
    }

    static boolean vibrationEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_VIB, true);
    }

    static int vibrationStrength(Context ctx) {
        return Math.max(0, Math.min(VIB_LABELS.length - 1, get(ctx).getInt(KEY_VIB_STRENGTH, DEFAULT_VIB)));
    }

    static int autoOffMinutes(Context ctx) {
        int i = get(ctx).getInt(KEY_AUTO_OFF, DEFAULT_AUTO_OFF);
        return AUTO_OFF_MIN[Math.max(0, Math.min(AUTO_OFF_MIN.length - 1, i))];
    }

    static boolean pocketGuard(Context ctx) {
        return get(ctx).getBoolean(KEY_POCKET, true);
    }

    /** Auch bei ausgeschaltetem Bildschirm reagieren? (aus = Spar-Modus) */
    static boolean workScreenOff(Context ctx) {
        return get(ctx).getBoolean(KEY_SCREEN_OFF, true);
    }

    static boolean smartSleep(Context ctx) {
        return get(ctx).getBoolean(KEY_SMART_SLEEP, false);
    }

    static boolean batteryGuard(Context ctx) {
        return get(ctx).getBoolean(KEY_BATTERY, true);
    }

    static boolean soundEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_SOUND, true);
    }

    /** Lautstärke 0..100 */
    static int soundVolume(Context ctx) {
        return Math.max(0, Math.min(100, get(ctx).getInt(KEY_SOUND_VOL, 70)));
    }

    static int shakeCount(Context ctx) {
        return get(ctx).getInt(KEY_COUNT, 0);
    }

    static int sensitivity(Context ctx) {
        int s = get(ctx).getInt(KEY_SENS, DEFAULT_SENS);
        return Math.max(0, Math.min(THRESHOLDS.length - 1, s));
    }
}
