# Gym Tracker for Android

A native Kotlin (Jetpack Compose) version of the web app, for one person on one phone.
All data is kept in a local database on the phone (Room / SQLite). There is no login and no server.

## What's different from the web app

- No login, no admin role: Telegram import is always available.
- Data stays on the phone. Android's own backup can include it in your Google account backup.
- Each exercise keeps its newest **30 executions**. Older ones are deleted automatically, together with
  finished workouts that no longer have any kept execution.
- Rest and set timers are based on start times, so they keep counting correctly while you are in
  another app, or even if Android closes this one.
- While a timer runs, an ongoing notification shows it. On Android 16 (QPR1 or later) Pixels it shows as a
  Live Update timer chip in the status bar, with a **Start next set** / **Finish set** button.

## Moving your Telegram exercises over (one time)

1. On your computer, in the repository root, put `serviceAccountKey.json` next to `package.json`.
2. `npm install`, then `node scripts/export-firestore.cjs YOUR_FIREBASE_USER_ID`.
3. Copy the resulting `gymtracker-export.json` to the phone (Google Drive, USB, or email it to yourself).
4. In the app: **Profile → Import exercises file**, and pick that file.

Only exercises you imported from Telegram are exported. Workouts and sets are not.

## Building

Open this `android/` folder in Android Studio and press Run, or from the command line:

```
gradle :app:testDebugUnitTest :app:assembleRelease
```

The APK is in `app/build/outputs/apk/release/`.
