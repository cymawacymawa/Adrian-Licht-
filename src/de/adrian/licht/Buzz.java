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

    static void forTorch(Context ctx, boolean on) {
        if (!Prefs.vibrationEnabled(ctx)) return;
        Vibrator v;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (v == null || !v.hasVibrator()) return;
        long[] pattern = on ? PATTERN_ON : PATTERN_OFF;
        if (Build.VERSION.SDK_INT >= 26) {
            int[] amps = new int[pattern.length];
            for (int i = 1; i < amps.length; i += 2) amps[i] = 255; // volle Stärke
            if (v.hasAmplitudeControl()) v.vibrate(VibrationEffect.createWaveform(pattern, amps, -1));
            else v.vibrate(VibrationEffect.createWaveform(pattern, -1));
        } else {
            v.vibrate(pattern, -1);
        }
    }
}
