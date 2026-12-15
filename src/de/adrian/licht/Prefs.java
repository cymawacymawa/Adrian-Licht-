package de.adrian.licht;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String NAME = "adrian_licht";
    static final String KEY_SHAKE = "shake_enabled";
    static final String KEY_SENS = "sensitivity";
    static final String KEY_VIB = "vibration_enabled";
    static final int DEFAULT_SENS = 2;
    /** Schwellwert in g, Index = Empfindlichkeit (0 = schwer, 4 = sehr leicht). */
    static final float[] THRESHOLDS = {3.4f, 3.0f, 2.6f, 2.2f, 1.9f};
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

    static int sensitivity(Context ctx) {
        int s = get(ctx).getInt(KEY_SENS, DEFAULT_SENS);
        return Math.max(0, Math.min(THRESHOLDS.length - 1, s));
    }
}
