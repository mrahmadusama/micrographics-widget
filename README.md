# Micrographics widget

Two home screen widgets for Android (built for the Pixel Launcher) that recreate Nothing OS 4
lock screen clocks.

**Micrographics clock**

```
FRI (25)(JUL)  10:27AM
I< 23°(C)  * (SUNNY)
(avatar) WEEKLY DESIGN SYNC (->)
STARTING (hand) ╰3MIN
```

![Widget on a Pixel 9 Pro](screenshot-meeting.png)

**Gooey clock**: the time as four big rounded digits ("1020"), scaled to fill the widget.

The icons, month pills, weather labels and Gooey digits are Nothing's own vector drawables,
decoded from Nothing OS `SystemUI.apk`. They belong to Nothing Technology and are included for
personal use only; this project isn't affiliated with or endorsed by Nothing. The Micrographics text font is
Geist Mono (SIL Open Font License) at weight 400, with its standard slashed zero; the Gooey font
(`gooey_clock.ttf`) was built from Nothing's `gooey_0`–`gooey_9` drawables.

Launchers draw widget text with system fonts only, so both widgets render their text to
bitmaps in the app and redraw once a minute.

## Install

Download `Micrographics.apk` from the latest release, plug in the phone with USB debugging on,
then:

    adb install -r Micrographics.apk

Open **Micrographics** and grant calendar access on **Home**, set the weather location (and
commute, if you want it) under **Settings**, then add a widget from the **Widgets** tab.
**Customize** holds the colour, clock and row options, with the live preview pinned above them.
You can also long-press the home screen, tap **Widgets** and add **Micrographics clock** or
**Gooey clock**.
Needs Android 12 or newer.

To update later, open the app's **Settings** tab and tap **Check for updates**. It downloads the
latest release from this repository and Android asks you to confirm. The first time, Android also
asks you to allow Micrographics to install apps.

## How it updates

- A minute alarm redraws both widgets at the start of every minute. It doesn't wake the
  phone: while the screen is off it waits, then fires as soon as the screen comes on.
- Weather comes from Open-Meteo (no API key), refreshed every 30 minutes for the location
  set in the app. Tap the weather row to change it or switch to °F.
- Commute times come from the Google Routes API, every 10 minutes inside the commute hours.
- The next timed calendar event in the next 12 hours shows on rows 3 and 4. Within an hour of
  it starting, the countdown updates every minute; for the last 10 minutes a hand icon counts
  down too. Once it starts the row shows when it ends. Calendar edits show up within about
  15 seconds.

## Colours and rows

- **Widget colour**: Auto (default) picks white or black from the wallpaper's brightness. You can
  also force Light or Dark, or follow the system theme.
- **Material You accents** (on by default) fill the pills with the wallpaper's primary colour and
  draw the weather icon and countdowns in its tertiary colour. Turn it off for plain monochrome.
- **Rows**: running timer (`TIMER (hourglass) ╰4MIN`), flashlight while on
  (`FLASHLIGHT (torch) ╰ON`), weather, commute (`TO WORK (car) ╰25MIN (+8MIN)`), next meeting, today's birthdays (`(cake) ALEX'S BIRTHDAY`), next alarm
  (`(->) (clock) 8:00AM`) and battery while charging (`CHARGING (bolt) (82%) ╰40MIN`). Each can be
  turned off in the app. When the widget is too short for all of them, they drop in this order:
  alarm, birthdays, charging, meeting, commute, weather, flashlight, timer.
- **Taps**: tapping the widget opens the clock app. While the flashlight is on, tapping anywhere
  on either widget turns it off. Turn on "Rows open their own apps" to have the meeting open the
  calendar, the alarm open its app, and so on.
- **Commute**, like Google's old At a Glance: the drive time with live traffic from home to work
  in the morning (6–11 AM) and back home in the evening (4–9 PM), Monday to Friday. It hides on
  public holidays, read from the phone's Google holiday calendar (can be turned off). Hours and days
  are editable; with "Rows open their own apps" on, tapping it shows the route in Google Maps. A bubble shows how much traffic adds when it's 5 minutes or more. Set Home and
  Work in the app by address or from where you are, and paste your own Google Routes API key: in
  Google Cloud, enable the **Routes API**, create an API key, and restrict it to the Android app
  `com.ahmad.micrographics` with the SHA-1 of your signing key. It checks every 10 minutes inside
  the windows: at most about 1,300 calls a month with the default hours, and fewer in practice
  since it only checks while the screen is on. Traffic-aware routes are billed as Compute Routes
  Pro, which has 5,000 free calls a month, and the app stops for the month at 4,500. A free
  **Maps Demo Key** (no card; personal Google account) also works: it allows 100 Compute Routes
  calls a day, and the app stops at 95 a day. The key is stored only on the
  phone.
- **Timers** come from the Clock app's notification, so they need notification access (button in
  the app). Sideloaded apps may first need App info, ⋮, Allow restricted settings. The same access
  makes the flashlight row appear instantly instead of within a minute.

## Build

Needs JDK 17 and the Android SDK (platform 35). Set `sdk.dir` in `local.properties`, then:

    ./gradlew assembleRelease

Release builds are signed with the local debug key, since the app is only sideloaded.
