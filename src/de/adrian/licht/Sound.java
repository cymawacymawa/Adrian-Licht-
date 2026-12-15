package de.adrian.licht;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;

/** Furz-Sound beim Umschalten. AN = langer Pfrrrt, AUS = kurzer Pft. */
final class Sound {
    private static SoundPool pool;
    private static int idOn, idOff;
    private static int loaded = 0;
    private static int pendingId = 0;
    private static float pendingVol = 0f;

    private Sound() {}

    private static synchronized void init(Context ctx) {
        if (pool != null) return;
        pool = new SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                synchronized (Sound.class) {
                    loaded++;
                    if (pendingId == sampleId) {
                        sp.play(sampleId, pendingVol, pendingVol, 1, 0, 1f);
                        pendingId = 0;
                    }
                }
            }
        });
        Context app = ctx.getApplicationContext();
        idOn = pool.load(app, R.raw.fart_on, 1);
        idOff = pool.load(app, R.raw.fart_off, 1);
    }

    /** Vorab laden, damit der erste Sound nicht verzögert kommt. */
    static void preload(Context ctx) {
        init(ctx);
    }

    static void forTorch(Context ctx, boolean on) {
        if (!Prefs.soundEnabled(ctx)) return;
        // Im Lautlos-/Vibrationsmodus des Handys bleibt es still
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        play(ctx, on, Prefs.soundVolume(ctx));
    }

    /** Spielt den Sound mit Lautstärke 0..100 (auch zum Ausprobieren). */
    static synchronized void play(Context ctx, boolean on, int volume) {
        init(ctx);
        float v = Math.max(0, Math.min(100, volume)) / 100f;
        v = v * v; // fühlt sich gleichmäßiger an als linear
        int id = on ? idOn : idOff;
        if (loaded < 2) {   // noch nicht fertig geladen -> danach abspielen
            pendingId = id;
            pendingVol = v;
            return;
        }
        pool.play(id, v, v, 1, 0, 1f);
    }
}
