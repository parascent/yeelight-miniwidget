# Code review brief — fixed build

Independent code review of `/home/shaffaaf/code/personal/android-light-widget` (new
project, no git: the whole tree is the scope). Do not edit files or initialize git.
Read `SPEC.md` first, then the Kotlin sources, layouts/resources, manifest, Gradle files,
`tools/yeelight_stub.py` and tests. Keep it efficient: read code, do not run the emulator.

Context: a fix pass added a persisted `configured` gate after acceptance found automatic
contact with the real bulb on fresh install; it also fixed a dead inline Test button and
redundant same-value sends. Claims: all automatic socket paths are blocked until the user
saves an address; only user-initiated Test may call out pre-Save; 26 JVM tests pass.
Treat claims as unverified.

## Priorities

1. Configuration-gate completeness: enumerate every path that can open a socket
   (`SyncEngine` entry points, widget provider update/refresh/pin, config and control
   activities, any direct `YeelightClient` use). Confirm no automatic path bypasses
   `configured=false`; confirm Test uses only typed fields; check prefs read/write races
   and the upgrade case (pre-fix installs stay unconfigured until Save).
2. `SyncEngine`: serialization/coalescing, callback completion on gated and normal paths,
   double-toggle fix, get_prop reconcile, error handling, main-thread safety, process
   death.
3. Widget/RemoteViews: supported views only, unique immutable PendingIntents, goAsync
   lifetime, exported receiver safety, widget info XML.
4. Protocol fidelity vs `/home/shaffaaf/Scripts/yeelight/yeelight.py`: 1.5 s settle,
   connect/read timeouts, line and id matching, get_prop parsing, prompt close, JSON.
5. Config/control activities: appWidgetId contract, validation, cancel path, slider
   send-on-release, inline Test, pin flow, lifecycle/leaks.
6. `StateMath`/`SyncPolicy` and test coverage gaps.

## Final answer

Verdict (approve / approve with fixes / reject); findings with severity
(blocker/major/minor/nit), file:line, why it matters, concrete fix; any claims you could
not verify. You may run `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew testDebugUnitTest`.
