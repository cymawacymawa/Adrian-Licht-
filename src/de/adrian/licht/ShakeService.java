package de.adrian.licht;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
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
    private ShakeDetector detector;
    private boolean sensing = false;

    /** Messungen alle 33 ms (~30 pro Sekunde) – reicht für Schütteln bis 6x pro Sekunde. */
    static final int SAMPLE_US = 33_333;
    /**
     * Messungen sammeln und gebündelt liefern: Der Prozessor wacht nur ~4x pro Sekunde kurz auf,
     * statt dauerhaft wach zu bleiben. Kostet höchstens 0,25 s Verzögerung.
     */
    static final int BATCH_US = 250_000;
    private boolean usingWakeupSensor = false;

    // Schlaf-Modus
    private SleepGuard sleepGuard;
    private boolean sleeping = false;
    private long sleepStart = 0;

    // Taschen-Schutz: Annäherungssensor wird nur kurz eingeschaltet, wenn geschüttelt wurde
    private Sensor proximity;
    private boolean proxPending = false;
    private PowerManager.WakeLock checkLock;
    private final SensorEventListener proxListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            if (!proxPending) return;
            boolean near = e.values[0] < Math.min(3f, e.sensor.getMaximumRange());
            finishPocketCheck(near);
        }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };
    private final Runnable proxTimeout = new Runnable() {
        @Override
        public void run() {
            if (proxPending) finishPocketCheck(false);   // keine Antwort -> lieber umschalten
        }
    };
    // Akku-Schutz
    private boolean batteryLow = false;
    // Spar-Modus: bei Bildschirm aus pausieren
    private boolean screenOn = true;
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            boolean on = Intent.ACTION_SCREEN_ON.equals(i.getAction());
            if (on != screenOn) {
                screenOn = on;
                if (on) wakeUp("Bildschirm");
                applyState();
            }
        }
    };
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            boolean charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            int pct = (level >= 0 && scale > 0) ? level * 100 / scale : 100;
            boolean low = !charging && pct <= Prefs.BATTERY_LIMIT;
            if (low != batteryLow) {
                batteryLow = low;
                applyState();
            }
        }
    };

    // Auto-Aus
    private static final int ACHIEVE_NOTIF_ID = 3;
    private CameraManager cameraManager;
    private final Runnable autoOff = new Runnable() {
        @Override
        public void run() {
            if (Torch.isOn() && Torch.set(ShakeService.this, false)) {
                Feedback.onToggle(ShakeService.this, false);
            }
        }
    };
    private final CameraManager.TorchCallback torchWatch = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            if (enabled) {
                scheduleAutoOff();
                wakeUp("Taschenlampe");
            } else {
                handler.removeCallbacks(autoOff);
            }
            updateWakeLock();
        }
    };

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
        detector = new ShakeDetector(Prefs.THRESHOLDS[Prefs.sensitivity(this)]);
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
        if (Updater.isConfigured()) handler.postDelayed(updateCheck, 60_000);
        Sound.preload(this);
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        PowerManager pmgr = (PowerManager) getSystemService(POWER_SERVICE);
        screenOn = pmgr == null || pmgr.isInteractive();
        IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_ON);
        sf.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenReceiver, sf);
        cameraManager = (CameraManager) getSystemService(CAMERA_SERVICE);
        if (cameraManager != null) cameraManager.registerTorchCallback(torchWatch, handler);
    }

    private void scheduleAutoOff() {
        handler.removeCallbacks(autoOff);
        int min = Prefs.autoOffMinutes(this);
        if (min > 0 && Torch.isOn()) handler.postDelayed(autoOff, min * 60_000L);
    }

    /** Sensoren an/aus je nach Akku-Schutz, Benachrichtigung aktualisieren. */
    private void applyState() {
        boolean batteryPause = batteryLow && Prefs.batteryGuard(this);
        boolean screenPause = !screenOn && !Prefs.workScreenOff(this);
        boolean pause = batteryPause || screenPause;
        if (pause) stopSensing();
        else startSensing();
        String state = batteryPause
                ? "Pausiert – Akku unter " + Prefs.BATTERY_LIMIT + " %"
                : !Prefs.workScreenOff(this)
                ? "Spar-Modus: reagiert nur bei eingeschaltetem Bildschirm"
                : "Schüttel dein Handy, um die Taschenlampe umzuschalten";
        Prefs.get(this).edit().putString("service_state", batteryPause ? "battery" : "active").apply();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIF_ID, buildNotification(state));
    }

    private void startSensing() {
        if (sensing) return;
        if (sensorManager == null) sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager == null) return;
        // Bevorzugt die "Wake-up"-Variante: Sie weckt den Prozessor selbst, wenn Messungen da sind.
        Sensor acc = ShakeDetector.findWakeupAccelerometer(sensorManager);
        usingWakeupSensor = acc != null;
        if (acc != null) {
            sensorManager.registerListener(this, acc, SAMPLE_US, BATCH_US);
        } else {
            acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (acc != null) sensorManager.registerListener(this, acc, SAMPLE_US, 0);
        }
        if (sleepGuard == null) {
            sleepGuard = new SleepGuard(sensorManager, new SleepGuard.Callback() {
                @Override
                public void onWake(final String byWhom) {
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            wakeUp(byWhom);
                        }
                    });
                    // sofort wach bleiben, bis der Handler dran ist
                    if (wakeLock != null) wakeLock.acquire();
                }
            });
        }
        proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY, true);
        if (proximity == null) proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        sensing = true;
        updateWakeLock();
    }

    private void stopSensing() {
        if (!sensing) return;
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorManager.unregisterListener(proxListener);
        }
        proxPending = false;
        handler.removeCallbacks(proxTimeout);
        if (sleeping) wakeUp("Stopp");
        if (sleepGuard != null) sleepGuard.disarm();
        sensing = false;
        updateWakeLock();
    }

    /**
     * Prozessor nur wach halten, wenn es nötig ist:
     *  - das Handy hat keinen Wake-up-Sensor (sonst würde Schütteln bei Bildschirm aus verpasst), oder
     *  - die Taschenlampe ist an (damit der Auto-Aus-Timer pünktlich ist; die Lampe braucht eh viel mehr Strom).
     */
    private void updateWakeLock() {
        boolean need = (sensing && !usingWakeupSensor && !sleeping) || Torch.isOn();
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AdrianLicht:shake");
            wakeLock.setReferenceCounted(false);
        }
        if (need && !wakeLock.isHeld()) wakeLock.acquire();
        else if (!need && wakeLock.isHeld()) wakeLock.release();
    }

    /** Schütteln erkannt: ggf. erst kurz prüfen, ob das Handy in der Tasche steckt. */
    private void onShake() {
        if (Prefs.pocketGuard(this) && proximity != null) {
            if (proxPending) return;
            proxPending = true;
            if (checkLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                checkLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AdrianLicht:pocket");
                checkLock.setReferenceCounted(false);
            }
            checkLock.acquire(1500);
            // Beim Anmelden liefert der Sensor sofort seinen aktuellen Zustand
            sensorManager.registerListener(proxListener, proximity, SensorManager.SENSOR_DELAY_FASTEST);
            handler.postDelayed(proxTimeout, 400);
        } else {
            toggleFromShake();
        }
    }

    private void finishPocketCheck(boolean near) {
        proxPending = false;
        handler.removeCallbacks(proxTimeout);
        if (sensorManager != null) sensorManager.unregisterListener(proxListener);
        if (!near) toggleFromShake();
        if (checkLock != null && checkLock.isHeld()) checkLock.release();
    }

    private void toggleFromShake() {
        if (Torch.toggle(this)) {
            Feedback.onToggle(this, Torch.isOn());
            int achieved = Stats.countShake(this);
            if (achieved >= 0) notifyAchievement(achieved);
        }
    }

    private void notifyAchievement(int i) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("achievements", "Erfolge",
                    NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(this, "achievements");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 2,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(ACHIEVE_NOTIF_ID, b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(Stats.BADGES[i] + " Erfolg: " + Stats.TITLES[i])
                .setContentText(Stats.MILESTONES[i] + " Mal geschüttelt!")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build());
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
        Notification n = buildNotification("Schüttel dein Handy, um die Taschenlampe umzuschalten");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }

        applyState();
        return START_STICKY;
    }

    private Notification buildNotification(String text) {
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
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (ShakeDetector.isAccelerometer(e.sensor) && sleepGuard != null) {
            sleepGuard.onAccel(e.values[0], e.values[1], e.values[2]);
            if (sleeping) {
                // Prozessor ist gerade aus anderem Grund wach (z.B. Benachrichtigung):
                // nur ganz aufwachen, wenn das Handy wirklich bewegt wurde.
                if (sleepGuard.movedWithin(1000)) wakeUp("Bewegung");
            } else {
                maybeSleep();
            }
        }
        if (detector.onEvent(e)) onShake();
    }

    // ---------- Schlaf-Modus ----------

    private boolean sleepAllowed() {
        return Prefs.smartSleep(this) && sensing && !usingWakeupSensor && !screenOn
                && !Torch.isOn() && sleepGuard != null && sleepGuard.available();
    }

    private void maybeSleep() {
        if (sleeping || !sleepAllowed() || !sleepGuard.isStill()) return;
        sleepGuard.arm();
        sleeping = true;
        sleepStart = SystemClock.elapsedRealtime();
        updateWakeLock();   // Prozessor darf jetzt schlafen
    }

    private void wakeUp(String byWhom) {
        if (sleepGuard != null) {
            sleepGuard.disarm();
            sleepGuard.noteMotion();
        }
        if (!sleeping) {
            updateWakeLock();
            return;
        }
        sleeping = false;
        updateWakeLock();
        long slept = SystemClock.elapsedRealtime() - sleepStart;
        android.content.SharedPreferences sp = Prefs.get(this);
        sp.edit().putLong(Prefs.KEY_SLEEP_MS, sp.getLong(Prefs.KEY_SLEEP_MS, 0) + slept)
                .putInt(Prefs.KEY_WAKE_COUNT, sp.getInt(Prefs.KEY_WAKE_COUNT, 0) + 1)
                .putString(Prefs.KEY_WAKE_BY, byWhom)
                .apply();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (Prefs.KEY_SENS.equals(key)) {
            detector.setThreshold(Prefs.THRESHOLDS[Prefs.sensitivity(this)]);
        } else if (Prefs.KEY_BATTERY.equals(key) || Prefs.KEY_SCREEN_OFF.equals(key)) {
            applyState();
        } else if (Prefs.KEY_SMART_SLEEP.equals(key)) {
            if (!Prefs.smartSleep(this)) wakeUp("Einstellung");
        } else if (Prefs.KEY_AUTO_OFF.equals(key)) {
            scheduleAutoOff();
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(updateCheck);
        handler.removeCallbacks(autoOff);
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);
        Prefs.get(this).edit().putString("service_state", "off").apply();
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
        if (cameraManager != null) cameraManager.unregisterTorchCallback(torchWatch);
        stopSensing();
        if (checkLock != null && checkLock.isHeld()) checkLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
