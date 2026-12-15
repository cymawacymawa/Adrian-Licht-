package de.adrian.licht;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Startet die Schüttel-Erkennung nach einem Neustart automatisch wieder. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && Prefs.shakeEnabled(ctx)) {
            try {
                ShakeService.start(ctx);
            } catch (Exception ignored) {
            }
        }
    }
}
