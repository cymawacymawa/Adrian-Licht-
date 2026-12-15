package de.adrian.licht;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/** Vibration: Licht AN = ein langes Brummen, Licht AUS = zwei kurze. */
final class Buzz {
    private static final long[] PATTERN_ON = {0, 300};
    private static final long[] PATTERN_OFF = {0, 90, 110, 90};

    private Buzz() {}

    /** Stärke 0..4: Amplitude und Länge wachsen mit. */
    private static final int[] AMPLITUDE = {50, 100, 160, 215, 255};
    private static final float[] LENGTH = {0.5f, 0.75f, 1f, 1.3f, 1.7f};

    static void forTorch(Context ctx, boolean on) {
        if (!Prefs.vibrationEnabled(ctx)) return;
        play(ctx, on, Prefs.vibrationStrength(ctx));
    }

    /** Spielt das Muster mit einer bestimmten Stärke (auch zum Ausprobieren). */
    static void play(Context ctx, boolean on, int strength) {
        strength = Math.max(0, Math.min(AMPLITUDE.length - 1, strength));
        Vibrator v;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (v == null || !v.hasVibrator()) return;
        long[] base = on ? PATTERN_ON : PATTERN_OFF;
        long[] pattern = new long[base.length];
        for (int i = 0; i < base.length; i++) {
            // Vibrationen (ungerade Stellen) werden länger/kürzer, Pausen bleiben gleich
            pattern[i] = (i % 2 == 1) ? Math.round(base[i] * LENGTH[strength]) : base[i];
        }
        if (Build.VERSION.SDK_INT >= 26) {
            int[] amps = new int[pattern.length];
            for (int i = 1; i < amps.length; i += 2) amps[i] = AMPLITUDE[strength];
            if (v.hasAmplitudeControl()) v.vibrate(VibrationEffect.createWaveform(pattern, amps, -1));
            else v.vibrate(VibrationEffect.createWaveform(pattern, -1));
        } else {
            v.vibrate(pattern, -1);
        }
    }
}
