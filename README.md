# Ripe

An offline Android app that turns the data collected by
[Gadgetbridge](https://gadgetbridge.org) into a calm daily picture:
sleep, heart, activity and workouts.

Avocados ripen as your daily goals fill.

## Features

- Sleep analysis and visualizations
- Heart rate metrics
- Activity and workout tracking
- Daily progress visualizations
- Trends and historical reports
- Workout route visualization
- Optional OpenStreetMap tiles

## Privacy

Ripe is designed to work offline.

Your Gadgetbridge database exports are imported and stored locally
on your device. No account or cloud service is required.

Internet access is only needed when downloading optional
OpenStreetMap tiles for workout routes.

## Requirements

- Android 8.0 (API 26) or newer
- Gadgetbridge database exports

Tested with Huawei devices so far. Amazfit/Zepp-style tables
are supported in the code but remain untested.

Ripe contains no Gadgetbridge code and is not affiliated
with the Gadgetbridge project.

## Installation

Ripe is open source and currently distributed through its
GitHub source repository.

F-Droid distribution is being prepared.

## Building

Ripe is a native Android application written in Kotlin
using Jetpack Compose.

The project uses:

- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Gradle 8.9
- Java 17
- Android SDK 35

F-Droid build instructions will be maintained separately
in the official F-Droid metadata repository.

## Using Ripe

1. Open Gadgetbridge.
2. Go to Data management.
3. Export your database as a ZIP file.
4. Open Ripe.
5. Go to Data and choose the exported folder or files.

Imported data is stored locally inside the app.

## Staying up to date

Choose the folder where your Gadgetbridge exports are stored.
Ripe checks for new files when it opens or returns to the foreground.

Previously imported files are not copied again.

## Maps

Workout routes are drawn without a map by default.

Under Data > Maps, you can enable
"Show OpenStreetMap under workout routes".

This downloads and caches map tiles from
tile.openstreetmap.org.

## License

Ripe is licensed under the MIT License.
See [LICENSE](LICENSE).

## Source code

https://github.com/daaaaande/Ripe
