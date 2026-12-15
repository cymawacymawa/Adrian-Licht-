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
    private TextView statsCount, statsNext, statsBadges, statsTitle;
    private LinearLayout bgWarning;
    private TextView techInfo;
    private TextView sleepInfo;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefWatch =
            new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
        @Override
        public void onSharedPreferenceChanged(android.content.SharedPreferences sp, String key) {
            if (Prefs.KEY_COUNT.equals(key)) updateStats();
            if ("service_state".equals(key)) updateStatus();
            if (key != null && key.startsWith("sleep_")) updateSleepInfo();
        }
    };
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
        Sound.preload(this);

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
                    Feedback.onToggle(MainActivity.this, Torch.isOn());
                } else {
                    Toast.makeText(MainActivity.this, "Keine Taschenlampe gefunden", Toast.LENGTH_SHORT).show();
                }
                updateButton();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(210), dp(210));
        bp.bottomMargin = dp(12);
        root.addView(bigButton, bp);

        // ================= Hinweis: im Hintergrund erlauben =================
        bgWarning = new LinearLayout(this);
        bgWarning.setOrientation(LinearLayout.VERTICAL);
        bgWarning.setPadding(dp(18), dp(14), dp(18), dp(16));
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setColor(Color.parseColor("#3A2A10"));
        warnBg.setStroke(dp(1), Color.parseColor("#FFB300"));
        warnBg.setCornerRadius(dp(18));
        bgWarning.setBackground(warnBg);
        TextView warnText = new TextView(this);
        warnText.setTextColor(Color.parseColor("#FFE0A0"));
        warnText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        warnText.setText("⚠️ Dein Handy darf Adrian Licht im Hintergrund noch stoppen – "
                + "dann geht Schütteln irgendwann nicht mehr.");
        bgWarning.addView(warnText, match());
        TextView warnButton = pillButton("Im Hintergrund erlauben", Color.parseColor("#FFB300"),
                Color.parseColor("#2A1E00"));
        warnButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    openAppSettings();
                }
            }
        });
        LinearLayout.LayoutParams wbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wbp.topMargin = dp(12);
        bgWarning.addView(warnButton, wbp);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(20);
        root.addView(bgWarning, wp);

        // ================= Abschnitt: Schütteln =================
        LinearLayout shakeCard = section(root, "👋  Schütteln");
        addSwitch(shakeCard, "Schütteln aktiv", Prefs.shakeEnabled(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SHAKE, checked).apply();
                if (checked) ShakeService.start(MainActivity.this);
                else ShakeService.stop(MainActivity.this);
                updateStatus();
                updateBackgroundWarning();
        updateSleepInfo();
            }
        });
        addSlider(shakeCard, Prefs.THRESHOLDS.length - 1, Prefs.sensitivity(this), new SliderListener() {
            @Override public String label(int p) { return "Empfindlichkeit: " + Prefs.SENS_LABELS[p]; }
            @Override public void changed(int p) {
                Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_SENS, p).apply();
                if (testDetector != null) testDetector.setThreshold(Prefs.THRESHOLDS[p]);
            }
            @Override public void released(int p) {}
        });

        shakeMeterLabel = smallLabel(shakeCard, "Schüttel-Test: schüttel mal!");
        shakeMeter = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        shakeMeter.setMax(100);
        shakeMeter.setProgressTintList(android.content.res.ColorStateList.valueOf(YELLOW));
        shakeCard.addView(shakeMeter, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));

        addSwitch(shakeCard, "Taschen-Schutz", Prefs.pocketGuard(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_POCKET, checked).apply();
            }
        });
        hint(shakeCard, "Ignoriert Schütteln, wenn der Sensor oben am Handy verdeckt ist (z.B. in der Hosentasche).");
        addSwitch(shakeCard, "Akku-Schutz", Prefs.batteryGuard(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_BATTERY, checked).apply();
            }
        });
        hint(shakeCard, "Pausiert die Schüttel-Erkennung unter " + Prefs.BATTERY_LIMIT + " % Akku (außer beim Laden).");
        addSwitch(shakeCard, "Auch bei Bildschirm aus", Prefs.workScreenOff(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF, checked).apply();
            }
        });
        boolean sparSensor = ShakeDetector.findWakeupAccelerometer(sensorManager) != null;
        final SleepGuard probe = new SleepGuard(sensorManager, null);
        if (!sparSensor && probe.available()) {
            addSwitch(shakeCard, "Schlaf-Modus (Test) 😴", Prefs.smartSleep(this), new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                    Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SMART_SLEEP, checked).apply();
                    updateSleepInfo();
                }
            });
            hint(shakeCard, "Liegt das Handy " + (SleepGuard.STILL_MS / 60_000) + " Minuten still (Bildschirm aus), "
                    + "darf es schlafen und spart Akku. Hochnehmen oder Kippen weckt die App wieder. "
                    + "Nach langem Stillliegen klappt Schütteln evtl. erst beim zweiten Mal.");
            sleepInfo = smallLabel(shakeCard, "");
            sleepInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sleepInfo.setTextColor(Color.parseColor("#9FA4D6"));
            updateSleepInfo();
        }
        hint(shakeCard, sparSensor
                ? "Dein Handy hat einen Spar-Sensor – das kostet bei Bildschirm aus nur wenig Akku."
                : "Ausschalten spart deutlich Akku: Dann reagiert die App nur, wenn der Bildschirm an ist "
                  + "(z.B. auf dem Sperrbildschirm). Dein Handy hat keinen Spar-Sensor, deshalb muss es "
                  + "sonst ständig wach bleiben.");

        // ================= Abschnitt: Licht =================
        LinearLayout lightCard = section(root, "🔦  Licht");
        addSlider(lightCard, Prefs.AUTO_OFF_MIN.length - 1,
                Prefs.get(this).getInt(Prefs.KEY_AUTO_OFF, Prefs.DEFAULT_AUTO_OFF), new SliderListener() {
            @Override public String label(int p) {
                int m = Prefs.AUTO_OFF_MIN[p];
                return m == 0 ? "Auto-Aus: nie" : "Auto-Aus: nach " + m + (m == 1 ? " Minute" : " Minuten");
            }
            @Override public void changed(int p) {
                Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_AUTO_OFF, p).apply();
            }
            @Override public void released(int p) {}
        });
        hint(lightCard, "Das Licht geht nach dieser Zeit von selbst aus – damit der Akku nicht leer wird.");

        // ================= Abschnitt: Vibration & Sound =================
        LinearLayout fbCard = section(root, "📳  Vibration & Sound");
        final SeekBar[] vibBar = new SeekBar[1];
        addSwitch(fbCard, "Vibration", Prefs.vibrationEnabled(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_VIB, checked).commit();
                setEnabledLook(vibBar[0], checked);
                if (checked) Buzz.forTorch(MainActivity.this, true);
            }
        });
        vibBar[0] = addSlider(fbCard, Prefs.VIB_LABELS.length - 1, Prefs.vibrationStrength(this), new SliderListener() {
            @Override public String label(int p) { return "Vibrationsstärke: " + Prefs.VIB_LABELS[p]; }
            @Override public void changed(int p) {
                Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_VIB_STRENGTH, p).apply();
            }
            @Override public void released(int p) { Buzz.play(MainActivity.this, true, p); }
        });
        setEnabledLook(vibBar[0], Prefs.vibrationEnabled(this));

        final SeekBar[] volBar = new SeekBar[1];
        addSwitch(fbCard, "Furz-Sound 💨", Prefs.soundEnabled(this), new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SOUND, checked).commit();
                setEnabledLook(volBar[0], checked);
                if (checked) Sound.play(MainActivity.this, true, Prefs.soundVolume(MainActivity.this));
            }
        });
        volBar[0] = addSlider(fbCard, 10, Prefs.soundVolume(this) / 10, new SliderListener() {
            @Override public String label(int p) { return "Lautstärke: " + (p * 10) + " %"; }
            @Override public void changed(int p) {
                Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_SOUND_VOL, p * 10).apply();
            }
            @Override public void released(int p) { Sound.play(MainActivity.this, true, p * 10); }
        });
        setEnabledLook(volBar[0], Prefs.soundEnabled(this));
        hint(fbCard, "Im Lautlos- oder Vibrationsmodus des Handys bleibt es still. "
                + "Die Lautstärke hängt auch von der Medien-Lautstärke ab.");

        // ================= Abschnitt: Statistik =================
        LinearLayout statsCard = section(root, "🏆  Statistik");
        statsCount = new TextView(this);
        statsCount.setTextColor(Color.WHITE);
        statsCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        statsCount.setTypeface(Typeface.DEFAULT_BOLD);
        statsCard.addView(statsCount, match());
        statsNext = smallLabel(statsCard, "");
        statsBadges = new TextView(this);
        statsBadges.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        statsBadges.setPadding(0, dp(10), 0, dp(2));
        statsBadges.setLetterSpacing(0.08f);
        statsCard.addView(statsBadges, match());
        statsTitle = smallLabel(statsCard, "");
        updateStats();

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

        techInfo = new TextView(this);
        techInfo.setTextColor(Color.parseColor("#5F6494"));
        techInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        techInfo.setGravity(Gravity.CENTER);
        techInfo.setPadding(0, dp(6), 0, 0);
        techInfo.setText(techText() + "\n(gedrückt halten für alle Sensoren)");
        techInfo.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showSensorList();
                return true;
            }
        });
        root.addView(techInfo, match());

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

        // Samsung-Tipps ganz unten
        if (isSamsung()) {
            LinearLayout samsungCard = section(root, "📱  Tipp für Samsung");
            hint(samsungCard, "Samsung schickt Apps gern „schlafen“. Damit Schütteln immer klappt:\n"
                    + "Einstellungen → Akku → Hintergrundnutzungslimits → „Nie schlafende Apps“ → "
                    + "Adrian Licht hinzufügen.\n\n"
                    + "Und: Einstellungen → Apps → Adrian Licht → Akku → „Nicht eingeschränkt“.");
            TextView open = pillButton("App-Einstellungen öffnen", Color.parseColor("#4C5BD4"), Color.WHITE);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openAppSettings();
                }
            });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            op.topMargin = dp(10);
            samsungCard.addView(open, op);
        }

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
        Prefs.get(this).registerOnSharedPreferenceChangeListener(prefWatch);
        updateBackgroundWarning();
        updateStats();
        updateStatus();
        if (pendingRelease != null && (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls())) {
            startInstall(pendingRelease);
        }
    }

    @Override
    protected void onPause() {
        if (cameraManager != null) cameraManager.unregisterTorchCallback(torchCallback);
        if (chillVideo != null) chillVideo.pause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(prefWatch);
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
                if (Torch.toggle(this)) {
                    Feedback.onToggle(this, Torch.isOn());
                    Stats.countShake(this);
                }
                updateButton();
            }
            return;
        }
        if (now < detectedUntil) return;
        if (!ShakeDetector.isAccelerometer(e.sensor)) return;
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
        String st = Prefs.get(this).getString("service_state", "");
        if (!Prefs.shakeEnabled(this)) status.setText("Schüttel-Erkennung ist aus.");
        else if ("battery".equals(st)) status.setText("🔋 Pausiert – Akku unter " + Prefs.BATTERY_LIMIT + " %.");
        else status.setText("Läuft im Hintergrund – auch wenn die App zu ist.");
    }

    // ---------- Statistik ----------

    private void updateStats() {
        if (statsCount == null) return;
        int n = Prefs.shakeCount(this);
        statsCount.setText("💪 " + n + (n == 1 ? " Mal" : " Mal") + " geschüttelt");
        int next = Stats.next(n);
        statsNext.setText(next < 0 ? "Alle Erfolge geschafft – Legende! 🌟"
                : "Nächster Erfolg bei " + next + " (noch " + (next - n) + ")");
        int r = Stats.reached(n);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Stats.BADGES.length; i++) sb.append(i < r ? Stats.BADGES[i] : "🔒");
        statsBadges.setText(sb.toString());
        statsTitle.setText(r == 0 ? "Noch kein Erfolg – schüttel los!" : "Titel: " + Stats.TITLES[r - 1]);
    }

    // ---------- Hintergrund / Technik ----------

    private void updateSleepInfo() {
        if (sleepInfo == null) return;
        if (!Prefs.smartSleep(this)) {
            sleepInfo.setVisibility(View.GONE);
            return;
        }
        sleepInfo.setVisibility(View.VISIBLE);
        android.content.SharedPreferences sp = Prefs.get(this);
        long min = sp.getLong(Prefs.KEY_SLEEP_MS, 0) / 60_000;
        int wakes = sp.getInt(Prefs.KEY_WAKE_COUNT, 0);
        String by = sp.getString(Prefs.KEY_WAKE_BY, "");
        String time = min >= 60 ? (min / 60) + " Std " + (min % 60) + " Min" : min + " Min";
        sleepInfo.setText(wakes == 0
                ? "😴 Noch nicht geschlafen – leg das Handy mal " + (SleepGuard.STILL_MS / 60_000)
                  + " Minuten mit Bildschirm aus hin."
                : "😴 Geschlafen: " + time + "  ·  " + wakes + "× aufgewacht"
                  + (by.isEmpty() ? "" : "\nZuletzt geweckt durch: " + by));
    }

    private boolean isSamsung() {
        return "samsung".equalsIgnoreCase(Build.MANUFACTURER);
    }

    private void updateBackgroundWarning() {
        if (bgWarning == null) return;
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean free = pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
        bgWarning.setVisibility(free || !Prefs.shakeEnabled(this) ? View.GONE : View.VISIBLE);
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
        }
    }

    private String techText() {
        if (sensorManager == null) return "";
        boolean wake = ShakeDetector.findWakeupAccelerometer(sensorManager) != null;
        android.hardware.Sensor prox = sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY);
        return "Technik: " + (wake ? "Spar-Sensor ✓" : "Standard-Sensor (braucht mehr Akku)")
                + "  ·  Taschen-Sensor: " + (prox != null ? prox.getName() : "keiner")
                + "  ·  " + Build.MANUFACTURER + " " + Build.MODEL;
    }

    private void showSensorList() {
        if (sensorManager == null) return;
        StringBuilder sb = new StringBuilder();
        for (android.hardware.Sensor x : sensorManager.getSensorList(android.hardware.Sensor.TYPE_ALL)) {
            sb.append(x.isWakeUpSensor() ? "⏰ " : "• ")
              .append(x.getName()).append(" (Typ ").append(x.getType())
              .append(x.getFifoMaxEventCount() > 0 ? ", FIFO " + x.getFifoMaxEventCount() : "")
              .append(")\n");
        }
        sb.append("\n⏰ = kann das Handy wecken (spart Akku)");
        TextView tv = new TextView(this);
        tv.setText(sb.toString());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(20), dp(12), dp(20), dp(12));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("Sensoren (" + Build.MODEL + ")")
                .setView(sv).setPositiveButton("OK", null).show();
    }

    private TextView pillButton(String text, int bg, int fg) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setClickable(true);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(14));
        b.setBackground(d);
        return b;
    }

    // ---------- Bausteine für die Einstellungen ----------

    private interface SliderListener {
        String label(int p);
        void changed(int p);
        void released(int p);
    }

    private LinearLayout section(LinearLayout root, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(24), 0, dp(10));
        root.addView(t, match());
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(10), dp(20), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        root.addView(card, match());
        return card;
    }

    private Switch addSwitch(LinearLayout card, String text, boolean checked,
                             CompoundButton.OnCheckedChangeListener l) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextColor(Color.WHITE);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        sw.setPadding(0, dp(12), 0, dp(2));
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(l);
        card.addView(sw, match());
        return sw;
    }

    private SeekBar addSlider(LinearLayout card, int max, int value, final SliderListener l) {
        final TextView label = smallLabel(card, l.label(Math.max(0, Math.min(max, value))));
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(value);
        bar.setTag(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                label.setText(l.label(p));
                if (fromUser) l.changed(p);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { l.released(s.getProgress()); }
        });
        card.addView(bar, match());
        return bar;
    }

    private TextView smallLabel(LinearLayout card, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#C8CBEF"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setPadding(0, dp(12), 0, dp(4));
        card.addView(t, match());
        return t;
    }

    private void hint(LinearLayout card, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#7F84B3"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(0, 0, 0, dp(4));
        card.addView(t, match());
    }

    private void setEnabledLook(SeekBar bar, boolean enabled) {
        if (bar == null) return;
        bar.setEnabled(enabled);
        bar.setAlpha(enabled ? 1f : 0.4f);
        Object label = bar.getTag();
        if (label instanceof View) ((View) label).setAlpha(enabled ? 1f : 0.4f);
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
