#!/bin/bash
# Pruefung der Neuerungen aus 1.3: Daecher, Balkon, Zeitrennen, Bezirke, Party, Auszeichnungen.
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
run --es mode quick --es theme day
sleep 22; shot 01-quick; sleep 6; shot 02-quick; sleep 6; shot 03-quick
CAPS=(10 20 30 40)
for k in 0 1 2 3; do
  run --es mode city --es theme day --ei kind $k --ei floors $((CAPS[k]-1)) --ei steps 1
  for n in 1 2 3 4 5 6 7 8; do sleep 3; shot 1$k-roof-$n; done
done
run --es mode quick --es theme day --ei floors 120
sleep 20; shot 20-quick-120
run --es mode time --es theme day
sleep 15; shot 30-time; sleep 5; shot 31-time; sleep 40; shot 32-time
run --es mode party --es theme day
sleep 25; shot 40-party; sleep 60; shot 41-party-end
run --es mode partymenu; sleep 8; shot 42-partymenu
run --es mode citymap; sleep 8; shot 50-city-empty
run --es mode citymap --ez demo true; sleep 8; shot 51-city
run --es mode citymap --ez demo true --ei district 1; sleep 8; shot 52-city-harbour
adb shell input swipe 500 2000 500 600 300; sleep 2; shot 53-city-scrolled
run --es mode hall; sleep 8; adb shell input swipe 500 2000 500 400 300; sleep 2; shot 60-awards
run --es mode quick --es theme night --ei floors 14
sleep 20; shot 70-night
run --es mode menu --es theme day; sleep 8; shot 80-menu
timeout 60 adb logcat -d -s 'TowerGl:*' AndroidRuntime:E > "$OUT/log.txt"
(cd out && zip -qr verify.zip verify)
