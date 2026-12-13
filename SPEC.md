# Light Widget — Implementation Spec

Android home-screen widget that controls one Yeelight bulb over the LAN (no cloud).
Approved scope: power on/off, brightness −/+ steppers, colour-temperature −/+ steppers,
plus a control screen with fine sliders. Essentials only: no colour presets, no scenes,
no multi-bulb support.

## Reference (read-only — do not modify)

- `/home/shaffaaf/code/personal/noctalia-mini-apps/mini-apps/apps/yeelight.luau` — behaviour:
  brightness 1–100 (default 60), temp 1700–6500 K (default 3200, rounded to 100), one command
  in flight, brightness/temp changes use `set_scene "ct"` (also turns the bulb on).
- `/home/shaffaaf/Scripts/yeelight/yeelight.py` — protocol details below.
- Real bulb IP (config prefill only): `192.168.31.109`.

## Project and toolchain

- Root: `/home/shaffaaf/code/personal/android-light-widget` (contains only this SPEC.md).
- applicationId/namespace `dev.shaffaaf.lightwidget`, label "Light Widget".
- Kotlin, classic XML Views/RemoteViews. No Compose, no Glance.
- minSdk 26, compileSdk 35, targetSdk 35.
- JDK 21: `/usr/lib/jvm/java-21-openjdk` (set `JAVA_HOME`).
- Android SDK `/home/shaffaaf/Android/Sdk` (platform 35, build-tools 35.0.0);
  `local.properties` must contain `sdk.dir=/home/shaffaaf/Android/Sdk`.
- Gradle 8.11.1 wrapper; generate it with the cached distribution
  `/home/shaffaaf/.gradle/wrapper/dists/gradle-8.11.1-bin/bpt9gzteqjrbo1mjrsomdt32c/gradle-8.11.1/bin/gradle wrapper --gradle-version 8.11.1`.
- AGP 8.7.3, Kotlin 2.0.21. Dependencies: `androidx.core:core-ktx:1.13.1`,
  `androidx.appcompat:appcompat:1.7.0`, `com.google.android.material:material:1.12.0`,
  `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1`, `junit:junit:4.13.2`.

## Yeelight protocol (TCP port 55443)

Per command: open `java.net.Socket` (connect timeout 5 s), **sleep 1500 ms after connect**
(firmware requirement), send one UTF-8 JSON line terminated by `\r\n`, read reply lines for
up to 1 s, parse the JSON object whose `id` matches, then close promptly (bulb has ~4 slots).
Tolerate connection refused, timeout, and no reply; never crash.

Requests (id may be a per-command increment; `smooth` transition 200 ms):

```
{"id":1,"method":"set_power","params":["on","smooth",200]}
{"id":2,"method":"set_power","params":["off","smooth",200]}
{"id":3,"method":"set_scene","params":["ct",3200,60]}      // temp + brightness, turns on
{"id":4,"method":"get_prop","params":["power","bright","ct"]}
```

Replies: `{"id":3,"result":["ok"]}`; for `get_prop` the result is e.g.
`["on","60","3200"]` (all strings). Treat power values `on`/`off`; parse `bright`/`ct`
as ints. Keep protocol constants in one place (e.g. `YeelightClient.kt`).

## Architecture

Suggested package layout under `app/src/main/java/dev/shaffaaf/lightwidget/`:

- `MainActivity.kt` — control screen.
- `ConfigActivity.kt` — widget configuration (launched on placement).
- `widget/LightWidgetProvider.kt` — AppWidgetProvider + action dispatch.
- `data/LightPrefs.kt` — SharedPreferences state (source of truth).
- `net/YeelightClient.kt` — socket client, request building, reply parsing.
- `sync/SyncEngine.kt` — serialized command worker.
- `util/StateMath.kt` — clamp/round/step helpers.

State in SharedPreferences (global, shared by widgets and activity):

| key | default | meaning |
| --- | --- | --- |
| `host` | `192.168.31.109` | bulb address |
| `port` | `55443` | bulb port |
| `power` | `unknown` | `unknown` / `on` / `off` |
| `bright` | `60` | 1–100 |
| `temp` | `3200` | 1700–6500, multiple of 100 |
| `last_error` | empty | short human-readable reason |
| `last_sync` | `0` | epoch millis of last successful get_prop |

Brightness steps ±10 (clamp 1–100). Temperature steps ±500 K (clamp 1700–6500, round to
nearest 100). Tests must cover both.

## Sync engine (critical)

- One process-wide engine; at most one TCP command in flight; serialize everything,
  including refresh (`get_prop`).
- Taps update prefs + widgets optimistically, then call `SyncEngine.requestSync(callback)`.
- If a sync cycle is running, set a `dirty` flag and attach the callback; do not queue a
  command per tap. At most one extra send per changed control: the cycle reads the latest
  desired values from prefs, sends one command (`set_power` if desired power differs from
  last sent power; otherwise `set_scene ["ct", temp, bright]` when brightness/temp changed),
  repeats while dirty, then performs one `get_prop` reconcile, updates prefs and widgets,
  and finishes all attached callbacks. Rapid taps must not create a multi-second backlog.
- Power desired state is toggled from the currently known state (if `unknown`, query
  `get_prop` first, then toggle; default to `on` if the query fails).
- Widget broadcasts use `goAsync()`; finish the pending result when the cycle that
  includes that tap completes. Never block the main thread. `SyncEngine` work runs on
  `Dispatchers.IO`.
- After commands, update all widget instances and notify the activity (a simple
  singleton listener or `LocalBroadcastManager`-free callback set is fine).
- Error strings: e.g. `Unreachable — tap refresh`, `No reply from bulb`; show them in the
  widget status line and control screen. Keep last values visible.

## Widget

- Provider `LightWidgetProvider`, ~4x2 (`minWidth 250dp`, `minHeight 110dp`,
  `targetCellWidth 4`, `targetCellHeight 2` on API 31+, `resizeMode horizontal|vertical`,
  `updatePeriodMillis 0`, `widgetCategory home_screen`, `initialLayout`, `configure`
  activity, `previewLayout` on API 31+).
- Use only RemoteViews-safe views: LinearLayout, FrameLayout, TextView, ImageButton,
  ProgressBar, ImageView. Dark rounded card (shape drawable), no custom views.
- Visual direction (mirrors the control-screen card): a transparent root `FrameLayout` fills
  the cell and holds one dark rounded card — 22dp corners, 14dp horizontal margins, 16dp
  padding, `wrap_content` height with `layout_gravity="center_vertical"` — so spare cell
  height shows wallpaper instead of a stretched empty card. No in-card title.
- Power: full-width 48dp rounded button with centered 15sp semibold text.
  ON = amber background + dark text, "On — tap to turn off"; OFF = card-colored background +
  primary text, "Off — tap to turn on". Unconfigured = neutral "Not configured — open app"
  button that opens `MainActivity`; steppers/refresh are dimmed and all commands stay gated.
- Controls: labelled slider rows. "Brightness" (11sp muted) + "60%" (12sp primary) above
  `[−] [4dp progress bar flexing] [+]`; "Colour temperature" + "3200 K" above a normalized
  1700–6500 K progress bar (progress = `(temp − 1700) / 100`, max 48). Steppers are 30dp
  circles; `@drawable/widget_progress` draws the #3A3A3C rounded track and amber fill.
- Footer: `Synced · HH:mm` (10sp muted) left, small 28dp circular refresh "↻" right. Errors
  replace the sync line in red (amber while unconfigured). Every click target has a content
  description. Render cached values immediately; reconcile via `get_prop`.
- Actions: explicit broadcasts to the provider with unique actions and immutable
  `PendingIntent`s (`FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE`, unique request codes).
  Tapping the card body (not a button) opens `MainActivity` via an activity PendingIntent;
  while unconfigured the power button uses that same activity intent.
- Handle `ACTION_APPWIDGET_UPDATE` by rendering cache; if power state is `unknown`,
  trigger a refresh. Implement `onReceive` dispatch with `goAsync()` for custom actions.

## Config activity (`android:configure`)

- Launched by the launcher when a widget is placed; must be `android:exported="true"`.
- Fields: IP/host and port, validated (port 1–65535; host non-empty, IPv4 or hostname).
  Prefill `192.168.31.109` / `55443` on first run.
- "Test connection" performs `get_prop` and reports success (show bulb state) or failure.
- Save → persist, update widgets, `setResult(RESULT_OK, intent with EXTRA_APPWIDGET_ID)`,
  finish. Cancel/back → `RESULT_CANCELED` (widget not added). Standard contract: read
  `AppWidgetManager.EXTRA_APPWIDGET_ID` from the intent; result intent must include it.
- Global config: all widget instances share it; document this.

## Control screen (`MainActivity`)

- Power toggle, brightness SeekBar (1–100), temperature SeekBar (1700–6500, step 100),
  live value labels, status/error, Refresh button.
- Sliders send only on release (`onStopTrackingTouch`), updating prefs + widgets first.
- Also offer bulb address editing (IP/port + Test + Save) and an "Add widget" button using
  `AppWidgetManager.requestPinAppWidget` (check `isRequestPinAppWidgetSupported`; toast if
  unsupported). Refresh on `onResume` and after actions.
- Material 3 dark-friendly theme; no crash when the bulb is offline.

## Test stub `tools/yeelight_stub.py`

- Python 3 (3.14 available), `socketserver.ThreadingTCPServer`, bind `0.0.0.0:55443`
  (port override via `argv[1]`), `allow_reuse_address`.
- Read lines, parse JSON, print each command to stdout with timestamp and client.
- Maintain power/bright/ct under a lock. `set_power` updates power; `set_scene ct` sets
  ct+bright and power=on; `set_bright`/`set_ct_abx` update fields. Reply
  `{"id":<id>,"result":["ok"]}\r\n`; `get_prop` returns values in requested order;
  unknown method → JSON error object. Flush output.
- Must tolerate the client's 1.5 s settle and multiple sequential connections.

## Unit tests (JVM, no network)

- Request JSON construction for power on/off and `set_scene` ct.
- Reply-line parsing: single line, fragmented buffer, multi-line with non-matching ids,
  malformed lines, get_prop array.
- `StateMath`: brightness clamp/step, temp clamp/step/round.
- Desired-state transition logic (power toggle, optimistic updates).

## Build and developer smoke test

1. `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean assembleDebug testDebugUnitTest`
   must pass; note the APK path.
2. Boot emulator headless:
   `/home/shaffaaf/Android/Sdk/emulator/emulator -avd Pixel_9_Pro_XL_API_35 -no-window -no-audio -gpu swiftshader_indirect`
   Wait for `adb shell getprop sys.boot_completed` = 1.
3. Start `python3 tools/yeelight_stub.py`; install the APK; launch `MainActivity`;
   configure `10.0.2.2:55443`; Test connection must succeed.
4. Pin/add the widget to the home screen (via the "Add widget" button and the system
   dialog; use `adb shell uiautomator dump` to locate buttons if needed). Capture at least
   one home-screen screenshot with `adb exec-out screencap -p > widget.png`.
5. Check `adb logcat` for crashes. Do not fabricate results.

## Safety

- Never send commands to the real bulb during development or tests; only the stub.
  `192.168.31.109` is a UI prefill, not a test target.
- Do not modify the reference repo; do not initialize git or commit.

## Configuration gate (post-acceptance hardening)

`LightPrefs` persists a `configured` boolean (default **false**) that is set to true
only by an explicit Save from `ConfigActivity` or the control screen's connection
dialog. Every automatic `SyncEngine` entry point (`refresh`, `setBrightness`,
`setTemperature`, `togglePower`, `onConnectionChanged`) checks this gate before any
socket work: while unconfigured it performs no network I/O, does not optimistically
change power/brightness/temperature, publishes the cached state so widgets show
`Not configured — open the app and set the bulb address` (ahead of any stored error),
and completes pending callbacks immediately. The dialog's explicit **Test connection**
is the sole intentional pre-Save socket path and uses the address typed by the user.
`192.168.31.109` remains only a form prefill.

No-op changes are skipped: if the clamped brightness or rounded colour temperature
equals the cached value, `setBrightness`/`setTemperature` enqueue nothing (the
callback still completes). The decision lives in the pure, unit-tested
`util/SyncPolicy`.

Fresh-install verification: `adb shell pm clear dev.shaffaaf.lightwidget`, launch
`MainActivity`, confirm the not-configured status, `last_sync` = 0 / absent, zero stub
connections and no FATAL/ANR; then Save `10.0.2.2:55443` and confirm test connection,
refresh and widget control work normally.

## Final report checklist

File tree; exact commands and outcomes; APK path; screenshot path(s); stub log excerpt;
known gaps/next steps. If anything fails, state where it stopped instead of failing silently.
