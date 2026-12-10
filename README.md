# ParkingSMS-Android
Lightweight Android app that sends a predefined sequence of SMS messages on a timed schedule with a single tap. Runs in the background, survives phone restarts, shows the status of each sent message and can be stopped at any time. Useful for automating recurring SMS-based services such as paid parking.

## Default schedule

| # | Number | Zone (Sofia) |
|---|--------|--------------|
| 1–4 | 1303 | Green |
| 5 | 1302 | Blue |
| 6–9 | 1303 | Green |

The first SMS is sent immediately, then one SMS every 58 minutes (configurable in the app). The message text is the car's registration number.

## Build

Written in Kotlin. Requires JDK 17+ and the Android SDK (API 35).

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Install

1. Copy the APK to the phone and open it (allow installing from unknown sources).
2. Grant the SMS permission on first start.
3. Turn off battery optimization for the app so scheduled messages are not delayed.
