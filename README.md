# Vision board

An Android app for the year's goals, with daily water, steps, food, weight and height, gym, a journal, a cycle tracker, monthly charts and alarms.

The design follows India's seasons and changes by itself through the year.

![The winter, spring, summer, monsoon and autumn designs](screenshots/app.png)
![Fruit and Pink bows designs](screenshots/designs.png)

## Install

1. On your phone (Android 8 or newer), open the [latest release](https://github.com/BlueEnd07/vision-board/releases/latest).
2. Download `vision-board.apk`, open it and allow the install.

After that, new versions appear in the app. Tap **Update** on Today, or go to **Settings**, then **App updates**.

## Privacy

Everything you log stays on your phone. The app goes online only to look for and download a new version here. It reads your step count from Health Connect if you allow it.

## Build

- `app/assets/index.html`: the whole interface
- `app/java/`: alarms, step counter, Samsung Health link, updates, home screen note, photo and backup storage
- `./build.sh`: builds `vision-board.apk` with the plain Android SDK tools (build-tools 34, platform 34, JDK 17)
- `./release.sh 6 "What changed"`: builds and publishes a new version to phones
- `signing/`: the signing key. It is not in this repo. Keep a copy, because phones refuse updates signed with another key.

The font is Bricolage Grotesque, under the licence in `FONT-LICENSE.txt`.
