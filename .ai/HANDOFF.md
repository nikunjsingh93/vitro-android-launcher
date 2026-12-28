# Handoff

## Last Updated

- Date: 2026-12-27
- Agent: Claude Code (Claude Opus 5.5)

## Current State

Version 1.7.4 (versionCode 14), published as a GitHub release. Test devices now also include an 8″ Alldocube iPlay 80 mini Turbo (1600×2560, Android 16). The release APK builds cleanly and is installed and set as the
default home app on the test device, an 11″ TCL tablet (1320×2112, Android with Liquid Glass
shader support). This is the first commit to the repository; earlier development happened
before version control, so there is no git history before it.

## Recently Completed

- Unreleased (after 1.7.4), Home layout:
  - The S26 twice lost its Free Placement arrangement (all pages merged into one, positions cleared).
    - Cause: the phone row count came from the current screen shape: 6 rows when taller than 2:1, else 5.
    - Drawn sideways for a moment (e.g. after a landscape game), the S26 got 5 rows.
    - That grid change made `setGrid` flatten every page, clear `pos` and save.
    - Fix, part 1: `rememberProfile` now uses the upright ratio.
    - Fix, part 2: `setGrid` no longer flattens or clears pins. Pins that fit stay, the rest flow
      and overflow moves on.
    - Fix, part 3: the reflowed layout isn't saved. If the grid returns before anything changes,
      the earlier layout is restored exactly (`gridBackup`/`reflowed`).
  - Dropping an icon on the edge of another (a swap) when it came from another page or the dock:
    - The other icon now takes the dragged icon's old place on that page or its dock slot.
    - It is no longer pushed onto a later page when the target page is full.
    - Within one page, swaps already worked.
- 1.7.4 (released): shortcuts pinned by other apps (Hermit lite apps, browsers). Hermit
  said the launcher doesn't allow adding apps because no activity handled CONFIRM_PIN_SHORTCUT.
  - `PinShortcutActivity` shows "Add to Home Screen?" and accepts the request.
  - A pinned shortcut is an `AppInfo` with `shortcutId` and the key `shortcut:package/id#user`,
    stored as a normal `HomeItem.App`, so drag, folders and dock reuse the app code. It is in
    `AppRepository.byKey` only, never in `apps`/`allApps` (no App Library, Search, Manage Apps).
  - Shortcuts are only readable while Vitro is the default Home app and the profile is unlocked;
    otherwise a missing one is kept on Home, not dropped (`shortcutGone`), and re-read on resume.
  - `save()` unpins shortcuts no longer on Home (`unpinExcept`). Shortcuts accepted before the
    layout was loaded are added on load. Home opens on the page where a new one landed.
  - No notification badge on shortcuts (it would be the host app's count).
  - Pinning widgets from other apps (CONFIRM_PIN_APPWIDGET) is not supported.
- 1.7.3 (released): Clear/Tinted glyph fallback in `IconFactory.renderGlyph`. Some icons
  came out as an empty tile: Most Wanted (a full-bleed dark photo) and ThinkRead (a purple book
  on a white tile, adaptive with no monochrome layer); the plate removal took everything away.
  If the finished glyph is under 4% visible (`visibleShare`, middle 70%), it is rebuilt from the
  normally rendered icon: `contrastGlyph` when the plate is light (`plateLum` > 0.6), else the
  new `brightnessGlyph` (alpha follows brightness, so photos read as monochrome pictures).
  Icons that already produced a glyph are unchanged.
- 1.7.3 (released): `tileGlyph` plate estimate. On the S26, Samsung's theme hands ThinkRead over as a
  finished tile with the book zoomed to fill it, so the 14% corner samples land on the book and
  the glyph came out inverted (shaded grey book). When the four corner samples differ by more
  than 38/255 in luminance, the plate is now the most common colour on a ring 3% inside the
  edge (`ringPlate`). Tiles with consistent corners are unchanged.
- 1.7.2 (released): fixes the keyboard, broken in 1.7.1. Search (pill, swipe down) and the
  App Library search box did not open the keyboard: the LauncherRoot focus block (`enter =
  Cancel`) also stopped text fields taking focus. It now cancels only while `Pad.active` (a
  controller is in use; any touch clears it), so the touch-then-type path works again.
- 1.7.1 (released):
  - Haptic (LONG_PRESS) whenever edit mode starts, via `LaunchedEffect(state.editMode)` in
    LauncherRoot (long press on the Home Screen, Edit Home Screen, or a drag).
  - Game controller support, `ui/Gamepad.kt` (`object Pad`). Items register with
    `Modifier.padTarget(id, layer, corner, growTo, onMenu, onActivate)`: Home icons/folders, dock
    and recent apps, folder apps, App Library grid cells/clusters and list rows, category
    overlay, context-menu rows, alert buttons. The topmost layer (ALERT > MENU > FOLDER >
    CATEGORY > LIBRARY/HOME; NONE while typing) gets the focus. MainActivity routes controller
    key/motion events (source gamepad/joystick/dpad) to `Pad.onKey`/`Pad.onMotion`; a touch
    hides the ring (`Pad.onTouch`). Controls: D-pad / left stick (hysteresis, auto-repeat) move
    to the nearest item that way, changing page at the edge; A/X/Enter open; Y/Start/Menu open
    the item's menu; B runs the normal Back; L1/R1 previous/next page; L2/R2 (keys or analog)
    first/last page. A white ring (`PadFocusRing`) is drawn on top, and the selected item grows
    to 110% (rows don't grow). Lists scroll with bring-into-view, plus `Pad.scrollers` when the
    next row isn't composed yet.
  - Gotchas found: (1) `boundsInRoot()` gave empty rects for home cells, so targets use
    `positionInRoot()` + size and a screen check; (2) a controller key leaves touch mode and
    Compose would focus the first focusable (on Today view) and scroll the pager there; the
    LauncherRoot Box refuses focus entry (`focusProperties { enter = Cancel }` + `focusGroup()`);
    (3) bring-into-view is only used in LIBRARY/FOLDER/CATEGORY, never on Home (pager jumps).
- 1.7 (released):
  - Folders: tap the folder name to rename it (also outside edit mode); in edit mode apps
    inside a folder show the − badge (Delete App / Remove from Home Screen, which takes it out of
    the folder; the folder closes when one app or none is left).
  - Page dots / Search pill: drag sideways to scrub through Home pages (one page per 32 dp, haptic
    tick per page, also in edit mode); a tap on the pill still opens Search.
  - App Library: pulling down at the top of the categories opens the A–Z list without the
    keyboard (Cancel or Back closes it). The pull is read from the finger directly (Initial
    pointer pass); a nested-scroll version failed on the S26 (Android 17) because zero-delta
    frames and stretch overscroll ate the leftover.
  - App Library list: iOS-style letter index on the right (`AlphaIndex`): only letters that have
    apps, centred vertically; each letter gets up to 28 dp (13 sp text), capped so the column is at
    most ~85% of the list height (user found A–Z over the full height too stretched and 17 dp rows
    too compact; approved this on both devices). Touch or drag jumps to the letter, haptic tick
    per letter. Hidden while typing.
  - Settings → Home Screen → Free Placement (`Prefs.freePlacement`, off by default): every Home
    item is pinned to its cell when editing/dragging starts (`pinAllIfFree`), so moving or removing
    an icon never shifts others. In this mode nothing moves while the finger crosses the grid; the
    cell under the finger is applied on release (empty cell → move, icon → swap; resting on an icon
    still makes a folder). Widgets are not reflowed either.
  - Icon packs (`IconPacks.kt`): ADW/Nova/Go-format packs (appfilter.xml in res/xml or assets).
    Settings → Glass & Icons → Icon Pack lists installed packs plus "Get Icon Packs…" (Play search).
    Pack icons are drawn as they are in every icon style (`AppRepository.isPacked`); apps the pack
    lacks go on its iconback/iconmask/iconupon when it has them, otherwise keep the normal style.
    Changing the pack clears the icon cache and bumps `iconEpoch`.
  - Settings → Pages → Show App Library as List (`Prefs.libraryList`): the A–Z list is the normal
    App Library view. The list scrolls back to the top after going Home (its LazyListState is
    deliberately not saveable; the pager would restore an old position).
  - Hidden apps (`AppRepository.hidden`, SharedPreferences "hiddenApps"): `apps` is the visible
    list everything else uses; `allApps` includes hidden ones. Hidden apps drop off Home (via the
    usual removeMissing), the App Library and Search; unhiding counts as a new app, so with "Add New
    Apps to Home Screen" on it goes back on Home (at the end, not into its old folder).
  - Settings → Apps → Manage Apps (`ManageAppsScreen` in SettingsActivity): every app with search,
    status (On Home Screen / App Library only / Hidden, hidden first), and per-app actions: Add to
    Home / Remove from Home (`LauncherState.removeAppFromHome`, also takes it out of folders), Hide /
    Unhide, Info, Uninstall. Getting a removed app back was already possible: long press it in the
    App Library → Add to Home Screen.
  - Haptic long-press feedback whenever a context menu opens (`ContextMenuOverlay`, keyed on the
    menu state, so icons, folders, widgets and App Library entries all get it).
  - Alerts put two buttons side by side only when both labels are short ("Remove from Home
    Screen" used to spill out of the alert).
- 1.6: Weather's current temperature is corrected with a nearby official US station
  (`weather/data/Nws.kt`, api.weather.gov, free, no key). The model's temperature at the station
  at the time of the station's latest reading is compared with the reading, and that difference
  (capped at ±3 °C) is added to the model's current temperature, feels-like and current hour for
  the place. Skipped (plain Open-Meteo) when there is no station within 25 km, the elevation
  differs by over 150 m, the reading is over 90 minutes old or flagged bad, or outside the US.
  Station lists are cached 30 days per place; the Weather screen footer names the station used.
  Same change in Skies Weather 1.1.
- 1.5.2: the Weather screen no longer shows older data than the widget. It runs in its own task,
  so reopening it resumed the same instance with what it loaded at launch (user saw 12° in the
  app vs 6° on the widget). `WeatherViewModel.onResume()` (called from `onStart`) re-reads places
  and the shared cache and refreshes when data is over 10 minutes old. The same fix was pushed to
  the Skies Weather repo (its widgets refresh in the background the same way).
- 1.5.1: the Settings two-tone glyph is now used only on TCL devices (`IS_TCL` in
  `AppRepository.glyphMode`). On the S26 the same package name (`com.android.settings`) picked it
  up and broke Samsung's Settings icon; it now gets the default tile glyph there.
- Weather built in from Skies Weather (`weather/`): Weather screen (`WeatherActivity`, own task,
  also in the app list as "Weather"), Weather widget Small/Medium/Large on Home and Today, following
  the icon style. New permissions: INTERNET, ACCESS_NETWORK_STATE, ACCESS_COARSE_LOCATION.
- Settings → Glass & Icons → Android Widgets: Own Look (default) / Match Icons (Clear: grey over
  glass; Tinted: brightness mapped onto the tint colour), via a layer colour filter.
- Widget gallery: drag the grabber/header down to close it.
- TCL Settings icon: two-tone glyph now uses the area enclosed by the gear's dark ring, so the gear
  is evenly white (the tile's top lighting had left the lower right grey).
- Clear/Tinted icons from icon themes (Samsung Theme Park tiles) are now built from contrast
  against the plate (`IconFactory.tileGlyph`): dark art (YouTube, YT Music, Camera lens) is solid
  white instead of flat grey with a jagged bright fringe, and the theme tile's light rim no longer
  shows as a white edge (Facebook, Calculator, Instagram, Calendar, Visual Voicemail). Released
  in 1.4.
- Tile glyph follow-ups: contrast is the largest per-channel difference (colourful TCL tiles such
  as Chrome and Contacts now come out solid white; grey Samsung tiles are unchanged). Per-app
  overrides in `AppRepository`: `glyphLift` brightens Samsung Gallery's grey petals;
  `glyphMode` picks a treatment per app: TCL Settings two-tone (white gear, translucent inside),
  Chrome mean-channel contrast (segments in different tones), TCL Camera shaded (translucent lens
  with its rings). The user found the plain max-channel Chrome and Camera on the TCL "washed out". A lift tried on
  Samsung Phone was rejected by the user (it showed a dark seam and glow), so Phone uses the default.
- Widget resizing: Home widget long-press menu lists the sizes it supports (checkmark on the
  current one); Today view edit mode has a size chip that cycles sizes. Android widgets get sizes
  from their resizeMode and min/max resize dimensions (`WidgetHostManager.allowsSpan`,
  `LauncherState.sizeOptions` / `resizeWidget`).
- Icon themes: icons from Samsung Theme Park (and similar packs) arrive as pre-shaped rounded
  tiles in a BitmapDrawable; `IconFactory.expandTile` turns them into full squares so they no
  longer render as an icon inside an icon.
- Icons whose artwork is the same tone as their plate (Grain, the "Liquid Photos" web app) no
  longer go blank in Dark/Clear/Tinted: `coverage()` detects it and falls back to a dimmed icon
  (Dark) or a contrast-based glyph (Clear/Tinted).
- Dock no longer disappears on home page 3+: the "hidden on Today/App Library" state captured a
  stale App Library page index; it is now keyed on it.
- New launcher icon: two-tone glass "V" on an indigo→violet→cyan gradient, with a monochrome
  layer for themed icons.
- Tinted icons: custom tint colour (Settings → Glass & Icons, shown when Icon Style = Tinted):
  "Wallpaper" (automatic), preset swatches, hue spectrum and tone strip. Stored as
  `Prefs.tintHue` (-1 = wallpaper) and `Prefs.tintTone`; `tintColor()` in `ui/Theme.kt`.
- Swipe-for-notifications now opens the shade when the finger lifts (it used to open mid-swipe)
  and ignores repeat calls within 800 ms. Opening mid-swipe was the likely cause of the shade
  contents jittering.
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

Fourth pass (same day), S26 Ultra, Clear style, release build with the tile-glyph change:

- Dumped the raw theme icons (temporary code, since removed) and tuned the algorithm offline on
  all 100 of them; then installed and checked one Home page and the dock on the phone: Visual
  Voicemail, Walmart, Phone, WhatsApp, Chrome render with clean edges and no rim.
- Not checked on the phone itself: YouTube, YT Music, Camera, Facebook, Instagram, Calendar,
  Calculator (only in the offline render); the Tinted style; the tablet (no themed tiles there,
  so its icons take the unchanged path).

Twenty-first pass (2026-12-27), S26, Free Placement:
- `wm size 1080x1600` (5-row grid): every icon kept its cell, and the bottom row moved to the next page.
- `wm size reset`: the Home page came back pixel-identical, apart from the clock hands.
- Not tested:
  - the cross-page and dock swap by hand;
  - a launcher restart while the grid is changed (the saved layout is the original, so it should load unchanged).

Twentieth pass (2026-12-18), S26, Clear style, with Hermit: Add to Home Screen shows Vitro's
dialog; Add puts the icon on Home and Home opens on its page; it survives a launcher restart;
tapping opens the lite app; Remove Shortcut removes it; adding it again works. Not tested:
dragging a shortcut or putting it in a folder or the dock, accepting with the launcher process
dead, other apps' pin requests, other icon styles, the Alldocube.

Nineteenth pass (2026-12-08), S26, Clear style: ThinkRead shows a white book (was an inverted
grey one); Home and App Library icons otherwise look as before.

Eighteenth pass (2026-12-08), Alldocube, Clear style: Most Wanted shows its cover art as a
white monochrome picture and ThinkRead a solid white book, on Home and in the App Library list;
the other Home icons look as before. Not checked on the S26 or in Tinted style.

Seventeenth pass (2026-12-08), 1.7.2, S26: tapping the Search pill and tapping the App Library
search box both show the keyboard (`dumpsys input_method` mInputShown=true); D-pad presses stay
on the Home page (focus ring on YT Music), and tapping Search afterwards still opens the keyboard.
Swipe down on the S26 opens notifications (its swipe setting), so swipe-to-Search was not
retested; it uses the same Spotlight focus path as the pill. The Alldocube was offline.

Sixteenth pass (2026-12-08), 1.7.1, Alldocube, controller keys injected with `adb shell input
gamepad keyevent`: first press shows the ring without moving; D-pad across Home and down into
the dock; right/left at the edge changes page (landing on the item at the same height);
App Library list scrolls as focus moves down; A on a folder opens it with focus inside, B closes
it and focus returns to the folder; Y opens the menu with focus on its rows, B closes it; B
leaves edit mode. Long press on the Home Screen enters edit mode with a vibration (seen in
`dumpsys vibrator_manager`). Not tested: a real controller, the analog stick and analog
triggers (adb can't inject axes), L2/R2, alerts, the S26 (installed, but it was locked).

Fifteenth pass (2026-12-08), Alldocube: installed Arcticons 15.4.7 ("normal" APK from the
official GitHub release, package com.donnnno.arcticons). Settings → Icon Pack listed it; after
choosing it, Home, the dock, a folder and the App Library list showed its line icons. Apps it has
no icon for (Mochu AI, Grain, GTA V, slot., File Explorer) keep their own icons, since Arcticons
defines no iconback. Arcticons was left selected on the Alldocube. Not tested: a pack with
iconback/iconmask, Dark/Clear/Tinted styles with a pack, packs on the S26.

Fourteenth pass (2026-12-08), Alldocube: Show App Library as List on → library opens as the list
(no Cancel), back at A after going Home; Manage Apps lists 45 apps; Hide on Aloha → "Hidden",
gone from the App Library; Unhide → back and re-added to Home. Left on afterwards on the
Alldocube: Free Placement and Show App Library as List (user can switch them off). Not tested on
the S26.

Thirteenth pass (2026-12-08): S26, long-press on YT Music opened the menu and
`dumpsys vibrator_manager` logged `performHapticFeedback(constant=0)` from com.vitro.launcher.
The user approved the spread-out letter index on both devices.

Twelfth pass (2026-12-08): Alldocube, index shows only present letters, centred; dragging to G
jumped to the G apps.

Eleventh pass (2026-12-08), 1.7 release build:

- S26: App Library pull-down opens the A–Z list (failed before the fix); dragging the index to S
  jumped to the S apps.
- Alldocube: turned Free Placement on; dragged Play Books across the page to an empty cell → only
  it moved, gap left; quick drop of Keep Notes onto Gemini → they swapped; layout unchanged after
  Done. Earlier drag tests (before the release-only fix) reshuffled some icons on the Alldocube's
  first page.
- Not tested: Free Placement off (code paths unchanged), Free Placement on the S26, widgets in
  Free Placement, the index on the Alldocube.

Tenth pass (2026-12-08), 1.7 release build:

- Alldocube: tap folder name → rename field and keyboard; edit mode → − badges on every app in
  the folder, − on Files showed the remove alert (cancelled, nothing removed); scrubbed the dots
  in edit mode to page 2 and back; App Library pull-down showed the A–Z list, keyboard hidden.
- S26: dragging on the Search pill moved to page 2 and back.
- Not tested: icon packs (no pack installed on any device), how the haptic tick feels, the
  alert's stacked buttons after the fix, folder rename on the S26.

Ninth pass (same day), 1.6 release build:

- Installed 1.6 on the S26 and the tablet. On both, the Weather screen footer reads "Current
  temperature corrected with NWS station KBED" (the device location picked KBED, not KOWD).
  Skies Weather is not installed on either device, so Skies 1.1 is untested on a device.
- Ran the same calculation from the build machine for Framingham: nearest station KOWD
  (~22 km), model at the station 5.6 °C vs reading 7.0 °C → +1.4 °C applied (raw model 4.9 °C).

Eighth pass (same day), 1.5.2 release build:

- S26: tapped the Weather widget (6°) → the Weather screen showed 6° too. Installed on the tablet
  (version checked). The reopen-after-10-minutes path was not exercised on a device.
- Skies Weather: same change builds (`assembleRelease`); not installed on a device.

Seventh pass (same day), both devices, 1.5.1 release build:

- S26: Settings (found via Search) is a clean white gear with a grey wheel inside.
- TCL: Settings in the dock unchanged (even white gear).
- Weather widgets on both Home screens show live data (place, temperature, conditions, H/L),
  so the user has set up Weather.

Sixth pass (same day), tablet, release build:

- Widget gallery lists Weather in three sizes; tapping Medium added it to the Today view (shows
  "Tap to set up" since no location/place yet). Dragging the gallery grabber down closed it.
- Not tested: the Weather screen itself (opening it asks for location; left for the user), live
  weather data in the widget, Match Icons on a real Android widget, the S26 (installed only).

Fifth pass (same day), both devices, release build:

- S26 dock: Gallery petals lighter; Phone unchanged (user confirmed "phone is good now").
- TCL tablet: Camera, Settings, Chrome (dock/Home) and Contacts (App Library) checked on screenshots.
  TCL Camera is a white lens disc with faint lens detail (same treatment as the Samsung Camera).
- The user approved Gallery and the TCL icons except Chrome and Camera; those two were then
  changed (see `glyphMode`), checked on the tablet, and the S26 dock was re-checked (Chrome unchanged).

Third pass (same day), on the S26 Ultra (Samsung icon theme active, Clear style):

- Home page 1 and App Library: icons render as single tiles; WhatsApp, Grain and Liquid Photos
  show their glyphs (before: blank tiles).
- Page 3: dock visible.
- Calendar widget long-press → Medium (4×2) resized it; switching back to Small worked. Apps
  pushed to the next page while it was Medium stay there (same as iOS).
- New launcher icon: checked only as a local preview render, not on a device home screen.
- Not tested: resizing a real Android widget (e.g. Samsung Weather) and the Today size chip.

Second session pass (same day):

- Tint picker shows under Icon Style when Tinted; choosing pink turned the home icons and dock pink.
  Settings were then put back to Auto / Wallpaper.
- Swipe down with Notifications selected opens the shade after release (screenshot). The jitter
  itself was not captured (no video frame tool available); the user should confirm.
- Installed and launched on a Samsung S26 Ultra (SM-S948U1, 1080×2340): phone layout renders
  (4 columns, 4-icon dock). Icons there looked monochrome, possibly from One UI themed icons
  (not investigated).

Not verified on device:

- Swipe Up options (code built, not exercised).
- Animations = On while system animations are off.
- Placing a real Android widget into the Today view (bind dialog needs the user).
- The 8″ layout, and anything on the phone beyond the first Home Screen.

## Next Steps

1. Ask the user whether "Now" matches local readings better. Then try Android Widgets → Match Icons in Clear and Tinted (Weather now shows live
   data on both devices).
2. Confirm with the user that the notification shade no longer jitters on swipe down.
3. Have the user try resizing the Samsung Weather widget (Home and Today).
4. Consider drag-to-reorder in the Today view edit mode.
5. Add a release keystore (kept outside the repo) and signing config via environment variables.
6. Add unit tests for `placeItems` / `normalize` (pins, overflow, swaps).

## Additional Context

- `run.sh`/`shot.sh` read the device from `ADB_SERIAL`; never commit device addresses.
- A previous build installed as `com.haven.launcher` may still exist on the test device; it is a
  separate app and can be uninstalled by the user.
