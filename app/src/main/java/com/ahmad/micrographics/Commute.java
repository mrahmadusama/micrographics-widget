package com.ahmad.micrographics;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

/**
 * Live drive time between the saved Home and Work places, like At a Glance used to show: to
 * work in the morning window, home in the evening one, on work days only. Uses the Google Routes
 * API with the user's own key.
 */
final class Commute {
    static final int NONE = 0;
    static final int TO_WORK = 1;
    static final int TO_HOME = 2;

    /**
     * Look again this often while a window is open. The default 10 hours a day on 22 work days
     * is at most about 1,300 calls a month, and fewer in practice: the widget only refreshes
     * while the screen is on.
     */
    private static final long MAX_AGE_MS = 10 * 60 * 1000L;
    /** After a failed lookup, wait this long before trying again. */
    private static final long RETRY_MS = 3 * 60 * 1000L;
    /** Past this, a reading is too old to show. */
    private static final long SHOW_FOR_MS = 30 * 60 * 1000L;
    /**
     * Hard stop for the month, under the 5,000 free traffic-aware calls (the Compute Routes Pro
     * SKU), in case a bug or long windows would otherwise run up a bill.
     */
    static final int MONTHLY_LIMIT = 4500;
    /**
     * Hard stop for the day. A Maps Demo Key (no billing) allows 100 calls a day per API and
     * then pauses until tomorrow; stopping just short keeps the setup screen's check working.
     * The default windows use at most about 60.
     */
    static final int DAILY_LIMIT = 95;
    private static final String ROUTES_URL = "https://routes.googleapis.com/directions/v2:computeRoutes";

    /** Today's or this month's calls have reached their limit. */
    static final class LimitException extends IOException {
        LimitException(String message) {
            super(message);
        }
    }

    final int direction;
    /** Drive time with current traffic. */
    final long durationMs;
    /** How much longer than with no traffic (never negative). */
    final long delayMs;
    final long fetchedAt;

    Commute(int direction, long durationMs, long delayMs, long fetchedAt) {
        this.direction = direction;
        this.durationMs = durationMs;
        this.delayMs = delayMs;
        this.fetchedAt = fetchedAt;
    }

    /** Which way the row points right now, or NONE outside the windows, on days off and on public holidays. */
    static int direction(Context c, long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        if ((Prefs.workDays(c) & (1 << (cal.get(Calendar.DAY_OF_WEEK) - 1))) == 0) return NONE;
        int minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int dir = inWindow(minute, Prefs.morningStart(c), Prefs.morningEnd(c)) ? TO_WORK
                : inWindow(minute, Prefs.eveningStart(c), Prefs.eveningEnd(c)) ? TO_HOME : NONE;
        // Last, so the calendar is only read while a window is open.
        if (dir != NONE && Prefs.hideOnHolidays(c) && Holidays.isToday(c, now)) return NONE;
        return dir;
    }

    /** start inclusive, end exclusive; a window that ends before it starts runs past midnight. */
    private static boolean inWindow(int minute, int start, int end) {
        if (start == end) return false;
        if (start < end) return minute >= start && minute < end;
        return minute >= start || minute < end;
    }

    static boolean configured(Context c) {
        return !Prefs.routesKey(c).isEmpty()
                && Prefs.commutePlace(c, Prefs.HOME) != null && Prefs.commutePlace(c, Prefs.WORK) != null;
    }

    /** The reading to show this minute, or null when the row should hide. */
    static Commute current(Context c, long now) {
        if (!configured(c)) return null;
        int dir = direction(c, now);
        if (dir == NONE) return null;
        Commute cached = Prefs.commute(c);
        if (cached == null || cached.direction != dir || now - cached.fetchedAt > SHOW_FOR_MS) return null;
        return cached;
    }

    /** Where the row's drive ends. */
    static Prefs.Place destination(Context c, int direction) {
        return Prefs.commutePlace(c, direction == TO_WORK ? Prefs.WORK : Prefs.HOME);
    }

    /**
     * Looks up a new drive time when a window is open and the cached one is old or for the other
     * direction. Returns true when a new reading was stored. Blocks; call off the main thread.
     */
    static boolean refreshIfDue(Context c) {
        if (!Prefs.show(c, Prefs.ROW_COMMUTE) || !configured(c)) return false;
        long now = System.currentTimeMillis();
        int dir = direction(c, now);
        if (dir == NONE) return false;
        Commute cached = Prefs.commute(c);
        boolean fresh = cached != null && cached.direction == dir && now - cached.fetchedAt < MAX_AGE_MS;
        if (fresh || now - Prefs.commuteTriedAt(c) < RETRY_MS) return false;
        Prefs.setCommuteTriedAt(c, now);
        try {
            Prefs.setCommute(c, fetch(c, dir));
            return true;
        } catch (IOException | JSONException e) {
            // Keep the last reading; the row hides once it's too old.
            Prefs.setCommuteError(c, errorText(c, e));
            return false;
        }
    }

    /**
     * Looks up the drive time now, whatever the hour, and stores it (the setup screen's check
     * after a key or place changes). Blocks; call off the main thread.
     */
    static Commute lookUpNow(Context c, int dir) throws IOException, JSONException {
        Prefs.setCommuteTriedAt(c, System.currentTimeMillis());
        try {
            Commute r = fetch(c, dir);
            Prefs.setCommute(c, r);
            return r;
        } catch (IOException | JSONException e) {
            Prefs.setCommuteError(c, errorText(c, e));
            throw e;
        }
    }

    /** A short reason for the setup screen. */
    static String errorText(Context c, Exception e) {
        if (e instanceof Http.StatusException) return reason((Http.StatusException) e);
        if (e instanceof JSONException) return c.getString(R.string.commute_error_no_route);
        if (e instanceof LimitException) return e.getMessage();
        return c.getString(R.string.commute_error_offline);
    }

    private static Commute fetch(Context c, int dir) throws IOException, JSONException {
        Calendar cal = Calendar.getInstance();
        int month = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH);
        int day = (int) java.util.concurrent.TimeUnit.MILLISECONDS.toDays(
                cal.getTimeInMillis() + cal.get(Calendar.ZONE_OFFSET) + cal.get(Calendar.DST_OFFSET));
        if (Prefs.commuteCalls(c, month) >= MONTHLY_LIMIT) {
            throw new LimitException(c.getString(R.string.commute_error_limit, MONTHLY_LIMIT));
        }
        if (Prefs.commuteDayCalls(c, day) >= DAILY_LIMIT) {
            throw new LimitException(c.getString(R.string.commute_error_daily_limit, DAILY_LIMIT));
        }
        // Counted before the call: Google bills it even if the reply never arrives.
        Prefs.countCommuteCall(c, month, day);
        Prefs.Place home = Prefs.commutePlace(c, Prefs.HOME);
        Prefs.Place work = Prefs.commutePlace(c, Prefs.WORK);
        Prefs.Place from = dir == TO_WORK ? home : work;
        Prefs.Place to = dir == TO_WORK ? work : home;
        JSONObject body = new JSONObject()
                .put("origin", waypoint(from))
                .put("destination", waypoint(to))
                .put("travelMode", "DRIVE")
                .put("routingPreference", "TRAFFIC_AWARE");
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Goog-Api-Key", Prefs.routesKey(c));
        headers.put("X-Goog-FieldMask", "routes.duration,routes.staticDuration");
        // Lets the key be restricted to this app in Cloud Console. REST calls don't send these
        // by themselves the way Google's client libraries do.
        headers.put("X-Android-Package", c.getPackageName());
        String cert = certSha1(c);
        if (cert != null) headers.put("X-Android-Cert", cert);

        JSONArray routes = new JSONObject(Http.post(ROUTES_URL, headers, body.toString())).optJSONArray("routes");
        if (routes == null || routes.length() == 0) throw new JSONException("no route");
        JSONObject route = routes.getJSONObject(0);
        long duration = seconds(route.getString("duration")) * 1000;
        long usual = seconds(route.optString("staticDuration", route.getString("duration"))) * 1000;
        return new Commute(dir, duration, Math.max(0, duration - usual), System.currentTimeMillis());
    }

    private static JSONObject waypoint(Prefs.Place p) throws JSONException {
        JSONObject latLng = new JSONObject().put("latitude", p.lat).put("longitude", p.lon);
        return new JSONObject().put("location", new JSONObject().put("latLng", latLng));
    }

    /** Durations come as "1234s". */
    private static long seconds(String s) throws JSONException {
        try {
            return Math.round(Double.parseDouble(s.endsWith("s") ? s.substring(0, s.length() - 1) : s));
        } catch (NumberFormatException e) {
            throw new JSONException("bad duration " + s);
        }
    }

    /** Google's own message from an error reply, e.g. "API key not valid". */
    private static String reason(Http.StatusException e) {
        String message = null;
        try {
            message = new JSONObject(e.body).getJSONObject("error").optString("message", null);
        } catch (JSONException ignored) {
            // Not JSON: fall back to the status code.
        }
        if (message == null || message.isEmpty()) message = "HTTP " + e.code;
        return message.length() > 160 ? message.substring(0, 159) + "…" : message;
    }

    /** Upper-case hex SHA-1 of the signing certificate, as X-Android-Cert expects. */
    private static String certSha1(Context c) {
        try {
            Signature[] signers = c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo.getApkContentsSigners();
            if (signers.length == 0) return null;
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(signers[0].toByteArray());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02X", b));
            return hex.toString();
        } catch (PackageManager.NameNotFoundException | NoSuchAlgorithmException e) {
            return null;
        }
    }
}
