# Acceptance retest — fixed build

Independent verification per `ACCEPTANCE_BRIEF.md`. Build/revision: working tree as of
2026-12-13 ~07:20 local (not a git repo; no revision hash available).

Environment: AVD Pixel_9_Pro_XL_API_35 (emulator-5554, headless), stub
`tools/yeelight_stub.py` on 0.0.0.0:55443, app only ever pointed at 10.0.2.2:55443.

Status: COMPLETE — all 12 checks executed; verdict PASS for all (caveats noted below).

## 1. Clean build + unit tests

**PASS.** `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean assembleDebug
testDebugUnitTest --no-daemon` → `BUILD SUCCESSFUL in 15s`, 40 tasks executed
(log: `acceptance/retest-build.log`).

Unit test counts (from `app/build/test-results/testDebugUnitTest/*.xml`):

| suite | tests | failures | errors |
| --- | --- | --- | --- |
| ProtocolTest | 13 | 0 | 0 |
| StateMathTest | 8 | 0 | 0 |
| SyncPolicyTest | 5 | 0 | 0 |
| **total** | **26** | **0** | **0** |

APK: `app/build/outputs/apk/debug/app-debug.apk` (5.7 MB, 07:28).

## 2. Fresh-install safety gate

**PASS.** `adb install -r app-debug.apk`, `adb shell pm clear dev.shaffaaf.lightwidget`,
`adb logcat -c`, launch MainActivity, wait 8 s.

- UI status: `Not configured — open the app and set the bulb address`; power button
  `Set up the bulb connection first` enabled=false; both SeekBars enabled=false.
  Screenshot: `acceptance/retest-unconfigured.png`.
- Prefs: `run-as … cat shared_prefs/light_widget.xml` → *No such file or directory*
  (no state written; no last_sync).
- Zero socket attempts: stub log unchanged (`wc -l` 3 before and after launch — only the
  startup lines and the acceptance probe from 07:28:42); logcat contains
  `I SyncEngine: network blocked: not configured` (07:28:56.684) — the client refuses to
  connect while unconfigured.
- No `FATAL EXCEPTION` / `ANR in` for the package.

Note: the address line still prefills `192.168.31.109:55443` (allowed — prefill only;
status/controls show it is not a live target).

## 3. Explicit pre-Save Test + Save

**PASS.** Connection dialog opened; address replaced with `10.0.2.2` / `55443`.

- Inline **Test** (id `testButton`, bounds [178,1624][442,1768]) responded:
  `Connected — off, 60%, 3200 K` (screenshot `acceptance/retest-inline-test.png`).
  Stub log gained exactly one line: `[07:29:46] … {"id":1,"method":"get_prop",
  "params":["power","bright","ct"]}` (stub line count 3 → 4).
- **Save** → status `Synced · 07:30`; prefs show `configured=true`, `host=10.0.2.2`,
  `port=55443`, `power=off`, `bright=60`, `temp=3200`; one more get_prop at 07:30:01
  (post-Save reconcile). Screenshot `acceptance/retest-configured.png`.

## 4. Widget placement and appWidgetId contract

**PASS.** Real launcher picker flow (slow-swipe drag from Pixel Launcher's widget sheet).

- Cancel path: ConfigActivity launched with
  `act=android.appwidget.action.APPWIDGET_CONFIGURE … (has extras)`; tapping **Cancel**
  returned to the launcher and **no widget was added** (dumpsys still only id=4) —
  RESULT_CANCELED contract holds.
- Save path: re-placed from the picker; ConfigActivity prefilled `10.0.2.2:55443`
  (screenshot `acceptance/retest-config-activity.png`); tapping **Save** returned
  RESULT_OK and the launcher bound a second instance — `dumpsys appwidget` now lists
  `id=4` and `id=6`, both hosted by nexuslauncher. Widget appears on the home screen
  (`acceptance/retest-home-two-widgets.png`), rendering the global config state.

## 5. Widget power on/off

**PASS.** Widget id=4 power pill; stub log line counts bracket each tap.

- Tap 1: exactly one `[17:47:05] {"id":4,"method":"set_power","params":["on","smooth",200]}`
  plus one reconcile get_prop; UI (both instances) → `ON`.
  Screenshot `acceptance/retest-widget-on.png`.
- Tap 2: exactly one `[17:47:23] {"id":6,"method":"set_power","params":["off","smooth",200]}`
  plus one get_prop; UI (both instances) → `OFF`.
  Screenshot `acceptance/retest-widget-off.png`.
- No double-toggle: one set_power per tap, targets match the observed state.

## 6. Brightness +/−

**PASS.** Single taps from 60 %:

| tap | UI | stub command |
| --- | --- | --- |
| + | 70% | `[17:47:44] {"id":9,…,"set_scene",["ct",3200,70]}` |
| + | 80% | `[17:47:50] {"id":11,…,"set_scene",["ct",3200,80]}` |
| + | 90% | `[17:47:58] {"id":13,…,"set_scene",["ct",3200,90]}` |
| + | 100% | `[17:48:05] {"id":15,…,"set_scene",["ct",3200,100]}` |

- Boundary no-op: tap **+ at 100 %** → **zero new stub lines** (count 19 → 19 over 10 s),
  UI stays 100 %. (The pre-fix build sent a redundant set_scene here; fixed.)
- Low clamp: burst of BRIGHT_DOWN actions drove 100 → 1 (final
  `[17:51:35] {"id":51,…,"set_scene",["ct",3200,1]}`), UI 1 %.
- Tap **− at 1 %** → **zero new stub lines** (count 59 → 59 over 10 s), UI stays 1 %.
- Payloads carry temp+brightness; each step is 10 points; clamp 1..100 holds.

## 7. Temperature +/−

**PASS.** Single widget taps (brightness was 39 %, power on):

- 500 K steps: 6300 → 5800 `[17:54:46] {"id":63,…,"set_scene",["ct",5800,39]}`;
  5800 → 6300 `[17:54:54] {"id":65,…,"set_scene",["ct",6300,39]}`; UI updates each time.
- High clamp: 6300 + 500 → 6500 `[17:55:07] {"id":67,…,"set_scene",["ct",6500,39]}`.
  Tap **+ at 6500** → **zero new stub lines** (count 71 → 71 over 10 s), UI stays 6500 K.
- Low clamp: slider set 1800 (one set_scene ct 1800 39); tap **−** → 1700
  `[17:56:11] {"id":72,…,"set_scene",["ct",1700,39]}`. Tap **− at 1700** → **zero new stub
  lines** (count 76 → 76 over 10 s), UI stays 1700 K.
- All observed values are multiples of 100; payloads carry temp+brightness.

## 8. Control screen sliders + refresh

**PASS.** MainActivity, brightness 1 %, bulb off, temp 3200 K.

- Brightness slider release (1 % → 39 %): exactly one `set_scene ["ct",3200,39]`
  (`[17:54:02] {"id":59,…}`) plus one `set_power ["on",…]` (id 58 — bulb was off and a scene
  change turns it on; the spec's "set_power if desired power differs" rule) and one get_prop.
  No per-pixel sends: 300 ms drag produced no intermediate commands.
- Temperature slider release (3200 → 6300 K): exactly one `set_scene ["ct",6300,39]`
  (`[17:54:25] {"id":61,…}`) + one get_prop. Tap-jump 6500 → 1800 K: exactly one
  `set_scene ["ct",1800,39]` (id 70). UI values match the release position.
- Refresh reflects an externally changed stub state: host-side
  `{"id":900,"method":"set_scene","params":["ct",5000,33]}` (stub → on/33/5000), then
  **Refresh** → exactly one get_prop (id 75, line count +1) → UI `On`, `33%`, `5000 K`.
  Screenshot `acceptance/retest-control-screen.png`.

## 9. Offline behaviour

**PASS.** Stub killed (PID 965591); tapped **Refresh**:

- Status: `Unreachable — tap refresh`; cached values retained (`On`, `33%`, `5000 K`);
  no FATAL/ANR. Screenshot `acceptance/retest-offline.png`.
- Stub restarted (initial state off/60/3200); tapped **Refresh** → exactly one get_prop
  (`[17:57:23] {"id":77,…}`) → UI `Off`, `60%`, `3200 K`, `Synced · 17:57`.
  Screenshot `acceptance/retest-recovered.png`.

## 10. Rapid taps coalescing

**PASS (with an automation caveat).** Physical widget taps are serialized by the
launcher/broadcast queue (one tap per ~4 s cycle), so they cannot overlap a command window;
the direct MainActivity click path was used for a real burst.

- Burst A: 4 rapid taps on the power button (single-shell loop, ~1 s spacing; 3 registered):
  stub shows **two** `set_power ["off","smooth",200]` (17:52:24, 17:52:26) + one get_prop
  (17:52:28) — fewer commands than taps, final UI/prefs `Off` = last tap.
- Burst B: 6 rapid taps from Off (5 registered): **two** `set_power ["on","smooth",200]`
  (17:57:48, 17:57:50) + one get_prop — fewer commands than taps, final `On` = last tap.
- Broadcast burst (10 parallel BRIGHT_DOWN) was serialized by the system broadcast queue
  (one command per broadcast) — not a coalescing failure, but noted: widget PendingIntent
  actions are delivered one per cycle.

## 11. Two widget instances

**PASS.** Two instances bound (`id=4`, `id=6`). Both rendered the same global state after
every action: both `ON` after the power-on tap, both `OFF` after power-off, both 1 % after
the brightness burst, and both `ON`/`60%`/`3200 K` at the end
(`acceptance/retest-home-two-widgets.png`, `acceptance/retest-home-final.png`; uiautomator
dumps show two identical sets of widget nodes).

## 12. Crash scan

**PASS.** `adb logcat -d | grep -E "FATAL EXCEPTION|ANR in|Sync failed"` → no matches for
`dev.shaffaaf.lightwidget` after all checks (install, config, placement, steppers, sliders,
offline, bursts).

---

## Summary

| # | Check | Verdict |
| --- | --- | --- |
| 1 | Clean build + unit tests (26) | PASS |
| 2 | Fresh-install safety gate | PASS |
| 3 | Pre-Save inline Test + Save | PASS |
| 4 | Placement + appWidgetId contract | PASS |
| 5 | Widget power on/off | PASS |
| 6 | Brightness +/− (steps, clamps, no-op at 100) | PASS |
| 7 | Temperature +/− (steps, clamps, no-op at boundaries) | PASS |
| 8 | Sliders single-send + refresh | PASS |
| 9 | Offline error + recovery | PASS |
| 10 | Rapid-tap coalescing | PASS (caveat noted) |
| 11 | Two instances share config | PASS |
| 12 | Crash scan | PASS |

## Issues and observations

1. **Resolved (safety):** the pre-fix build auto-queried the default prefill
   `192.168.31.109` on a fresh launch (observed earlier: last_sync set with no stub traffic).
   The fixed build blocks the network until configured — verified in check 2.
2. **Resolved (UI):** the pre-fix build's inline Test button did not respond; the fixed
   inline Test works (check 3).
3. **Low (observation):** a brightness slider release while the bulb is off sends
   `set_power on` *and* `set_scene` (two commands). The spec's "set_power if desired power
   differs" permits it, and `set_scene` would turn the bulb on anyway. No per-pixel sends.
4. **Low (observation):** rapid power taps can emit the same set_power target twice
   (2 sends for 3–5 taps). Within the spec's "at most one extra send per changed control".
5. **Environment:** widget PendingIntent actions are delivered one per sync cycle (~4 s) by
   the broadcast queue, so physical rapid taps on the widget cannot overlap a command;
   coalescing was verified on MainActivity's direct click path.
6. **Environment:** stub log timestamps are host local time and show a ~10 h clock
   discontinuity (07:38:52 → 17:47:05); line order is unaffected. Emulator UI clock stayed
   ~07:xx.

## Environment notes

- AVD Pixel_9_Pro_XL_API_35, emulator-5554, headless; `/data` 3.9 GB free (no ENOSPC).
- Stub `tools/yeelight_stub.py` on 0.0.0.0:55443, log `acceptance/retest-stub.log`;
  only `10.0.2.2:55443` was ever configured in the app.
- APK `app/build/outputs/apk/debug/app-debug.apk` (07:28); 26 unit tests.
- Screenshots: `retest-unconfigured.png`, `retest-inline-test.png`,
  `retest-configured.png`, `retest-config-activity.png`, `retest-home-two-widgets.png`,
  `retest-widget-on.png`, `retest-widget-off.png`, `retest-control-screen.png`,
  `retest-offline.png`, `retest-recovered.png`, `retest-home-final.png`.
