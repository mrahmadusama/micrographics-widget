# Working on this repo

Notes for coding agents (and future me). The README covers what the widgets do; this covers how
to work on them.

## Build

This Mac's default Java (27) and missing `local.properties` both break the build. Use JDK 17 and
the Homebrew Android SDK:

    JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
    ANDROID_HOME=/opt/homebrew/share/android-commandlinetools \
    ./gradlew -q assembleRelease

The APK lands in `app/build/outputs/apk/release/app-release.apk`. The "SDK XML version 4"
warning is harmless.

## Test on the phone

A Pixel is usually attached over USB (`adb devices`). It can disconnect mid-session; check
again before blaming the build.

    adb install -r app/build/outputs/apk/release/app-release.apk
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell am broadcast -a com.ahmad.micrographics.REFRESH -n com.ahmad.micrographics/.MicrographicsWidget
    adb exec-out screencap -p > shot.png

- A black screenshot means the screen is off: wake it first.
- To flip a setting, open `.SetupActivity`, find the view's bounds with
  `adb shell uiautomator dump /sdcard/ui.xml`, then `adb shell input tap X Y`. Put the user's
  settings back afterwards (they use Auto colour with accents on).
- Release builds aren't debuggable, so `run-as` can't edit prefs directly.

## Releases

The in-app updater (`Updater`) reads this repo's latest GitHub release without signing in, so it
only works while the repo is public. For each release: raise `versionCode` and `versionName`, tag it
`v<versionName>`, attach the release APK as exactly `Micrographics.apk`, and sign it with the same
debug key as before (`~/.android/debug.keystore`), or Android refuses the update.

## Looking at vector drawables

There's no Android Studio. To see icons, convert the vector XML to SVG in an HTML page and
render it with `qlmanage -t -s 1400 -o <dir> page.html` (Quick Look outputs `page.html.png`).

## How the widget is built

- Launchers ignore app fonts in RemoteViews, so all text is drawn to bitmaps (`TextBitmap`) and
  the whole widget is redrawn every minute by `WidgetUpdater`. Never use TextViews for widget text.
- Every vector icon is a single colour (`#fff2f2f2`) and is recoloured with
  `setColorFilter`. When you add an icon ImageView, give it an id and add it to `INK_TINTED`,
  `PRIMARY_TINTED` or `TERTIARY_TINTED` in `WidgetUpdater`, or it stays white in dark mode.
- `Palette` resolves ink/primary/tertiary from the colour setting (Auto reads
  `WallpaperColors.HINT_SUPPORTS_DARK_TEXT`) and Material You system colours.
- Icons must keep their aspect ratio: use `wrap_content` width with `adjustViewBounds` and
  `fitCenter`. Some weather icons are double-wide (two glyphs); a fixed square squashes them.
- Rows below the date are optional and fit to the widget height (`rowsBelowDate`), dropping in
  the order alarm, birthdays, charging, meeting, commute, weather, flashlight, timer. Row toggles live in
  `Prefs.show`.
- Taps: by default only `R.id.root` has a click (clock app); row clicks are set only when
  "rows open their own apps" is on, because a row with any click handler swallows taps meant for
  the root. While the flashlight is on, root (and the Gooey clock) send `ACTION_TORCH_OFF`.
- Timers have no API: `StatusListener` (a NotificationListenerService) parses the Clock app's
  notification. On this phone (`com.android.deskclock`, Android 16) it's a MetricStyle
  notification: `android.metrics[i].value` has `countDown=true` and `zeroTime` = end time. Test
  with `adb shell am start -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 300 --ez android.intent.extra.alarm.SKIP_UI true`
  and clean up with `android.intent.action.DISMISS_TIMER`. Don't grant notification access via
  adb; the user grants it from the setup screen.
- Commute (`Commute`): Google Routes `computeRoutes` over plain REST, so it sends
  `X-Android-Package`/`X-Android-Cert` itself (the client libraries would) or an app-restricted
  key is refused. The key lives only in prefs, typed in on the setup screen: never put one in the
  repo, and don't type the user's key into the app yourself. `duration` is with traffic,
  `staticDuration` without. Lookups happen in `refresh()` only inside a window, at most every
  10 min (3 min after a failure), and never past `Commute.DAILY_LIMIT` a day (a Maps Demo Key allows 100) or `Commute.MONTHLY_LIMIT` a month (the
  Compute Routes Pro SKU has 5,000 free; other Routes SKUs, like Route Matrix, have less); "Save" on the key and setting a place do one lookup right away
  (`lookUpNow`) so errors show in setup. To see the row outside the windows, widen a window in
  setup and put it back afterwards.
- Public holidays (`Holidays`) hide the commute row and stop its lookups. They come from Google's
  holiday calendars, whose owner account contains `#holiday@`; events described as "Observance"
  (Valentine's Day) aren't days off. The day's answer is kept in memory and dropped by
  `CalendarChangeJob`. The "Next:" line in setup uses the same rule, so check it there.
- Flashlight state is read with a register/unregister TorchCallback each redraw
  (`DeviceStatus.torchOn`); the listener service also keeps a callback so changes redraw at once.
- "LABEL (icon) ╰COUNT" rows share one shape: a label bitmap, an icon, and a FrameLayout with
  `_corner`, `_line` and `_count` ImageViews. Copy an existing one and bind it with `bindBracket`.
- Shadow setting (`Shade`): RemoteViews can't draw shadows, so with it on every text, pill,
  icon and "╰COUNT" bracket is a bitmap with 2dp of padding for a blurred shadow, and fixed-size
  views grow by 4dp (`icon()`/`pill()` in WidgetUpdater). Filled pills get their cut-out letters
  filled (`Palette.hole`). Draw a tinted vector on its own canvas first: the tint recolours
  everything already on the canvas it is drawn on.
- Alarm row only shows alarms whose show-intent comes from an app handling SHOW_ALARMS (manifest
  `<queries>`); other apps (e.g. Nusuk) register reminders as "alarm clocks" too.
- Pills drawn in code: `DayPill` (filled, knocked-out day), `BubblePill` (filled speech bubble
  like the weather labels), `OutlinePill` (outlined like the month labels).
- Setup screen: one activity with four pages (`page_home/customize/widgets/settings`) under a
  hand-built Material 3 Expressive floating toolbar (`nav`, a `ui_strong` pill; the selected tab
  is a `ui_nav_indicator` pill showing its label). Pages scroll behind it and the status bar
  (edge to edge, targetSdk 35): `padPages` pads them from the root's insets, and the toolbar
  hides while the keyboard is up. Home leads with a `ui_hero` card (uneven corners) holding the
  live preview; Customize pins the same preview above its options. A live preview outside a
  ScrollView must get explicit heights (`showPreview`): its match_parent root and tap-eating
  overlay otherwise stretch to the whole screen. Rows that say what or where something is lead
  with a 48dp `ui_badge_*`. Material 3 Expressive look built with no libraries: `ui_*` colour roles map to
  `@android:color/system_*` (values-night for dark), grouped list items use `ui_item_top/middle/bottom`
  (28dp outer, 6dp inner corners), and the colour choice is a connected button group of
  RadioButtons. Switches copy Pixel Settings (`Ui.Item.Switch`: `ui_switch_track`/`ui_switch_thumb`,
  tints nulled; the track's 6dp and thumb's 2dp side padding put the thumb 4dp inside). The preview at the top is the real widget (`WidgetUpdater.preview`) applied locally.
- Nothing's drawables (`micrographics_*`, gooey font) belong to Nothing. The repo is
  public by the user's choice (the in-app updater needs it), so never commit keys, addresses or
  other personal data.
  New icons (`mg_icon_*`) are drawn by hand on the same 73.04 viewport in a chunky filled style.

## Conventions

- Commits go straight to `main`; short imperative subject lines.
- Keep comments explaining *why* (launcher limits, Android quirks), as the existing code does.
