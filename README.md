# ParkingSMS-Android
Lightweight Android app that sends a predefined sequence of SMS messages on a timed schedule with a single tap. Runs in the background, survives phone restarts, shows the status of each sent message and can be stopped at any time. Useful for automating recurring SMS-based services such as paid parking.

## How it works

1. Enter the license plate (it is the text of every SMS).
2. Pick a zone and how long to stay:
   - **Blue zone** (SMS to 1302): 1–2 hours
   - **Green zone** (SMS to 1303): 1–10 hours
3. Tap **START**. The first SMS is sent immediately, then one SMS every hour.

The green zone allows at most 4 consecutive hours, so longer green-zone stays automatically
switch to the blue zone for 1 hour after every 4 green hours:

| Hours | Schedule |
|-------|----------|
| 1–4 | all 1303 |
| 9 | 4× 1303 → 1× 1302 → 4× 1303 |
| 10 | 4× 1303 → 1× 1302 → 4× 1303 → 1× 1302 |

### Paid hours

| Zone | Days | Hours |
|------|------|-------|
| Green | Mon–Sat | 08:30–20:00 |
| Blue | Mon–Fri | 08:30–19:30 |
| Blue | Sat | 10:00–18:00 |

Parking is free outside these hours and on Sundays. The app shows whether each zone is paid right
now, limits the duration so the last SMS still starts within paid hours, and skips any scheduled SMS
that would fall outside them. Public holidays are not taken into account.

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
2. Grant the SMS permission on first start.
3. Turn off battery optimization for the app so scheduled messages are not delayed.
