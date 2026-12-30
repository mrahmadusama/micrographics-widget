package com.ahmad.micrographics;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings and the last weather and commute readings, shared by the widget and the setup screen. */
final class Prefs {
    private static final String FILE = "micrographics";
    private static final String LAT = "lat";
    private static final String LON = "lon";
    private static final String PLACE = "place";
    private static final String FAHRENHEIT = "fahrenheit";
    private static final String INK = "ink";
    private static final String ACCENTS = "accents";
    private static final String SHOW = "show_";
    private static final String ROWS_OPEN_APPS = "rows_open_apps";
    private static final String AM_PM = "am_pm";
    private static final String SHADOW = "shadow";
    private static final String TIMER_END = "timer_end";
    private static final String TIMER_COUNT = "timer_count";
    private static final String TEMP = "weather_temp";
    private static final String CODE = "weather_code";
    private static final String IS_DAY = "weather_is_day";
    private static final String WIND = "weather_wind";
    private static final String FETCHED_AT = "weather_fetched_at";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean hasLocation(Context c) {
        return sp(c).contains(LAT);
    }

    static double lat(Context c) {
        return Double.longBitsToDouble(sp(c).getLong(LAT, 0));
    }

    static double lon(Context c) {
        return Double.longBitsToDouble(sp(c).getLong(LON, 0));
    }

    static String place(Context c) {
        return sp(c).getString(PLACE, null);
    }

    /** Storing a new location also drops the cached weather so the next refresh fetches it. */
    static void setLocation(Context c, double lat, double lon, String place) {
        sp(c).edit()
                .putLong(LAT, Double.doubleToRawLongBits(lat))
                .putLong(LON, Double.doubleToRawLongBits(lon))
                .putString(PLACE, place)
                .remove(FETCHED_AT)
                .apply();
    }

    static boolean fahrenheit(Context c) {
        return sp(c).getBoolean(FAHRENHEIT, false);
    }

    static void setFahrenheit(Context c, boolean value) {
        sp(c).edit().putBoolean(FAHRENHEIT, value).remove(FETCHED_AT).apply();
    }

    /**
     * Widget colour: white glyphs for dark wallpapers, black for light ones, follow the system
     * theme, or pick from the wallpaper's brightness (the default).
     */
    static final int INK_LIGHT = 0;
    static final int INK_DARK = 1;
    static final int INK_SYSTEM = 2;
    static final int INK_AUTO = 3;

    static int ink(Context c) {
        return sp(c).getInt(INK, INK_AUTO);
    }

    /** Colour the pills and live values with the Material You palette. */
    static boolean accents(Context c) {
        return sp(c).getBoolean(ACCENTS, true);
    }

    static void setAccents(Context c, boolean value) {
        sp(c).edit().putBoolean(ACCENTS, value).apply();
    }

    /** Optional rows, each switchable in the setup screen. All are on by default. */
    static final String ROW_TIMER = "timer";
    static final String ROW_FLASHLIGHT = "flashlight";
    static final String ROW_WEATHER = "weather";
    static final String ROW_MEETING = "meeting";
    static final String ROW_BIRTHDAY = "birthday";
    static final String ROW_ALARM = "alarm";
    static final String ROW_CHARGING = "charging";
    static final String ROW_COMMUTE = "commute";

    static boolean show(Context c, String row) {
        return sp(c).getBoolean(SHOW + row, true);
    }

    static void setShow(Context c, String row, boolean value) {
        sp(c).edit().putBoolean(SHOW + row, value).apply();
    }

    static void setInk(Context c, int value) {
        sp(c).edit().putInt(INK, value).apply();
    }

    /** Soft shadow under the widget's text and icons, for bright or busy wallpapers. Off by default. */
    static boolean shadow(Context c) {
        return sp(c).getBoolean(SHADOW, false);
    }

    static void setShadow(Context c, boolean value) {
        sp(c).edit().putBoolean(SHADOW, value).apply();
    }

    /** Show AM/PM after 12-hour times (the top row and the alarm). On by default. */
    static boolean amPm(Context c) {
        return sp(c).getBoolean(AM_PM, true);
    }

    static void setAmPm(Context c, boolean value) {
        sp(c).edit().putBoolean(AM_PM, value).apply();
    }

    /** Tapping opens the clock app (default), or each row opens its own app. */
    static boolean rowsOpenApps(Context c) {
        return sp(c).getBoolean(ROWS_OPEN_APPS, false);
    }

    static void setRowsOpenApps(Context c, boolean value) {
        sp(c).edit().putBoolean(ROWS_OPEN_APPS, value).apply();
    }

    /** Timer end time as stored by StatusListener: 0 for none, TIMER_PAUSED for a paused timer. */
    static final long TIMER_PAUSED = -1;

    static long timerEnd(Context c) {
        return sp(c).getLong(TIMER_END, 0);
    }

    static int timerCount(Context c) {
        return sp(c).getInt(TIMER_COUNT, 0);
    }

    /** Returns true when the stored timer changed. */
    static boolean setTimer(Context c, long end, int count) {
        if (timerEnd(c) == end && timerCount(c) == count) return false;
        sp(c).edit().putLong(TIMER_END, end).putInt(TIMER_COUNT, count).commit();
        return true;
    }

    // ---- Commute ---------------------------------------------------------------------------

    static final String HOME = "home";
    static final String WORK = "work";
    private static final String ROUTES_KEY = "routes_key";
    private static final String MORNING_START = "commute_morning_start";
    private static final String MORNING_END = "commute_morning_end";
    private static final String EVENING_START = "commute_evening_start";
    private static final String EVENING_END = "commute_evening_end";
    private static final String WORK_DAYS = "commute_days";
    private static final String HIDE_ON_HOLIDAYS = "commute_hide_on_holidays";
    private static final String COMMUTE_DIRECTION = "commute_direction";
    private static final String COMMUTE_DURATION = "commute_duration";
    private static final String COMMUTE_DELAY = "commute_delay";
    private static final String COMMUTE_FETCHED_AT = "commute_fetched_at";
    private static final String COMMUTE_TRIED_AT = "commute_tried_at";
    private static final String COMMUTE_ERROR = "commute_error";
    private static final String COMMUTE_MONTH = "commute_month";
    private static final String COMMUTE_CALLS = "commute_calls";
    private static final String COMMUTE_DAY = "commute_day";
    private static final String COMMUTE_DAY_CALLS = "commute_day_calls";

    /** A saved Home or Work place. */
    static final class Place {
        final double lat;
        final double lon;
        final String name;

        Place(double lat, double lon, String name) {
            this.lat = lat;
            this.lon = lon;
            this.name = name;
        }
    }

    /** {@code which} is HOME or WORK. */
    static Place commutePlace(Context c, String which) {
        SharedPreferences p = sp(c);
        if (!p.contains(which + "_lat")) return null;
        return new Place(Double.longBitsToDouble(p.getLong(which + "_lat", 0)),
                Double.longBitsToDouble(p.getLong(which + "_lon", 0)), p.getString(which + "_name", ""));
    }

    /** Moving either end of the route drops the cached drive time. */
    static void setCommutePlace(Context c, String which, double lat, double lon, String name) {
        sp(c).edit()
                .putLong(which + "_lat", Double.doubleToRawLongBits(lat))
                .putLong(which + "_lon", Double.doubleToRawLongBits(lon))
                .putString(which + "_name", name)
                .remove(COMMUTE_FETCHED_AT)
                .remove(COMMUTE_TRIED_AT)
                .apply();
    }

    /** Google Routes API key. Lives only here, typed in on the setup screen; never in the repo. */
    static String routesKey(Context c) {
        return sp(c).getString(ROUTES_KEY, "");
    }

    static void setRoutesKey(Context c, String key) {
        sp(c).edit().putString(ROUTES_KEY, key).remove(COMMUTE_TRIED_AT).remove(COMMUTE_ERROR).apply();
    }

    /** Commute windows in minutes after midnight: to work in the morning, home in the evening. */
    static int morningStart(Context c) {
        return sp(c).getInt(MORNING_START, 6 * 60);
    }

    static int morningEnd(Context c) {
        return sp(c).getInt(MORNING_END, 11 * 60);
    }

    static int eveningStart(Context c) {
        return sp(c).getInt(EVENING_START, 16 * 60);
    }

    static int eveningEnd(Context c) {
        return sp(c).getInt(EVENING_END, 21 * 60);
    }

    static void setMorning(Context c, int start, int end) {
        sp(c).edit().putInt(MORNING_START, start).putInt(MORNING_END, end).apply();
    }

    static void setEvening(Context c, int start, int end) {
        sp(c).edit().putInt(EVENING_START, start).putInt(EVENING_END, end).apply();
    }

    /** Bit (Calendar.DAY_OF_WEEK - 1) set for each work day. Monday to Friday by default. */
    static int workDays(Context c) {
        return sp(c).getInt(WORK_DAYS, 0b0111110);
    }

    static void setWorkDays(Context c, int days) {
        sp(c).edit().putInt(WORK_DAYS, days).apply();
    }

    /** Treat public holidays as days off (see Holidays). On by default. */
    static boolean hideOnHolidays(Context c) {
        return sp(c).getBoolean(HIDE_ON_HOLIDAYS, true);
    }

    static void setHideOnHolidays(Context c, boolean value) {
        sp(c).edit().putBoolean(HIDE_ON_HOLIDAYS, value).apply();
    }

    static Commute commute(Context c) {
        SharedPreferences p = sp(c);
        if (!p.contains(COMMUTE_FETCHED_AT)) return null;
        return new Commute(p.getInt(COMMUTE_DIRECTION, Commute.NONE), p.getLong(COMMUTE_DURATION, 0),
                p.getLong(COMMUTE_DELAY, 0), p.getLong(COMMUTE_FETCHED_AT, 0));
    }

    static void setCommute(Context c, Commute r) {
        sp(c).edit()
                .putInt(COMMUTE_DIRECTION, r.direction)
                .putLong(COMMUTE_DURATION, r.durationMs)
                .putLong(COMMUTE_DELAY, r.delayMs)
                .putLong(COMMUTE_FETCHED_AT, r.fetchedAt)
                .remove(COMMUTE_ERROR)
                // The retry pause is for failures only: after a success the other direction
                // (or the next 10-minute look) must not wait for it.
                .remove(COMMUTE_TRIED_AT)
                .apply();
    }

    /** When the last lookup was tried, successful or not, so failures aren't retried every minute. */
    static long commuteTriedAt(Context c) {
        return sp(c).getLong(COMMUTE_TRIED_AT, 0);
    }

    static void setCommuteTriedAt(Context c, long at) {
        sp(c).edit().putLong(COMMUTE_TRIED_AT, at).apply();
    }

    /** Routes calls made in {@code month} (year * 12 + month); 0 once a new month starts. */
    static int commuteCalls(Context c, int month) {
        SharedPreferences p = sp(c);
        return p.getInt(COMMUTE_MONTH, -1) == month ? p.getInt(COMMUTE_CALLS, 0) : 0;
    }

    /** Routes calls made on {@code day} (days since the epoch, local time). */
    static int commuteDayCalls(Context c, int day) {
        SharedPreferences p = sp(c);
        return p.getInt(COMMUTE_DAY, -1) == day ? p.getInt(COMMUTE_DAY_CALLS, 0) : 0;
    }

    static void countCommuteCall(Context c, int month, int day) {
        sp(c).edit()
                .putInt(COMMUTE_MONTH, month).putInt(COMMUTE_CALLS, commuteCalls(c, month) + 1)
                .putInt(COMMUTE_DAY, day).putInt(COMMUTE_DAY_CALLS, commuteDayCalls(c, day) + 1)
                .commit();
    }

    /** Why the last lookup failed, for the setup screen; null when it worked. */
    static String commuteError(Context c) {
        return sp(c).getString(COMMUTE_ERROR, null);
    }

    static void setCommuteError(Context c, String error) {
        sp(c).edit().putString(COMMUTE_ERROR, error).apply();
    }

    static Weather weather(Context c) {
        SharedPreferences p = sp(c);
        if (!p.contains(FETCHED_AT)) return null;
        return new Weather(p.getFloat(TEMP, 0), p.getInt(CODE, -1), p.getBoolean(IS_DAY, true),
                p.getFloat(WIND, 0), p.getLong(FETCHED_AT, 0));
    }

    static void setWeather(Context c, Weather w) {
        sp(c).edit()
                .putFloat(TEMP, (float) w.temperature)
                .putInt(CODE, w.code)
                .putBoolean(IS_DAY, w.isDay)
                .putFloat(WIND, (float) w.windKmh)
                .putLong(FETCHED_AT, w.fetchedAt)
                .apply();
    }
}
