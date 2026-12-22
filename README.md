# Ripe

An offline Android app that turns the data Gadgetbridge collects from your watch into a calm daily picture: sleep, heart, activity and workouts.
Avocados ripen as your daily goals fill.

- **Licence:** MIT (see `LICENSE`).
- **Vibe-coded:** written together with Claude (Anthropic) as a native Kotlin / Jetpack Compose port of a personal R Shiny dashboard. Expect rough edges.
- **Builds on Gadgetbridge:** Ripe reads the database that [Gadgetbridge](https://gadgetbridge.org) exports. It contains no Gadgetbridge code and is not affiliated with that project.
- **Tested with Huawei only** so far. Amazfit/Zepp style tables are supported in the code but untested; other brands are not supported yet.

## Get the APK without installing anything
1. Create a private GitHub repository and push this folder.
2. Open the *Actions* tab -> *Build APK* -> the finished run -> download the artifact **prototype-apk**.
3. Unzip it, copy `prototype.apk` to the phone, tap it (allow "install unknown apps" once).

## Build locally
Open the folder in Android Studio (Ladybug or newer) and press Run, or run `gradle :app:assembleDebug`.
Unit tests: `gradle :app:testDebugUnitTest`.

## Installing on a phone
The app needs the arm64 build (already set in app/build.gradle.kts). Sideloading a debug APK may be blocked by Play Protect, Samsung Auto Blocker or
Android's developer verification; installing with `adb install` or Android Studio's Run button over USB or Wi-Fi avoids those checks.

## Using it
Gadgetbridge -> Data management -> Export database (zip). Open Gadgetbridge Lab -> Data -> Choose folder (or single files).
Everything found is stored inside the app, so next time it opens straight on the data.

See `PORTING.md` for the architecture and the porting progress.

## Staying up to date
Choose the folder where your hourly Gadgetbridge export lands (Data > Choose folder). The app remembers it and looks for new files every time it
opens or comes back to the front; files seen before are not copied again, and older databases covered by a newer export are removed.

## Maps
Routes are drawn without a map by default. Data > Maps > "Show OpenStreetMap under workout routes" downloads the few tiles around a route from
tile.openstreetmap.org and caches them (needs the internet permission the app declares).
