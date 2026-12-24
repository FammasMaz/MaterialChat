#!/bin/bash
# The versions take turns on one phone, so a slow machine slows all of them alike.
for turn in 1 2 3 4; do for v in prev new; do
  adb shell cmd uimode night no >/dev/null; adb uninstall com.materialchat >/dev/null 2>&1
  cp apks/$v.apk apks/old.apk; cp apks/$v.apk apks/new-in-use.apk
  echo "##### turn $turn $v"; mkdir -p evidence; VARIANT=$v RACE=yes GLASS_ON=yes timeout 420 python3 probe/stress.py 2>&1 | sed "s/^/$v$turn | /" | grep -E "RACE|Error|Exception|not on screen|FATAL" ; mv evidence "all-$v$turn"
done; done
mkdir -p evidence; for d in all-*; do mkdir -p evidence/$d; cp $d/*.png evidence/$d/ 2>/dev/null; done; exit 0
