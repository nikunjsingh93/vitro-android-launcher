# Vitro Launcher

An Android home screen inspired by iPadOS and HyperOS, made for tablets (11″ and 8″) and phones.

- Liquid Glass material (refraction shader on Android 13+), with a Frosted option
- Home Screen pages, dock with recent apps, folders, place apps on any cell
- Today view with an editable widget stack, App Library, Spotlight-style search
- Built-in widgets plus real Android app widgets
- Icon styles: Auto, Light, Dark, Clear, Tinted; adjustable icon size
- Dark mode and animations follow the system by default
- Custom swipe gestures: swipe down / up for Search or Notifications

## Install

Download `VitroLauncher-<version>.apk` from [Releases](../../releases), install it, then choose
Vitro Launcher as the default Home app (Settings → Apps → Default apps → Home app).

Requires Android 10 (API 29) or newer.

## Build

```sh
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

Needs JDK 17 and the Android SDK (platform 35). See `.ai/PROJECT.md` for structure and details.
