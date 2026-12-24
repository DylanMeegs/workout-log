#!/usr/bin/env bash
set -u
python3 -m http.server 8000 > /dev/null 2>&1 &
adb root; sleep 3; adb wait-for-device
adb reverse tcp:8000 tcp:8000
adb install -r test-apks/muziek.apk && adb install -r test-apks/app.apk
node android/test/test.mjs "$1"
