#!/bin/bash
# Pruefung des Startlogos: Kaltstart, Uebergang ins Menue, Ueberspringen per Tipp.
set -x
PKG=de.tonyapps.towerbloxx
OUT=out/verify
mkdir -p "$OUT"
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global hide_error_dialogs 1
adb shell cmd locale set-app-locales $PKG --locales de
adb shell wm size 720x1600; adb shell wm density 280
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c
# Erster Start: danach muss "Was ist neu" kommen
adb shell am start -W -n $PKG/.MainActivity; sleep 12; shot 1-neuigkeiten
# Kaltstart als Video, daraus Einzelbilder
adb shell am force-stop $PKG; sleep 2
adb shell screenrecord --time-limit 12 /sdcard/s.mp4 & sleep 1
adb shell am start -W -n $PKG/.MainActivity; wait
adb pull /sdcard/s.mp4 "$OUT/start.mp4"; shot 2-menue
# Ueberspringen: mehrmals unterhalb der Knoepfe tippen, dort liegt im Menue kein Knopf
adb shell am force-stop $PKG; sleep 2
adb shell screenrecord --time-limit 10 /sdcard/t.mp4 & sleep 1
adb shell "am start -W -n $PKG/.MainActivity; for i in 1 2 3 4 5 6 7 8 9 10; do input tap 360 1400; done"; wait
adb pull /sdcard/t.mp4 "$OUT/tipp.mp4"; shot 3-tipp
timeout 60 adb logcat -d -s 'TowerGl:*' AndroidRuntime:E > "$OUT/log.txt"
(cd out && zip -qr verify.zip verify)
