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
adb install -r app/build/outputs/apk/release/app-release.apk || exit 1
adb shell pm grant $ID android.permission.POST_NOTIFICATIONS
adb shell am start -n $ID/.MainActivity >/dev/null; sleep 4
adb exec-out screencap -p > /tmp/setup.png
tap "जोड़ना शुरू करें" || bad "no setup button"; sleep 3; adb shell pidof $ID >/dev/null || bad "closed while waiting for the code"
adb shell dumpsys notification --noredact | grep -q "Pair device with pairing code" || bad "no setup notification"
echo "The setup notification is there."
# The rest of the pairing needs a real phone. Its result is this permission:
adb shell pm grant $ID android.permission.WRITE_SECURE_SETTINGS
adb shell appops set $ID PROJECT_MEDIA allow
APK=$(adb shell pm path $ID | sed 's/package://' | tr -d '\r')
adb shell "CLASSPATH=$APK app_process /system/bin $ID.shell.CallTone 150" >/dev/null 2>&1 &
adb shell am start -n $ID/.MainActivity >/dev/null
tap "रिकॉर्डिंग शुरू" || bad "no record button"
(tap "^Start$|^Start now$|^Share screen$" 4 || true)
tap "^Allow$" 12 || echo "no question about debugging"
tap "रोकें और सेव" 30 >/dev/null & sleep 0; kill $! 2>/dev/null
for i in $(seq 1 40); do adb shell dumpsys notification --noredact | grep -q "रिकॉर्डिंग चल रही है" && break; sleep 1; done
echo "recording after $i"; sleep 15; adb exec-out screencap -p > /tmp/recording.png
tap "रोकें और सेव" || bad "no stop button"; sleep 8
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb shell cat /sdcard/ui.xml | grep -oE 'text="[^"]+"' | head -30
FILE=$(adb shell ls /sdcard/Movies/MeetRecorder/ | tr -d '\r' | tail -1); [ -n "$FILE" ] || bad "no file"
adb pull "/sdcard/Movies/MeetRecorder/$FILE" /tmp/out.mp4
ffprobe -v error -show_entries stream=codec_name,width,height,duration,sample_rate -show_entries format=duration,size -of compact /tmp/out.mp4
ffmpeg -hide_banner -i /tmp/out.mp4 -af volumedetect -f null - 2>&1 | grep -E "max_volume|Error|frame=" | tail -3
adb shell ps -A | grep -c app_process; adb shell settings get global adb_enabled
LOUD=$(ffmpeg -hide_banner -i /tmp/out.mp4 -af volumedetect -f null - 2>&1 | grep -oE 'max_volume: -?[0-9]+' | grep -oE '[-0-9]+$')
[ "${LOUD:--99}" -gt -15 ] || bad "the call is not in the recording ($LOUD dB)"
echo "The recording has the picture and the call."
