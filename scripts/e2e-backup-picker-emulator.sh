#!/usr/bin/env bash
# Backup through the REAL system file picker (the instrumented tests stub it). Emulator only.
# Checks: a successful save is recorded and the file has content;
# a failed attempt (backup password = master password) leaves no empty file behind.
set -uo pipefail
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
# Target the EMULATOR by name. Never `adb -e`: that also matches a phone on Wi-Fi debugging.
EMU=$($ADB devices | awk '$2=="device" && $1 ~ /^emulator-/{print $1}' | head -1)
[ -n "$EMU" ] || { echo "No emulator running: refusing to run (this script wipes the app on its device)."; exit 3; }
A="$ADB -s $EMU"
dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $A shell cat /sdcard/ui.xml; }
has() { dump | grep -q "text=\"$1"; }
tap() { local b; b=$(dump | grep -oE "text=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1)
  [ -n "$b" ] || { echo "FAIL: '$1' not on screen"; dump | grep -oE 'text="[^"]+"' | head -12; exit 1; }
  set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g'); $A shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); }
wait_for() { for _ in $(seq 1 ${2:-30}); do has "$1" && return 0; sleep 1; done; echo "FAIL: waited for '$1'"; dump | grep -oE 'text="[^"]+"' | head -12; exit 1; }
backup_files() { $A shell ls /sdcard/Download/ 2>/dev/null | grep -c pvbak; }
clear_field() { $A shell input keyevent KEYCODE_MOVE_END; for _ in $(seq 1 40); do $A shell input keyevent KEYCODE_DEL; done; }
create_backup() { tap "Backup password"; clear_field; $A shell input text "$1"; tap "Type it again"; clear_field; $A shell input text "$1"; $A shell input keyevent KEYCODE_BACK; tap "Create backup file"; wait_for "SAVE" 15; tap "SAVE"; }

$A uninstall app.projectvault.android >/dev/null 2>&1; $A install app/build/outputs/apk/debug/app-debug.apk >/dev/null
$A shell 'rm -f /sdcard/Download/project-vault-backup-*'
$A shell input keyevent KEYCODE_WAKEUP; $A shell am start -n app.projectvault.android/.MainActivity >/dev/null
wait_for "Welcome"; tap "Continue"; wait_for "Create your master password"
tap "Master password"; $A shell input text masterpass1234; tap "Type it again"; $A shell input text masterpass1234; $A shell input keyevent KEYCODE_BACK
tap "Continue"; wait_for "Before you start"; tap "I understand my password can't be recovered."; tap "Create vault"
for _ in $(seq 1 30); do has "Not now" && { tap "Not now"; break; }; has "Accounts" && break; sleep 1; done
wait_for "Accounts"; tap "Security"; wait_for "Backup &amp; restore"; tap "Backup &amp; restore"; wait_for "Create an encrypted backup"

create_backup masterpass1234
wait_for "Use a different password from your master password." 20; sleep 2
[ "$(backup_files)" = 0 ] && echo "OK 1/2: failed attempt left no empty file behind" || { echo "FAIL: leftover file:"; $A shell ls -l /sdcard/Download/; exit 1; }

create_backup backuppass5678
wait_for "Last backup: " 30   # "No backup yet." changes to the save time only on a checked save
# (The confirmation text itself is checked by BackupRestoreFlowTest: uiautomator dumps don't show it reliably.)
SIZE=$($A shell stat -c %s /sdcard/Download/project-vault-backup-*.pvbak | head -1 | tr -d '\r')
[ "${SIZE:-0}" -gt 0 ] && echo "OK 2/2: saved and checked through the real picker; file has content ($SIZE bytes)" || { echo "FAIL: empty file"; exit 1; }
