package com.ahmad.micrographics;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Consumer;

/**
 * Updates the app from its own GitHub releases, since a sideloaded app has no store to do it.
 * Only runs when asked from the setup screen. Android's installer shows its own confirmation and
 * refuses an APK that isn't signed with the same key as the installed one.
 */
final class Updater {
    private static final String REPO = "mrahmadusama/micrographics-widget";
    private static final String LATEST_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String DOWNLOAD_PREFIX = "https://github.com/" + REPO + "/releases/download/";
    /** Every release attaches its APK under this name. */
    private static final String APK = "Micrographics.apk";
    private static final int TIMEOUT_MS = 15_000;

    /** A published version with an APK attached. */
    static final class Release {
        final String version;
        private final String url;
        private final long size;
        /** Lower-case hex, or empty when GitHub doesn't give one. */
        private final String sha256;

        private Release(String version, String url, long size, String sha256) {
            this.version = version;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    /** Told when an install was cancelled or failed; a successful one restarts the app instead. */
    static volatile Consumer<String> onInstallFailed;

    private Updater() {}

    static String installedVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e); // our own package is always there
        }
    }

    /** The newest release if it's newer than this app, or null. Blocks; call off the main thread. */
    static Release findUpdate(Context c) throws IOException, JSONException {
        JSONObject latest = new JSONObject(Http.get(LATEST_URL));
        String version = latest.getString("tag_name").replaceFirst("^v", "");
        if (!isNewer(version, installedVersion(c))) return null;
        JSONArray assets = latest.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String url = a.getString("browser_download_url");
            if (!APK.equals(a.getString("name")) || !url.startsWith(DOWNLOAD_PREFIX)) continue;
            String digest = a.optString("digest", "");
            return new Release(version, url, a.getLong("size"),
                    digest.startsWith("sha256:") ? digest.substring(7) : "");
        }
        throw new JSONException("release has no " + APK);
    }

    /** Compares dotted versions by number, so 1.10 is newer than 1.9. */
    static boolean isNewer(String candidate, String installed) {
        String[] a = candidate.split("\\."), b = installed.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? number(a[i]) : 0, y = i < b.length ? number(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Downloads the release straight into an install session and commits it. Android then asks the
     * user to confirm (see UpdateReceiver). Blocks; call off the main thread.
     */
    static void install(Context c, Release r) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite(APK, 0, r.size)) {
                download(r, out);
                session.fsync(out);
            }
            // Mutable: the installer adds the status and its confirmation screen to the intent.
            PendingIntent result = PendingIntent.getBroadcast(c, id, new Intent(c, UpdateReceiver.class),
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            session.commit(result.getIntentSender());
            committed = true;
        } finally {
            if (!committed) installer.abandonSession(id);
        }
    }

    private static void download(Release r, OutputStream out) throws IOException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Android version has it
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(r.url).openConnection();
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        long total = 0;
        try {
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[16 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    total += n;
                }
            }
        } finally {
            conn.disconnect();
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : sha.digest()) hex.append(String.format("%02x", b));
        if (total != r.size || (!r.sha256.isEmpty() && !r.sha256.equalsIgnoreCase(hex.toString()))) {
            throw new IOException("download doesn't match the release");
        }
    }
}
