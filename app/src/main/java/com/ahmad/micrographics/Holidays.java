package com.ahmad.micrographics;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Instances;

import java.util.Locale;

/**
 * Public holidays from Google's holiday calendars ("Holidays in Pakistan"), read from the phone's
 * own calendar storage. Those calendars also list observances such as Valentine's Day, which
 * aren't days off; Google marks them "Observance" in the description.
 */
final class Holidays {
    private static final long DAY = 24 * 60 * 60 * 1000L;
    /** Every Google holiday calendar's owner looks like en.pk#holiday@group.v.calendar.google.com. */
    private static final String HOLIDAY_OWNER = "%#holiday@%";
    private static final String[] COLUMNS = {
            Instances.TITLE, Instances.BEGIN, Instances.END, Instances.DESCRIPTION,
    };

    /** The answer for {@link #cachedDay}, so the minute redraws don't each query the calendar. */
    private static boolean cachedToday;
    private static long cachedDay = -1;

    final String title;
    /** First day of the holiday, as a UTC midnight. */
    final long day;

    private Holidays(String title, long day) {
        this.title = title;
        this.day = day;
    }

    /** Whether today is a public holiday. False without calendar access or a holiday calendar. */
    static synchronized boolean isToday(Context c, long now) {
        // Not remembered: granting access later today should take effect.
        if (!Meeting.hasPermission(c)) return false;
        long today = Birthdays.todayUtc(now);
        if (today == cachedDay) return cachedToday;
        try {
            cachedToday = next(c, now, 1) != null;
            cachedDay = today;
            return cachedToday;
        } catch (RuntimeException e) {
            // Permission revoked since the check, or a calendar provider that rejects the query.
            // Showing the commute on a holiday beats crashing the widget's redraw.
            return false;
        }
    }

    /** Drops the remembered answer after a calendar change. */
    static synchronized void forget() {
        cachedDay = -1;
    }

    /** The first public holiday from today through the next {@code days} days, or null. */
    static Holidays next(Context c, long now, int days) {
        long today = Birthdays.todayUtc(now);
        long until = today + days * DAY;
        Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, today - DAY);
        ContentUris.appendId(uri, until + DAY);
        // Not filtered on VISIBLE: a holiday calendar unticked in the Calendar app still counts.
        String where = Instances.ALL_DAY + " = 1 AND " + Instances.OWNER_ACCOUNT + " LIKE ?";
        try (Cursor cur = c.getContentResolver().query(uri.build(), COLUMNS, where,
                new String[] {HOLIDAY_OWNER}, Instances.BEGIN + " ASC")) {
            while (cur != null && cur.moveToNext()) {
                long begin = cur.getLong(1);
                if (begin >= until || cur.getLong(2) <= today) continue;
                String description = cur.getString(3);
                if (description != null && description.toLowerCase(Locale.ROOT).contains("observance")) continue;
                String title = cur.getString(0);
                return new Holidays(title == null ? "" : title, begin);
            }
        }
        return null;
    }

    /** Whether the phone has any Google holiday calendar. */
    static boolean hasCalendar(Context c) {
        try (Cursor cur = c.getContentResolver().query(Calendars.CONTENT_URI, new String[] {Calendars._ID},
                Calendars.OWNER_ACCOUNT + " LIKE ?", new String[] {HOLIDAY_OWNER}, null)) {
            return cur != null && cur.getCount() > 0;
        }
    }
}
