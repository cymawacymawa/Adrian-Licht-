package de.adrian.licht;

import android.content.Context;

/** Rückmeldung beim Umschalten: Vibration + Sound. */
final class Feedback {
    private Feedback() {}

    static void onToggle(Context ctx, boolean on) {
        Buzz.forTorch(ctx, on);
        Sound.forTorch(ctx, on);
    }
}
