#!/bin/bash
# On an Android 16 emulator: records the screen with a tone that plays like a call, and checks the file.
set -uo pipefail
ID=io.github.tahirmansuri.meetrecorder; words() { adb shell uiautomator dump /sdcard/ui.xml; adb shell cat /sdcard/ui.xml | grep -oE '(text|content-desc)="[^"]+"' | head -40; }
bad() { echo "FAIL $1"; words; adb logcat -d -b crash | tail -40; adb logcat -d | grep -iE "meetrec|AndroidRuntime" | tail -40; exit 1; }
tap() {     # presses the button with this text, waiting for it
  for i in $(seq 1 "${2:-20}"); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull -q /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    P=$(python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as t
try:
    for n in t.parse('/tmp/ui.xml').iter('node'):
        if re.search(sys.argv[1], n.get('text','')):
            a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
except Exception: pass
PY
)
    if [ -n "$P" ]; then adb shell input tap $P; echo "pressed: $1"; return 0; fi
    sleep 1
  done
  return 1
}
shot() {      # a small picture in the log
  adb exec-out screencap -p > /tmp/shot.png; ffmpeg -v error -y -i /tmp/shot.png -vf scale=400:-1 -q:v 6 /tmp/shot.jpg
  echo "PICTURE $1"; base64 -w 4000 /tmp/shot.jpg | sed 's/^/PART /'; echo "PICTURE-END"
}
adb install -r app/build/outputs/apk/release/app-release.apk || exit 1
adb shell pm grant $ID android.permission.POST_NOTIFICATIONS
adb shell am start -n $ID/.MainActivity >/dev/null; sleep 4
shot setup
tap "Start connecting" || bad "no setup button"; sleep 3; adb shell pidof $ID >/dev/null || bad "closed while waiting for the code"
adb shell dumpsys notification --noredact | grep -q "Pair device with pairing code" || bad "no setup notification"
echo "The setup notification is there."
# Real pairing: open the page with the code, read the code from the screen, and hand it to the app.
adb root; sleep 3; adb wait-for-device
adb shell settings put global adb_wifi_enabled 1; tap "^Allow$" 6 || true
send() { adb shell am start-foreground-service -n $ID/.PairService --ez keep true --es code "$1" >/dev/null; }
page() {
  adb shell am force-stop com.android.settings; adb shell settings put global development_settings_enabled 1
  adb shell am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS >/dev/null; sleep 4
  for swipe in $(seq 1 14); do tap "^Wireless debugging$" 1 && break; adb shell input swipe 540 1700 540 900 400; sleep 1; done
  sleep 3; tap "^Pair device with pairing code$" 15 || bad "no pairing page"; sleep 4
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; CODE=$(adb shell cat /sdcard/ui.xml | grep -oE 'text="[0-9]{6}"' | grep -oE '[0-9]{6}' | head -1); echo "code: ${CODE:-none}"; [ -n "$CODE" ] || { words; adb shell settings get global adb_wifi_enabled; adb shell dumpsys wifi | grep -m2 "mWifiInfo\|Wi-Fi is"; adb logcat -d -s MeetRecorder:*; bad "no code on the page"; }
}
allowed() { adb shell dumpsys package $ID | grep -q "WRITE_SECURE_SETTINGS: granted=true"; }
allowed && bad "the permission was there before pairing"
send 000000; sleep 4; allowed && bad "a code without a page was accepted"
page; send "$CODE"
for i in $(seq 1 40); do allowed && break; sleep 1; done
adb wait-for-device; allowed || { adb logcat -d -s MeetRecorder:* | tail -30; adb shell dumpsys notification --noredact | grep -A2 "android.title\|android.bigText" | tail -12; bad "pairing did not finish"; }
adb logcat -d -s MeetRecorder:I | grep MeetRecorder: ; echo "PAIRED after $i seconds"; sleep 12; adb wait-for-device
adb shell am force-stop com.android.settings
adb shell appops set $ID PROJECT_MEDIA allow
APK=$(adb shell pm path $ID | sed 's/package://' | tr -d '\r')
adb shell "CLASSPATH=$APK app_process /system/bin $ID.shell.CallTone 150" >/dev/null 2>&1 &
adb shell am start -n $ID/.MainActivity >/dev/null
tap "Start recording" || bad "no record button"
(tap "^Start$|^Start now$|^Share screen$" 4 || true)
tap "^Allow$" 12 || echo "no question about debugging"
tap "Stop and save" 30 >/dev/null & sleep 0; kill $! 2>/dev/null
for i in $(seq 1 40); do adb shell dumpsys notification --noredact | grep -q "Recording in progress" && break; sleep 1; done
echo "recording after $i"; sleep 15; shot recording
tap "Stop and save" || bad "no stop button"; sleep 8
shot home-light; adb shell cmd uimode night yes; sleep 3; shot home-dark
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; P=$(adb shell cat /sdcard/ui.xml | python3 -c '
import re,sys,xml.etree.ElementTree as t
for n in t.fromstring(sys.stdin.read()).iter("node"):
    if n.get("content-desc")=="Settings":
        a=list(map(int,re.findall(r"\d+",n.get("bounds")))); print((a[0]+a[2])//2,(a[1]+a[3])//2)')
adb shell input tap $P; sleep 2; shot settings-dark; adb shell cmd uimode night no; adb shell input keyevent BACK; sleep 2
FILE=$(adb shell ls /sdcard/Movies/MeetRecorder/ | tr -d '\r' | tail -1); [ -n "$FILE" ] || bad "no file"
adb pull "/sdcard/Movies/MeetRecorder/$FILE" /tmp/out.mp4
ffprobe -v error -show_entries stream=codec_name,width,height,duration,sample_rate -show_entries format=duration,size -of compact /tmp/out.mp4
ffmpeg -hide_banner -i /tmp/out.mp4 -af volumedetect -f null - 2>&1 | grep -E "max_volume|Error|frame=" | tail -3
adb shell ps -A | grep -c app_process; adb shell settings get global adb_enabled
LOUD=$(ffmpeg -hide_banner -i /tmp/out.mp4 -af volumedetect -f null - 2>&1 | grep -oE 'max_volume: -?[0-9]+' | grep -oE '[-0-9]+$')
[ "${LOUD:--99}" -gt -15 ] || bad "the call is not in the recording ($LOUD dB)"
echo "The recording has the picture and the call."
