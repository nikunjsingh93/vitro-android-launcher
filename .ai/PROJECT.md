# Vitro Launcher — Project

## Overview

Vitro Launcher is an Android home-screen app modeled on the iPadOS/iOS Home Screen and the
Xiaomi HyperOS launcher. It targets 11″ and 8″ tablets and phones. Main features:

- Home Screen pages with a grid of apps, folders and widgets; apps can be pinned to any cell.
- A dock with recent apps (tablets), page indicator / Search pill.
- Today view (leftmost page) with an editable stack of widgets.
- App Library (rightmost page) with automatic categories and search.
- Spotlight-style search.
- Widgets can be resized (long-press menu on Home, size chip in Today edit mode).
- Built-in widgets (Calendar, Clock, World Clock, Date & Time, Batteries, App Suggestions) and
  real Android app widgets (AppWidgetHost).
- "Liquid Glass" material (AGSL refraction shader, Android 13+) with a Frosted fallback/option.
- Icon styles: Auto, Light, Dark, Clear, Tinted; icon size setting; third-party icon packs
  (ADW/Nova format).
- Light/dark appearance that follows the system by default.
- Animations setting that follows Android's animator duration scale by default.
- Customizable home swipe gestures (swipe down / swipe up → Search, Notifications, None).
- Built-in Weather (from the author's Skies Weather app): a Weather screen (also listed as its own
  app) and Weather widgets in three sizes. Open-Meteo data, current location or searched places.
- Android widgets can keep their own look or be recoloured to match Clear/Tinted (Settings).

Package / application id: `com.vitro.launcher`.

## Technology Stack

- Kotlin 2.0.20, Jetpack Compose (BOM 2024.09.03), Material 3 (icons only, iOS-styled UI).
- Android Gradle Plugin 8.6.0, Gradle 8.10.2 (wrapper), JDK 17.
- compileSdk / targetSdk 35, minSdk 29.
- No third-party UI libraries. Network access only for Weather (Open-Meteo, plus a reverse-geocode
  fallback in `Locator`, plus api.weather.gov stations for the current-temperature correction in
  `Nws`); approximate location only, asked for by the Weather screen.

## Project Structure

```
app/src/main/java/com/vitro/launcher/
  LauncherApp.kt       Application: holds Prefs, AppRepository, LauncherState, widget host
  MainActivity.kt      Home activity: own Recomposer (motion scale), widget bind/configure flow,
                       window transitions, keyboard dismissal
  SettingsActivity.kt  iOS-style grouped Settings screen
  LauncherState.kt     Home layout, drag & drop, folders, edit mode, Today widgets, persistence
  Models.kt            AppInfo, HomeItem, HomeLayout (JSON), placeItems() grid placement
  Prefs.kt             SharedPreferences ("vitro") exposed as Compose state
  AppRepository.kt     App list, icon loading/rendering (dark plate removal, glyph styles)
  AppWidgets.kt        WidgetHostManager around AppWidgetHost
  IconPacks.kt         Icon pack discovery and appfilter.xml loading
  PinShortcutActivity.kt  "Add to Home Screen?" dialog for shortcuts other apps pin
  Wallpapers.kt        Wallpaper bitmaps (sharp/soft/blurred) and accent color
  Motion.kt            Animation scale (system / on / off) for Compose and window transitions
  Gestures.kt          Notification shade expansion
  Library.kt           App Library categorization
  weather/             Weather, copied from Skies Weather: data/ (Open-Meteo client, Store,
                       Locator), ui/ (WeatherActivity and its screens), WeatherHub (widget data)
  ui/
    HomeScreen.kt      Pager (Today | pages | App Library), grid, dock, edit bar, drag layer
    Today.kt           Today view and its edit mode
    Library.kt         App Library UI
    Search.kt          Spotlight search
    Overlays.kt        Folders, context menu, alerts, widget gallery
    Gamepad.kt         Game controller focus (Pad): targets, D-pad/stick/buttons, focus ring
    Widgets.kt         Built-in widgets and the widget palette
    WeatherWidget.kt   Weather widget (Small/Medium/Large)
    AppWidgetUi.kt     Hosting real Android widgets in Compose
    Glass.kt           Liquid Glass AGSL shader + Modifier.glass
    Icons.kt           Icon rendering per style, jiggle
    Theme.kt           Sizes/profiles, CompositionLocals, colors
.ai/                   Agent docs (this file and HANDOFF.md)
run.sh, shot.sh        Build/install and screenshot helpers (POSIX sh, use ADB_SERIAL)
```

## Architecture

- Single-activity Compose app. `LauncherState` is the single source of UI state and is shared
  through `LocalState`; `Prefs` through `LocalPrefs`.
- Home layout = `HomeLayout(pages, dock, pos)`. `pos` pins items to cells; unpinned items flow
  into free cells in list order (`placeItems`). `normalize()` flows overflow to later pages and
  prunes pins of items that moved pages. Saved to `files/layout.json`.
- Today widgets are a list of `HomeItem.Widget` saved to `files/today.json`.
- Drag & drop: `computeTarget()` turns finger position into a `Target`; `dragTick()` applies it
  after a dwell time; `endDrag()` creates folders.
- Glass: `Modifier.glass()` uses the AGSL `RuntimeShader` on API 33+ over shared wallpaper
  BitmapShaders (`Backdrop`), else a blurred-wallpaper frosted fallback.
- Motion: MainActivity builds its own `Recomposer` with `Motion.durationScale`, so every Compose
  animation follows the setting. Window transitions are disabled when motion is off.
- Real widgets: `bindAppWidgetIdIfAllowed` → else `ACTION_APPWIDGET_BIND` → configure activity →
  `LauncherState.addAppWidget` (to Home or Today depending on `galleryForToday`).

## Development Commands

- Install: Android SDK (platform 35) and JDK 17; `local.properties` with `sdk.dir` (not committed).
- Start (debug build, install, launch):
  `ADB_SERIAL=<device> ./run.sh`
- Build release APK: `./gradlew assembleRelease` (Windows: `./gradlew.bat assembleRelease`)
  → `app/build/outputs/apk/release/app-release.apk`
- Release build + install: `ADB_SERIAL=<device> VARIANT=assembleRelease APK=app/build/outputs/apk/release/app-release.apk ./run.sh`
- Screenshot: `ADB_SERIAL=<device> ./shot.sh name` → `shots/name.png` (ignored by git)
- Test: there are no automated tests yet; verification is manual on a device.

## Important Decisions

- Name: "Vitro Launcher" (earlier working name "Haven" was taken on Google Play).
- Liquid Glass is a hand-written AGSL shader, not the kyant0 backdrop library (that library
  needed a newer Kotlin/Compose than this project uses).
- Liquid Glass is the default material; Frosted is an option.
- Appearance, animations: default to following the system.
- Clear and Tinted icon styles both render a white dual-tone glyph (no app colors), matching
  iOS 26 Clear; Tinted then colors it with the wallpaper accent.
- Free placement uses per-item cell pins on top of iOS-style flow, so existing layouts keep
  working and new apps still flow into free cells. The Free Placement setting pins everything
  when rearranging starts and applies drops only on release, instead of a separate layout model.
- Release builds are signed with the debug keystore of the build machine (no release keystore
  in the repo). Updating an installed APK requires the same key.

## Known Issues and Pitfalls

- Windows: R8 sometimes fails with a FileSystemException on `classes.dex` (file in use). Fix:
  `./gradlew.bat --stop`, delete `app/build/intermediates/dex/release`, rebuild. `run.sh` does
  the delete.
- Icon themes (e.g. Samsung Theme Park) return every icon as a BitmapDrawable that is already
  a rounded tile with transparent corners; handle via `expandTile`, not as a small logo.
  For Clear/Tinted, `tileGlyph` builds the glyph from contrast against the plate and fades out
  the tile's rim; cutting the plate out by colour gave grey art with jagged bright edges.
  Per-app glyph overrides (`glyphMode`) key on package name, which can be the same on different
  vendors (`com.android.settings`); gate vendor-specific ones on `Build.MANUFACTURER`.
- `remember { derivedStateOf { ... } }` captures the lambda once: key it on every value the lambda
  reads (the dock once vanished on page 3+ because of a stale App Library index).
- Hidden Compose content must leave composition, not just go transparent: an alpha-0 Search pill
  over the Today view once caught taps meant for its Edit button.
- `Gestures.expandNotifications` uses the hidden `StatusBarManager.expandNotificationsPanel`
  via reflection (needs `EXPAND_STATUS_BAR`); it may break on future Android versions.
- Binding a real widget may show the system "Allow Vitro to create widgets" dialog; the user has
  to accept it.
- Dark-mode icons: legacy (non-adaptive) icons with baked-in plates are recolored by plate
  detection in `AppRepository`; unusual icons can still look off.

- Weather came from https://github.com/nikunjsingh93/skies-weather (same author) as a copy, not a
  dependency: Skies' RemoteViews widgets and RefreshJob were left out; Vitro's own Compose widget
  reads `WeatherHub`, which refreshes on Home resume when a Weather widget exists and data is
  older than 30 minutes. The Weather screen shares the "skies" SharedPreferences store.
  Because the Weather screen has its own task and is resumed rather than recreated, it re-reads
  that store in `onStart` (`WeatherViewModel.onResume`); keep that when changing either side.
- Current temperature = Open-Meteo model + a station correction (`Nws`), not the raw station
  reading, so a place keeps its own terrain; the correction is stored per place (`c_`/`cs_` keys)
  and reapplied in `Store.cached`. api.weather.gov needs a User-Agent naming the app (no email).
  Kept in sync with Skies Weather's copy of the data layer.

## Conventions

- Kotlin official code style; 4-space indent.
- UI is iOS-styled: use `IOS` colors, `Modifier.glass`, `clickableNoRipple`, SF-like sizes.
- Preferences: add to `Prefs` as Compose-backed state with a doc comment describing values.
- Keep comments for the why; avoid restating code.
- Commit messages: imperative summary line.
