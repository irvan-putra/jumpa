#!/usr/bin/env bash
set -euo pipefail
PKG=com.vanipy.jumpa
mkdir -p ci/shots
VER=$(sed -n 's/^val appVersionName = "\(.*\)"/\1/p' app/build.gradle.kts)
APK="app/build/outputs/apk/debug/jumpa-v${VER}-debug.apk"
test -f "$APK"
# The emulator is ready when the device says it finished booting, not when the runner starts it.
# The action's own boot check can answer "device offline" while the device is still starting - run
# 52943239903 failed exactly there, twice - so this waits for the device and then for the flag.
adb wait-for-device
for _ in $(seq 1 120); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then break; fi
  sleep 2
done
test "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1"
# Keep the display awake for the whole run. When the screen sleeps, uiautomator answers
# "ERROR: null root node returned by UiTestAutomationBridge" and writes no XML, and every read
# of the screen fails: run 52989469456 got through fourteen screenshots and then died that way,
# with mCurrentFocus=null and the launcher as the focused app.
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 2147483647
adb shell input keyevent KEYCODE_WAKEUP
adb install -r "$APK"
# seed one fictional contact so the system picker has something to pick.
# toybox prints nothing on a successful insert, so the id is queried after.
adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:jumpa-test --bind account_name:s:jumpa-test
RAW_ID=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id | grep -o '[0-9]\+' | tail -1)
echo "seeded raw contact id: $RAW_ID"
adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:"$RAW_ID" --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Uji
python3 ci/handoff_smoke.py
python3 ci/smoke.py
