# Handoff

## Last Updated

- Date: 2026-12-05
- Agent: Claude Code (Claude Opus 5.5)

## Current State

Version 1.1 (versionCode 2). The release APK builds cleanly and is installed and set as the
default home app on the test device, an 11″ TCL tablet (1320×2112, Android with Liquid Glass
shader support). This is the first commit to the repository; earlier development happened
before version control, so there is no git history before it.

## Recently Completed

- Renamed the project from "Haven" to "Vitro Launcher" (`com.vitro.launcher`).
- Animations setting (System / On / Off) in Settings → Motion; System follows Android's
  animator duration scale. Off disables Compose animations and window transitions.
- Fixed the keyboard appearing when returning Home from an app (focus cleared and IME hidden on
  stop/resume; `stateAlwaysHidden`).
- Free placement: apps can be dropped on any empty cell and stay there; two single-cell items
  swap when dropped on each other.
- Gestures section in Settings: Swipe Down (Search / Notifications / None), Swipe Up
  (None / Search / Notifications).
- Today view: Edit button (or long press) → add widgets via the gallery (+), remove (−),
  reorder (up/down arrows), Done. Real Android widgets can be added there too.
- Fixed invisible Search pill/dock catching taps on the Today view and App Library.
- Earlier in the same project (pre-git): Liquid Glass shader, Frosted option, dark mode,
  icon styles (Auto/Light/Dark/Clear/Tinted), icon size, real Android widgets, widget gallery,
  dock sizing fixes.

## Files Changed

First commit: all files. The most recent work touched `Models.kt`, `LauncherState.kt`,
`Prefs.kt`, `MainActivity.kt`, `Motion.kt`, `Gestures.kt`, `SettingsActivity.kt`,
`ui/HomeScreen.kt`, `ui/Today.kt`, `ui/Library.kt`, `ui/Icons.kt`, `AndroidManifest.xml`,
`run.sh`, `shot.sh`.

## Work in Progress

None.

## Known Issues

- Today view reordering uses up/down arrows, not drag and drop as on iOS.
- Swipe-down → Notifications relies on a hidden Android API (reflection).
- Release APK is signed with the build machine's debug key.
- No automated tests.

## Verification

Done on the tablet with `adb` and screenshots (release build):

- Build: `./gradlew.bat assembleRelease` → success, no compile errors.
- Free placement: dragged Radio to the empty last cell of the last row → it stayed there with a
  gap before it, also after leaving edit mode.
- Today view: Edit shows +/Done, − badges and arrows; + opens the gallery; adding a Clock (Small)
  put it at the top of the Today stack; − removed it.
- Keyboard: searched "clock" in Spotlight, launched Clock, pressed Home → Home screen shown with
  no keyboard (`dumpsys input_method` reported `mInputShown=false`).
- Animations: with Android animations off on the device, Home was fully shown 250 ms after
  pressing Home (no zoom).

Not verified on device:

- Swipe Down = Notifications and Swipe Up options (code built, not exercised).
- Animations = On while system animations are off.
- Placing a real Android widget into the Today view (bind dialog needs the user).
- Phones and the 8″ layout in this version.

## Next Steps

1. Exercise the Gestures settings on a device (Notifications shade, Swipe Up → Search).
2. Consider drag-to-reorder in the Today view edit mode.
3. Add a release keystore (kept outside the repo) and signing config via environment variables.
4. Add unit tests for `placeItems` / `normalize` (pins, overflow, swaps).

## Additional Context

- `run.sh`/`shot.sh` read the device from `ADB_SERIAL`; never commit device addresses.
- A previous build installed as `com.haven.launcher` may still exist on the test device; it is a
  separate app and can be uninstalled by the user.
