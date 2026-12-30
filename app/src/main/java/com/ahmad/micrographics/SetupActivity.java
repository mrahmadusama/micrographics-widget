package com.ahmad.micrographics;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.app.TimePickerDialog;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.content.res.ColorStateList;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONException;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Consumer;

/**
 * Launcher entry point and the widget's (optional) configuration screen, in four pages behind a
 * bottom navigation bar: Home (preview, permissions), Customize (colour, clock, rows), Widgets
 * (add either widget) and Settings (weather, commute, taps).
 */
public class SetupActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 1;
    /** Precise location for "use my location as home/work"; approximate can be ~2 km off. */
    private static final int REQUEST_FINE_HOME = 2;
    private static final int REQUEST_FINE_WORK = 3;
    private static final String STATE_TAB = "tab";
    /** How far ahead the commute settings look for a public holiday to name. */
    private static final int HOLIDAY_LOOKAHEAD_DAYS = 180;

    /** Bottom navigation tabs, in bar order. */
    private static final int TAB_HOME = 0;
    private static final int TAB_CUSTOMIZE = 1;
    private static final int TAB_WIDGETS = 2;
    private static final int TAB_SETTINGS = 3;
    private static final int[] PAGES = {R.id.page_home, R.id.page_customize, R.id.page_widgets, R.id.page_settings};
    private static final int[] NAV_ITEMS = {R.id.nav_home, R.id.nav_customize, R.id.nav_widgets, R.id.nav_settings};
    private static final int[] NAV_ICONS = {R.id.nav_home_icon, R.id.nav_customize_icon, R.id.nav_widgets_icon,
            R.id.nav_settings_icon};
    private static final int[] NAV_LABELS = {R.id.nav_home_label, R.id.nav_customize_label, R.id.nav_widgets_label,
            R.id.nav_settings_label};
    private int tab = TAB_HOME;
    /** System bar insets, kept so a tab change can re-pad its page. */
    private int insetTop;
    private int insetBottom;
    private boolean typing;

    private TextView statusLocation;
    private TextView statusCalendar;
    private TextView statusMessage;
    private TextView statusCommute;
    private TextView statusUpdate;
    private Button updateButton;
    /** The newer release the last check found, ready to install; null before that. */
    private Updater.Release update;
    private final Consumer<String> updateFailed = message -> showUpdate(message, true);
    private FrameLayout previewHost;
    /** Bumped on each preview request, so a slow, older render doesn't replace a newer one. */
    private int previewGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_setup);

        // Opened by the launcher while placing the widget: configuration is optional, so accept
        // straight away and let the user back out without losing the widget.
        int widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        }

        statusLocation = findViewById(R.id.status_location);
        statusCalendar = findViewById(R.id.status_calendar);
        statusMessage = findViewById(R.id.status_message);
        previewHost = findViewById(R.id.preview_host);
        previewHost.post(this::updatePreview);
        // After previewHost: opening on the Widgets tab renders its previews straight away.
        setUpNavigation(savedInstanceState, widgetId != AppWidgetManager.INVALID_APPWIDGET_ID);

        AppWidgetManager awm = getSystemService(AppWidgetManager.class);
        Button pin = findViewById(R.id.btn_pin);
        pin.setEnabled(awm.isRequestPinAppWidgetSupported());
        pin.setOnClickListener(v ->
                awm.requestPinAppWidget(new ComponentName(this, MicrographicsWidget.class), null, null));
        Button pinGooey = findViewById(R.id.btn_pin_gooey);
        pinGooey.setEnabled(awm.isRequestPinAppWidgetSupported());
        pinGooey.setOnClickListener(v ->
                awm.requestPinAppWidget(new ComponentName(this, GooeyClockWidget.class), null, null));

        findViewById(R.id.btn_permissions).setOnClickListener(v -> requestPermissions(new String[] {
                Manifest.permission.READ_CALENDAR, Manifest.permission.ACCESS_COARSE_LOCATION,
        }, REQUEST_PERMISSIONS));
        findViewById(R.id.btn_locate).setOnClickListener(v -> locate());

        EditText city = findViewById(R.id.city);
        Button setCity = findViewById(R.id.btn_city);
        setCity.setOnClickListener(v -> lookUpCity(city.getText().toString().trim()));
        city.setOnEditorActionListener((v, actionId, event) -> {
            setCity.performClick();
            return true;
        });

        Switch fahrenheit = findViewById(R.id.switch_fahrenheit);
        fahrenheit.setChecked(Prefs.fahrenheit(this));
        fahrenheit.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setFahrenheit(this, checked);
            refreshWidget();
        });

        RadioGroup ink = findViewById(R.id.ink);
        // Indexed by the Prefs.INK_* values.
        int[] inkButtons = {R.id.ink_light, R.id.ink_dark, R.id.ink_system, R.id.ink_auto};
        int[] inkHints = {R.string.setup_ink_light, R.string.setup_ink_dark, R.string.setup_ink_system,
                R.string.setup_ink_auto};
        TextView inkHint = findViewById(R.id.ink_hint);
        ink.check(inkButtons[Prefs.ink(this)]);
        inkHint.setText(inkHints[Prefs.ink(this)]);
        ink.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < inkButtons.length; i++) {
                if (inkButtons[i] != checkedId) continue;
                Prefs.setInk(this, i);
                inkHint.setText(inkHints[i]);
            }
            refreshWidget();
        });

        Switch accents = findViewById(R.id.switch_accents);
        accents.setChecked(Prefs.accents(this));
        accents.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setAccents(this, checked);
            refreshWidget();
        });
        Switch shadow = findViewById(R.id.switch_shadow);
        shadow.setChecked(Prefs.shadow(this));
        shadow.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setShadow(this, checked);
            refreshWidget();
        });

        Switch amPm = findViewById(R.id.switch_am_pm);
        amPm.setChecked(Prefs.amPm(this));
        amPm.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setAmPm(this, checked);
            refreshWidget();
        });

        bindRowSwitch(R.id.show_timer, Prefs.ROW_TIMER);
        bindRowSwitch(R.id.show_flashlight, Prefs.ROW_FLASHLIGHT);
        bindRowSwitch(R.id.show_weather, Prefs.ROW_WEATHER);
        bindRowSwitch(R.id.show_meeting, Prefs.ROW_MEETING);
        bindRowSwitch(R.id.show_birthday, Prefs.ROW_BIRTHDAY);
        bindRowSwitch(R.id.show_alarm, Prefs.ROW_ALARM);
        bindRowSwitch(R.id.show_charging, Prefs.ROW_CHARGING);
        bindRowSwitch(R.id.show_commute, Prefs.ROW_COMMUTE);
        setUpCommute();
        setUpUpdates();

        Switch rowsOpenApps = findViewById(R.id.switch_rows_open_apps);
        rowsOpenApps.setChecked(Prefs.rowsOpenApps(this));
        rowsOpenApps.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setRowsOpenApps(this, checked);
            refreshWidget();
        });
        findViewById(R.id.btn_listener).setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                new ComponentName(this, StatusListener.class).flattenToString())));

        findViewById(R.id.btn_refresh).setOnClickListener(v -> {
            refreshWidget();
            showMessage(R.string.status_refreshed);
        });
    }

    // ---- Navigation ------------------------------------------------------------------------

    /**
     * Wires the floating toolbar. Opened by the launcher while placing a widget, the screen
     * starts on Customize; otherwise on Home, or the tab it was on before a configuration change.
     */
    private void setUpNavigation(Bundle saved, boolean placingWidget) {
        for (int i = 0; i < NAV_ITEMS.length; i++) {
            int index = i;
            findViewById(NAV_ITEMS[i]).setOnClickListener(v -> selectTab(index));
        }
        int start = saved != null ? saved.getInt(STATE_TAB, TAB_HOME) : placingWidget ? TAB_CUSTOMIZE : TAB_HOME;
        selectTab(start);

        // Edge to edge (enforced for targetSdk 35): the pages scroll behind the status bar and
        // the toolbar, so they're padded to start below one and end above the other. While
        // typing, the toolbar hides and the window ends above the keyboard, so the focused
        // field stays in view.
        View root = findViewById(R.id.root);
        View nav = findViewById(R.id.nav);
        int navMargin = ((FrameLayout.LayoutParams) nav.getLayoutParams()).bottomMargin;
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            typing = insets.isVisible(WindowInsets.Type.ime());
            insetTop = bars.top;
            insetBottom = bars.bottom;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) nav.getLayoutParams();
            lp.bottomMargin = bars.bottom + navMargin;
            nav.setLayoutParams(lp);
            nav.setVisibility(typing ? View.GONE : View.VISIBLE);
            v.setPadding(bars.left, 0, bars.right, typing ? insets.getInsets(WindowInsets.Type.ime()).bottom : 0);
            padPages();
            return WindowInsets.CONSUMED;
        });
    }

    private void selectTab(int index) {
        tab = index;
        for (int i = 0; i < PAGES.length; i++) {
            boolean on = i == index;
            findViewById(PAGES[i]).setVisibility(on ? View.VISIBLE : View.GONE);
            View item = findViewById(NAV_ITEMS[i]);
            item.setSelected(on);
            item.setBackgroundResource(on ? R.drawable.ui_nav_indicator : R.drawable.ui_nav_item);
            int ink = getColor(on ? R.color.ui_on_nav_selected : R.color.ui_on_strong);
            ((ImageView) findViewById(NAV_ICONS[i])).setImageTintList(ColorStateList.valueOf(ink));
            TextView label = findViewById(NAV_LABELS[i]);
            label.setTextColor(ink);
            label.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        // The pinned preview helps while customizing; Home has its own in the hero card.
        findViewById(R.id.header).setVisibility(index == TAB_CUSTOMIZE ? View.VISIBLE : View.GONE);
        padPages();
    }

    /** Starts the page below the status bar (or the pinned preview) and ends it above the toolbar. */
    private void padPages() {
        float dp = getResources().getDisplayMetrics().density;
        boolean pinned = tab == TAB_CUSTOMIZE;
        View header = findViewById(R.id.header);
        header.setPadding(header.getPaddingLeft(), insetTop + Math.round(16 * dp), header.getPaddingRight(),
                header.getPaddingBottom());
        // The toolbar is 56dp tall plus 8dp padding each side, floating above the gesture bar.
        int bottom = typing ? Math.round(16 * dp) : insetBottom + Math.round((16 + 72 + 16) * dp);
        int top = pinned ? 0 : insetTop + Math.round(16 * dp);
        for (int id : PAGES) findViewById(id).setPadding(0, top, 0, bottom);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, tab);
    }

    /** Back from another tab goes Home first, like other bottom-navigation apps. */
    @Override
    @SuppressWarnings("deprecation") // no enableOnBackInvokedCallback in the manifest, so this still runs
    public void onBackPressed() {
        if (tab != TAB_HOME) {
            selectTab(TAB_HOME);
            return;
        }
        super.onBackPressed();
    }

    // ---- Commute ---------------------------------------------------------------------------

    private void setUpCommute() {
        statusCommute = findViewById(R.id.status_commute);
        bindPlace(Prefs.HOME, R.id.home_address, R.id.btn_home_find, R.id.btn_home_here, REQUEST_FINE_HOME);
        bindPlace(Prefs.WORK, R.id.work_address, R.id.btn_work_find, R.id.btn_work_here, REQUEST_FINE_WORK);

        EditText key = findViewById(R.id.routes_key);
        // Password fields default to monospace; keep the key's hint in the screen's font.
        key.setTypeface(Typeface.DEFAULT);
        key.setText(Prefs.routesKey(this));
        Button saveKey = findViewById(R.id.btn_key);
        saveKey.setOnClickListener(v -> {
            // Keys never contain spaces; one copied from a web page can pick up a line break.
            String clean = key.getText().toString().replaceAll("\\s+", "");
            key.setText(clean);
            Prefs.setRoutesKey(this, clean);
            key.clearFocus();
            checkCommute();
        });
        key.setOnEditorActionListener((v, actionId, event) -> {
            saveKey.performClick();
            return true;
        });

        findViewById(R.id.commute_morning).setOnClickListener(v -> pickWindow(true));
        findViewById(R.id.commute_evening).setOnClickListener(v -> pickWindow(false));
        buildDayButtons();

        Switch holidays = findViewById(R.id.switch_holidays);
        holidays.setChecked(Prefs.hideOnHolidays(this));
        holidays.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setHideOnHolidays(this, checked);
            refreshWidget();
        });
    }

    /**
     * Shows the next public holiday under its switch. It uses the same rule as the commute row,
     * so a missing or wrong holiday calendar shows up here rather than on the day.
     */
    private void showNextHoliday() {
        TextView status = findViewById(R.id.status_holidays);
        if (!Meeting.hasPermission(this)) {
            status.setText(R.string.status_holidays_no_access);
            return;
        }
        new Thread(() -> {
            String text;
            try {
                Holidays next = Holidays.next(this, System.currentTimeMillis(), HOLIDAY_LOOKAHEAD_DAYS);
                if (next != null) {
                    SimpleDateFormat date = new SimpleDateFormat("EEE d MMM", Locale.getDefault());
                    date.setTimeZone(TimeZone.getTimeZone("UTC")); // all-day events are UTC midnights
                    text = getString(R.string.status_holidays_next, next.title, date.format(new Date(next.day)));
                } else {
                    text = getString(Holidays.hasCalendar(this)
                            ? R.string.status_holidays_empty : R.string.status_holidays_none);
                }
            } catch (RuntimeException e) {
                // Same failures as Holidays.isToday: say so instead of closing the app.
                text = getString(R.string.status_holidays_failed);
            }
            String message = text;
            runOnUiThread(() -> {
                if (!isFinishing()) status.setText(message);
            });
        }, "micrographics-holidays").start();
    }

    private void bindPlace(String which, int addressId, int findId, int hereId, int requestCode) {
        EditText address = findViewById(addressId);
        Button find = findViewById(findId);
        find.setOnClickListener(v -> lookUpAddress(which, address.getText().toString().trim()));
        address.setOnEditorActionListener((v, actionId, event) -> {
            find.performClick();
            return true;
        });
        findViewById(hereId).setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                placeHere(which);
            } else {
                requestPermissions(new String[] {
                        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                }, requestCode);
            }
        });
    }

    @SuppressWarnings("deprecation") // the listener version needs API 33; this runs off the main thread
    private void lookUpAddress(String which, String text) {
        if (text.isEmpty()) return;
        showCommuteStatus(getText(R.string.status_locating));
        new Thread(() -> {
            Address found = null;
            try {
                List<Address> results = new Geocoder(this).getFromLocationName(text, 1);
                if (results != null && !results.isEmpty()) found = results.get(0);
            } catch (IOException | IllegalArgumentException ignored) {
                // Reported below as "not found".
            }
            Address a = found;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (a == null || !a.hasLatitude()) {
                    showCommuteStatus(getText(R.string.status_address_failed));
                    return;
                }
                setPlace(which, a.getLatitude(), a.getLongitude(), shortName(a, text));
            });
        }, "micrographics-address").start();
    }

    /** Uses where the phone is now, named by its street address when one can be found. */
    @SuppressWarnings("deprecation")
    private void placeHere(String which) {
        showCommuteStatus(getText(R.string.status_locating));
        currentLocation(loc -> {
            if (loc == null) {
                showCommuteStatus(getText(R.string.status_place_location_failed));
                return;
            }
            new Thread(() -> {
                String name = getString(R.string.my_location);
                try {
                    List<Address> results = new Geocoder(this)
                            .getFromLocation(loc.getLatitude(), loc.getLongitude(), 1);
                    if (results != null && !results.isEmpty()) name = shortName(results.get(0), name);
                } catch (IOException | IllegalArgumentException ignored) {
                    // Keep the generic name.
                }
                String place = name;
                runOnUiThread(() -> {
                    if (!isFinishing()) setPlace(which, loc.getLatitude(), loc.getLongitude(), place);
                });
            }, "micrographics-address").start();
        });
    }

    /** The first one or two parts of the address, e.g. "12 Main Blvd, Gulberg". */
    private static String shortName(Address a, String fallback) {
        String line = a.getMaxAddressLineIndex() >= 0 ? a.getAddressLine(0) : null;
        if (line == null || line.isEmpty()) return fallback;
        String[] parts = line.split(",");
        return parts.length >= 2 ? parts[0].trim() + ", " + parts[1].trim() : line.trim();
    }

    private void setPlace(String which, double lat, double lon, String name) {
        Prefs.setCommutePlace(this, which, lat, lon, name);
        ((EditText) findViewById(Prefs.HOME.equals(which) ? R.id.home_address : R.id.work_address)).setText("");
        showStatus();
        checkCommute();
    }

    /** Looks up home to work straight away, so a wrong key or place shows up now, not at 6am. */
    private void checkCommute() {
        if (!Commute.configured(this)) {
            showStatus();
            return;
        }
        showCommuteStatus(getText(R.string.status_commute_checking));
        new Thread(() -> {
            String text;
            try {
                // Inside a window, check the way the widget shows now, so its row appears at once.
                int now = Commute.direction(this, System.currentTimeMillis());
                int dir = now == Commute.NONE ? Commute.TO_WORK : now;
                Commute r = Commute.lookUpNow(this, dir);
                String route = getString(dir == Commute.TO_WORK ? R.string.route_to_work : R.string.route_to_home);
                String time = minutes(r.durationMs);
                text = r.delayMs >= 60_000
                        ? getString(R.string.status_commute_ok_delay, route, time, minutes(r.delayMs))
                        : getString(R.string.status_commute_ok, route, time);
            } catch (IOException | JSONException e) {
                text = getString(R.string.status_commute_error, Commute.errorText(this, e));
            }
            String message = text;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                showCommuteStatus(message);
                refreshWidget();
            });
        }, "micrographics-commute").start();
    }

    private static String minutes(long ms) {
        long m = Math.max(1, (ms + 59_999) / 60_000);
        return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min";
    }

    /** Two time pickers in a row: when the window opens, then when it closes. */
    private void pickWindow(boolean morning) {
        int start = morning ? Prefs.morningStart(this) : Prefs.eveningStart(this);
        int end = morning ? Prefs.morningEnd(this) : Prefs.eveningEnd(this);
        boolean is24 = DateFormat.is24HourFormat(this);
        TimePickerDialog from = new TimePickerDialog(this, (p1, h1, m1) -> {
            TimePickerDialog until = new TimePickerDialog(this, (p2, h2, m2) -> {
                if (morning) {
                    Prefs.setMorning(this, h1 * 60 + m1, h2 * 60 + m2);
                } else {
                    Prefs.setEvening(this, h1 * 60 + m1, h2 * 60 + m2);
                }
                showStatus();
                refreshWidget();
            }, end / 60, end % 60, is24);
            until.setTitle(R.string.setup_window_until);
            until.show();
        }, start / 60, start % 60, is24);
        from.setTitle(R.string.setup_window_from);
        from.show();
    }

    /** One check box per weekday, in the locale's week order, as a connected button group. */
    private void buildDayButtons() {
        LinearLayout days = findViewById(R.id.commute_days);
        float density = getResources().getDisplayMetrics().density;
        int first = Calendar.getInstance().getFirstDayOfWeek();
        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < 7; i++) {
            int day = (first - 1 + i) % 7 + 1;
            int bit = 1 << (day - 1);
            cal.set(Calendar.DAY_OF_WEEK, day);
            CheckBox box = new CheckBox(this, null, 0, R.style.Ui_Segment);
            box.setLayoutParams(new LinearLayout.LayoutParams(0, Math.round(52 * density), 1));
            box.setBackgroundResource(i == 0 ? R.drawable.ui_segment_first
                    : i == 6 ? R.drawable.ui_segment_last : R.drawable.ui_segment_middle);
            box.setText(DateFormat.format("EEEEE", cal));
            box.setContentDescription(DateFormat.format("EEEE", cal));
            box.setChecked((Prefs.workDays(this) & bit) != 0);
            box.setOnCheckedChangeListener((b, checked) -> {
                int mask = Prefs.workDays(this);
                Prefs.setWorkDays(this, checked ? mask | bit : mask & ~bit);
                refreshWidget();
            });
            days.addView(box);
        }
    }

    private String clock(int minuteOfDay) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        cal.set(Calendar.MINUTE, minuteOfDay % 60);
        return DateFormat.getTimeFormat(this).format(cal.getTime());
    }

    private void showCommuteStatus(CharSequence text) {
        statusCommute.setText(text);
    }

    private void showCommuteState() {
        Prefs.Place home = Prefs.commutePlace(this, Prefs.HOME);
        Prefs.Place work = Prefs.commutePlace(this, Prefs.WORK);
        ((TextView) findViewById(R.id.status_home)).setText(home == null
                ? getString(R.string.setup_home_none) : getString(R.string.setup_home, home.name));
        ((TextView) findViewById(R.id.status_work)).setText(work == null
                ? getString(R.string.setup_work_none) : getString(R.string.setup_work, work.name));
        ((Button) findViewById(R.id.commute_morning)).setText(getString(R.string.setup_to_work,
                clock(Prefs.morningStart(this)), clock(Prefs.morningEnd(this))));
        ((Button) findViewById(R.id.commute_evening)).setText(getString(R.string.setup_to_home,
                clock(Prefs.eveningStart(this)), clock(Prefs.eveningEnd(this))));
        String error = Prefs.commuteError(this);
        if (!Commute.configured(this)) {
            showCommuteStatus(getText(R.string.status_commute_incomplete));
        } else if (error != null) {
            showCommuteStatus(getString(R.string.status_commute_error, error));
        }
    }

    // ---- Updates ---------------------------------------------------------------------------

    private void setUpUpdates() {
        statusUpdate = findViewById(R.id.status_update);
        updateButton = findViewById(R.id.btn_update);
        showUpdate(getString(R.string.update_version, Updater.installedVersion(this)), true);
        updateButton.setOnClickListener(v -> {
            if (update == null) checkForUpdate();
            else installUpdate();
        });
        Updater.onInstallFailed = updateFailed;
    }

    /** The button installs once a check has found an update, and checks until then. */
    private void showUpdate(CharSequence status, boolean ready) {
        statusUpdate.setText(status);
        updateButton.setEnabled(ready);
        updateButton.setText(update == null ? getString(R.string.update_check)
                : getString(R.string.update_install, update.version));
    }

    private void checkForUpdate() {
        showUpdate(getText(R.string.update_checking), false);
        new Thread(() -> {
            Updater.Release found = null;
            String text;
            try {
                found = Updater.findUpdate(this);
                text = found == null
                        ? getString(R.string.update_none, Updater.installedVersion(this))
                        : getString(R.string.update_found, found.version, Updater.installedVersion(this));
            } catch (IOException | JSONException e) {
                text = getString(R.string.update_check_failed);
            }
            Updater.Release release = found;
            String message = text;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                update = release;
                showUpdate(message, true);
            });
        }, "micrographics-update").start();
    }

    private void installUpdate() {
        // Android asks once, in Settings, whether this app may install apps at all.
        if (!getPackageManager().canRequestPackageInstalls()) {
            showUpdate(getText(R.string.update_allow), true);
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        Updater.Release release = update;
        showUpdate(getString(R.string.update_downloading, release.version), false);
        new Thread(() -> {
            String text;
            try {
                Updater.install(this, release);
                text = getString(R.string.update_confirm);
            } catch (IOException | RuntimeException e) {
                text = getString(R.string.update_failed, e.getMessage());
            }
            String message = text;
            runOnUiThread(() -> {
                if (!isFinishing()) showUpdate(message, true);
            });
        }, "micrographics-update").start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // A rotated screen's replacement may already have taken over.
        if (Updater.onInstallFailed == updateFailed) Updater.onInstallFailed = null;
    }

    private void bindRowSwitch(int id, String row) {
        Switch s = findViewById(id);
        s.setChecked(Prefs.show(this, row));
        s.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setShow(this, row, checked);
            refreshWidget();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        showStatus();
    }

    private void showStatus() {
        String place = Prefs.place(this);
        statusLocation.setText(place == null
                ? getString(R.string.status_location_none)
                : getString(R.string.status_location, place));
        statusCalendar.setText(Meeting.hasPermission(this)
                ? R.string.status_calendar_on : R.string.status_calendar_off);
        boolean allGranted = Meeting.hasPermission(this) && hasLocationPermission();
        findViewById(R.id.btn_permissions).setVisibility(allGranted ? View.GONE : View.VISIBLE);
        findViewById(R.id.btn_locate).setEnabled(hasLocationPermission());
        boolean listener = getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(this, StatusListener.class));
        ((TextView) findViewById(R.id.status_listener)).setText(
                listener ? R.string.status_listener_on : R.string.status_listener_off);
        findViewById(R.id.btn_listener).setVisibility(listener ? View.GONE : View.VISIBLE);
        showCommuteState();
        showNextHoliday();
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_FINE_HOME || requestCode == REQUEST_FINE_WORK) {
            // Precise or only approximate, use whatever was allowed.
            if (hasLocationPermission()) placeHere(requestCode == REQUEST_FINE_HOME ? Prefs.HOME : Prefs.WORK);
            showStatus();
            return;
        }
        showStatus();
        if (hasLocationPermission() && !Prefs.hasLocation(this)) {
            locate();
        } else {
            refreshWidget();
        }
    }

    private void locate() {
        if (!hasLocationPermission()) return;
        showMessage(R.string.status_locating);
        currentLocation(this::onLocation);
    }

    /** The phone's location now (or the last known one), or null, delivered on the main thread. */
    @SuppressLint("MissingPermission") // callers check hasLocationPermission()
    private void currentLocation(Consumer<Location> callback) {
        LocationManager lm = getSystemService(LocationManager.class);
        String provider = lm.hasProvider(LocationManager.FUSED_PROVIDER)
                ? LocationManager.FUSED_PROVIDER : LocationManager.NETWORK_PROVIDER;
        try {
            lm.getCurrentLocation(provider, null, getMainExecutor(), loc -> {
                if (loc == null) loc = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
                callback.accept(loc);
            });
        } catch (SecurityException | IllegalArgumentException e) {
            callback.accept(null);
        }
    }

    private void onLocation(Location loc) {
        if (loc == null) {
            showMessage(R.string.status_location_failed);
            return;
        }
        Prefs.setLocation(this, loc.getLatitude(), loc.getLongitude(), getString(R.string.my_location));
        showMessage("");
        showStatus();
        refreshWidget();
    }

    private void lookUpCity(String name) {
        if (name.isEmpty()) return;
        showMessage(R.string.status_locating);
        new Thread(() -> {
            String[] display = new String[1];
            double[] latLon = null;
            try {
                latLon = Weather.geocode(name, display);
            } catch (IOException | JSONException ignored) {
                // Reported below as "not found".
            }
            double[] found = latLon;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (found == null) {
                    showMessage(R.string.status_city_failed);
                    return;
                }
                Prefs.setLocation(this, found[0], found[1], display[0]);
                showMessage("");
                showStatus();
                refreshWidget();
            });
        }, "micrographics-geocode").start();
    }

    /** Shows a one-line status under the weather settings, or hides the line when empty. */
    private void showMessage(CharSequence text) {
        statusMessage.setText(text);
        statusMessage.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void showMessage(int text) {
        showMessage(getText(text));
    }

    private void refreshWidget() {
        MicrographicsWidget.refreshAsync(this, null);
        updatePreview();
    }

    /**
     * Redraws the live previews with the current settings, building them off the main thread:
     * Home's hero card, the one pinned on Customize, and one per widget on Widgets.
     */
    private void updatePreview() {
        int generation = ++previewGeneration;
        // Measured from the screen, since the pinned preview is hidden on most tabs.
        int widthDp = previewWidthDp();
        new Thread(() -> {
            RemoteViews views = WidgetUpdater.preview(this, widthDp, 280);
            RemoteViews gooey = WidgetUpdater.previewGooey(this);
            int backdrop = Palette.previewBackdrop(this);
            runOnUiThread(() -> {
                if (isFinishing() || generation != previewGeneration) return;
                showPreview(R.id.hero_frame, findViewById(R.id.hero_host), views, backdrop);
                showPreview(R.id.preview_frame, previewHost, views, backdrop);
                showPreview(R.id.micro_frame, findViewById(R.id.micro_host), views, backdrop);
                showPreview(R.id.gooey_frame, findViewById(R.id.gooey_host), gooey, backdrop);
            });
        }, "micrographics-preview").start();
    }

    private void showPreview(int frameId, FrameLayout host, RemoteViews views, int backdrop) {
        ((GradientDrawable) findViewById(frameId).getBackground().mutate()).setColor(backdrop);
        host.removeAllViews();
        View widget = views.apply(this, host);
        host.addView(widget);
        if (host.getId() == R.id.gooey_host) return; // fixed height; the digits scale to fit
        // Outside a scrolling page (the preview pinned on Customize) the widget's root and the
        // tap-eating overlay, both match_parent, would stretch the card to the whole screen.
        // Size the host to the widget's rows and the card to the host.
        float density = getResources().getDisplayMetrics().density;
        int width = Math.max(1, Math.round(previewWidthDp() * density));
        widget.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        host.getLayoutParams().height = widget.getMeasuredHeight();
        host.requestLayout();
        if (frameId == R.id.preview_frame) {
            View frame = findViewById(frameId);
            frame.getLayoutParams().height = Math.max(frame.getMinimumHeight(),
                    widget.getMeasuredHeight() + frame.getPaddingTop() + frame.getPaddingBottom());
            frame.requestLayout();
        }
    }

    /** The previews sit inside the page's 16dp margins and the cards' 20dp padding. */
    private int previewWidthDp() {
        float density = getResources().getDisplayMetrics().density;
        return Math.max(250, Math.round(getResources().getDisplayMetrics().widthPixels / density) - 72);
    }
}
