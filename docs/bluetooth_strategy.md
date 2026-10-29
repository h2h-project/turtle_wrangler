# Bluetooth strategy: staying linked to a turtle

How Wrangler and a turtle keep their Bluetooth link, and how they get it
back without anyone at the hull. The wire contract is
`../turtleOS/docs/wrangler/README.md` ("Wrangle window" and
BLE_POWER_TEST); this page collects the numbers in one place and holds
the power measurements.

## The problem (before turtleOS 2.6.4)

The turtle advertised only during its **wrangle window**: 10 minutes
after boot, after waking, or after someone opened its Bluetooth screen.
The window ran down while the phone was connected, so a link that
dropped after those 10 minutes had nothing to come back to. The app
tried five times over about 30 s and then gave up. The only way back
was the turtle's button, which at sea means a swim.

## How it works now

1. **Finding the turtle.** During the window the turtle advertises every
   0.5 s to any phone. That's when a new phone pairs (only on the
   Bluetooth screen, with the code it shows).
2. **The beacon.** When the window closes, the turtle keeps advertising
   the same packet every `ble_beacon_ms`, but only for phones it already
   has a bond with. A link made through the beacon that isn't encrypted
   and bonded within 15 s is dropped. With no bonds stored there's no
   beacon, since nobody could keep the link.
3. **While linked,** `LinkService` (a foreground service with a "Linked
   to …" notification) keeps Android from throttling the link with the
   screen off. Closing the window never drops a link.
4. **After a drop,** the turtle starts advertising again at once, at
   whichever rate applies. The app tries again after 1, 2, 4, 8 and
   16 s.
5. **Then it waits as long as it takes.** The app hands the link to
   Android's background connect (`autoConnect`), which has no timeout and
   reconnects as soon as the phone hears the beacon. The drawer says
   "Waiting for the turtle". Only Stop or Disconnect ends it.

```
            any phone                    bonded phones only
 boot/wake ─► WINDOW (0.5 s) ── 10 min ──► BEACON (ble_beacon_ms)
 BT screen ─┘     │    ▲                       │    ▲
               connect │ drop               connect │ drop
                  ▼    │                       ▼    │
                LINKED ┘                     LINKED ┘ (unbonded: dropped at 15 s)

 app after a drop:  tries at 1, 2, 4, 8, 16 s ─► Waiting (autoConnect, no timeout) ─► Ready
```

**What still loses the turtle:** sleep (the radio is off until the
button wakes it), Bluetooth turned off (`ble_enabled: false`, mission
lockdown), switching to airOS, a flat battery, a stale bond (the turtle
forgot this phone, which needs pairing again at the hull), and the app
being force-stopped or swiped away. The app asks before sending the
commands that end the link on purpose.

## Variables and timeouts

**Turtle (turtleOS)**

| What | Value | Where | Notes |
|---|---|---|---|
| Window advertising interval | 0.5 s | `ADV_INTERVAL_US`, `src/net/ble_service.py` | Any phone can connect. |
| `ble_window_min` | 10 min | config | After boot, wake and each Bluetooth-screen visit. `0` = the window never closes. Max 240. |
| `ble_beacon_ms` | 2000 ms, **provisional** | config | Advertising interval once the window closes. `0` = off (the pre-2.6.4 behaviour). Clamped to 1000–10240. Set from the results below. |
| Beacon bond grace | 15 s | `BEACON_BOND_GRACE_MS` | An unbonded link made through the beacon is dropped after this. Not on `ble_require_bond: false` bench turtles. |
| `ble_require_bond` | true | config | Commands need a bonded, encrypted link. |
| `ble_enabled` | true | config | `false` = the radio is never on. |
| Sleep | radio off | `ui/screens/sleep.py` | Waking opens a fresh window. No beacon while asleep. |
| MTU | up to 185 | `PREFERRED_MTU` | |

**App (Wrangler)**

| What | Value | Where | Notes |
|---|---|---|---|
| Quick reconnect tries | after 1, 2, 4, 8, 16 s | `RECONNECT_BACKOFF_MS`, `TurtleConnection` | Each is a direct connect, which Android itself gives up after about 30 s. |
| Setup retry | 1, after 0.6 s | `retrySetup` | Android often drops the very first link. |
| Stale bond | 2 drops before any read | `staleBond` | Stops and explains how to forget the old pairing. |
| Background connect | no timeout | `waitInBackground`, `connectGatt(autoConnect = true)` | Asked again `WAIT_RETRY_MS` (5 s) after a failure. |
| Foreground service | connect → disconnect | `LinkService` | `connectedDevice` type. |
| Command timeouts | 5 s, or 180 s after IN_PROGRESS | `CommandClient` | |
| Power-test hold-off | test length + 10 s | `holdOff`, `POWER_TEST_MARGIN_MS` | No reconnect tries while the turtle measures. |
| Scan: "no turtle found" | 12 s | `NO_TURTLE_AFTER_MS` | The scan keeps going. |

## Measuring the cost: the Bluetooth power test

The beacon costs battery around the clock, so its interval should be set
from measurements, not guesses. The turtle measures this itself with its
INA219: Diagnostics → **Bluetooth power test**.

**How to run it**
1. Charge the turtle, then **unplug USB**. On USB the INA219 measures
   the charger, and the app warns you.
2. Turn WiFi off, end any journey (the test refuses while one is open),
   and keep the turtle still on the bench.
3. Connect with Wrangler, then run **Quick** (2 rounds of 30 s blocks,
   about 8 min) or **Full** (3 rounds of 60 s blocks, about 22 min).
4. The turtle drops the link and shows each step on its OLED. A click
   on its button stops it early. The phone reconnects by itself when it
   ends, and the results appear in the card.
5. **Copy as Markdown** and paste the rows into the table below,
   replacing the placeholder rows. The first copied line is a comment
   recording the turtle, firmware, date and test length.

**What it does.** Each round runs seven blocks in a fixed order: radio
off; radio on but not advertising; then advertising every 0.5, 1, 2, 5
and 10.24 s (the real connectable packet). Blocks of the same kind are
pooled across rounds, so slow drift is spread over all of them. During
the test the INA219 averages 128 conversions per reading (68 ms each), so
adverts lasting a few milliseconds are averaged in rather than caught or
missed by luck. Readings come about every 70 ms, and the first 3 s of
each block are dropped. The INA219 has a 0.1 Ω shunt at the 320 mV range
(about ±3.2 A, 0.1 mA per step). Averaging hundreds of readings
resolves differences finer than that step. The turtle blocks its main
loop for the test (no nav, no telemetry, servo rail off), so the only
thing that changes between blocks is the radio. A phone that connects
mid-test is dropped, and its block is flagged.

**Reading it.** Current is the INA219's raw sign, so positive means
drawing from the battery. "Over silent" is a row's mean minus the "On,
not advertising" row, which is what that advertising rate costs.
"Per day" is that cost × 24 h. "Radio off" vs "On, not advertising"
is what having Bluetooth on at all costs.

### Results

<!-- Paste "Copy as Markdown" rows here; keep the header. -->

| Advertising | Mean (mA) | ± SEM (mA) | Over silent (mA) | Per day (mAh) | Samples | Battery (V) | Notes |
|---|---|---|---|---|---|---|---|
| Radio off | — | — | — | — | — | — | not measured yet |
| On, not advertising | — | — | — | — | — | — | not measured yet |
| Every 0.5 s | — | — | — | — | — | — | the wrangle window's rate |
| Every 1 s | — | — | — | — | — | — | |
| Every 2 s | — | — | — | — | — | — | `ble_beacon_ms` default (provisional) |
| Every 5 s | — | — | — | — | — | — | |
| Every 10.24 s | — | — | — | — | — | — | BLE's slowest |

**Not covered by the test yet:** a connected, idle link (the phone
chooses the connection interval). Compare the Dashboard's battery
current with the phone connected against the "On, not advertising" row.

### Time to reconnect

Cost is half the choice: the slower the beacon, the longer a phone in
its background connect takes to hear it. Time it with the phone screen
off: walk out of range until the drawer says "Waiting for the turtle",
walk back, and note how long until it's connected.

| `ble_beacon_ms` | Reconnect, screen on | Reconnect, screen off | Phone |
|---|---|---|---|
| 1000 | — | — | |
| 2000 | — | — | |
| 5000 | — | — | |
| 10240 | — | — | |

## Choosing `ble_beacon_ms`

Pick the slowest interval whose reconnect time you can live with, then
check its "Per day" against the battery. Set it in the turtle's
`config.json` (there's no app command for it yet), and change the
default in turtleOS `config.py` and the contract once there are numbers.
