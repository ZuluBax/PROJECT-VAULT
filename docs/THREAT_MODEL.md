# Project Vault: Initial Threat Model

Status: **v1.0, reviewed 2026-12-10 (Phase 7)**; first written 2026-12-07 before any code. Status of every requirement: section 6. Method: list what we protect, who might
attack it, and how (STRIDE), then turn each threat into a **testable requirement** (R-numbers).
These R-numbers become test cases in TESTING.md. Re-review at Phase 7 against OWASP MASVS.

## 1. What we protect (assets)

| Asset | Why it matters |
|---|---|
| A1. TOTP secrets | Whoever has them can make your 2FA codes forever |
| A2. Master password | Unlocks everything; often reused by people elsewhere |
| A3. DEK (vault key) | Decrypts the vault directly, no password needed |
| A4. Current codes on screen / clipboard | Valid for about 30 s; enough for a live phishing attack |
| A5. Backup files + backup password | Hold all secrets and leave the phone's protection |
| A6. Account list (issuers, usernames) | Reveals which services you use (privacy) |

## 2. Who might attack (adversaries)

| ID | Adversary | In scope? |
|---|---|---|
| T1 | Thief with your **locked** phone | Yes |
| T2 | Someone holding your **unlocked** phone (app locked or left open) | Yes |
| T3 | Shoulder-surfer, screen recorder, screenshot / recent-apps preview | Yes |
| T4 | A malicious app on the same phone **without root** | Yes |
| T5 | Someone who gets a **backup file** (cloud drive, email, USB) and brute-forces it offline | Yes |
| T6 | Android cloud backup / device-to-device transfer leaking the vault | Yes |
| T7 | A bad or compromised **dependency** (supply chain) | Yes |
| T8 | Our own **mistakes**: logging secrets, nonce reuse, bad file writes | Yes |
| T9 | Malware with **root**, or an accessibility-service app you granted, while unlocked | Partly: we limit exposure, cannot fully defend |
| T10 | Forensic lab / hardware attack on the phone's secure chip | No: out of scope, documented |
| T11 | Coercion ("unlock it or else") | No: out of scope |

## 3. Threats → requirements (STRIDE)

| # | Threat | STRIDE | Adversary | Mitigation → testable requirement |
|---|---|---|---|---|
| 1 | Read vault file from storage | Info disclosure | T1, T4, T6 | **R1** Vault encrypted with AES-256-GCM; no plaintext secret ever written (test: scan app files for known test secret) |
| 2 | Guess master password offline from a copied vault | Info disclosure | T5, T9 | **R2** Argon2id ≥ 64 MiB where possible, ~0.5–1 s; ≥ 12-character password; random 32-byte salt |
| 3 | Guess password in the app | Spoofing | T2 | **R3** Argon2 cost + increasing delay after 5 failures; same error message for every failure |
| 4 | Edit vault bytes to change data or weaken settings | Tampering | T4, T9 | **R4** GCM tag over body; AAD binds header; slots bound by AAD; tampered file ⇒ refuse, never partially load (tests: flip one bit in each region) |
| 5 | Crafted vault/backup with huge Argon2 settings freezes or crashes the phone | DoS | T5 | **R5** Settings range-checked before running Argon2 |
| 6 | Biometric unlock by someone else / weak face unlock | Spoofing | T2 | **R6** Class 3 biometrics only; Keystore key needs auth on every use; new fingerprint ⇒ key invalidated |
| 7 | Biometric reset locks you out | DoS (self) | — | **R7** Invalidation deletes only the biometric slot; password always works (test on emulator with fingerprint re-enrolment) |
| 8 | Codes seen on screen or in recents/screenshots | Info disclosure | T3 | **R8** Codes hidden by default, revealed one at a time, auto-hide (30 s), hidden on background; FLAG_SECURE on all screens |
| 9 | Code lingers in clipboard | Info disclosure | T4 | **R9** Clip marked sensitive (Android 13+); cleared after 30 s best-effort; Android 10+ already blocks background apps from reading the clipboard |
| 10 | Vault left open | Elevation | T2 | **R10** Auto-lock (default: on background); lock wipes DEK and decrypted state |
| 11 | Secrets in logs, crash reports, analytics | Info disclosure | T8 | **R11** No analytics/crash SDKs; no logging in crypto/vault/totp; log calls stripped from release; QR contents never logged |
| 12 | Secrets leave the phone over the network | Info disclosure | T7 | **R12** No INTERNET permission; build fails if the merged manifest gains one |
| 13 | Vault copied by Android backup / phone transfer | Info disclosure | T6 | **R13** allowBackup=false, dataExtractionRules exclude all, vault in noBackupFilesDir (test: `adb backup` / `bmgr` shows no vault) |
| 14 | Another app drives our activity or reads our data | Elevation | T4 | **R14** Only the launcher activity exported; no providers/receivers/services; intents ignored except launch |
| 15 | Nonce reuse breaks AES-GCM | Info disclosure | T8 | **R15** Fresh random nonce every encryption; test that repeated saves never repeat a nonce |
| 16 | Power loss / app kill mid-save corrupts vault | DoS / data loss | T8 | **R16** Temp file + fsync + atomic rename; startup cleans leftovers (test: interrupt the write) |
| 17 | Password change or restore leaves vault unusable | DoS / data loss | T8 | **R17** New file test-opened before replacing the old one |
| 18 | Backup file cracked offline | Info disclosure | T5 | **R18** Separate backup password (≥ 12 chars, must differ from master), Argon2id, fresh salt + nonce |
| 19 | Malicious QR / otpauth URI (bad Base32, absurd digits/period, huge strings) | Tampering / DoS | T4 | **R19** Strict parser with length limits and allow-listed values; preview before save; invalid data never saved |
| 20 | Malicious backup file crashes or corrupts the app | Tampering | T5 | **R20** Size cap; header validated before decrypt; full structure validated after decrypt and before showing the preview |
| 21 | Compromised or vulnerable library | Tampering | T7 | **R21** Few dependencies, pinned versions, Gradle checksum verification, vulnerability scan each phase |
| 22 | Signing key or secrets committed to Git | Info disclosure | T8 | **R22** `.gitignore` for keystores/`local.properties`; gitleaks scan before pushes; signing key kept outside the repo and outside Google Drive |
| 23 | Overlay / tapjacking tricks the user into revealing or deleting | Tampering | T4 | **R23** `filterTouchesWhenObscured` on sensitive buttons (reveal, delete, export) |
| 25 | Malicious or corrupt export file / QR from another app (huge, nested, wrong types, absurd KDF cost) | Tampering / DoS | T4, T5 | **R25** Size/entry caps, strict parsers, KDF cost caps, every entry validated, all-or-nothing save; tested with fuzzing and every-byte tampering (ADR 0012) |
| 24 | Decrypted data remains in memory after lock | Info disclosure | T9 | **R24** Wipe what we control (ByteArrays); accept that Strings and GC copies can remain (documented limit) |

## 4. Accepted risks (stated honestly)

- **Root / compromised OS while unlocked (T9):** a rooted attacker can read memory or hook the app
  while it is unlocked. No app can fully prevent this. Since 1.0.0-rc2 the release app refuses to open
  when the security chip can't prove a locked bootloader and verified system (ADR 0011). That stops
  *knowingly or unknowingly using* a rooted phone; it does not stop malware that already has root and
  tampers with the app, and it is never claimed as a guarantee.
- **Accessibility services:** an app you grant accessibility can read the screen while a code is
  revealed. Mitigated by hidden-by-default codes; not preventable.
- **Memory remnants (R24):** the JVM may keep copies of strings.
- **No recovery:** lose the master password and every backup password, and the data is gone. This is
  deliberate (no backdoor) and is explained at setup.
- **Hardware variation:** some phones have no StrongBox or weak biometric hardware. The app reports
  what it is using; it never pretends otherwise.
- **Clock tampering:** TOTP trusts the phone's clock. A wrong clock gives wrong codes but no leak.

## 6. Requirement status (Phase 7 review, 2026-12-10)

| Req | Status | Evidence (details in TESTING.md) |
|---|---|---|
| R1 | Met | No plaintext on disk (vault test, on-device test) |
| R2 | Met, strengthened | Argon2id 64 MiB/2 (opt. /4); weak/common passwords rejected at creation (10k blocklist + patterns) + strength meter (ADR 0013) |
| R3 | Met | Persisted throttle; correct password refused during wait |
| R4 | Met | Every-byte tamper tests (vault, vault with biometric slot, backup) |
| R5 | Met | Absurd KDF settings refused in < 1 s (vault and backup) |
| R6 | Met on Pixel; Android 10 settings verified on emulator | Key settings read back from Android; end-to-end prompt on Android 10 |
| R7 | Met | Pixel: real enrolment invalidation handled (owner, 2026-12-10);  `BiometricRecoveryTest` (password slot byte-identical); emulator doesn't enforce invalidation |
| R8 | Met | FLAG_SECURE (blank screencap), hidden/one-at-a-time/auto-hide/hide-on-leave tests |
| R9 | Met (best effort, documented) | Sensitive flag + timed clear test |
| R10 | Met | Auto-lock test incl. wipe; file-picker grace bounded |
| R11 | Met | 0 logging calls; logcat search 0 hits; redacted toString |
| R12 | Met | Build gate; no INTERNET in release manifest |
| R13 | Met | `bmgr`: "Backup is not allowed" |
| R14 | Met | Only launcher exported; crafted intents ignored |
| R15 | Met | Nonce uniqueness tests |
| R16 | Met | Crash-before-commit tests |
| R17 | Met | Password change and restore verified before replace |
| R18 | Met | Separate backup password, fresh salt/nonce |
| R19 | Met | Parser fuzz and strictness tests |
| R20 | Met | Backup tamper/size/format tests |
| R21 | Met | Checksum verification; OSV scan of shipped libraries: 0 known vulnerabilities |
| R22 | Met | gitleaks clean; signing key outside repo and Drive (Phase 8) |
| R23 | Met | Window filters obscured touches (test) |
| R25 | Met | `ImporterTest` (fuzz, tamper, caps), `ImportKdfTest`, `addAllIsAllOrNothing` |
| R24 | Partly (accepted), hardened | ByteArrays wiped; cleared on lock (pentest A3b); secret-copy churn cut 61→5 (A3, `TotpCodeCache`); non-root can't dump memory on release (A4). strings/GC copies while unlocked+root remain, defended in depth (docs/PENTEST.md) |

## 5. Next review
Before any public release (with an independent reviewer, spec §13), and whenever a feature adds data, permissions or network access.
