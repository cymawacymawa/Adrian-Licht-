package de.adrian.licht;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

/** Läuft im Hintergrund und schaltet die Taschenlampe beim Schütteln um. */
public class ShakeService extends Service implements SensorEventListener,
        SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String CHANNEL_ID = "shake";
    private static final int NOTIF_ID = 1;

    private SensorManager sensorManager;
    private PowerManager.WakeLock wakeLock;
    private float threshold;
    private long lastPeak = 0;
    private int peaks = 0;
    private long lastToggle = 0;

    private static final String UPDATE_CHANNEL = "updates";
    private static final int UPDATE_NOTIF_ID = 2;
    private static final long UPDATE_INTERVAL = 12L * 60 * 60 * 1000; // alle 12 Stunden
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable updateCheck = new Runnable() {
        @Override
        public void run() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Updater.Release r = Updater.checkForUpdate(ShakeService.this);
                        if (r != null && Prefs.get(ShakeService.this).getInt("notified_version", 0) != r.versionCode) {
                            notifyUpdate(r);
                            Prefs.get(ShakeService.this).edit().putInt("notified_version", r.versionCode).apply();
                        }
                    } catch (Exception ignored) {
                    }
                }
            }).start();
            handler.postDelayed(this, UPDATE_INTERVAL);
        }
    };

    static void start(Context ctx) {
        Intent i = new Intent(ctx, ShakeService.class);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, ShakeService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Torch.init(this);
        threshold = Prefs.THRESHOLDS[Prefs.sensitivity(this)];
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
        if (Updater.isConfigured()) handler.postDelayed(updateCheck, 60_000);
    }

    private void notifyUpdate(Updater.Release r) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(UPDATE_CHANNEL, "Updates",
                    NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, UPDATE_CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 1,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(UPDATE_NOTIF_ID, b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Adrian Licht – Update verfügbar")
                .setContentText("Version " + r.versionName + " ist da. Tippen zum Installieren.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }

        if (sensorManager == null) {
            sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
            Sensor acc = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
            if (acc != null) {
                sensorManager.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
            }
        }
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AdrianLicht:shake");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        }
        return START_STICKY;
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Schüttel-Erkennung",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Adrian Licht")
                .setContentText("Schüttel dein Handy, um die Taschenlampe umzuschalten")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float gx = e.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = e.values[1] / SensorManager.GRAVITY_EARTH;
        float gz = e.values[2] / SensorManager.GRAVITY_EARTH;
        double g = Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (g < threshold) return;

        long now = SystemClock.elapsedRealtime();
        if (now - lastPeak < 120) return;          // derselbe Ausschlag
        if (now - lastPeak > 900) peaks = 0;       // zu lange her -> neu zählen
        lastPeak = now;
        peaks++;

        // Zwei kräftige Ausschläge kurz nacheinander = Schütteln
        if (peaks >= 2 && now - lastToggle > 1300) {
            lastToggle = now;
            peaks = 0;
            if (Torch.toggle(this)) Buzz.forTorch(this, Torch.isOn());
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (Prefs.KEY_SENS.equals(key)) {
            threshold = Prefs.THRESHOLDS[Prefs.sensitivity(this)];
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(updateCheck);
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);
        if (sensorManager != null) sensorManager.unregisterListener(this);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
