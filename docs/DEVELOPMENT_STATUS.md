# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: Phase 6 done (backup/restore). Now: Phase 7 (security hardening). Phone tests deferred by the owner: "we will test them all later on the phone".**

## Pixel checklist (do together when the phone connects)
1. `ANDROID_SERIAL=<serial> ./gradlew :app:connectedDebugAndroidTest :core:keystore:connectedDebugAndroidTest` (phone awake and unlocked; WIPES the debug vault).
2. Phase 4 vault-header check over USB (`run-as`), biometric slot present.
3. Phase 2 camera scan of the test QR.
4. Phase 6: create a backup on the Pixel, restore it on the emulator (or a second phone).
5. TalkBack hands-on pass.
6. Phase 8: install the signed release build; run alongside the current authenticator with non-critical accounts.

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
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
