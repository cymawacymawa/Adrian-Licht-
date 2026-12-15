package de.adrian.licht;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Sucht auf GitHub (Releases) nach einer neueren Version und installiert sie.
 * Das Release-Tag lautet "v<versionCode>", z.B. v7, und enthält eine .apk-Datei.
 */
final class Updater {

    static final class Release {
        final int versionCode;
        final String versionName;
        final String apkUrl;
        final String notes;

        Release(int versionCode, String versionName, String apkUrl, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.notes = notes;
        }
    }

    interface Progress {
        void onProgress(int percent);
    }

    private Updater() {}

    static boolean isConfigured() {
        return UpdateConfig.REPO != null && UpdateConfig.REPO.contains("/");
    }

    static int currentVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String currentVersionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Blockierend – nicht im UI-Thread aufrufen. Liefert null, wenn kein neueres Update da ist. */
    static Release checkForUpdate(Context ctx) throws Exception {
        if (!isConfigured()) return null;
        HttpURLConnection c = open("https://api.github.com/repos/" + UpdateConfig.REPO + "/releases/latest");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        int code = c.getResponseCode();
        if (code == 404) return null; // noch kein Release
        if (code != 200) throw new Exception("HTTP " + code);
        JSONObject json = new JSONObject(readAll(c.getInputStream()));
        String tag = json.optString("tag_name", "");
        int remote;
        try {
            remote = Integer.parseInt(tag.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        if (remote <= currentVersionCode(ctx)) return null;
        String apk = null;
        JSONArray assets = json.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name").endsWith(".apk")) {
                    apk = a.optString("browser_download_url");
                    break;
                }
            }
        }
        if (apk == null) return null;
        String name = json.optString("name", tag);
        return new Release(remote, name, apk, json.optString("body", ""));
    }

    /** Blockierend – lädt die APK herunter und übergibt sie dem Android-Installer. */
    static void downloadAndInstall(Context ctx, Release r, Progress p) throws Exception {
        File f = new File(ctx.getCacheDir(), "update.apk");
        HttpURLConnection c = open(r.apkUrl);
        if (c.getResponseCode() != 200) throw new Exception("Download fehlgeschlagen (HTTP " + c.getResponseCode() + ")");
        long total = c.getContentLengthLong();
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[16384];
            long done = 0;
            int n, last = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0 && p != null) {
                    int pct = (int) (done * 100 / total);
                    if (pct != last) { p.onProgress(pct); last = pct; }
                }
            }
        }
        install(ctx, f);
    }

    private static void install(Context ctx, File apk) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = s.openWrite("app.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent cb = PendingIntent.getBroadcast(ctx, id,
                    new Intent(ctx, InstallReceiver.class), flags);
            s.commit(cb.getIntentSender());
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "AdrianLicht");
        return c;
    }

    private static String readAll(InputStream in) throws Exception {
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
