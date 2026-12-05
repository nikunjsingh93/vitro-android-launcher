#!/bin/sh
# Build, install and launch on a device.
#   ADB_SERIAL  device serial (optional; defaults to the only connected device)
#   VARIANT     Gradle task (default assembleDebug)
#   APK         APK path to install (default the debug APK)
ADB="adb ${ADB_SERIAL:+-s $ADB_SERIAL}"
# R8 on Windows sometimes cannot overwrite a locked classes.dex; start from a clean dex dir.
rm -rf app/build/intermediates/dex/release 2>/dev/null
./gradlew.bat ${VARIANT:-assembleDebug} --console=plain -q > build.log 2>&1 || { grep -E "^e: " build.log | head -30; exit 1; }
$ADB install -r ${APK:-app/build/outputs/apk/debug/app-debug.apk} >/dev/null && \
$ADB shell am start -S -n com.vitro.launcher/.MainActivity >/dev/null && echo installed
