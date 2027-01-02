# Vision board

An Android app for the year's goals, with daily water, steps, food, protein, weight and height, gym, a journal, a cycle tracker, monthly charts and alarms.

The design follows India's seasons, with a real photo for each month and the weather moving over it. It can show the temperature where you are, and it can recognise food from a photo and suggest the calories.

![The winter, spring, summer, monsoon and autumn designs](screenshots/app.png)
![Steps and food, and the Fruit and Pink bows designs](screenshots/designs.png)
![The home screen picture, Today, and the protein count](screenshots/home.png)

The home screen picture is a small widget. It changes through the day to show what is left to do, and you can use your own pictures in it.

## Install

1. On your phone (Android 8 or newer), open the [latest release](https://github.com/BlueEnd07/vision-board/releases/latest).
2. Download `vision-board.apk`, open it and allow the install.

After that, new versions appear in the app. Tap **Update** on Today, or go to **Settings**, then **App updates**.

## Privacy

Everything you log stays on your phone. Nothing you log is ever sent anywhere. The app goes online only for these:

- To look for and download a new version from this page.
- If you turn the temperature on, to ask [Open-Meteo](https://open-meteo.com) for the weather. It gets your city, or your position rounded to about 10 km, and nothing else.
- If you turn the food scanner on, to download it once (55 MB) from this page. Photos are then looked at on the phone and are never sent.

It reads your step count from Health Connect if you allow it.

## Build

- `app/assets/index.html`: the whole interface
- `app/java/`: alarms, step counter, Samsung Health link, updates, home screen note, photo and backup storage
- `app/assets/foods.txt`: the foods, usual servings, calories and protein. `tools/make_foods.py` turns it into what the scanner compares photos with
- `./build.sh`: builds `vision-board.apk` with the plain Android SDK tools (build-tools 34, platform 34, JDK 17). It downloads ONNX Runtime, which runs the food scanner, the first time
- `./release.sh 6 "What changed"`: builds and publishes a new version to phones
- `tools/make_posters.py`: draws the home screen posters
- `signing/`: the signing key. It is not in this repo. Keep a copy, because phones refuse updates signed with another key.

The font is Bricolage Grotesque, under the licence in `FONT-LICENSE.txt`. Photos, the food model and the weather are credited in [CREDITS.md](CREDITS.md).
