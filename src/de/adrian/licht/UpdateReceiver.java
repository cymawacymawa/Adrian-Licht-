package de.adrian.licht;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nach einem Update: Schüttel-Erkennung sofort wieder starten. */
public class UpdateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()) && Prefs.shakeEnabled(ctx)) {
            try {
                ShakeService.start(ctx);
            } catch (Exception ignored) {
            }
        }
    }
}
