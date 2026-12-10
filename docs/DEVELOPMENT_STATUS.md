# Project Vault: Development Status

## Where we left off (2026-12-07)

**Stage: Phase 1 done (skeleton). Next: Phase 2, the TOTP engine.**

Done:
- Architecture + key-management design **approved by the owner** (ADRs 0001–0008).
- Toolchain installed on the main PC (Bazzite): Android Studio 2026.2.3 "Rabbit 3" in `~/Applications/android-studio`
  (menu entry added), Android SDK in `~/Android/Sdk` (platforms 37.0 + 37.2, build-tools 37.0.0, emulator,
  API 29 + 37 images), Gradle 9.9.3, `ANDROID_HOME` + PATH added to `~/.bashrc`. All downloads checksum-verified.
- Emulators `pv_api29` (Android 10) and `pv_api37` (Android 17). Use `-gpu guest`, because the default graphics mode crashes on this PC.
- Gradle project (AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00), 5 modules, navigation skeleton.
- Security gates: manifest check (INTERNET/backup/exported), FLAG_SECURE, release Log stripping, dependency checksums.
- Tests: build/lint/unit green; on-device tests 2/2 on Android 10 + 17 emulators; the mutation checks behaved as expected.

Not yet done / open:
- **Pixel 8 Pro not yet used.** It showed up over USB as "unauthorized": tap "Allow" on the phone's USB debugging prompt, then run the tests on it.
- Windows laptop: not set up. Clone from GitHub, install Android Studio, regenerate the verification metadata (see README).
- App ID changed to `app.projectvault.android` on 2026-12-10 (ADR 0009). The matching domain is owned by someone else: re-check before the first Play upload.
- Google Play items are deferred to Phase 8 / the future-release work: release signing, Play App Signing, privacy policy, Data safety form ("no data collected"), store listing.

## Next actions (Phase 2)
1. Write RFC 6238 / RFC 4226 test vectors as failing tests in `:core:totp`, then implement TOTP + Base32.
2. otpauth:// parser with strict validation, plus fuzz-style rejection tests.
3. Add zxing-cpp + CameraX, then add CAMERA to the manifest allow-list (ADR 0005: check 16 KB alignment and permissions).
4. Manual entry + QR preview screens (still no storage: vault is Phase 3).

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | Next |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock | Tested on emulator + phone | |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | |
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
