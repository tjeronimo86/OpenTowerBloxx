#!/bin/bash
# Pruefung der Neuerungen aus 1.3: normale Daecher, Ergebnisse, Party-Ende, Stadt, Hoehe.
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
CAPS=(10 20 30 40)
for k in 0 1 2 3; do
  run --es mode city --es theme day --ei kind $k --ei floors $((CAPS[k]-1)) --ez plain true
  for n in 1 2 3 4; do sleep 5; shot 1$k-plain-$n; done
done
run --es mode city --es theme day --ei kind 3 --ei floors 38
sleep 40; shot 19-result
run --es mode party --es theme day --ei floors 27
sleep 14; shot 20-party; sleep 35; shot 21-party-result
run --es mode quick --es theme day --ei floors 64
sleep 14; shot 30-quick-64; sleep 4; shot 31-quick-64; sleep 4; shot 32-quick-64
run --es mode time --es theme day
sleep 60; shot 40-time; sleep 20; shot 41-time; sleep 90; shot 42-time
run --es mode challenge --ei level 13 --es theme day --ei floors 30
sleep 20; shot 50-challenge; sleep 20; shot 51-challenge
run --es mode citymap --ez demo true --ei district 1; sleep 8; shot 60-city
adb shell input tap 540 900; sleep 2; shot 61-city-tap
adb shell cmd locale set-app-locales $PKG --locales en
run --es mode hall; sleep 8; shot 70-hall-en
timeout 60 adb logcat -d -s 'TowerGl:*' AndroidRuntime:E > "$OUT/log.txt"
(cd out && zip -qr verify.zip verify)
