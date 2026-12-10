# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: Phase 2 done (code engine + adding accounts), except one on-phone test run. Next: Phase 3, the encryption engine.**

Done in Phase 2:
- `:core:totp`: TOTP/HOTP, Base32, `ProvisioningValidator`, `OtpAuthUriParser` (43 unit tests, RFC vectors, 8/8 mutation checks).
- `:core:vault`: `Account` model. `:app`: dashboard (hidden codes), add-account choice, manual entry, QR scanner, preview.
- CameraX (`camera-compose`, ADR 0010) + zxing-cpp 3.2.2; CAMERA is the only permission.
- Accounts are **in memory only** (`InMemoryAccountRepository`) until the Phase 3 vault replaces it.

Still open from Phase 2:
- **Run the on-device UI tests with the Pixel unlocked** (they failed only because the phone was locked): `ANDROID_SERIAL=<your phone serial from adb devices> ./gradlew :app:connectedDebugAndroidTest` with the screen on.
- **Manual camera test on the Pixel**: scan the test QR (public example key `JBSWY3DPEHPK3PXP`, "Example Co") and compare the code with another authenticator or `oathtool`.

Earlier notes still true:
- App ID `app.projectvault.android` (ADR 0009). The matching domain is owned by someone else: re-check before the first Play upload.
- Windows laptop not set up (see README). Google Play items deferred to Phase 8.

## Next actions (Phase 3, encryption engine: approved design in ARCHITECTURE.md §3)
1. Add Bouncy Castle (ADR 0004); Argon2id wrapper tested against RFC 9106 vectors.
2. **Benchmark Argon2id (64 MiB) on the Pixel 8 Pro**; switch to Argon2Kt if it misses ~1 s.
3. AES-256-GCM + DEK wrap/unwrap with AAD; vault file format; atomic writes; tamper/nonce/interruption tests (R4, R15, R16).
4. Replace `InMemoryAccountRepository` with the vault-backed one (still password-less until Phase 4 wires unlock).

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | **Done** (phone UI run + manual scan pending) |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | Next |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock | Tested on emulator + phone | |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | |
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
