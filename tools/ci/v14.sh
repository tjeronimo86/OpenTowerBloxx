#!/bin/bash
# Kurze Pruefung des neuen Looks aus 1.4: Viertel, Hoehen, Nacht, Party, Dach, Weltraum.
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
# Kleinere Aufloesung: der Software-Renderer schafft sonst nur wenige Bilder je Sekunde
adb shell wm size 540x1200; adb shell wm density 210
run --es mode menu --es theme day; sleep 14; shot 00-menu
run --es mode challenge --es theme day --ei level 3; sleep 12; shot 01-start; sleep 10; shot 02; sleep 10; shot 03
run --es mode quick --es theme day --ei floors 9; sleep 14; shot 10; sleep 5; shot 11; sleep 5; shot 12
run --es mode quick --es theme day --ei floors 28; sleep 14; shot 20; sleep 5; shot 21
run --es mode quick --es theme day --ei floors 70; sleep 14; shot 30
run --es mode quick --es theme day --ei floors 190; sleep 14; shot 31
run --es mode quick --es theme night --ei floors 6; sleep 16; shot 40-night
run --es mode time --es theme day; sleep 26; shot 45-time
run --es mode city --es theme day --ei kind 1 --ei floors 19; sleep 12; shot 46-roof; sleep 3; shot 47-roof
run --es mode party --es theme day --ei floors 5; sleep 16; shot 50-party; sleep 6; shot 51-party
# Laengeres Spiel am Stueck: Anzeigen, Schattenabschaltung auf langsamen Geraeten, Ergebnis
run --es mode quick --es theme day --ei steps 2; sleep 60; shot 60-long; sleep 20; shot 61-long; sleep 20; shot 62-long
timeout 60 adb logcat -d -s 'TowerGl:*' AndroidRuntime:E > "$OUT/log.txt"
(cd out && zip -qr verify.zip verify)
