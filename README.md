# Light Widget

An Android home-screen widget for one Yeelight bulb, controlled directly over
the LAN with Yeelight JSON-RPC. No account, no cloud, no bridge: the phone
talks TCP to the bulb's LAN-control port.

## Features

- **4×2 home-screen widget**: a floating dark card that mirrors the control
  screen — full-width power button, labelled Brightness and Colour temperature
  slider rows (steppers of 10 and 500 K), a thin amber progress bar, a compact
  status/error footer and a refresh button. Extra cell height shows wallpaper
  rather than stretching the card.
- **Control screen** (tap the card): power, fine brightness and temperature
  sliders, live values, status, refresh, connection settings and “Add widget”
  via the system pin-widget flow.
- **Direct LAN control**: `set_power`, `set_scene "ct"` and `get_prop` on port
  55443. Brightness/temperature changes use `set_scene "ct"`, which also turns
  the bulb on, matching the Noctalia mini-app behaviour.
- **One bulb, one config**: the bulb address is global and shared by all widget
  instances.
- **No accidental network contact**: a persisted `configured` flag, set only by
  an explicit Save, gates every automatic sync path. A fresh install shows
  “Not configured — open the app and set the bulb address” and cannot open a
  socket until an address is saved. `192.168.31.109` is only a form prefill.
- **Resilient state**: cached values paint immediately; a background
  `get_prop` reconciles. Offline errors (“Unreachable — tap refresh”,
  “No reply from bulb”) appear in the status line without crashes.
- **Serialized worker**: one command in flight process-wide; rapid stepper taps
  coalesce to the latest value per control instead of queueing connections
  (the bulb accepts only a few connections at once).

## Prerequisites

1. Yeelight bulb on the same network as the phone.
2. In the official Yeelight app enable **LAN Control** for that bulb
   (Settings → LAN Control). Without it the bulb closes/refuses port 55443.
3. Note the bulb's IP address (the app prefills `192.168.31.109`; change it in
   Connection settings or in the widget setup screen). Nothing is contacted
   until you press **Save** — the prefill alone is not a destination.

## Build and install

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Toolchain: Gradle 8.11.1, AGP 8.7.3, Kotlin 2.0.21, JDK 21, compile/target
SDK 35, min SDK 26. `local.properties` points at `/home/shaffaaf/Android/Sdk`.

Unit tests (JVM, no network):

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew testDebugUnitTest
```

They cover request JSON construction, reply parsing (fragmented/multi-line,
malformed lines, error replies, `get_prop` arrays), clamping/rounding/stepping
and optimistic power-toggle transitions.

## Using the app

1. Launch **Light Widget** from the app drawer.
2. Tap **Connection**, enter the bulb IP/host and port (default `55443`), tap
   **Test** to verify, then **Save**. Test issues a `get_prop` and reports the
   current power/brightness/colour temperature.
3. Tap **Add widget** and confirm the system dialog; the widget appears on the
   home screen. You can also place it from the launcher's widget picker, which
   opens the same connection setup (`android:configure`).
4. Widget taps:
   - **ON/OFF pill** toggles power.
   - **− / +** on the brightness row change by 10 points per tap.
   - **− / +** on the temperature row change by 500 K per tap.
   - **↻** re-queries the bulb with `get_prop`.
   - Tapping elsewhere on the card opens the control screen.

Sliders in the control screen send only when you lift your finger. The widget
shows the new value immediately (optimistic update), then the background worker
sends the command and reconciles with `get_prop` once the burst of changes is
done.

## Emulator + stub (development/acceptance)

The real bulb must never be used during development. A stateful Python stub is
included:

```bash
python3 tools/yeelight_stub.py            # 0.0.0.0:55443
python3 tools/yeelight_stub.py 55444      # port override
```

It prints every received command with a timestamp and client address, tracks
power/bright/ct, answers `get_prop` in requested order and replies
`{"id":N,"result":["ok"]}` to setters. It naturally tolerates the client's
1.5 s connect-settle because it waits for a command line.

From the Android emulator the host machine is `10.0.2.2`, so configure the app
with **host `10.0.2.2`, port `55443`** (Test connection should report
`Connected — …`). Headless emulator boot used during smoke testing:
```bash
/home/shaffaaf/Android/Sdk/emulator/emulator -avd Pixel_9_Pro_XL_API_35 \
  -no-window -no-audio -gpu swiftshader_indirect
```

**Safety gate check**: `adb shell pm clear dev.shaffaaf.lightwidget`, then
launch the app. The status must read “Not configured — open the app and set the
bulb address”, `last_sync` must stay unset/0 and the stub must receive zero
connections. Only the dialog's explicit **Test** sends `get_prop` to the
address typed in the form; nothing is contacted automatically until **Save**.

Screenshots from the smoke test live in `screenshots/`.

## How it works

- `data/LightPrefs` — SharedPreferences source of truth (`configured`, `host`,
  `port`, `power`, `bright`, `temp`, `last_error`, `last_sync`), shared by
  widgets and activities.
- `net/YeelightClient` — Java socket client: 5 s connect timeout, 1.5 s settle
  after connect (firmware requirement), UTF-8 JSON + `\r\n`, ~1 s read window,
  id-matched reply parsing, prompt close. Constants live in this file.
- `net/YeelightProtocol` + `net/MiniJson` — dependency-free request builder and
  tolerant reply parser (also used by the unit tests).
- `util/SyncPolicy` — pure, unit-tested policy: the `configured` network gate
  and the “clamped value unchanged → send nothing” rule.
- `sync/SyncEngine` — process-wide, single-threaded worker. Every automatic
  entry point first checks the `configured` gate; while false it performs no
  network I/O, publishes the not-configured status and finishes pending
  results. After Save it sends at most one command per changed control,
  repeats while taps keep arriving, then does one `get_prop` reconcile, updates
  all widgets and notifies the screen. Identical (clamped/rounded) slider or
  stepper values do not enqueue a command.
- `widget/LightWidgetProvider` + `widget/WidgetRenderer` — RemoteViews-only UI
  and explicit `PendingIntent` broadcasts (immutable, unique request codes/data
  URIs). Custom actions use `goAsync()`; the pending result finishes when the
  sync cycle completes. Root tap opens `MainActivity`.
- `ConfigActivity` — launcher-driven widget setup with the standard
  `appWidgetId` result contract, address validation and Test connection.
- `MainActivity` — control screen with Material 3 dark theme, fine sliders,
  connection editing and request-pin-widget.

## Known limitations

- **Coarse widget steppers, fine sliders**: the widget only offers −/+ steps
  (10 % / 500 K); exact values require the control screen.
- **LAN latency**: each command opens a TCP connection with a mandatory 1.5 s
  settle, so state changes land a couple of seconds after a tap. The optimistic
  display hides most of it; the number of physical connections is intentionally
  minimised.
- **State latency / smoothing**: `get_prop` may briefly report a pre-transition
  value while the bulb fades; a later refresh settles it.
- **Single bulb**: no multi-bulb list, scenes or colour presets (approved scope).
- **No cloud/remote access**: phone and bulb must share a network; no account
  fallback.
- **Cleartext LAN traffic**: `usesCleartextTraffic="true"` is required because
  the bulb speaks plain TCP JSON.
- **Reachable bulb required**: if the bulb is offline or LAN Control is off, the
  widget shows an error string and keeps the last known values.
