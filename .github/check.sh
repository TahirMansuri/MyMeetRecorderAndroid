#!/bin/bash
# On an Android emulator: plays a tone like a call and checks that the test hears it.
set -uo pipefail
adb install -r app/build/outputs/apk/debug/app-debug.apk
APK=$(adb shell pm path io.github.tahirmansuri.meetrecorder.test | sed 's/package://' | tr -d '\r')
P=io.github.tahirmansuri.meetrecorder.shell; F=/data/local/tmp/test
adb shell "rm -rf $F; mkdir -p $F"
adb shell "CLASSPATH=$APK app_process /system/bin $P.CallTone 75" > /tmp/tone.txt 2>&1 &
sleep 3
adb shell "CLASSPATH=$APK app_process /system/bin $P.SoundTest $F"
echo "REPORT"; adb shell cat $F/report.json; echo "TONE"; cat /tmp/tone.txt
adb shell monkey -p io.github.tahirmansuri.meetrecorder.test 1 >/dev/null; sleep 5
if adb shell pidof io.github.tahirmansuri.meetrecorder.test; then echo "The app opened."; else echo "FAIL the app closed"; adb logcat -d -b crash | tail -30; exit 1; fi
adb shell cat $F/report.json | python3 -c '
import json, sys
others = json.load(sys.stdin).get("others", [])
for other in others: print("other side:", other)
sys.exit(0 if others and others[-1].get("loudest", 0) > 20 else 1)' || { echo "FAIL the call was not heard"; exit 1; }
