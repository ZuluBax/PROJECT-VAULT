#!/usr/bin/env bash
# End-to-end biometric test on an EMULATOR with a fingerprint enrolled (Settings > Security > Fingerprint,
# touches simulated with `adb emu finger touch 1`). Drives the real app and the real system prompt:
# setup -> turn on fingerprint -> leave app (auto-lock) -> unlock with fingerprint.
# WIPES the debug app's data on the emulator. Needs: debug APK built, one emulator running.
set -euo pipefail
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
# Target the EMULATOR by name. Never `adb -e`: that means "any network device" and would also match a phone
# on Wi-Fi debugging (whose real app and vault this script would wipe).
EMU=$($ADB devices | awk '$2=="device" && $1 ~ /^emulator-/{print $1}' | head -1)
[ -n "$EMU" ] || { echo "No emulator running: refusing to run (this script wipes the app on its device)."; exit 3; }
A="$ADB -s $EMU"
APK=${APK:-app/build/outputs/apk/debug/app-debug.apk}  # APK=app/build/outputs/apk/release/app-release.apk to test the release build
PW=emulatortest1234

dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $A shell cat /sdcard/ui.xml; }
has() { dump | grep -q "text=\"$1\""; }
tap() { # tap the first element whose text is exactly $1 (or whose resource-id ends with $1 when $2=id)
  local attr="text"; [ "${2:-}" = id ] && attr="resource-id"
  local b; b=$(dump | grep -oE "$attr=\"[^\"]*$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1)
  [ -n "$b" ] || { echo "FAIL: '$1' not on screen"; dump | grep -oE 'text="[^"]+"' | head -15; exit 1; }
  set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g'); $A shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 ))
}
wait_for() { for _ in $(seq 1 ${2:-30}); do has "$1" && return 0; sleep 1; done; echo "FAIL: waited for '$1'"; dump | grep -oE 'text="[^"]+"' | head -15; exit 1; }
finger() { sleep 2; $A emu finger touch 1 >/dev/null; sleep 1; $A emu finger remove 1 >/dev/null 2>&1 || true; }

$A uninstall app.projectvault.android >/dev/null 2>&1 || true  # debug and release have different signatures
$A install "$APK" >/dev/null
$A shell input keyevent KEYCODE_WAKEUP; $A shell wm dismiss-keyguard || true
$A shell am start -n app.projectvault.android/.MainActivity >/dev/null
wait_for "Welcome"; tap "Continue"
wait_for "Create your master password"
tap "Master password"; $A shell input text "$PW"
tap "Type it again"; $A shell input text "$PW"; $A shell input keyevent KEYCODE_BACK
tap "Continue"
wait_for "Before you start"; tap "I understand my password can't be recovered."; tap "Create vault"
wait_for "Unlock with fingerprint?" 30; tap "Turn on"
finger
wait_for "Accounts" 20; echo "OK 1/3: setup with fingerprint enrolment"
$A shell input keyevent KEYCODE_HOME; sleep 3
$A shell am start -n app.projectvault.android/.MainActivity >/dev/null
wait_for "Unlock Project Vault" 10; echo "OK 2/3: auto-locked after leaving the app; fingerprint prompt shown automatically"
finger
wait_for "Accounts" 20; echo "OK 3/3: unlocked with fingerprint"
# Smoke-test every main screen (catches release-build shrinking problems, e.g. navigation routes).
tap "Security"; wait_for "Backup &amp; restore" 10; $A shell input keyevent KEYCODE_BACK
tap "Settings"; wait_for "Appearance" 10; $A shell input keyevent KEYCODE_BACK
tap "Add account"; wait_for "Enter setup key manually" 10; tap "Enter setup key manually"; wait_for "Enter setup key" 10
$A shell input keyevent KEYCODE_BACK; $A shell input keyevent KEYCODE_BACK
wait_for "Accounts" 10; echo "OK 4/4: Security, Settings, Add account and manual entry screens all open"
