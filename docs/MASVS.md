# OWASP MASVS v2 self-assessment

Date: 2026-12-10 (Phase 7). Assessor: Claude (AI), for the owner. **This is a self-assessment, not an
independent security assessment or certification** (spec §15). An independent review is recommended
before any public release (spec §13).

Scope: the Android app in this repository (release build). Profile: a high-value local secret store
(2FA secrets), offline, single user, no backend.

| Control | Requirement (short) | Status | Evidence |
|---|---|---|---|
| **MASVS-STORAGE-1** | Sensitive data stored securely | Pass | Vault = AES-256-GCM, key wrapped by Argon2id KEK / Keystore key (ARCHITECTURE §3). `VaultTest.nothingReadableOnDisk`, `VaultOnDeviceTest`. Settings files hold no secrets (AppPreferences: theme, timers, attempt counter only). |
| **MASVS-STORAGE-2** | No leakage of sensitive data | Pass (with documented limits) | No logging calls in app code (grep: 0); release strips `android.util.Log` (R8). Full-suite logcat (14,154 lines) searched for test secret, passwords, `otpauth://`: 0 hits. Backup excluded: `allowBackup=false`, data-extraction rules, `noBackupFilesDir`; `bmgr backupnow` → "Backup is not allowed". FLAG_SECURE + no recents preview (blank screencap verified). Clipboard: sensitive flag + timed clear (`DashboardTest`), best effort. Secrets never in saved state/nav args (CLAUDE.md rule). Keyboard: password type, no autocorrect, secure fields. **Limit:** JVM strings/GC copies can't be wiped (THREAT_MODEL R24). |
| **MASVS-CRYPTO-1** | Strong, current crypto used correctly | Pass | AES-256-GCM (javax.crypto, NIST KATs), Argon2id via Bouncy Castle 1.87 (RFC 9106 vector), random 96-bit nonces (2,000-seal and 400-save uniqueness tests), 32-byte random salts, whole-header AAD (every-byte tamper tests on vault and backup). No custom primitives. |
| **MASVS-CRYPTO-2** | Key management per best practice | Pass | Envelope encryption (ADR 0001). DEK random 256-bit, never stored plain, wiped on lock. Biometric key: non-exportable Keystore AES key, per-use strong biometric auth, invalidated by enrolment, unlocked-device-required, StrongBox when present (verified on Pixel; `BiometricKeysTest` reads settings back). Password change: fresh salt, verified before replace. KDF settings versioned per file and upgraded on change. |
| **MASVS-AUTH-1** | Secure authentication | Pass | Local only. Master password ≥ 12 chars, Argon2id 64 MiB / 2 passes (~0.86 s on Pixel). Same message for any wrong password. |
| **MASVS-AUTH-2** | Local auth per platform best practice | Pass | BiometricPrompt with CryptoObject (auth result can't be faked by hooking a boolean), BIOMETRIC_STRONG only, "Use password" fallback. End-to-end on Android 10 emulator (`scripts/e2e-biometric-emulator.sh`) and manually on Pixel. Dead-key recovery: `BiometricRecoveryTest` (password slot byte-identical). |
| **MASVS-AUTH-3** | Step-up for sensitive operations | Pass | Turning biometrics on needs the master password + a fingerprint; change password needs the current one; backup needs its own password; restore needs the backup password + confirmation; delete needs confirmation. |
| **MASVS-NETWORK-1/2** | Secure network traffic / pinning | N/A | No INTERNET permission. Build gate fails on any network permission (tested); ACCESS_NETWORK_STATE from camera-view was caught and avoided (ADR 0010). |
| **MASVS-PLATFORM-1** | IPC used securely | Pass | Only the launcher activity exported (build gate, release manifest checked); no providers/services/receivers of ours; crafted `VIEW otpauth://` intent ignored; no app handles otpauth links implicitly (`query-activities`). |
| **MASVS-PLATFORM-2** | WebViews secure | N/A | No WebView. |
| **MASVS-PLATFORM-3** | UI secure | Pass | FLAG_SECURE, hidden-by-default codes, auto-hide, hide on background, tapjacking filter on the whole window (`overlayTapsAreFiltered`), delete confirmation, hidden/bidi characters rejected in names. |
| **MASVS-CODE-1** | Up-to-date platform | Pass | minSdk 29 (spec), targetSdk 37 (latest), latest AGP/Kotlin/Compose. |
| **MASVS-CODE-2** | Update mechanism | N/A for personal sideload | Updates by installing a newer signed build. Play updates are part of a future public release (spec §13). |
| **MASVS-CODE-3** | No known-vulnerable components | Pass | `scripts/check-dependencies.sh`: 152 shipped libraries, 0 known vulnerabilities (osv.dev, 2026-12-10). Guava pinned to 33.8.0-android (CVE-2026-102554, unreachable but fixed). Gradle checksum verification on every download (tamper test). Build-tool-only findings (8, in AGP/lint) accepted: not shipped. |
| **MASVS-CODE-4** | Input validated and sanitised | Pass | otpauth parser (fuzzed 5,000 inputs, duplicates, length caps, strict UTF-8), backup reader (magic/size first, 16 MiB bounded read, every-byte tamper, truncation), vault reader (strict, re-validates every field). |
| **MASVS-RESILIENCE-1** | Validate platform integrity | Partial (since rc2) | Release refuses to open unless hardware key attestation proves a locked bootloader + verified system (ADR 0011; 10 unit tests, 4 mutation checks; release blocks on emulators). Can be bypassed by malware with root; not claimed as a guarantee. |
| **MASVS-RESILIENCE-2..4** | Anti-tampering, anti-static/dynamic analysis | Not implemented (accepted) | R8 minification only. Security rests on cryptography, not on hiding code (the code is open source). |
| **MASVS-PRIVACY-1** | Minimal data access | Pass | Permissions: CAMERA (asked when scanning) and USE_BIOMETRIC only. |
| **MASVS-PRIVACY-2** | No identification without need | Pass | No accounts, IDs, analytics, ads or crash reporting; nothing leaves the phone except backups the user exports. |
| **MASVS-PRIVACY-3** | Transparency | Pass | docs/PRIVACY.md; in-app setup screen and About state the data practices. |
| **MASVS-PRIVACY-4** | User control over data | Pass | User chooses backup location, can delete any account, and Android "Clear data" removes everything. |

**Open findings:** none critical or high. Medium/low and accepted items are listed in docs/SECURITY.md.
