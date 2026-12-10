#!/usr/bin/env bash
# The RELEASE build must refuse to open on an emulator (it can't prove a locked, verified system),
# show why, and keep the app's data. Needs: release APK built, one emulator running. Replaces the app there.
set -euo pipefail
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
# Target the EMULATOR by name. Never `adb -e`: that means "any network device" and would also match a phone
# on Wi-Fi debugging (whose real app and vault this script would wipe).
EMU=$($ADB devices | awk '$2=="device" && $1 ~ /^emulator-/{print $1}' | head -1)
[ -n "$EMU" ] || { echo "No emulator running: refusing to run (this script wipes the app on its device)."; exit 3; }
A="$ADB -s $EMU"
dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $A shell cat /sdcard/ui.xml; }
wait_for() { for _ in $(seq 1 ${2:-20}); do dump | grep -q "text=\"$1" && return 0; sleep 1; done; echo "FAIL: waited for '$1'"; dump | grep -oE 'text="[^"]+"' | head -10; exit 1; }
$A uninstall app.projectvault.android >/dev/null 2>&1 || true
$A install app/build/outputs/apk/release/app-release.apk >/dev/null
$A shell input keyevent KEYCODE_WAKEUP
$A shell am start -n app.projectvault.android/.MainActivity >/dev/null
wait_for "Project Vault can't open on this phone"; echo "OK 1/3: release build blocks on an unverifiable device"
dump | grep -q 'text="Your vault has not been deleted.' && echo "OK 2/3: explains that nothing was deleted"
if dump | grep -qE 'text="(Welcome|Locked|Accounts)"'; then echo "FAIL: app content visible behind the block"; exit 1; fi
echo "OK 3/3: no setup, unlock or account screens reachable"
