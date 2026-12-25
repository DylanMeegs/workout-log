#!/usr/bin/env bash
set -u
python3 -m http.server 8000 > /dev/null 2>&1 &
adb root; sleep 3; adb wait-for-device
adb reverse tcp:8000 tcp:8000
adb install -r test-apks/muziek.apk && adb install -r test-apks/app.apk
node android/test/test.mjs "$1"; R=$?
# Het ondertekende bestand zelf: installeren en openen met de echte pagina.
adb uninstall nl.workoutlog.app
if adb install app/workout-log.apk | grep -q Success; then
  adb shell am start -W -n nl.workoutlog.app/.MainActivity; sleep 15
  adb exec-out screencap -p > "$1/9-echt.png"
  adb shell pidof nl.workoutlog.app && echo "ok   ondertekende app opent" >> "$1/uitslag.txt" || { echo "FAIL ondertekende app opent" >> "$1/uitslag.txt"; R=1; }
else echo "FAIL ondertekende app installeert" >> "$1/uitslag.txt"; R=1; fi
# Staat online hetzelfde als hier?
L=https://dylanmeegs.github.io/workout-log
for f in app/workout-log.apk index.html sw.js koppeling.gs; do
  curl -fsS "$L/$f?$RANDOM" | cmp -s - "$f" && echo "ok   online: $f" >> "$1/uitslag.txt" || echo "let op, online anders: $f" >> "$1/uitslag.txt"
done
echo "KLAAR $R" >> "$1/uitslag.txt"
exit $R
