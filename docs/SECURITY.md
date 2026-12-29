# Security status

Last updated 2026-12-10 (+ security-hardening features, ADR 0013). Scope: offline Android app with no server, no network
access, no accounts, no cookies, no database server and no payments, so the web/server checks are N/A.
Companion documents: [THREAT_MODEL.md](THREAT_MODEL.md) (R1–R24), [MASVS.md](MASVS.md), [TESTING.md](TESTING.md).
This is a self-assessment, not a certification (spec §15).

| # | Check | Status | Notes |
|---|---|---|---|
| 1 | Authentication | OK | Master password (≥ 12 chars, weak/common rejected via a 10k blocklist + pattern checks, optional Maximum Argon2id 64 MiB/4) + optional strong biometrics via a Keystore key (StrongBox on Pixel). One message for any wrong password. |
| 2 | Hide API keys | N/A / OK | No API keys exist. Signing keys live outside the repo and outside Google Drive (Phase 8); `.gitignore` blocks keystores and `keystore.properties`. |
| 3 | Lock the database | N/A | No database server. Local vault is encrypted (check 1, MASVS-STORAGE-1). |
| 4 | HTTPS | N/A | No network access (INTERNET permission blocked by the build gate). |
| 6 | Input validation | OK | otpauth parser (strict, capped, fuzzed), manual entry, vault reader, backup reader (magic/size first, bounded 16 MiB read): all with tamper/truncation tests. Imports (Aegis/2FAS files, Google export QR, rc4): size/entry/KDF caps, strict parsers, fuzz and tamper tests (R25). |
| 7 | XSS | N/A | No web content/WebView. |
| 8 | Log suspicious activity | OK (local) | Failed unlocks are counted and throttled (check 12). No logs are written at all: app code contains 0 logging calls and release strips `android.util.Log`, so nothing sensitive can leak to logcat (searched: 0 hits). |
| 9 | Lock admin routes | N/A | No admin functions. |
| 10 | Parameterised queries | N/A | No SQL. |
| 11 | Env variables / secrets | OK | `local.properties`, keystores, `keystore.properties`, `.env` git-ignored; signing config read from a path outside the repo. |
| 12 | Rate limiting + optional wipe | OK | 5 free attempts, then 30 s doubling to 15 min; optional erase-after-N-wrong (ADR 0013); persisted with `commit()`; applies to unlock, password check and change. Clock-forward bypass documented; Argon2 (~1 s/guess) is the main defence. 2026-12-11 tester report "reopen the app to skip the wait": checked, attempts during the wait are refused unchecked by the controller (correct password too, `UnlockTest.repeatedWrongPasswordsAreThrottled`), so no guesses got through; the UI bug that hid the timer after reopening is fixed (`UnlockTest.reopeningTheAppKeepsTheWaitOnScreen`, seen failing first). |
| 13 | CORS | N/A | No server. |
| 14 | Security headers | N/A | No web pages. Android equivalents: FLAG_SECURE, tapjacking filter, exported-component gate. |
| 15 | Secure cookies | N/A | No cookies. |
| 16 | CSRF | N/A | No web forms. Android equivalent: no exported components except the launcher; crafted intents ignored (tested). |
| 17 | Expiring reset links | N/A | No password reset by design (no back door, spec §7.3). |
| 18 | Upload limits | OK | Backup import capped at 16 MiB (bounded read), magic/size checked before any password work. |
| 19 | Verify prices | N/A | No payments. |
| 20 | Debug mode off | OK | Release: not debuggable (aapt2 dump), minified, debug-only tooling absent (manifest gate + dump), logs stripped. |
| 21 | Update dependencies | OK | All latest stable (2026-12-10). `scripts/check-dependencies.sh`: 152 shipped libraries, 0 known vulnerabilities. Guava pinned to 33.8.0-android for CVE-2026-102554. Build-tool-only findings (8 in AGP/lint: Bouncy Castle 1.80.2, Guava jre, jose4j, jdom2, commons-lang3, httpclient) are **accepted**: they never ship, run only on the build PC, and AGP 9.5.3 is the newest. Re-check when AGP updates. |
| 22 | Remove unused packages | OK | camera-view (pulled video + network permission), ML Kit and the Compose accessibility-test library were removed/rejected. Every dependency has a stated purpose (ARCHITECTURE §5). |
| 23 | Exposed files | N/A | No server. Vault in `noBackupFilesDir`; app data excluded from backup and device transfer (`bmgr`: "Backup is not allowed"). |
| 24 | Scan Git history | OK | `gitleaks git` and `gitleaks dir`: no leaks (one test value marked `gitleaks:allow` after triage: Base32 of "1234567890"). |
| 25 | Revoke leaked keys | N/A | None leaked. |
| 26 | Full security review + pentest | OK | Attacker review done per threat model (R1–R24), MASVS v2 table, crypto review below. Found and fixed during the project: header not authenticated during biometric unlock (Phase 4), double back-navigation after delete (Phase 5), API-33-only call in restore (Phase 6), stale biometric prompt prepared in background, misleading "secure hardware" text on devices without it, and unlock follow-up cancelled by screen change (Phase 7). Live pentest (docs/PENTEST.md): all non-root attacks resisted; A3 memory-copy churn fixed (61→5). Trial (post-rc6): backup save silently failed on ColorOS when the vault locked while the picker was open — `createBackup` now reports a locked vault instead of throwing, and a local MediaStore "Save to this phone" path avoids the picker entirely (ADR 0014). |
| 27 | Test + report | OK | See Verification. |
| + | Rooted-device block (owner request) | OK (rc2) | Release refuses unverifiable phones via offline key attestation (ADR 0011). Pixel verification pending. |

## Cryptography review (spec §15 "review cryptographic implementation")
- Primitives only from the platform (AES-GCM, HMAC, SecureRandom) and Bouncy Castle (Argon2id). No custom crypto.
- Nonces: random 96-bit per encryption; Keystore chooses its own IVs (randomised encryption required). Far below the 2^32 random-nonce limit.
- AAD: slot wraps bound to slot type, vault id, format version (and Keystore alias); vault body and backup bound to their entire headers. Every byte of both files is tamper-tested.
- Keys: DEK random 256-bit; KEK from Argon2id (64 MiB, 2 passes, 1 lane; 32-byte salt); backup key independent with its own salt. Keys and passwords wiped after use where Kotlin allows.
- Settings stored per file, range-checked before use (resource exhaustion), upgraded on password change.
- Screen-off lock (ADR 0013 #2) is immediate, with one scoped exception: during the short, one-shot grace window the app opens just before launching the system file picker it defers the lock to the end of that window instead of locking instantly (never past it), so a picker-induced screen-off can't silently abandon a backup (ADR 0014). `ScreenOffLockTest` covers the normal immediate case; `AutoLockTest` covers "grace delays but still locks".
- Known limits (accepted, documented): JVM strings and GC copies can't be wiped; clock-forward skips the in-app throttle; emulator software Keystores don't enforce enrolment invalidation (confirmed enforced on the Pixel, 2026-12-10).

## Accepted risks (owner sign-off needed before public release)
1. Rooted/compromised phones and accessibility-service malware (THREAT_MODEL §4).
2. Root detection is attestation-based and can be bypassed by malware that already has root; no anti-tamper. Neither is claimed as protection (spec §8, ADR 0011).
3. Build-tool dependency findings (check 21).
4. Memory remnants (R24).

## Verification (what was actually run, 2026-12-10)
- Unit tests: 121/121 (crypto 14, totp 43, vault 51, app 13). Mutation checks across phases: every planted fault caught after test fixes; details in TESTING.md.
- On-device: full suite on Android 10 and Android 17 emulators (results in TESTING.md); Keystore tests 5/5 on Pixel (Phase 4) and on the Android 10 emulator with a simulated fingerprint (software Keystore: hardware assertion skipped there by design).
- End-to-end biometrics on Android 10 emulator (`scripts/e2e-biometric-emulator.sh`): setup, auto-lock, fingerprint unlock: pass. Enrolment invalidation: **not enforced by the emulator** (`scripts/e2e-biometric-invalidation-emulator.sh` reports it); app-side recovery tested by `BiometricRecoveryTest`.
- Logcat search during a full run: 0 hits for secrets/passwords/otpauth. Backup: refused. Crafted intents: ignored. Release manifest: no INTERNET, not debuggable, backup off.
- Pixel (2026-12-10): full suite, cross-device restore, signed release install, camera scan and real enrolment invalidation all verified. **Not done:** TalkBack pass (optional).

## Framework alignment (ISO 27001 / SOC 2 / HIPAA), first pass 2026-12-29

Built to align with ISO 27001, SOC 2 and HIPAA controls. **Not certified or audited** (this is a self-assessment, as above). HIPAA does not apply: no health data. Most controls are already met by the offline design, the threat model and the OWASP MASVS self-check. Policies: `docs/SECURITY_POLICIES.md`. Dated proof: `docs/evidence/`.

| # | Control | Status | Evidence / notes |
|---|---|---|---|
| 1 | Least privilege and roles | OK | No network, no INTERNET permission (build gate); minimal manifest; backups refused by the system. |
| 2 | Multi-factor authentication | Open: needs the user | MFA on GitHub, the Google account, and wherever the signing key is held. The app itself: master password plus optional strong biometrics. |
| 3 | Session timeout | OK | Auto-lock with a grace window (300 s while the file picker is open); wrong-password wait persists across restarts. |
| 4 | Access reviews | Open: needs the user | Who can publish releases and hold the signing key. Next due 2027-06-29. |
| 5 | Unique IDs / traceability | N/A | One local user. |
| 6 | Data classification | Done | All vault content = secret (THREAT_MODEL.md). |
| 7 | Encryption in transit / at rest | OK | No transit; vault encrypted at rest (Argon2id + Keystore), encrypted backups (MASVS-STORAGE). |
| 8 | Minimum necessary | OK | No telemetry; screens blocked from capture (`FLAG_SECURE`). |
| 9 | Retention and deletion | OK | User-controlled; wipe and uninstall. |
| 10 | Backups and restore tests | OK | Encrypted backup/restore feature, tested on device and by the owner on a real phone (restore kept all accounts, 2026-12-11/12). Signing key off-site copy: Open, needs the user. |
| 11 | Change control | OK | Git, ADRs for decisions, lint, JVM and on-device tests, build gates (no INTERNET permission). No CI noted. |
| 12 | Audit logging | N/A | Local app; logcat search shows no secrets (TESTING.md). |
| 13 | Monitoring and alerting | N/A | No service. User reports via GitHub. |
| 14 | Vulnerability management | Partly | OSV scan recorded 0 vulnerabilities (2026-12-10). Re-run before each release; re-run due now (see evidence). |
| 15 | Incident response plan | Done | `docs/SECURITY_POLICIES.md` section 6: for a flaw in the app, publish a fixed release and a notice on GitHub; no user data is held by the author. |
| 16 | Continuity / disaster recovery | Partly | Rebuild from source; the **signing key** is the single point of failure (lost key = users cannot update over the top). Confirm an encrypted off-site copy. |
| 17 | Clean builds | OK | Gradle build, pinned dependencies, release script. |
| 18 | Risk register | Done | `docs/THREAT_MODEL.md` (R1-R24) plus accepted risks above. |
| 19 | Vendor review | OK | No runtime vendors. |
| 20 | Asset inventory | Done | Source repo, signing key, release builds, GitHub account. |
| 21 | Written policies | Done | `docs/SECURITY_POLICIES.md`. |
| 22 | Device hygiene | Open: needs the user | Disk encryption and screen lock on the dev PC; signing key never in Drive. |
| 23 | Physical | N/A | No hosted hardware. |
