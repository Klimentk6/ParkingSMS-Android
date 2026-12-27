# ParkingSMS-Android
Lightweight Android app that sends a predefined sequence of SMS messages on a timed schedule with a single tap. Runs in the background, survives phone restarts, shows the status of each sent message and can be stopped at any time. Useful for automating recurring SMS-based services such as paid parking.

## How it works

1. Enter the license plate (it is the text of every SMS). Only Bulgarian plates are accepted:
   a region code of one of the 28 provinces (e.g. `CB`, `PB`, `A`), 4 digits and 2 letters, using
   only the letters that exist in both the Latin and Cyrillic alphabets (A B E K M H O P C T Y X).
   Cyrillic input is converted to Latin automatically.
2. Pick a zone and how long to stay:
   - **Blue zone** (SMS to 1302): 1–2 hours
   - **Green zone** (SMS to 1303): 1–11 hours
3. Tap **START**. The first SMS is sent immediately, then one SMS every hour.
   If the zone is free right now, the button becomes **SCHEDULE** and the first SMS is sent
   automatically when paid hours begin (e.g. Monday 08:30).

The screen shows the price per hour of each zone and the total for the chosen duration.

The green zone allows at most 4 consecutive hours, so longer green-zone stays automatically
switch to the blue zone for 1 hour after every 4 green hours:

| Hours | Schedule |
|-------|----------|
| 1–4 | all 1303 |
| 9 | 4× 1303 → 1× 1302 → 4× 1303 |
| 11 | 4× 1303 → 1× 1302 → 4× 1303 → 1× 1302 → 1× 1303 |

### Paid hours

| Zone | Days | Hours |
|------|------|-------|
| Green | Mon–Fri | 08:30–19:30 |
| Green | Sat | 10:00–18:00 |
| Blue | Mon–Sat | 08:30–20:00 |

Parking is free outside these hours, on Sundays and on Bulgarian public holidays (including the
Orthodox Easter holidays). The app shows whether each zone is paid right now, limits the duration so
the last SMS still starts within paid hours, and skips any scheduled SMS that would fall outside them.

## Features

- **Scheduled start** when the zone is currently free
- **+1 hour** while parking is running, including during the last paid hour
- **Notifications**: ongoing countdown with *+1 hour* and *Stop* buttons, an alert 10 minutes
  before parking ends, and an alert if an SMS fails
- **Operator confirmation**: a reply from 1302/1303 marks the hour as *Confirmed*
- **Saved cars**: tap a saved plate to use it, long-press to remove it
- **Dual SIM**: choose which SIM card sends the SMS
- **History**: every paid hour with monthly and all-time totals
- **Map** of the blue and green zones
- **Home screen widget** and **quick settings tile** showing the parking status
- **Dark theme** that follows the system setting

The schedule survives phone restarts and can be stopped at any time with **STOP**.

## Build

Written in Kotlin with Jetpack Compose (Material 3). Requires JDK 17+ and the Android SDK (API 35).

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Run the unit tests with:

```sh
./gradlew testDebugUnitTest
```

## Install

1. Copy the APK to the phone and open it (allow installing from unknown sources).
2. On first start grant the permissions to send SMS (required), receive SMS (for operator
   confirmations) and show notifications.
3. Turn off battery optimization for the app so scheduled messages are not delayed.
