# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: Phase 4 code complete and tested. Waiting on the hands-on fingerprint test on the Pixel. Next: Phase 5 (full UI).**

Done in Phase 4:
- `:core:keystore` `BiometricKeys` (StrongBox on the Pixel, verified by on-device tests).
- Vault biometric slot (alias in AAD); body AAD now covers the whole header (security fix found by the every-byte test).
- App: `VaultController`, setup flow, unlock screen, throttling, auto-lock, Security centre; accounts saved encrypted.

Still open:
- **Manual on the Pixel:** turn on fingerprint unlock in setup, lock, unlock by fingerprint, "Use password" path. (Optional: add/remove a fingerprint to see the reset message.)
- Android 10 Keystore key path unverified (emulator has no fingerprint): enrol a simulated fingerprint in Phase 7.
- Phase 2 manual camera scan still not done.
- App ID domain check before first Play upload (ADR 0009). Windows laptop setup. Play items in Phase 8.
- Phase 6 note: the system file picker will send the app to the background; backup/restore must not be interrupted by auto-lock.

## Next actions (Phase 5)
Dashboard polish (search, auto-hide timer, copy with clipboard clearing, edit/delete with confirmation), Settings screen (theme, reveal time), accessibility pass.

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | **Done** (manual camera scan pending) |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | **Done** |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock, connect vault to app | Tested on emulator + phone | **Done** (manual fingerprint test pending) |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | Next |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | |
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
