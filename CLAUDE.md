# Turtle Wrangler — developer guide

Android app (Kotlin + Jetpack Compose, MVVM) that is the BLE central for
Hope Turtles running turtleOS. The firmware lives next door at
`../turtleOS` (also checked out on this machine).

## Source of truth

- **Wire format:** GATT contract v1, `../turtleOS/docs/wrangler/README.md`.
  Change the contract there first, then both sides. Never invent a field,
  opcode or result code in the app.
- **Plan / phases:** `../turtleOS/docs/wrangler/02_android_app.md`.
- **Firmware reference** for exact byte layouts:
  `../turtleOS/device/src/net/ble_telemetry.py` (characteristics) and
  `ble_commands.py` (commands). `TurtleCodec` mirrors them byte for byte.
- **Visual identity:** the palette in `ui/theme/Theme.kt` comes from
  hopeturtles.org. Green is the base (the landing green for top-level
  chrome); pink and fuchsia are the app's accent colours, used freely.
  Fuchsia marks priority items (live bullets, sparklines, confirm
  buttons); red (`Wrangler.Danger`) is only for the danger zone.
- **Dark mode:** `Wrangler.X` follows the theme (`LightPalette` /
  `DarkPalette`, the site's `[data-theme="dark"]` neutrals, with
  `#006900` as the main green for the splash, top bar and Settings).
  Never hard-code a light colour for themed UI; read `Wrangler.X` (in a
  Canvas, read `LocalWranglerPalette.current` before it). The map
  and anything on a fixed white background use `Brand.X`, which doesn't
  change. The Settings sun/moon switch sets the app's night mode via
  `UiModeManager`, and the manifest handles `uiMode` without a restart.

## Layout

```
app/src/main/java/org/hopeturtles/wrangler/
├── MainActivity.kt        permission + Bluetooth-on gates, screen switching
├── WranglerViewModel.kt   scan, connect, pair, commands; the only UI-facing API
├── LinkService.kt         foreground service while linked (screen-off link + reconnect)
├── ble/
│   ├── TurtleUuids.kt     contract UUIDs (base 26d0XXXX-5890-45f2-b0be-090d35436a95)
│   ├── TurtleCodec.kt     decoders → data classes; sentinels → null
│   ├── TurtleScanner.kt   scan filtered on the Turtle service UUID
│   ├── GattQueue.kt       ONE outstanding GATT op at a time (Android rule)
│   ├── TurtleConnection.kt  GATT link: MTU → discover → contract check → read → subscribe
│   ├── CommandClient.kt   opcode/seq framing, IN_PROGRESS, timeouts, result messages
│   └── Payloads.kt        command payload encoders + OK-result payload decoders
├── data/LastSeenStore.kt  per-turtle "last seen" cache (never shown as live)
├── data/StampLogStore.kt  per-turtle GPS stamp log (GPS tab), Stamped → Sent
├── data/JourneyStore.kt   per-turtle journey log: what the phone saw + the turtle's own
│                          records (JOURNEY_LIST/TRACK, turtleOS 2.6.0), merged by journey_id
├── shore/                 hopeturtles.org shore data (app plan Phase 8, API in 03_v2_plan.md Phase D):
│                          BuwanaLogin (AppAuth), ShoreApi (app API v2), AccountStore (Keystore-sealed token)
└── ui/                    Compose screens + theme
app/src/test/              JVM unit tests (decoders vs real Applemore bytes)
docs/bluetooth_strategy.md staying linked: beacon, reconnect, timeouts, power-test results
```

## Rules

- **Screens never touch `BluetoothGatt`.** They read `TurtleConnection.state`
  / `.telemetry` and act through `WranglerViewModel`.
- **Every GATT operation goes through `GattQueue`.** A second op before
  the previous callback fails silently on Android.
- **minSdk 31 < API 33:** implement both the byte-array GATT callbacks and
  write calls (33+) and the deprecated ones; ignore the deprecated
  callbacks on 33+ to avoid double delivery (see `TurtleConnection`).
- **Battery current sign:** `current_mA` (Power `0113`) is the INA219's
  raw reading, **negative = charging**, as on the turtle's OLED and in
  the telemetry JSON (`ina_current_ma`). `Power.currentMa` keeps that raw
  sign; convert only where it's shown (`Format.charge()` for the word,
  the battery graph plots −mA so charging is up).
- **Sentinels are "no data":** decoders return null, and the UI shows "—".
  Accept values longer than the contract says (ignore the tail), reject
  shorter ones.
- **Reconnect never gives up on its own.** After an unexpected drop the
  quick tries (1–16 s) hand over to `LinkState.Waiting`, Android's
  background connect, which waits for the turtle's beacon
  (`ble_beacon_ms`, turtleOS 2.6.4) with no timeout. Only the user's
  Stop / Disconnect, or a command that ends the link on purpose
  (`expectEnd`), ends it. `LinkService` keeps the app in the foreground
  from connect to disconnect. Numbers and reasons:
  `docs/bluetooth_strategy.md`.
- **Every command shows its outcome.** `ResultCode.message` is the one
  place error wording lives. On `NOT_BONDED`, start pairing **once**
  (`WranglerViewModel.sendBonded`): explain that the code is on the
  turtle's screen, wait for the bond, then send the command once more.
  Never call `createBond()` while a pairing is in progress (it restarts
  Android's dialog); commands sent meanwhile wait for it. turtleOS 2.7
  shows the code over any screen for a phone that connected in the
  wrangle window; a beacon link needs the turtle's Bluetooth screen.
- **Sail calibration is the turtle's** (`SAIL_CALIBRATE`, turtleOS 2.7.3):
  `ui/CalibrationCard.kt` shows the step in `Sail.calState` rather than
  keeping its own, and anything else that moves the sail is disabled while
  `Sail.calibrating`.
- **"Here" means the turtle's position**, never the phone's
  (`DEST_SET_HERE`, journeys). Say so in the UI.
- **Ask before changing where the turtle goes.** Destination and journey
  commands go through `ConfirmDialog`; `vm.busy` disables buttons while a
  command is in flight (the firmware runs one at a time).
- **The only internet use** is the map (OpenFreeMap tiles, no key) and
  shore data: the Buwana login and hopeturtles.org's app API
  (`shore/Server.kt`). Never use the phone's location; the BLE permission
  text promises that.
- **Shore data is never live.** It's read-only, and every shore screen
  says "via hopeturtles.org" with the report's time. Commands stay
  Bluetooth-only. `ShoreError.text` is the one place its error wording
  lives; a 401 logs the user out.
- **Journeys merge by `journey_id`.** Facts the turtle stamps (departure,
  end time, arrival, destination) beat the phone's guesses
  (`JourneyRecord.withTurtle`); a route is the time-ordered union of the
  turtle's points and the phone's (`withTurtlePoints`). The sync
  (`WranglerViewModel.syncJourneys`) is quiet: no notice, no busy state.
  Turtles before 2.6.0 (no `0119`) keep the phone-only log. The turtle
  runs commands inside its button loop, so a slow command freezes its
  screens: a sync timeout stops syncing for that connection, and a
  track is fetched only for journeys that don't have one yet.
- **Public repo:** no keystores, `local.properties`, API keys or turtle
  credentials in git (see `.gitignore`).

## Build & test

```bash
export JAVA_HOME=/snap/android-studio/current/jbr
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -s TurtleConnection
```

Versions are in `gradle/libs.versions.toml`. AGP must not be newer than
what the installed Android Studio knows (2026.2 knows 9.4.x). AGP 9
compiles Kotlin itself, so there's no `org.jetbrains.kotlin.android`
plugin, only the Compose compiler plugin.

When the firmware side is unavailable, `../turtleOS/tests/ble_decode.py`
decodes hex copied from nRF Connect, and `ble_fuzz_host.py` exercises the
firmware's command channel on the host.
