#!/bin/sh
# usage: shot.sh name  -> captures the device screen to shots/name.png (ADB_SERIAL picks the device)
mkdir -p shots
adb ${ADB_SERIAL:+-s $ADB_SERIAL} exec-out screencap -p > shots/$1.png
