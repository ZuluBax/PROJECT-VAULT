#!/usr/bin/env bash
# Run AFTER e2e-biometric-emulator.sh. Enrols another fingerprint (which must destroy the app's Keystore key),
# then checks the app explains it, unlocks with the master password, and turns fingerprint unlock off cleanly.
set -euo pipefail
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
# Target the EMULATOR by name. Never `adb -e`: that means "any network device" and would also match a phone
# on Wi-Fi debugging (whose real app and vault this script would wipe).
EMU=$($ADB devices | awk '$2=="device" && $1 ~ /^emulator-/{print $1}' | head -1)
[ -n "$EMU" ] || { echo "No emulator running: refusing to run (this script wipes the app on its device)."; exit 3; }
A="$ADB -s $EMU"
PW=emulatortest1234
dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $A shell cat /sdcard/ui.xml; }
has() { dump | grep -q "text=\"$1"; }
tap() { local b; b=$(dump | grep -oE "text=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1)
  [ -n "$b" ] || { echo "FAIL: '$1' not on screen"; dump | grep -oE 'text="[^"]+"' | head -15; exit 1; }
  set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g'); $A shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); }
wait_for() { for _ in $(seq 1 ${2:-30}); do has "$1" && return 0; sleep 1; done; echo "FAIL: waited for '$1'"; dump | grep -oE 'text="[^"]+"' | head -15; exit 1; }

# 1. Enrol a second fingerprint in Android Settings.
$A shell input keyevent KEYCODE_HOME
$A shell am start -a android.settings.FINGERPRINT_ENROLL >/dev/null; sleep 3
$A shell input text 1111; $A shell input keyevent 66; sleep 3
tap "NEXT"; sleep 2
for _ in $(seq 1 12); do $A emu finger touch 2 >/dev/null; sleep 1.2; $A emu finger remove 2 >/dev/null 2>&1 || true; sleep 0.8; done
wait_for "Fingerprint added" 10; tap "DONE"; echo "OK 1/4: second fingerprint enrolled"

# 2. Open the app: the key is gone, so it must say so (no crash, no prompt that can't work).
$A shell am start -n app.projectvault.android/.MainActivity >/dev/null
for _ in $(seq 1 15); do has "Fingerprint unlock was reset" && break; if has "Unlock Project Vault"; then
  echo "NOT ENFORCED: the key survived a new fingerprint. Emulator software Keystores don't enforce"
  echo "setInvalidatedByBiometricEnrollment; real phones do. Re-test this on a real phone."; exit 2; fi; sleep 1; done
wait_for "Fingerprint unlock was reset" 1; echo "OK 2/4: app explains the reset"

# 3. Master password still works.
tap "Master password"; $A shell input text "$PW"; $A shell input keyevent KEYCODE_BACK
tap "Unlock"; wait_for "Accounts" 20; echo "OK 3/4: unlocked with master password"

# 4. The dead slot was removed and the user is told; biometrics can be turned on again.
tap "Security"; wait_for "Turn on" 10; echo "OK 4/4: fingerprint unlock shows as off and can be turned on again"
