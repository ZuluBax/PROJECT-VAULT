# Project Vault: Development Status

## Where we left off (2026-12-10)

**Stage: Phase 3 done (encryption engine). Next: Phase 4, unlock + Android Keystore biometrics, which also connects the vault to the app.**

Done in Phase 3:
- `:core:crypto`: `Argon2id`, `AesGcm`, `CryptoRandom`, `PasswordEncoding` (14 tests, RFC/NIST/independent vectors).
- `:core:vault`: `VaultManager` (create/unlock), `VaultSession` (add/remove/changePassword/close), `VaultFormat`, `VaultBody`, `VaultStore` (atomic verified writes), `PasswordPolicy` (22 tests incl. every-byte tamper test).
- Argon2 benchmark on the Pixel: default **64 MiB / 2 passes** (ADR 0004). Production-strength vault verified on the Pixel and Android 10.

Plan change (flagged 2026-12-10): connecting the vault to the app moved from Phase 3 to Phase 4. Doing it now would need a built-in password, which is fake security.

Still open:
- Phase 2 manual camera scan on the Pixel (test QR: public example key `JBSWY3DPEHPK3PXP`, "Example Co").
- App ID `app.projectvault.android` (ADR 0009): re-check the domain before the first Play upload.
- Windows laptop not set up (see README). Google Play items deferred to Phase 8.

## Next actions (Phase 4)
1. Onboarding: master password create + confirm (12+ chars), recovery warning; `VaultManager.create` with the vault in `noBackupFilesDir`.
2. Unlock screen; increasing delay after 5 wrong attempts (R3); replace `InMemoryAccountRepository` with a vault-backed repository.
3. `:core:keystore`: AES-256-GCM Keystore key (auth every use, BIOMETRIC_STRONG, invalidated on enrolment, StrongBox when available); biometric slot (alias in AAD); `KeyPermanentlyInvalidatedException` recovery that never touches the password slot.
4. Auto-lock (default: on background) closing the `VaultSession`; add `USE_BIOMETRIC` to the manifest allow-list.
5. Tests on emulator (fingerprint simulation via `adb emu finger touch`) and on the Pixel.

## Phased plan (spec §12)
| Phase | Work | Exit check | Status |
|---|---|---|---|
| 0 | Toolchain + emulators + repo | Emulator runs the app | **Done** (phone pending authorisation) |
| 1 | Gradle skeleton, navigation, security gates, docs | Builds and runs on API 29 + latest | **Done** on emulators |
| 2 | TOTP engine, otpauth parser, manual entry, QR | All RFC 6238 vectors pass | **Done** (manual camera scan pending) |
| 3 | Argon2id + AES-GCM + vault file + atomic writes; Argon2 benchmark on Pixel 8 Pro | Tamper tests pass | **Done** |
| 4 | Password + biometric unlock, invalidation recovery, auto-lock, connect vault to app | Tested on emulator + phone | Next |
| 5 | Full UI, hide/reveal, settings, themes, accessibility | No accidental code exposure | |
| 6 | Encrypted backup + restore | Failed restore leaves vault intact | |
| 7 | Hardening, MASVS, dependency scan, SECURITY.md full pass | No open critical/high | |
| 8 | Signed release, personal use alongside current authenticator | Stable | |
