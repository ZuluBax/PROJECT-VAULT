# Changelog

Versions 1.0.0-rc1 to 1.0.0-rc8 below were development builds that were wrongly labelled "release candidate".
From 0.9.0-beta.1 the app uses beta versions until it is genuinely ready for the public.

## 0.9.0-beta.2 (2026-12-12): TalkBack pass
- Screen readers: "Show code", "Hide code", "Copy code" and "Manage" now say which account they belong to.
- Screen readers: the code is no longer re-read every second. Only a new code is announced, and the countdown
  is read once, in full words.
- Screen readers: each password field's Show button says which password it reveals. Screen titles are headings.
- Screen readers: errors (wrong password, failed backup or restore, bad setup key) are now spoken when they appear.
- Checked from the accessibility tree by new on-device tests (ScreenReaderTest). Not yet listened to on a real
  phone with TalkBack on.

## 0.9.0-beta.1 (2026-12-11): renamed to beta
- Same app as 1.0.0-rc8, renamed to show that Project Vault is still in development. Installs over any earlier
  build and keeps your accounts.

## 1.0.0-rc8 (2026-12-11): tester fixes and clearer wording
- Fixed (tester report): restoring into an empty vault warned "This will replace your current 0 accounts".
  The warning and the red "Replace my accounts" button now appear only when accounts would be replaced.
- Fixed (tester report): after too many wrong passwords, closing and reopening the app hid the wait timer
  and re-enabled Unlock. Attempts made then were refused without being checked, so they didn't count, which
  looked like a loophole. The unlock screen now always shows the remaining wait and keeps Unlock disabled.
- Clearer wording in the "backup saved" message (feedback from a tester): it now says "Backup saved and
  checked. It's in your Download folder, called …" and explains where to keep the file and its password.
- "Save somewhere else (cloud, SD card)…" is now "Choose where to save…", with a short tip on reaching Google
  Drive or an SD card from the file picker's ☰ menu (the picker opens on phone storage, not the cloud).
- Auto-lock is now set only in the Security centre (it appeared in both Settings and the Security centre).
- Spelling and grammar pass over every message in the app (for example "Locks 1 minute after you leave the
  app", "A few random words work well", clearer delete-account and erase-vault warnings).
- Full wording review (86 approved changes): plainer, more consistent text on every screen, "fingerprint
  unlock" used throughout, less jargon in the security screens, and the wait timer now says "1 second" and
  "1 minute" instead of "1 seconds" and "1 minutes".

## 1.0.0-rc7 (2026-12-11): reliable backups
- Fixed: on some phones (seen on a OnePlus with ColorOS) creating a backup did nothing, with no file and no
  message. The vault could lock while the file picker was open, and the save then failed silently.
- New "Save backup to this phone" button saves straight to Downloads without the file picker, so it can't be
  interrupted and the file is always easy to find. "Save somewhere else (cloud, SD card)…" is still there.
- Every backup attempt now ends with a clear message, including when the vault locked.
- You can no longer back up an empty vault: the app says there's nothing to back up yet.

## 1.0.0-rc6 (2026-12-10): security hardening
- Stronger passwords: weak or very common master/backup passwords are now refused, with a live strength
  meter and a nudge toward passphrases.
- Locks the moment the screen turns off (not only when you leave the app).
- Optional "erase after N wrong passwords" for a lost/stolen phone (off by default; needs a backup).
- Optional "Maximum" encryption strength (slower unlock, harder to guess) in Security.

## 1.0.0-rc5 (2026-12-10): penetration test and a memory-hygiene fix
- Ran a full penetration test (docs/PENTEST.md): every attack that doesn't need root with the app
  already unlocked was resisted, including all attacks available to ordinary malware on the phone.
- Fix: a revealed code is now generated once per 30-second step instead of every second, cutting how
  many copies of a secret sit in memory while a code is on screen (measured 61 → 5 over a minute).

## 1.0.0-rc4 (2026-12-10): import and security report
- Import from Google Authenticator (scan its export QR codes, multi-code exports supported), Aegis and 2FAS
  (plain or password-protected files). Preview first; duplicates and unsupported codes are listed and skipped;
  offers to delete the export file and to make a fresh backup.
- Security report (Security → Security report): live checks of the phone, permissions, backup setting,
  screen protection, vault strength, fingerprint key, backup freshness and auto-lock.

## 1.0.0-rc3 (2026-12-10): backup clarity
- After a backup, the message names the exact file and where it was saved (e.g. "Downloads on this phone" or "Google Drive"), because the file picker can open on a different location than expected.
- If a backup attempt fails after a file was picked, the empty file is deleted instead of being left behind.

## 1.0.0-rc2 (2026-12-10): rooted-device block
- The release app refuses to open on a phone whose security chip can't prove a locked bootloader and genuine
  system (the usual signs of rooting). It explains why, deletes nothing, and offers "Check again". Fully offline.
- Debug builds show a warning instead (so development on emulators keeps working).

## 1.0.0-rc1 (2026-12-10): Phases 7–8, hardening and signed release candidate
- Fixes from security testing: the fingerprint prompt is only prepared while the unlock screen is visible; key storage is described honestly on phones without secure hardware; an unlock can no longer be cut short by the screen changing; the "fingerprint was turned off" notice is now shown; tapping the "I understand" label ticks the box.
- Guava pinned to 33.8.0-android (CVE-2026-102554; not reachable, fixed anyway).
- Signed release build (APK + App Bundle); signing key kept outside the repo and Google Drive.
- Documents: MASVS self-assessment, full security report, compliance check, draft privacy notice, release guide, dependency check and emulator end-to-end scripts.

## 0.6.0 (unreleased): Phase 6, encrypted backup and restore
- Security → Backup & restore: encrypted backup file with its own password (must differ from the master), saved wherever you choose, then re-read and checked.
- Restore: pick the file, enter the backup password, see what's inside, confirm. Replaces the accounts; a failure changes nothing.
- Reminder on the accounts screen until the first backup exists. Setup now mentions restoring when moving phones.

## 0.5.0 (unreleased): Phase 5, full interface
- Dashboard: search, letter icons, codes auto-hide (10/30/60 s, default 30), copy with sensitive clipboard cleared after 15/30/60 s, Lock button.
- Manage account: rename, icon colour, reorder, delete with a warning.
- Settings: theme (system/light/dark), reveal time, clipboard time, auto-lock, About.
- Accessibility: spoken labels everywhere, digit-by-digit code reading, WCAG AA contrast (tested).
- Security: ignores taps while another app covers the screen (tapjacking).
- Vault body format version 2 (icon colours); version 1 vaults still open.
- Fix: deleting an account could leave a blank screen.

## 0.4.0 (unreleased): Phase 4, unlock, biometrics and auto-lock
- Setup flow: welcome, master password (12+ characters, typed twice), no-recovery warning that must be acknowledged, optional fingerprint/face unlock.
- Accounts are now saved in the encrypted vault (replaces the Phase 2 in-memory list).
- Unlock with password or strong biometrics (Android Keystore key in StrongBox on Pixel, fingerprint needed for every use, destroyed by new enrolments). Dead biometric keys are cleaned up after a password unlock.
- Wrong-password throttling; auto-lock (immediately / 30 s / 1 min / 5 min; default immediately); Lock button.
- Security centre: turn biometrics on (needs the password) or off, change master password, auto-lock choice, lock now.
- Security fix during development: the vault body now authenticates the entire header.

## 0.3.0 (unreleased): Phase 3, encryption engine
- `:core:crypto`: Argon2id (Bouncy Castle 1.87, 64 MiB / 2 passes, benchmarked on a Pixel 8 Pro), AES-256-GCM with a fresh random nonce per encryption, NFC password encoding.
- `:core:vault`: encrypted vault file (password slot wrapping a random vault key, room for a biometric slot), binary account list, atomic + verified writes, change password, wipe on lock, 12-character password rule.
- The app still keeps accounts in memory: the vault is connected in Phase 4, together with the unlock screen.

## 0.2.0 (unreleased): Phase 2, code engine and adding accounts
- RFC 6238 TOTP engine (SHA-1/256/512, 6/8 digits, 10–300 s periods), RFC 4648 Base32, strict `otpauth://` parser.
- Add accounts by QR scan (CameraX + zxing-cpp, offline) or by typing the setup key; preview before saving.
- Dashboard: codes hidden by default, revealed one at a time with a countdown, hidden again when you leave the app.
- Accounts are kept **in memory only** in this version (lost when the app closes); the encrypted vault comes in Phase 3.
- Security: the setup-key field uses a password keyboard (no autocorrect learning) and blocks copying out; names with hidden/control characters are rejected; secrets never go into saved state.

## 0.1.0 (unreleased): Phase 1 project skeleton
- Gradle project: `:app`, `:core:crypto`, `:core:totp`, `:core:vault`, `:core:keystore`. Min Android 10 (API 29), targets Android 17 (API 37).
- Application ID and code package: `app.projectvault.android` (ADR 0009).
- Compose navigation skeleton for the 7 spec screens (placeholders that say which phase fills them).
- Security: screenshot blocking on all screens, Android backup and device transfer disabled, a build gate that fails on INTERNET or unexpected exported components, release log stripping, and dependency checksum verification.
