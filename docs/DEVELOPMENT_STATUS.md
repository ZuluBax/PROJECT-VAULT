# Project Vault: Development Status

## Where we left off (2026-12-11)

**Now 0.9.0-beta.2 (GitHub pre-release v0.9.0-beta.2, 2026-12-12): beta.1 plus the TalkBack fixes (see CHANGELOG). 0.9.0-beta.1 (2026-12-11) was the same code as rc8.** The owner pointed out the app is still in development, so it must not be called a release candidate: versions are `0.x.y-beta.N` until it is genuinely public-ready (docs/RELEASE.md "Versioning"); the old rc releases stay on GitHub with a "mislabelled development build" note. Before that: **released as 1.0.0-rc8 (2026-12-11).** The trial user confirmed rc7's
"Save backup to this phone" works on the OnePlus (file found in Downloads). rc8 fixes their further reports:
the wrong-password wait vanished after reopening the app (UI only: attempts were already refused unchecked),
"This will replace your current 0 accounts" on restore into an empty vault, the misleading "(cloud, SD card)"
picker label, auto-lock appearing in both Settings and Security, plus an 86-item wording review (owner-approved,
`plain-english-copy` skill). Tests: build, lint, JVM unit tests and 46/46 on-device tests (API 37 emulator).
**Owner's Pixel updated rc7 → rc8 → 0.9.0-beta.1 (owner confirmed all accounts present) → 0.9.0-beta.2 (2026-12-12, over the top, same install; accounts not yet re-checked by the owner). Next: the trial user installs the latest beta and retests; the owner listens with TalkBack on the Pixel.**

### rc7 (2026-12-11)
**Released as 1.0.0-rc7 (GitHub pre-release v1.0.0-rc7, 2026-12-11).** **Owner's Pixel updated rc6 → rc7 over the top (2026-12-11): all accounts kept, and "Save backup to this phone" saved to Downloads (owner confirmed). Waiting on the trial user's OnePlus result.** A trial user on a OnePlus 15 / ColorOS 17
reported that creating a backup "did nothing" — no file, no message. Root cause: the vault could lock while
the system file picker was open (ColorOS screen-off + the 120 s grace running out), and `createBackup` then
threw an uncaught exception, so the save died silently. Fix (ADR 0014): a new primary "Save backup to this
phone" button writes straight to Downloads via MediaStore (no picker, no backgrounding, always findable),
the picker stays as a secondary "save somewhere else" option, `createBackup` now reports a locked vault
instead of throwing, `onScreenOff` honours the picker grace window, and the grace is 300 s. Also: backing up an empty vault is now blocked with a clear message (owner request). Tested on the
API 37 emulator (`DownloadsBackupTest`, `BackupLockRaceTest`, existing backup/lock suites), JVM unit tests
and lint all green. **Next: the trial user installs rc7 and makes a backup with "Save backup to this phone"; the owner can
update the Pixel from rc6 by installing over it (same signing key, vault kept).** FLAG_SECURE blocks screen-recording the app, which is why the user's bug video was
black — working as intended.

### Earlier (2026-12-10)
**1.0.0-rc3 installed on the Pixel 2026-12-10 (rooted-device block from rc2; backup message now names file + location). Owner's backup saved and restored successfully on rc3 (18:58); it sits in the phone's Downloads, so copy it off the phone too.** (rc6 is the latest published pre-release on GitHub.)

**Stage: Definition of Done met (spec §14) for the build first labelled 1.0.0-rc1 (really a development build; see Versioning in RELEASE.md). The owner is now running the trial
(docs/RELEASE.md §4) on the Pixel. TalkBack pass: deferred by the owner until after the trial (2026-12-10).**

The Pixel now holds the owner's real install: app UI tests run on emulators only (see CLAUDE.md).

## Definition of Done (spec §14)
| Item | Status | Evidence |
|---|---|---|
| Works on Android 10 or newer | Done | Android 10 + 17 emulators, Pixel 8 Pro (Android 17) |
| TOTP passes reference tests | Done | RFC 6238/4226 + independent vectors |
| QR scanning works | Done | Decoder tests on device; owner scanned a QR on the Pixel, codes matched another authenticator |
| Manual account creation works | Done | `ManualEntryFlowTest` (Pixel + emulators) |
| AES-256-GCM vault encryption works | Done | `VaultTest`, `VaultOnDeviceTest` |
| Argon2id derivation works | Done | RFC 9106 vector, Pixel benchmark |
| Master password authentication works | Done | `UnlockTest`, manual |
| Biometric authentication works | Done | Owner on Pixel; e2e script on Android 10 |
| Biometric recovery works | Done | Owner added a fingerprint on the Pixel: reset explained, password worked; `BiometricRecoveryTest` |
| Individual code visibility works | Done | `DashboardTest`, `ManualEntryFlowTest` |
| Automatic locking works | Done | `AutoLockTest`, owner on Pixel |
| Manual encrypted backups work | Done | `BackupTest`, `BackupRestoreFlowTest` |
| Backup restoration works | Done | Cross-device: Pixel → Android 10 emulator |
| Works offline | Done | No INTERNET permission (build gate) |
| No secrets in logs | Done | 0 logging calls; logcat search 0 hits |
| Excluded from Android backups | Done | `bmgr`: "Backup is not allowed" |
| No unresolved critical/high issues | Done | docs/SECURITY.md, MASVS.md |
| Release build passes acceptance tests | Done | Signed release e2e on Android 10; installed on Pixel |

## Pixel checklist (do together when the phone connects)
1. ~~Full test suite on the Pixel~~ **Done 2026-12-10:** app 29/29, Keystore 5/5.
2. ~~Phase 4 vault-header check~~ **Done:** both slots present.
3. ~~Camera scan~~ **Done (owner, 2026-12-10):** codes matched another authenticator.
4. ~~Cross-device restore~~ **Done:** Pixel → Android 10 emulator, all accounts and codes correct.
5. TalkBack pass: **code audit and fixes done 2026-12-12** (6 problems fixed, 6 new on-device tests, 52/52 pass on the API 37 emulator; released as 0.9.0-beta.2 and installed on the Pixel 2026-12-12 over beta.1, same install, firstInstallTime unchanged). **Still to do:** the owner (or a TalkBack user) listens on the Pixel once the next beta is installed. TalkBack could not be driven by adb on the emulator (swipes and key shortcuts did not move its focus), so spoken order and the camera screen are unverified.
6. ~~Install the signed release~~ **Done:** 1.0.0-rc1 on the Pixel. Next: the owner's trial (RELEASE.md §4).
7. ~~Enrolment invalidation on real hardware~~ **Done (owner):** reset explained, password unlock worked.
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
| 8 | Signed release, personal use alongside current authenticator | Stable | **Installed** (1.0.0-rc1); owner trial in progress |
