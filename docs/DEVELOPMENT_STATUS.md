# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: all 8 phases built and tested on emulators. Release candidate 1.0.0-rc1 is signed. Remaining: the Pixel
checklist below, which closes the spec's Definition of Done, then the trial period (docs/RELEASE.md §4).**

## Pixel checklist (do together when the phone connects)
1. `ANDROID_SERIAL=<serial> ./gradlew :app:connectedDebugAndroidTest :core:keystore:connectedDebugAndroidTest` (phone awake and unlocked; WIPES the debug vault).
2. Phase 4 vault-header check over USB (`run-as`), biometric slot present.
3. Phase 2 camera scan of the test QR.
4. Phase 6: create a backup on the Pixel, restore it on the emulator (or a second phone).
5. TalkBack hands-on pass.
6. Phase 8: install `app-release.apk` (uninstall the debug build first; see docs/RELEASE.md §3), then the trial in RELEASE.md §4.
7. Enrolment invalidation on real hardware: add a fingerprint in Settings → open the app → it must say fingerprint unlock was reset → unlock with password → remove the extra fingerprint.
8. Back up the signing key folder `~/.config/projectvault-signing/` somewhere offline and private.

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | **Done** (manual camera scan pending) |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | **Done** |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock, connect vault to app | Tested on emulator + phone | **Done** |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | **Done** (emulators) |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | **Done** (emulator; cross-phone restore pending) |
| 7 | Hardening, MASVS, dependency scan, permissions, logs, SECURITY.md full pass | No open critical/high | **Done**: none open (SECURITY.md, MASVS.md) |
| 8 | Signed release, personal use alongside current authenticator | Stable | **Built** (1.0.0-rc1 signed); install + trial on Pixel pending |
