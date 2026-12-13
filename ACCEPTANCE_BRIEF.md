# Acceptance retest brief — fixed build

Independent acceptance for `/home/shaffaaf/code/personal/android-light-widget`.
Do not modify source. Reproduce everything; do not trust prior reports or screenshots.
Read `SPEC.md` only if a requirement is unclear — do not review source code.

## Safety (hard rule)

Never contact the real bulb `192.168.31.109`. The config form prefills it: always replace
the address with `10.0.2.2` and port `55443` before tapping Test or Save. Only the local
stub may be contacted.

## Environment

- Emulator `emulator-5554` is booted (AVD Pixel_9_Pro_XL_API_35). Check `adb devices`.
- Stub may be running on `0.0.0.0:55443`. Kill it and restart cleanly from the project
  root: `python3 tools/yeelight_stub.py > acceptance/retest-stub.log 2>&1 &`
  (do not use a moved old log; restart for a clean file).
- AVD data space: check `adb shell df /data`; free space or wipe the AVD if install fails
  with ENOSPC, and document it.
- Each protocol command costs ~2–3 s (client settles 1.5 s). Allow time between taps.

## Checks (write evidence as you go)

Write results incrementally to `acceptance/RETEST_REPORT.md` (one section per check).
Capture screenshots as `acceptance/retest-<name>.png`.

1. Clean build + unit tests:
   `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean assembleDebug testDebugUnitTest --no-daemon`
   → success; report test counts (expect 26).
2. Fresh-install gate: install the APK; `adb shell pm clear dev.shaffaaf.lightwidget`;
   launch MainActivity. Expect status "Not configured — open the app and set the bulb
   address", controls disabled. Prove zero socket attempts: stub log unchanged after the
   launch, no socket/log entries in logcat (look for "network blocked: not configured"),
   prefs file absent or last_sync=0 (`adb shell run-as dev.shaffaaf.lightwidget cat
   shared_prefs/light_widget.xml`), no FATAL/ANR. Screenshot.
3. Explicit pre-Save Test: open Connection, replace address with 10.0.2.2 / 55443, tap the
   inline Test → "Connected — …" and exactly one get_prop in the fresh stub log. Then Save
   → status synced and `configured=true` in prefs. Screenshot.
4. Widget placement: use the app's "Add widget" pin flow (and/or launcher picker) and the
   configure activity; confirm the appWidgetId contract works and the widget appears.
   Screenshot of the home screen.
5. Power on/off from the widget: stub logs the correct set_power target (no double toggle);
   widget reconciles to the observed state.
6. Brightness ±: 10-point steps, clamp 1–100; expected set_scene ct payloads; UI updates.
   Tap + at 100 % → zero new stub lines.
7. Temperature ±: 500 K steps, clamp 1700–6500, multiples of 100; expected commands; tapping
   at a boundary → no new command.
8. Control screen: sliders send exactly one set_scene on release (no per-pixel sends);
   Refresh performs get_prop and reflects an externally changed stub state.
9. Offline: stop the stub, trigger an action → readable error, cached values retained, no
   crash; restart stub + refresh recovers. Screenshot of the offline state.
10. Rapid taps within one in-flight command (~2.5 s): taps coalesce; stub shows fewer
    commands than taps; final state matches the last tap.
11. Two widget instances share the global config and both update (if feasible).
12. Crash scan: `adb logcat -d` has no FATAL EXCEPTION or ANR for
    dev.shaffaaf.lightwidget.

## Final answer

Pass/fail table for all 12 checks with concrete evidence (commands, stub lines with
timestamps, screenshot paths). List new issues with severity and reproduction steps, and
environment notes. Mark anything unfinished as NOT VERIFIED. Do not fix code.
