# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: 1.0.0-rc1 installed on the Pixel. All automated checks pass on the Pixel and both emulators. Remaining: 3 hands-on checks
(items 3, 5, 7 below), then the owner's trial period (docs/RELEASE.md §4).**

## Pixel checklist (do together when the phone connects)
1. ~~Full test suite on the Pixel~~ **Done 2026-12-10:** app 29/29, Keystore 5/5.
2. ~~Phase 4 vault-header check~~ **Done:** both slots present.
3. Phase 2 camera scan of the test QR.
4. ~~Cross-device restore~~ **Done:** Pixel → Android 10 emulator, all accounts and codes correct.
5. TalkBack hands-on pass.
6. ~~Install the signed release~~ **Done:** 1.0.0-rc1 on the Pixel. Next: the owner's trial (RELEASE.md §4).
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
