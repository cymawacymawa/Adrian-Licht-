package de.adrian.licht;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements android.hardware.SensorEventListener {

    private static final int BG = Color.parseColor("#12142A");
    private static final int CARD = Color.parseColor("#1E2140");
    private static final int YELLOW = Color.parseColor("#FFD54F");
    private static final int GREY = Color.parseColor("#3A3E66");

    private TextView bigButton;
    private TextView status;
    private CameraManager cameraManager;
    private TextView updateLink;
    private TextView updateButton;
    private ChillVideo chillVideo;
    private android.hardware.SensorManager sensorManager;
    private ShakeDetector testDetector;
    private android.widget.ProgressBar shakeMeter;
    private TextView shakeMeterLabel;
    private long detectedUntil = 0;
    private Updater.Release pendingRelease;
    private boolean checking = false;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            updateButton();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        Torch.init(this);
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        sensorManager = (android.hardware.SensorManager) getSystemService(Context.SENSOR_SERVICE);
        testDetector = new ShakeDetector(Prefs.THRESHOLDS[Prefs.sensitivity(this)]);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(24), dp(48), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("Adrian Licht");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title, wrap());

        TextView sub = new TextView(this);
        sub.setText("Handy schütteln = Licht an / aus");
        sub.setTextColor(Color.parseColor("#A0A4D0"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, dp(22));
        root.addView(sub, wrap());

        // Kleines rundes Bild von Adrian mit gelbem Ring
        android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
        GradientDrawable ringBg = new GradientDrawable();
        ringBg.setShape(GradientDrawable.OVAL);
        ringBg.setColor(YELLOW);
        ring.setBackground(ringBg);
        ring.setPadding(dp(3), dp(3), dp(3), dp(3));
        ring.setElevation(dp(4));
        android.widget.ImageView photo = new android.widget.ImageView(this);
        photo.setImageResource(R.drawable.adrian);
        photo.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        photo.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        photo.setClipToOutline(true);
        ring.addView(photo, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(ring, new LinearLayout.LayoutParams(dp(76), dp(76)));

        TextView who = new TextView(this);
        who.setText("Das ist Adrian 👋");
        who.setTextColor(Color.WHITE);
        who.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        who.setGravity(Gravity.CENTER);
        who.setPadding(0, dp(8), 0, dp(28));
        root.addView(who, wrap());

        bigButton = new TextView(this);
        bigButton.setGravity(Gravity.CENTER);
        bigButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        bigButton.setTypeface(Typeface.DEFAULT_BOLD);
        bigButton.setClickable(true);
        bigButton.setElevation(dp(8));
        bigButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Torch.toggle(MainActivity.this)) {
                    Buzz.forTorch(MainActivity.this, Torch.isOn());
                } else {
                    Toast.makeText(MainActivity.this, "Keine Taschenlampe gefunden", Toast.LENGTH_SHORT).show();
                }
                updateButton();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(210), dp(210));
        bp.bottomMargin = dp(40);
        root.addView(bigButton, bp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(16), dp(20), dp(20));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(CARD);
        cardBg.setCornerRadius(dp(20));
        card.setBackground(cardBg);

        Switch shakeSwitch = new Switch(this);
        shakeSwitch.setText("Schütteln aktiv");
        shakeSwitch.setTextColor(Color.WHITE);
        shakeSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        shakeSwitch.setChecked(Prefs.shakeEnabled(this));
        shakeSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SHAKE, checked).apply();
                if (checked) ShakeService.start(MainActivity.this);
                else ShakeService.stop(MainActivity.this);
                updateStatus();
            }
        });
        card.addView(shakeSwitch, match());

        Switch vibSwitch = new Switch(this);
        vibSwitch.setText("Vibration");
        vibSwitch.setTextColor(Color.WHITE);
        vibSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        vibSwitch.setPadding(0, dp(14), 0, 0);
        vibSwitch.setChecked(Prefs.vibrationEnabled(this));
        vibSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_VIB, checked).commit();
                View strength = ((ViewGroup) b.getParent()).getChildAt(((ViewGroup) b.getParent()).indexOfChild(b) + 2);
                View label = ((ViewGroup) b.getParent()).getChildAt(((ViewGroup) b.getParent()).indexOfChild(b) + 1);
                strength.setEnabled(checked);
                label.setAlpha(checked ? 1f : 0.4f);
                if (checked) Buzz.forTorch(MainActivity.this, true);
            }
        });
        card.addView(vibSwitch, match());

        final TextView vibLabel = new TextView(this);
        vibLabel.setTextColor(Color.parseColor("#C8CBEF"));
        vibLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        vibLabel.setPadding(0, dp(14), 0, dp(4));
        card.addView(vibLabel, match());

        final SeekBar vibStrength = new SeekBar(this);
        vibStrength.setMax(Prefs.VIB_LABELS.length - 1);
        vibStrength.setProgress(Prefs.vibrationStrength(this));
        vibLabel.setText("Vibrationsstärke: " + Prefs.VIB_LABELS[vibStrength.getProgress()]);
        vibStrength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                vibLabel.setText("Vibrationsstärke: " + Prefs.VIB_LABELS[p]);
                if (fromUser) Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_VIB_STRENGTH, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override
            public void onStopTrackingTouch(SeekBar s) {
                Buzz.play(MainActivity.this, true, s.getProgress()); // zum Ausprobieren
            }
        });
        card.addView(vibStrength, match());
        boolean vibOn = Prefs.vibrationEnabled(this);
        vibStrength.setEnabled(vibOn);
        vibLabel.setAlpha(vibOn ? 1f : 0.4f);

        final TextView sensLabel = new TextView(this);
        sensLabel.setTextColor(Color.parseColor("#C8CBEF"));
        sensLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sensLabel.setPadding(0, dp(18), 0, dp(4));
        card.addView(sensLabel, match());

        SeekBar sens = new SeekBar(this);
        sens.setMax(Prefs.THRESHOLDS.length - 1);
        sens.setProgress(Prefs.sensitivity(this));
        sensLabel.setText("Empfindlichkeit: " + Prefs.SENS_LABELS[sens.getProgress()]);
        sens.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                sensLabel.setText("Empfindlichkeit: " + Prefs.SENS_LABELS[p]);
                if (fromUser) Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_SENS, p).apply();
                if (testDetector != null) testDetector.setThreshold(Prefs.THRESHOLDS[p]);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        card.addView(sens, match());

        shakeMeterLabel = new TextView(this);
        shakeMeterLabel.setTextColor(Color.parseColor("#C8CBEF"));
        shakeMeterLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        shakeMeterLabel.setPadding(0, dp(18), 0, dp(6));
        shakeMeterLabel.setText("Schüttel-Test: schüttel mal!");
        card.addView(shakeMeterLabel, match());

        shakeMeter = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        shakeMeter.setMax(100);
        shakeMeter.setProgressTintList(android.content.res.ColorStateList.valueOf(YELLOW));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        card.addView(shakeMeter, mp);

        root.addView(card, match());

        TextView chillTitle = new TextView(this);
        chillTitle.setText("😎  Chill-Ecke");
        chillTitle.setTextColor(Color.WHITE);
        chillTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        chillTitle.setTypeface(Typeface.DEFAULT_BOLD);
        chillTitle.setPadding(dp(4), dp(32), 0, dp(12));
        root.addView(chillTitle, match());

        chillVideo = new ChillVideo(this);
        root.addView(chillVideo, match());

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#8085B5"));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(20), 0, 0);
        root.addView(status, match());

        updateButton = new TextView(this);
        updateButton.setText("🔄  Nach Updates suchen");
        updateButton.setTextColor(Color.WHITE);
        updateButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        updateButton.setTypeface(Typeface.DEFAULT_BOLD);
        updateButton.setGravity(Gravity.CENTER);
        updateButton.setPadding(dp(16), dp(14), dp(16), dp(14));
        updateButton.setClickable(true);
        updateButton.setElevation(dp(4));
        GradientDrawable ubBg = new GradientDrawable();
        ubBg.setColor(Color.parseColor("#4C5BD4"));
        ubBg.setCornerRadius(dp(16));
        updateButton.setBackground(ubBg);
        updateButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkForUpdate(false);
            }
        });
        LinearLayout.LayoutParams ubp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubp.topMargin = dp(24);
        root.addView(updateButton, ubp);

        updateLink = new TextView(this);
        updateLink.setTextColor(Color.parseColor("#8085B5"));
        updateLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        updateLink.setGravity(Gravity.CENTER);
        updateLink.setPadding(0, dp(8), 0, dp(8));
        resetUpdateLink();
        root.addView(updateLink, match());
        if (!Updater.isConfigured()) updateButton.setVisibility(View.GONE);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        if (!Torch.hasFlash(this)) {
            Toast.makeText(this, "Dieses Gerät hat keinen Blitz", Toast.LENGTH_LONG).show();
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        if (Prefs.shakeEnabled(this)) ShakeService.start(this);
        updateStatus();
        checkForUpdate(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        checkForUpdate(true);
    }

    // ---------------- Updates ----------------

    private void resetUpdateLink() {
        updateLink.setText("Installiert: Version " + Updater.currentVersionName(this));
        if (updateButton != null) {
            updateButton.setText("🔄  Nach Updates suchen");
            updateButton.setEnabled(true);
            updateButton.setAlpha(1f);
        }
    }

    private void checkForUpdate(final boolean silent) {
        if (!Updater.isConfigured() || checking) return;
        checking = true;
        if (!silent) {
            updateButton.setText("Suche …");
            updateButton.setEnabled(false);
            updateButton.setAlpha(0.6f);
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                Updater.Release r = null;
                Exception err = null;
                try {
                    r = Updater.checkForUpdate(MainActivity.this);
                } catch (Exception e) {
                    err = e;
                }
                final Updater.Release release = r;
                final Exception error = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        checking = false;
                        if (isFinishing()) return;
                        resetUpdateLink();
                        if (release != null && !silent) {
                            Toast.makeText(MainActivity.this, "Version " + release.versionName
                                    + " gefunden – wird installiert …", Toast.LENGTH_SHORT).show();
                            startInstall(release);
                        } else if (release != null) {
                            showUpdateDialog(release);
                        } else if (!silent) {
                            Toast.makeText(MainActivity.this, error != null
                                    ? "Keine Verbindung – später nochmal probieren"
                                    : "Du hast schon die neueste Version 👍", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }

    private void showUpdateDialog(final Updater.Release r) {
        String msg = "Version " + r.versionName + " ist da.";
        if (r.notes != null && r.notes.trim().length() > 0) msg += "\n\n" + r.notes.trim();
        new AlertDialog.Builder(this)
                .setTitle("Update verfügbar 🎉")
                .setMessage(msg)
                .setPositiveButton("Jetzt installieren", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        startInstall(r);
                    }
                })
                .setNegativeButton("Später", null)
                .show();
    }

    private void startInstall(final Updater.Release r) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingRelease = r;
            new AlertDialog.Builder(this)
                    .setTitle("Einmal erlauben")
                    .setMessage("Damit Adrian Licht sich selbst aktualisieren kann, musst du einmalig "
                            + "„Apps aus dieser Quelle zulassen“ einschalten. Danach einfach zurück.")
                    .setPositiveButton("Zu den Einstellungen", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        }
                    })
                    .setNegativeButton("Abbrechen", null)
                    .show();
            return;
        }
        pendingRelease = null;
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setTitle("Update wird geladen");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try {
                    Updater.downloadAndInstall(MainActivity.this, r, new Updater.Progress() {
                        @Override
                        public void onProgress(final int percent) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    pd.setProgress(percent);
                                }
                            });
                        }
                    });
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (pd.isShowing()) pd.dismiss();
                        if (err != null) {
                            Toast.makeText(MainActivity.this, "Update fehlgeschlagen: " + err,
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cameraManager != null) {
            cameraManager.registerTorchCallback(torchCallback, new Handler(Looper.getMainLooper()));
        }
        updateButton();
        if (chillVideo != null) chillVideo.resume();
        ShakeDetector.register(sensorManager, this);
        if (pendingRelease != null && (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls())) {
            startInstall(pendingRelease);
        }
    }

    @Override
    protected void onPause() {
        if (cameraManager != null) cameraManager.unregisterTorchCallback(torchCallback);
        if (chillVideo != null) chillVideo.pause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onPause();
    }

    // ---------- Schüttel-Test (nur Anzeige – das Umschalten macht der Hintergrund-Dienst) ----------

    @Override
    public void onSensorChanged(android.hardware.SensorEvent e) {
        boolean shake = testDetector.onEvent(e);
        long now = android.os.SystemClock.uptimeMillis();
        if (shake) {
            detectedUntil = now + 1200;
            shakeMeter.setProgress(100);
            shakeMeterLabel.setText("✔ Schütteln erkannt!");
            shakeMeterLabel.setTextColor(YELLOW);
            if (!Prefs.shakeEnabled(this)) {
                // Dienst ist aus -> wenigstens hier in der App umschalten
                if (Torch.toggle(this)) Buzz.forTorch(this, Torch.isOn());
                updateButton();
            }
            return;
        }
        if (now < detectedUntil) return;
        if (e.sensor.getType() != android.hardware.Sensor.TYPE_ACCELEROMETER) return;
        int target = Math.round(testDetector.progress() * 100);
        int cur = shakeMeter.getProgress();
        // schnell hoch, langsam runter – damit man es gut sieht
        shakeMeter.setProgress(target > cur ? target : Math.max(target, cur - 4));
        shakeMeterLabel.setText("Schüttel-Test: schüttel mal!");
        shakeMeterLabel.setTextColor(Color.parseColor("#C8CBEF"));
    }

    @Override
    public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) {}

    private void updateButton() {
        boolean on = Torch.isOn();
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(on ? YELLOW : GREY);
        if (on) circle.setStroke(dp(10), Color.parseColor("#55FFD54F"));
        bigButton.setBackground(circle);
        bigButton.setText(on ? "AN" : "AUS");
        bigButton.setTextColor(on ? Color.parseColor("#3A2C00") : Color.WHITE);
    }

    private void updateStatus() {
        status.setText(Prefs.shakeEnabled(this)
                ? "Läuft im Hintergrund – auch wenn die App zu ist."
                : "Schüttel-Erkennung ist aus.");
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
