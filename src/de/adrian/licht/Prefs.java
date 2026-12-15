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
    static final int DEFAULT_SENS = 2;
    /**
     * Mindest-Beschleunigung pro Schüttel-Ausschlag in m/s² (ohne Schwerkraft),
     * Index = Empfindlichkeit (0 = schwer, 4 = sehr leicht).
     */
    static final float[] THRESHOLDS = {20f, 16.5f, 14f, 12.5f, 11.5f};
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

    static int sensitivity(Context ctx) {
        int s = get(ctx).getInt(KEY_SENS, DEFAULT_SENS);
        return Math.max(0, Math.min(THRESHOLDS.length - 1, s));
    }
}
