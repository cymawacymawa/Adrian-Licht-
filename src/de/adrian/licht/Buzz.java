package de.adrian.licht;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * Vibration: Licht AN = ein langes Brummen, Licht AUS = zwei kurze.
 * Läuft als "Wecker"-Vibration, damit das Handy sie nicht abschwächt.
 */
final class Buzz {
    private static final long[] PATTERN_ON = {0, 400};
    private static final long[] PATTERN_OFF = {0, 160, 120, 160};

    /** Pro Stufe (Sanft … Extrem): Stärke 1–255 und Längen-Faktor. */
    private static final int[] AMPLITUDE = {110, 170, 220, 255, 255, 255};
    private static final float[] LENGTH = {0.6f, 0.8f, 1.0f, 1.3f, 1.7f, 2.4f};

    private Buzz() {}

    static void forTorch(Context ctx, boolean on) {
        if (!Prefs.vibrationEnabled(ctx)) return;
        play(ctx, on, Prefs.vibrationStrength(ctx));
    }

    /** Spielt das Muster mit einer bestimmten Stufe (auch zum Ausprobieren). */
    static void play(Context ctx, boolean on, int level) {
        level = Math.max(0, Math.min(AMPLITUDE.length - 1, level));
        Vibrator v;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (v == null || !v.hasVibrator()) return;

        long[] base = on ? PATTERN_ON : PATTERN_OFF;
        boolean extreme = level == AMPLITUDE.length - 1;
        // Extrem: Muster doppelt hintereinander
        long[] src = extreme ? concat(base, new long[]{140}, base) : base;
        long[] pattern = new long[src.length];
        for (int i = 0; i < src.length; i++) {
            // Vibrationen (ungerade Stellen) werden länger, Pausen bleiben gleich
            pattern[i] = (i % 2 == 1) ? Math.round(src[i] * LENGTH[level]) : src[i];
        }

        if (Build.VERSION.SDK_INT >= 26) {
            int[] amps = new int[pattern.length];
            for (int i = 1; i < amps.length; i += 2) amps[i] = AMPLITUDE[level];
            VibrationEffect effect = v.hasAmplitudeControl()
                    ? VibrationEffect.createWaveform(pattern, amps, -1)
                    : VibrationEffect.createWaveform(pattern, -1);
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM));
            } else {
                v.vibrate(effect, alarmAttributes());
            }
        } else {
            v.vibrate(pattern, -1, alarmAttributes());
        }
    }

    private static AudioAttributes alarmAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    /** Hängt Arrays aneinander; die Pause zwischen den Teilen wird an die letzte Pause angehängt. */
    private static long[] concat(long[] a, long[] gap, long[] b) {
        // a endet mit einer Vibration -> gap ist die Pause -> b beginnt mit Pause 0, die wir überspringen
        long[] r = new long[a.length + gap.length + b.length - 1];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(gap, 0, r, a.length, gap.length);
        System.arraycopy(b, 1, r, a.length + gap.length, b.length - 1);
        return r;
    }
}
