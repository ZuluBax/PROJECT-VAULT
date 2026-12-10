# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: Phase 5 done on emulators (full UI). Next: Phase 6, encrypted backup and restore.**

Done in Phase 5: search, auto-hide, sensitive clipboard, letter icons, manage (rename/colour/reorder/delete),
Settings (theme/reveal/clipboard/auto-lock/About), tapjacking filter, accessibility labels + contrast tests,
vault body v2 with v1 upgrade.

Still open:
- **Pixel not visible over USB this session** (not in adb, not in lsusb: cable/port problem). Phase 5 tests not yet run on it,
  and the Phase 4 vault-header check is still pending. Run: `ANDROID_SERIAL=<serial> ./gradlew :app:connectedDebugAndroidTest`.
- Hands-on TalkBack pass on the Pixel (automated label checks are done).
- Android 10 Keystore key path unverified (emulator has no fingerprint): Phase 7.
- Phase 2 manual camera scan. App ID domain check (ADR 0009). Windows laptop setup. Play items in Phase 8.
- Phase 6 note: the system file picker sends the app to the background, so auto-lock must not interrupt backup/restore.

## Next actions (Phase 6)
1. Backup format (`PVBK`): separate backup password (12+ chars, must differ from the master), Argon2id, AES-256-GCM, fresh salt + nonce, header as AAD.
2. Export via the system file picker (no storage permission); restore: validate → password → decrypt in memory → summary → confirm → verified swap.
3. Tests: corrupt/tampered/wrong-password backups never touch the current vault; restore on a second emulator.

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | **Done** (manual camera scan pending) |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | **Done** |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock, connect vault to app | Tested on emulator + phone | **Done** |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | **Done** (emulators; Pixel run pending) |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | Next |
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
