# TrackyTime

## How It Works

### Overlay (floating pill)
- **Compact pill shape**: activity name on the left, timer on the right, 10dp rounded corners
- **Border**: configurable color (uses accent/border color setting), width (0-6dp, default 2dp black), and opacity (separate from background opacity, default ~60%). Uses LayerDrawable: bottom layer = bg fill (inset by border width), top layer = stroke-only drawable (transparent fill + stroke). This avoids both the filled-rectangle-behind-bg bug and the stroke/fill overlap bug. Padding offsets content so the border doesn't overlap it.
- **Tap activity text** → expand overlay (keyboard pops up, +/➚/− icon buttons appear, quick-select rows show). Icon buttons scale with overlay text size for consistent tap targets. Unchecking **Same size when expanded** (Settings → Size and text) shows a **Size when expanded** choice, for example Small while collapsed and Medium while expanded so the buttons are easier to tap. The pill then switches between the two sizes on every expand and collapse. Type a new name and press Done, the previous activity is saved, timer restarts, and overlay collapses.
- **Tap timer** → pause/resume (timer dims to icon opacity 0x99 when paused)
- **Stop and start keeps the activity** → when the overlay starts again (app button or shortcut), the pill shows the last chosen activity, paused at 00:00, whether it was running or paused when it stopped. Stopping still saved what it tracked, so tapping the timer starts a new entry, dated from that tap by the 10-second rule below. The name is kept in its own small file (`overlay_state`), so it also comes back after a crash or a reboot.
- **Drag anywhere** → reposition the pill on screen (clamped to screen bounds)
- **Long-press the collapsed pill** → mini mode: the pill shrinks to a dot under your finger, 45% of the pill's height, with the same color, border and breathing. Tracking goes on. Drag the dot anywhere, a tap on it does nothing. **Long-press the dot** → the pill comes back in its old place, or moved along with the dot. The dot reacts to touch in a see-through area of at least 32dp. Mini mode is never saved, so every start shows the normal pill. The expanded overlay has no long press, except on +.
- **Tap outside overlay** → releases keyboard focus (overlay stays expanded, phone becomes usable for typing elsewhere)
- **Quick buttons** → small buttons in rows right below the timeline, shown when the overlay is expanded. A row holds up to 8, and the number of rows has no limit. Every row fills the overlay's width and its buttons share it equally. All letters get the same size, smaller when the widest pair does not fit. One tap saves the current activity and starts this one at 00:00, the same as ▶ on a shortcut, also when it is already the current activity (overlay stays expanded, focus released). Each button shows two letters (or an emoji) or an icon from Lucide. Their own screen, Settings → **Quick buttons**, shows the rows as they are: tap a button to change or remove it, hold it to drag it to any row or a new one, tap + to add one, and drag a row by its handle. None by default, and then nothing shows.
- **+ add shortcut** → adds a quick-select row below the timeline. Type an activity name, then tap ▶ to instantly switch to it (overlay stays expanded, focus released). Tap X icon on a row to remove it. Shortcuts persist across sessions.
- **Long-press +** → batch-add dialog: type or paste multiple activities, one per line, and they are appended to the end of the shortcut list (existing shortcuts are never touched). Includes a clipboard preview and a "Paste clipboard" button (the preview fills in once the dialog has focus, an Android privacy rule).
- **Shortcut list changes made elsewhere** (an Import, for example) show up in the expanded overlay right away, so collapsing never saves stale rows over the new list.
- **➚ open app** → opens the full TrackyTime app (releases focus, overlay stays expanded)
- **− collapse** → collapses the expanded overlay back to the compact pill
- **Timeline bar** → 6dp colored bar at the bottom showing the day's activity history as proportional segments. Each activity session is a colored rectangle. The currently-running activity grows live. The live segment pulses immediately, speeding up 2x every 30 minutes as a gentle nudge. Not affected by the opacity slider. White tick marks (2px wide) at every hour (full height) and half-hour (bottom half). Both fully opaque. Half-hour marks are hidden once total tracked time exceeds 5 hours.
- **Background color mode** → choose between a **custom color** (the color picker) or **task color** (automatically uses the current task's assigned color). When task color mode is selected, a **brightness slider** (-50% to +50%, default -30%) adjusts the task color. The background color changes instantly whenever you switch tasks.
- **Breathing overlay** → optional (default on): the border and background pulse in sync with the timeline bar. When enabled, three sub-sliders appear:
  - **Transparency** (-50% to +50%, default +30%): controls how much the **background** opacity oscillates during breathing. Positive = more transparent at dim point, negative = more opaque. Effect is subtle (30% scaling). The **border** always breathes independently (fades from transparent → its set opacity), unaffected by this slider.
  - **Brightness** (-50% to +50%, default -25%): controls color shift direction and amount. Negative = darkens toward black, positive = brightens toward white. Slide to the opposite direction to reverse the effect, no auto-detect needed.
  - **Grayscale** (0% to 100%, default 0%): controls how much the background desaturates toward grayscale at the breathing dim point. At 100%, the background goes fully grayscale during the dim phase. Uses ITU BT.601 luminance for natural-looking desaturation.
  Values clamp silently at physical limits (can't go below 0% or above 100% opacity). Works regardless of border width (even 0). Live-updates when toggled/adjusted in settings. All pulse animations run at 30fps to reduce battery/compositor load.
- **Minimum activity duration** → activities shorter than 10 seconds are automatically discarded (not saved). Prevents accidental micro-entries when switching activities quickly. The recorded start time follows the same 10-second rule: pausing before an activity has 10 tracked seconds slides its start forward to the next resume (minus the seconds already tracked), so a task typed the night before as a reminder gets dated at the morning resume instead of midnight. An activity that runs 10 seconds without pausing keeps its original start time exactly as before.
- **Live-update**: changing any setting (colors, size, border, opacity) updates the overlay instantly, no restart needed. Includes quick-select row text/icon colors and sizes. Changing a task's color in the app immediately updates the timeline bar colors on the overlay.

### Start/stop shortcut
- **Long-press the app icon → "Start/stop overlay"** does the same as the app's Start/Stop overlay button without opening the app: when the pill shows, it stops the overlay (the running activity is saved, exactly like the button), otherwise it starts it, showing the last chosen activity paused. If the overlay permission is missing, the permission screen opens first, like with the button.
- It runs on an invisible screen (`ToggleOverlayActivity`) that closes right away, so whatever app was on screen stays there.
- **Two kinds of entry**, so other apps can trigger it too:
  - an **app shortcut**, for the launcher and for gesture and automation apps that run app shortcuts (for example One Hand Operation+, or Samsung Modes and Routines with "Open an app or do an app action")
  - an **older-style shortcut** (`ACTION_CREATE_SHORTCUT`), listed in the home screen's widget/shortcut picker and in apps that still use that list
- **The app shortcut is made in code** (`ToggleOverlayActivity.publishShortcut`, called when the app opens), so it appears after the app has been opened once. It is deliberately not declared in a `res/xml/shortcuts.xml` file: Android launches every shortcut from that file with `FLAG_ACTIVITY_TASK_ON_HOME`, which sends you to the home screen when the invisible screen closes, so the app you were in seemed to close. A shortcut made in code is launched without that flag, and it picks up the app's application ID by itself.

### Immersive clock (gaming/video mode)
- **Standalone feature**, works independently of time tracking. It runs in its own service (`ClockService`), so starting or stopping the overlay never affects it. No need to start the overlay, just enable the setting.
- **Kept running when enabled**: boot, the settings switch, opening the app, and starting the overlay all check that the clock runs when the setting is on (`ClockService.sync`), which brings it back after a force stop. Switching the setting off stops the service.
- Small clock pill (white text on black background) appears in the **top-right corner** whenever the phone enters immersive/fullscreen mode (e.g. gaming, video playback)
- Shows current time and battery level (e.g. "14:30 · 72%")
- Uses the same **text size**, **stroke settings**, and **background opacity** as the main overlay, but always black/white and borderless
- Updates every minute, aligned to minute boundaries
- **Detection**: uses Android's WindowInsets API (`isVisible()` on API 30+) to detect when both status bar and navigation bar are hidden. Falls back to inset height checks on older APIs. The signals arrive at an invisible detector window that stays on screen while the setting is on, even with the overlay stopped. It is 1x1 pixel and fully transparent (window alpha 0), because Android counts any other visible window as covering an app, and some apps refuse taps while that is so (Chrome's permission prompts refuse them when any part of Chrome is covered). Android ignores a window only when it is both not touchable and at alpha 0.
- **Auto-start on boot**: if enabled, the clock service starts automatically after reboot, no need to open the app
- Tapping the clock does nothing; touches outside it pass through to the app below
- Switch it on in Settings → **Clock in full screen**

### Timer
- **Drift-proof**: uses `virtualStartTimestamp` pattern (elapsed = now − virtualStart) instead of incrementing a counter
- **Compact format**: shows `MM:SS` under 1 hour, `H:MM:SS` at 1 hour+
- **Crash recovery**: a heartbeat writes the running activity's name, start time, and elapsed seconds to a separate SharedPreferences file (`crash_recovery`) every 5 seconds. If the app crashes, is force-stopped, or the phone reboots without calling `onDestroy()`, the next service startup detects the dangling checkpoint and saves the activity to the database with the duration up to the last heartbeat. Max data loss: 5 seconds. Activities under 10 seconds are still discarded. The checkpoint is cleared on normal save or activity switch.

### App
- Daily pie chart with color-coded slices (entries grouped by name)
- **Running activity counts**: the pie chart, color bar, total, and week view include the currently tracked activity's time so far (once it has 10 tracked seconds, the same rule that decides whether it gets saved), so the graphs reflect right now rather than only saved entries. Refreshes on any navigation and every minute while the app stays open.
- **Color bar** below pie chart: horizontal stacked bar grouping all activity time by color. Full screen width (within the 16dp page margins). Activities with the same color are lumped into one segment. Percentage labels appear on segments wide enough to fit them. Sorted by hue (similar colors grouped together), then by duration descending within each hue group.
- **Week view**: toggle between Day/Week; week view aggregates Mon-Sun
- History list shows **individual entries** with start time and duration (e.g. "Start: 10:00 · Duration: 1h 5m 30s"), color dot, color picker, delete. End times are not shown: durations exclude pauses, so "start + duration" is not when an activity actually ended.
- **Inline rename**: tap an entry's name → it becomes editable. Press Done → saves new name and auto-assigns a matching color.
- **Inline duration edit**: tap an entry's duration text → dialog appears with hours/minutes/seconds fields. Save updates the duration, nothing else changes.
- **Inline start edit**: tap an entry's start text → dialog with a day picker and a clock picker. Moving the start earlier offers a checkbox (checked by default) that adds the newly covered time to the duration, for the "forgot to start the tracker" case. Unchecked, or when moving later, the entry just moves. Picking another day moves the entry to that day's list.
- **Live activity indicator**: when the overlay is recording, a "● REC" entry appears at the top of today's history list showing the current activity name, start time, and tracked duration so far in green ("Start: 15:30 · Duration: 12m so far"), amber with "❚❚ PAUSED" while paused. Minute resolution, matching the once-a-minute auto-refresh.
- **Tap date to return to today**: tapping the date/week text in the header jumps back to the present day or current week.
- Date navigation (prev/next day or week)
- Export/Import/Settings buttons at the top (above history) for quick access
- **Settings** is a list, and each line opens a page. Every change counts at once, and a running overlay follows it live:
  - **Quick buttons**: see above
  - **Size and text**: size (Small/Medium/Large/Extra large), "Same size when expanded" (off shows a size when expanded, which starts at the current size), text color, text outline and its width (1-10, proportional to the text size, so it scales with the overlay like the icons do. Setting 4 at Medium is the original default), opacity of buttons and hints (also the separator dot and the paused clock)
  - **Background and border**: one color or the color of the activity with a brightness slider, background opacity, border width (0-6dp), border color, border opacity
  - **Breathing**: on/off, transparency, brightness, grayscale
  - **Activity colors**: a random or a fixed color for new activities
  - **Clock in full screen**: on/off
- **Export**: tap Export → a dialog asks for a date range (**Today**, **Past week** = the last 7 days including today, **All time**, or **Custom** via start/end date pickers) plus an **Include settings** toggle (on by default). Saves the selected entries as JSON to any location (Google Drive, email, etc.). Quick-select shortcut names and quick buttons are always included; all customization settings are included when the toggle is on. The suggested filename reflects the range (e.g. `trackytime_backup_2026-07-12_to_2026-07-18.json`, all time keeps plain `trackytime_backup.json`).
- **Import**: restore data from a JSON backup (skips duplicates). Restores quick-select shortcuts, quick buttons and settings when present in the file. Backward-compatible with older exports missing any of these fields.

### Consistent colors
- Activities with the **same name always get the same color**, in pie chart, history, and across all days
- **Name matching is case- and space-insensitive**: "Coding Time", "coding time", and "CODING  TIME" are all treated as the same activity (via `normalizeName()`: trim, collapse spaces, lowercase)
- New names get a stable color auto-assigned from a 72-color palette (18 Material Design hues × 4 brightness levels, interleaved so adjacent picks look different)
- **Default task color**: optional setting to assign a specific color to all new tasks instead of random. Set in Settings → **Activity colors** (One color, then tap the swatch to pick. Random resets it)
- Changing an entry's color updates **all** entries with that name (case/space-insensitive)

### Grouping
- The **pie chart** groups entries by normalized name: "Coding", "coding", and "CODING" all combine into one slice
- The **history list** shows individual entries (not grouped) so you can rename or delete specific sessions
- Delete removes the individual entry (not all entries with the same name)
- Import deduplication is also case/space-insensitive

### Opacity
- The **background opacity** slider sets the opacity of the overlay background (default ~60%)
- The **border opacity** slider (shown when border width > 0) sets the border's opacity independently from the background
- With breathing enabled: transparency and brightness sliders control how much the opacity and color shift during the pulse cycle
- Without breathing: everything stays at the set opacity
- Text (activity name) and timeline bar are always fully visible (100% alpha)
- The **UI elements opacity** slider controls the transparency of secondary UI elements: close/add/open-app buttons, separator dot, hint text, play buttons in quick-select rows, and the timer when paused (default ~60%, range 10-100%)

## Quick Reference File Structure

| File | Purpose |
|------|---------|
| `settings.gradle` | Gradle project config, declares the `app` module and plugin repositories |
| `gradlew` / `gradlew.bat` | Gradle wrapper scripts: runs the correct Gradle version automatically |
| `gradle/wrapper/gradle-wrapper.properties` | Pins the Gradle version (currently 8.14.3) |
| `app/build.gradle` | Android build config: SDK versions, package name, build types |
| `app/proguard-rules.pro` | ProGuard rules for release builds (currently empty) |
| `app/src/main/AndroidManifest.xml` | Permissions + component declarations |
| `app/src/main/java/.../OverlayService.java` | Foreground service: floating pill overlay, drift-proof timer, drag, tap-to-pause, expand/collapse/focus model, mini mode, quick-select shortcuts with icon buttons, quick buttons, timeline bar, progressive pulse, breathing overlay (stroke-only border layer + bg darken/brighten), live-update settings, last chosen activity shown again (paused) on start. Runs only while the pill shows |
| `app/src/main/java/.../ClockService.java` | Foreground service for the immersive clock (WindowInsets detection, time + battery pill), separate from the overlay. `ClockService.sync()` starts or stops it to match the setting |
| `app/src/main/java/.../TimelineBarView.java` | Custom View: draws day timeline as proportional colored segments on a Canvas |
| `app/src/main/java/.../MainActivity.java` | History view (individual entries, inline rename, live activity row that shows REC while recording and PAUSED while paused), pie chart, color bar, day/week toggle, date nav, color picker, export/import (with shortcuts) |
| `app/src/main/java/.../ColorBarView.java` | Custom canvas-drawn horizontal stacked bar chart, groups activity time by color, sorted by hue then duration |
| `app/src/main/java/.../QuickStart.java` | One quick button (activity name, two letters, optional icon): its rules, and its JSON form in the settings file and in a backup |
| `app/src/main/java/.../QuickStartActivity.java` | The screen to add, change, sort and remove quick buttons |
| `app/src/main/java/.../QuickIcons.java` | The icons a quick button can show, by their Lucide name |
| `app/src/main/java/.../SettingsActivity.java` | The settings: the list and its pages. A new setting is a new row on its page, a new topic is a new page |
| `app/src/main/java/.../ColorPicker.java` | The color picker for activities and settings, a grid with a brightness row |
| `app/src/main/java/.../SettingsUi.java` | The look of the app in one place. Building blocks of the screens and pop-ups: the bar with a back arrow, cards, rows, buttons, switches, sliders, choices, dialogs |
| `app/src/main/res/drawable/` | Vector drawable icons (add, open, remove, close) used in overlay buttons, the `lucide_*` icons for quick buttons, the icons of the main screen and the settings, plus the app launcher icon (`ic_launcher.xml`, hand-editable paths) |
| `app/src/main/assets/lucide-license.txt` | License of the Lucide icons, ships inside the app |
| `app/src/main/java/.../DatabaseHelper.java` | SQLite storage + `getColorForName()` / `updateColorByName()` / `updateEntryNameAndColor()` / date range queries / export/import. All name matching is case/space-insensitive via `LOWER(TRIM())` |
| `app/src/main/java/.../ActivityEntry.java` | Data model + `normalizeName()` helper (trim, collapse spaces, lowercase) |
| `app/src/main/java/.../PieChartView.java` | Custom canvas-drawn pie chart |
| `app/src/main/java/.../StrokeTextView.java` | Custom TextView with TV subtitle-style text stroke/outline, auto-contrast via ITU BT.601 brightness (black stroke for light text, white for dark) |
| `app/src/main/java/.../StrokeEditText.java` | Custom EditText with same stroke/outline, uses Layout.draw() directly to bypass Editor's hardware-acceleration cache |
| `app/src/main/java/.../StrokeImageView.java` | Custom ImageView with same stroke outline, draws icon at 8 offset positions in contrasting color, then normally on top (same auto-contrast as StrokeTextView) |
| `app/src/main/java/.../ToggleOverlayActivity.java` | Invisible screen behind the "Start/stop overlay" shortcut: does what the Start/Stop overlay button does, then closes. Publishes the app shortcut in code and answers `ACTION_CREATE_SHORTCUT` for the older shortcut picker |
| `app/src/main/java/.../BootReceiver.java` | Auto-starts ClockService on boot when immersive clock is enabled |
| `app/src/main/java/.../OverlayPreferences.java` | SharedPreferences for overlay appearance (bg/text/border colors, border width, opacity, size + same-size-when-expanded toggle + size when expanded, overlay pulse toggle + breathing transparency/brightness/grayscale, task color bg mode + brightness, text stroke toggle + stroke width, UI elements opacity, quick-select activities, quick buttons, color change signal) + crash recovery checkpoint (separate `crash_recovery` file) + last chosen activity name (separate `overlay_state` file) |
| `.github/workflows/android.yml` | GitHub Actions workflow, builds APK on every push |

> **Note:** Java files live under `app/src/main/java/com/timetracker/overlay/`. The `...` above abbreviates that path.

## Project Structure

```
TrackyTime/
├── .github/workflows/
│   └── android.yml              ← CI: builds APK on push
├── gradle/wrapper/
│   ├── gradle-wrapper.jar       ← Wrapper bootstrap (auto-downloads Gradle)
│   └── gradle-wrapper.properties ← Pins Gradle version
├── gradlew                      ← Gradle wrapper script (Linux/Mac)
├── gradlew.bat                  ← Gradle wrapper script (Windows)
├── app/
│   ├── build.gradle             ← SDK versions, package name
│   ├── proguard-rules.pro       ← ProGuard rules (empty for now)
│   └── src/main/
│       ├── AndroidManifest.xml  ← Permissions & components
│       ├── assets/              ← License of the bundled icons
│       ├── java/com/timetracker/overlay/
│       │   ├── ActivityEntry.java
│       │   ├── BootReceiver.java
│       │   ├── ClockService.java
│       │   ├── ColorBarView.java
│       │   ├── ColorPicker.java
│       │   ├── DatabaseHelper.java
│       │   ├── MainActivity.java
│       │   ├── OverlayPreferences.java
│       │   ├── OverlayService.java
│       │   ├── PieChartView.java
│       │   ├── QuickIcons.java
│       │   ├── QuickStart.java
│       │   ├── QuickStartActivity.java
│       │   ├── SettingsActivity.java
│       │   ├── SettingsUi.java
│       │   ├── StrokeEditText.java
│       │   ├── StrokeImageView.java
│       │   ├── StrokeTextView.java
│       │   ├── TimelineBarView.java
│       │   └── ToggleOverlayActivity.java
│       └── res/
│           ├── layout/          ← XML layouts
│           └── values/          ← Strings, colors, styles
├── settings.gradle              ← Gradle project settings
└── README.md                    ← This file
```

## Building

The project uses **Gradle** with the Android Gradle Plugin. There are two ways to build:

### GitHub Actions (automatic)
Every push triggers a build. The APK is uploaded as a downloadable artifact on the Actions tab.

**⚠️ GitHub Secrets Required:**
For consistent signing (so updates install without uninstalling), you need to configure these secrets in your repo:

| Secret | Description |
|--------|-------------|
| `DEBUG_KEYSTORE_BASE64` | Base64-encoded debug.keystore file |
| `DEBUG_KEYSTORE_PASSWORD` | Keystore password (default: `android`) |
| `DEBUG_KEY_ALIAS` | Key alias (default: `androiddebugkey`) |
| `DEBUG_KEY_PASSWORD` | Key password (default: `android`) |

**APK naming:** The build automatically names the APK with a UTC timestamp:
`TrackyTime-debug-2026-02-12-143052.apk`

### Locally (manual)
You need JDK 17 and the Android SDK. The Gradle wrapper handles the rest, no separate Gradle install needed:
```bash
./gradlew assembleDebug
```
The APK will be at `app/build/outputs/apk/debug/TrackyTime-debug-<timestamp>.apk`.

**Signing note:** debug builds read the keystore path from the `DEBUG_KEYSTORE_PATH` environment variable, falling back to `app/debug.keystore` (which only exists inside CI, restored from the GitHub secret). For a local build, point the variable at any debug keystore, for example in PowerShell:
```powershell
$env:DEBUG_KEYSTORE_PATH = "$HOME\.android\debug.keystore"
```
Because the CI keystore exists only as a GitHub secret, local builds are signed with a **different key** than CI builds. Android refuses to install an APK over an app signed with a different key, so switching between local and CI builds on the same phone requires a one-time uninstall (use the app's Export first so no data is lost, then Import after reinstalling).

## Notes

- Requires Android 8.0+ (API 26) for overlay + foreground service
- No external dependencies, pure Android SDK. The icons come from [Lucide](https://lucide.dev) and are bundled as drawables
- Data persists in SQLite across app restarts
- Overlay runs as foreground service (won't be killed by OS)
- compileSdk: 34 (Android 14), needed for `specialUse` foreground service type
- targetSdk: 33 (Android 13)
- minSdk: 26 (Android 8.0)
- Package: `com.timetracker.overlay`
