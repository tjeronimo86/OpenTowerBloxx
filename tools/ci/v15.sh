#!/bin/bash
# Pruefung der Hoehenzonen aus 1.5: Strasse, Stadt, Ballons, Flugzeuge, Wolkendecke, Weltraum, UFOs, Nacht, Party.
set -x
PKG=de.tonyapps.towerbloxx
OUT=out/verify
mkdir -p "$OUT"
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
run() { adb shell am force-stop $PKG; sleep 2; adb shell am start -n $PKG/.DebugPlayActivity "$@"; }
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global hide_error_dialogs 1
adb shell cmd locale set-app-locales $PKG --locales de
adb logcat -c
adb shell wm size 720x1600; adb shell wm density 280
run --es mode quick --es theme day --ei floors 1; sleep 9; for i in 1 2 3 4 5 6; do shot w$i; sleep 2; done
for f in 35 70 135 150 190 305; do
  n=$(printf %03d $f)
  run --es mode quick --es theme day --ei floors $f; sleep 17; shot d$n-a; sleep 8; shot d$n-b; sleep 8; shot d$n-c
done
run --es mode quick --es theme night --ei floors 12; sleep 17; shot n012
run --es mode party --es theme day --ei floors 14; sleep 18; shot p014
run --es mode party --es theme day --ei floors 120; sleep 18; shot p120
timeout 60 adb logcat -d -s 'TowerGl:*' AndroidRuntime:E > "$OUT/log.txt"
(cd out && zip -qr verify.zip verify)
