# Testing

## How to run
| What | Command | Needs |
|---|---|---|
| Unit tests (fast, on the PC) | `./gradlew test` | nothing |
| Lint | `./gradlew lint` | nothing |
| Manifest security gate | `./gradlew :app:verifyReleaseManifestSecurity` (also runs on every `assemble`) | nothing |
| On-device tests | `./gradlew :app:connectedDebugAndroidTest` | a running emulator or a connected phone |
| Everything before a commit | `./gradlew assembleDebug assembleRelease lint test` | nothing |

**Running on-device tests WIPES the debug app's vault on that device** (`VaultStateRule`). Never run them against real accounts.

**Phone UI tests:** wake and unlock the phone just before running (`adb shell input keyevent KEYCODE_WAKEUP`). If the phone dozes mid-run, Compose tests fail with "No compose hierarchies found"; that's the phone, not the app.

Argon2 benchmark (opt-in): `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.runBenchmarks=true -Pandroid.testInstrumentationRunnerArguments.class=app.projectvault.android.Argon2BenchmarkTest`, then `adb logcat -d -s PVBench`.

Emulators: `pv_api29` (Android 10, minimum) and `pv_api37` (Android 17). On this PC, start them headless with
`emulator -avd pv_api29 -no-window -gpu guest` (the default `swiftshader_indirect` graphics mode crashes here).

## Rules
- Tests come first for crypto, vault, TOTP and parser code, and each one is checked against a broken version of the code ("mutation check").
- Never delete or weaken a test to make the build pass.
- Threat-model requirements (R1–R24) map to tests; the table below tracks that.

## Threat-model coverage
| Req | Test | Status |
|---|---|---|
| R1 (nothing readable on disk) | `VaultTest.nothingReadableOnDisk` (names, secret, Base32 secret, password absent); `VaultOnDeviceTest` on real storage | Done |
| R2 (offline guessing cost) | Argon2id 64 MiB / 2 passes, benchmarked (ADR 0004); RFC 9106 + 3 independent vectors | Done |
| R4 (tampering) | `VaultTest.everyByteIsProtected` (flips every byte of a real vault file), truncation at every length, body swap, AES-GCM every-bit flip | Done |
| R5 (resource exhaustion) | Absurd Argon2 settings refused in < 1 s; out-of-range params refused before running | Done |
| R15 (nonce reuse) | 2,000 seals all unique; 400 vault saves all unique nonces | Done |
| R16 (interrupted writes) | Simulated crash before commit: old vault intact, memory matches disk, leftover temp cleaned | Done |
| R17 (password change safety) | Wrong current password / too-short new / crash mid-change all leave the old password working; new file verified before replace | Done |
| R24 (wipe on lock) | `closeWipesSecretsAndBlocksUse`: secrets zeroed, session refuses use | Done (JVM limits documented) |
| R18 (backup cracking) | `BackupTest`: separate password (master refused), Argon2id, fresh salt + nonce per export (mutation checked), no plaintext in file | Done |
| R20 (malicious backup) | `BackupTest`: every-byte tamper, truncation at every length, padding, size cap, absurd Argon2 settings refused in < 1 s, non-backup files refused before any password work; `BackupRestoreFlowTest.nonBackupFileRejected` | Done |
| Spec §7.2 (failed restore safe) | `BackupTest.failedRestoreLeavesVaultIntact` (crash mid-restore: file byte-identical); `wrongBackupPasswordChangesNothing` on device | Done |
| R3 (in-app guessing) | `UnlockThrottleTest` (6 JVM tests); `UnlockTest.repeatedWrongPasswordsAreThrottled`: even the correct password is refused during the wait (mutation checked) | Done |
| R6 (biometric strength) | `BiometricKeysTest` on the Pixel: Android reports auth required per use, strong biometrics only, invalidated by new enrolment, secure hardware (StrongBox), key not exportable, unusable without a scan (2 settings mutation-checked) | Done on Pixel; **Android 10 key path unverified** (emulator had no fingerprint, 5/5 skipped) |
| R7 (biometric recovery) | `BiometricSlotTest` (JVM, software key stand-in): invalidated key leaves the password slot byte-identical; tampered alias rejected; password-slot tamper caught during biometric unlock (regression) | Done; real re-enrolment on phone = manual, optional |
| R10 (auto-lock) | `AutoLockTest`: background → Locked, account names gone from screen, secret wiped, data survives (2 mutation checks) | Done |
| R8 (one at a time + auto-hide) | `DashboardTest.oneCodeAtATimeThenAutoHide` (mutation checked: never-hide caught) | Done |
| R9 (clipboard) | `DashboardTest.copyMarksSensitiveAndClears`: real code copied, sensitive flag set, cleared after 15 s (2 mutations caught: no flag, no clear) | Done (best effort when the app is killed: documented) |
| R23 (tapjacking) | `DashboardTest.overlayTapsAreFiltered`: whole window filters obscured touches | Done |
| Accessibility | `ContrastTest` (WCAG AA 4.5:1 for all theme text pairs + 8 icon colours, formula checked against known values); `Accessibility*Test`: every tappable element on 10 screens has a spoken label (mutation caught) and a ≥ 48 dp touch area (Compose guarantees this, so that part can't fail in practice). Google's ATF was tried and removed: it missed both mutations | Done (`ScreenReaderTest` added 2026-12-12; listening with TalkBack on a real phone still to do) |
| R8 (codes hidden) | `ManualEntryFlowTest`: hidden by default, one at a time, hidden again after leaving the app (mutation checked: removing hide-on-leave fails the test) | Done for Phase 2 (timers in Phase 5) |
| R11 (no secret in text output) | `TotpParametersTest.toStringNeverContainsSecret` (mutation checked) | Done |
| R19 (malicious QR / otpauth) | `OtpAuthUriParserTest` (14 tests, incl. 5,000 random inputs), `ProvisioningValidatorTest`, `QrCodeDecoderTest` on device | Done |
| TOTP correctness | `TotpTest`: all RFC 6238 + RFC 4226 vectors, plus 15 extra cases computed independently in Python | Done |
| R8 (screenshots) | `MainActivitySecurityTest.windowHasFlagSecure` (fails when FLAG_SECURE is removed, mutation checked 2026-12-07) + manual `adb screencap` shows a black frame | Done |
| R12 (no network) | `verify*ManifestSecurity` fails the build on INTERNET (checked by adding it temporarily) | Done |
| R13 (no Android backup) | Manifest gate checks allowBackup=false + dataExtractionRules; `bmgr` test due in Phase 7 | Partly |
| R14 (exported components) | Manifest gate: release allows only MainActivity + the OS-shell-only ProfileInstallReceiver | Done |
| R21 (supply chain) | `gradle/verification-metadata.xml` checksums; a tampered checksum fails the build (checked) | Done |
| Others | Phases 2–7 | To do |

## Results log
- 2026-12-07: `assembleDebug assembleRelease lint test` green. On-device tests 2/2 pass on Android 10 (API 29) and Android 17 (API 37) emulators. Not yet run on the Pixel 8 Pro.
- 2026-12-10: after the app ID rename, clean `assembleDebug assembleRelease lint test` green; on-device tests 2/2 on API 29 + API 37 emulators.
- 2026-12-10 (Phase 2): `:core:totp` 43/43 unit tests pass. RFC values cross-checked against Python's hmac. 8/8 deliberate bugs caught (mutation checks: sign mask, zero padding, 32-bit counter, secret in toString, no defensive copy, hidden-character check, duplicate parameters, Base32 bad characters).
  On-device 7/7 on Android 10 + Android 17 emulators. On the Pixel 8 Pro: the 3 QR-decoding tests + the screenshot test pass (arm64 native zxing-cpp works); the 3 Compose UI tests could not run because the phone was locked. **Re-run on the unlocked phone.**
  zxing-cpp/CameraX native libraries checked: all 16 KB page-aligned (Google Play requirement).
- 2026-12-10: Pixel 8 Pro (Android 17), unlocked: on-device tests **7/7 pass** (screenshot blocking, start screen, manual-entry flow incl. correct code + hide-on-leave, invalid entry, 3 QR decoding tests on arm64).
- 2026-12-10 (Phase 3): unit tests **79/79** (crypto 14, totp 43, vault 22). Crypto references: RFC 9106 Argon2id tag (checked against rfc-editor.org text), NIST GCM cases 13/14, plus independent values from argon2-cffi 25.1.0 and Python cryptography 46.0.7 (OpenSSL).
  Mutation checks: 5/6 caught (fixed nonce, AAD without vault id/version, commit before crash point, memory-before-disk, no wipe on lock). The 6th was an unreachable password comparison: removed as dead code, because the slot unwrap already rejects a wrong password.
  On-device **9/9** on the Pixel 8 Pro (twice, after waking it) and on the Android 10 emulator, incl. a production-strength vault (Pixel: unlock 850 ms, create 2.2 s).
- 2026-12-10 (Phase 4): unit tests **95/95** (totp 43, crypto 14, vault 32 incl. 9 biometric-slot, app throttle 6). Every-byte tamper test on a vault WITH a biometric slot found a real design gap (password slot not authenticated during biometric unlock), fixed by making the body's AAD the whole header, plus a regression test.
  Keystore tests 5/5 on the Pixel (key in StrongBox). App on-device 13/13 (+1 opt-in benchmark skipped) on the Pixel and Android 10. Mutation checks: no-invalidation and 5-min/PIN key settings caught; auto-lock no-op caught; throttle pre-check and no-wipe-on-lock were NOT caught at first: tests strengthened, now caught. One mutant attempt was a compile error and its stale result was discarded.
- 2026-12-10: manual on the Pixel 8 Pro, by the owner: setup with fingerprint on, auto-lock then fingerprint unlock, Lock + "Use password" fallback: **all 4 steps worked**. (Vault-header check over USB not done: phone unplugged.)
- 2026-12-10 (Phase 5): unit tests **109/109** (vault 39 incl. body v1→v2 upgrade, app 13 incl. search + contrast). On-device **23/23** (+1 opt-in skipped) on Android 17 and Android 10 emulators. Mutation checks: auto-hide, sensitive flag, clipboard clear, unlabelled button all caught. Found and fixed: a double back-navigation after deleting an account (blank screen). **Not run on the Pixel this phase** (phone not visible over USB). Lint: 0 findings.
- 2026-12-10 (Phase 6): vault tests 51/51 (12 backup tests). Mutation checks 4/4 caught after strengthening 2 tests (fixed salt; restore holding the backup's wiped secrets). On-device (Android 17 emulator): `BackupRestoreFlowTest` 4/4 through the real screens with the file picker stubbed; file-picker grace test passes. Lint caught an Android-13-only API in restore (would have crashed on Android 10–12), fixed. **Restore on a second real phone: still to do.**
- 2026-12-10 (Phase 7): unit **121/121**, lint 0. On-device: Android 10 emulator (fingerprint enrolled) app 29/29 + 1 opt-in skipped, Keystore **5/5** (Android 10 key path now verified; hardware assertion skipped on emulators by design); Android 17 emulator app 29/29 + 1 skipped, Keystore 5 skipped (no fingerprint).
  End-to-end on Android 10 (`scripts/e2e-biometric-emulator.sh`): setup + fingerprint, auto-lock, fingerprint unlock: 3/3. Enrolment invalidation: emulator does not enforce it (script reports NOT ENFORCED): **verify on the Pixel**. `BiometricRecoveryTest`: flaky 3/9 before the NonCancellable fix, 6/6 after.
  Security checks: logcat search 0 hits; `bmgr` refuses backup; crafted VIEW intent ignored; no app handles otpauth links; release not debuggable; OSV: 152 shipped libraries, 0 vulnerabilities (Guava pinned). Found and fixed: stale background biometric prompt, "secure hardware" text on software Keystores, cancelled unlock follow-up, label-not-toggling checkbox, notice never shown.
  Note: the Android 10 emulator now has PIN 1111 + fingerprints; before UI tests unlock it and run `adb shell svc power stayon true`, or tests hang on the lock screen.
- 2026-12-10 (Phase 8): signed release APK + AAB built; `apksigner verify`: v3 signature, 1 signer, cert SHA-256 `12aa1094…d57a`. **Not installed on the Pixel yet** (phone not connected).
- 2026-12-10 (Pixel 8 Pro, Android 17, connected again):
  - Vault header read over USB (Phase 4 vault): format 1, password slot Argon2id 64 MiB/2/1 with 32-byte salt, biometric slot `projectvault.biometric.v1`. **Confirms Phase 4.**
  - Full on-device suite: app **29/29** (+1 opt-in skipped), Keystore **5/5**. Phases 5–7 now verified on real hardware.
  - **Cross-device restore:** backup exported on the Pixel (production Argon2) → copied into the Android 10 emulator → restored into a vault with a different master password: all 3 accounts identical, codes at a fixed time match independent Python values (`CrossDeviceBackupTest`, opt-in; log confirms it ran, not skipped).
  - **Signed release 1.0.0-rc1 installed on the Pixel:** not debuggable, launches in 0.26 s to Welcome, screenshot blank (FLAG_SECURE). Debug build uninstalled (test data only).
  - **Release build end to end** on the Android 10 emulator (`APK=…app-release.apk scripts/e2e-biometric-emulator.sh`): setup + fingerprint, auto-lock, fingerprint unlock, all main screens: 4/4 (no R8 shrinking problems; Argon2/Bouncy Castle works after shrinking). The Security screen showed the honest "software only" key text on that emulator.
  - Still manual (owner): camera QR scan, add/remove-a-fingerprint invalidation, TalkBack pass.
- 2026-12-10 (owner, Pixel, release build): camera QR scan worked (codes matched another authenticator); adding a fingerprint reset biometric unlock with the explanation, and the master password worked. Real-hardware enrolment invalidation: **confirmed**. Keystore tests 5/5 re-run over Wi-Fi debugging.
- 2026-12-10 (rc2, rooted-device block): `AttestationVerifierTest` 10/10 on built chains (locked/unlocked, verified/unverified/self-signed, software-only, wrong challenge, unknown root, forged signature, garbage); mutation checks 4/4 caught. `DeviceIntegrityTest`: Android 10 emulator untrusted (as required). Release build on the emulator blocks (`scripts/e2e-release-blocked-emulator.sh` 3/3). Full debug suite Android 10: app 30/30 (+3 opt-in skipped), Keystore 6/6. **Pixel: not yet run (phone offline). Must pass before installing rc2 there.**
- 2026-12-10 (Pixel, Wi-Fi debugging): `DeviceIntegrityTest` **Trusted** (locked bootloader, verified boot, TEE attestation, 161 ms); Keystore suite 6/6. **rc2 installed as an in-place update** over the owner's rc1 (same first-install time, so data kept): opened past the integrity check to the unlock screen with the fingerprint prompt (vault and biometric slot intact).
- 2026-12-10 (rc3): owner reported "saved and checked, it's in Downloads", but the Pixel's Downloads held only an empty file created 33 minutes earlier (before rc2); no other .pvbak anywhere in shared storage; no crash logged. The new backup went to another location the picker offered. Fixes: name file + location after saving; delete the picker's empty file on failure. Real-picker script (`scripts/e2e-backup-picker-emulator.sh`) on Android 17 and the same flow on Android 10: saves have content, second save creates "(1)", failed attempt leaves nothing (2/2). `BackupRestoreFlowTest` 4/4 incl. the new message. Location wording for a real Downloads save: confirmed later on the Pixel (owner read it out).
- Safety fix: device scripts used `adb -e`, which also matches a phone on Wi-Fi debugging. Caught when adb refused ("more than one emulator") before anything ran. All scripts now target `emulator-*` by name and refuse otherwise.
- 2026-12-10 (Pixel, owner-approved): deleted the 0-byte leftover backup in Downloads after re-checking it was still 0 bytes (no other file touched); installed rc3 as an in-place update (first-install time unchanged, vault kept). App screen not observed after the update: the phone was locked. Owner to redo the backup on rc3.
- 2026-12-10 18:58 (Pixel, rc3, owner): backup saved to Downloads; the app said "Backup saved and checked as "project-vault-backup-2026-12-10.pvbak" in Downloads on this phone" (confirms the rc3 location wording on real hardware). File present (175 bytes, header PVBK v1, Argon2 0x13); MediaProvider log shows the write into Download/. Owner restored from it: "Restored. Your accounts are back." The earlier "saved to Downloads" attempts never reached the phone's Downloads (cause not determined: no file, no crash, no log; most likely a different picker location). The "writes failing on the Pixel" theory was wrong.
- 2026-12-10 (rc4, import + report): fixtures from `scripts/make_import_fixtures.py` (independent Python). `ImportKdfTest` 3/3 (RFC 7914 scrypt + PBKDF2, caps). `ImporterTest` 10/10 (Aegis plain + encrypted incl. real N=2^15, 2FAS plain + encrypted, Google single + batches, skips, garbage, size/entry caps, 300 tampered 2FAS files never import different accounts, 3,000 random Google payloads never crash). Aegis's own example files (local only): plain and encrypted import identically (2 imported, 5 skipped with reasons). `addAllIsAllOrNothing`. `SecurityReportTest` 7/7 incl. bad cases. On device: `ImportFlowTest` (wrong/right password, preview, import, duplicates skipped on re-import) and `SecurityReportUiTest` pass; full suites Android 17 and 10: app 32/32 (+3 opt-in), Keystore pass. Mutation checks 4/4 (report ignores INTERNET; Aegis imports non-TOTP; wrong Aegis password accepted; no entry cap). **Not yet tested:** Google export scanned with a real camera (parsing is unit-tested; scanning uses the same camera code as QR scanning).
