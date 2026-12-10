# Project Vault: Architecture

Status: **v1.0, approved by the owner on 2026-12-07** (key management §3 and decisions D1–D6).
Phase 1 (project skeleton) is built; the crypto in §3 is built in Phase 3.

Source of requirements: [PROJECT_SPEC.md](PROJECT_SPEC.md). Threats: [THREAT_MODEL.md](THREAT_MODEL.md).

---

## 1. Big picture

One Android app, no network, no accounts. Everything lives in **one encrypted vault file** in the
app's private storage. The app only ever holds decrypted data in memory while it is unlocked.

```
 Master password ──Argon2id──▶ KEK ──unwraps──┐
                                               ├──▶ DEK (random 256-bit) ──AES-256-GCM──▶ vault body
 Fingerprint ──BiometricPrompt──▶ Keystore key ┘                                          (accounts + secrets)
```

- **DEK** (Data Encryption Key): random, encrypts the vault. Never stored in plaintext.
- **KEK** (Key Encryption Key): made from the master password with Argon2id. Wraps copy 1 of the DEK.
- **Biometric key**: an AES key that lives inside Android Keystore hardware and never leaves it.
  Wraps copy 2 of the DEK. Android only lets us use it right after a successful strong-biometric scan.

This is "envelope encryption", the same pattern used by open-source authenticators such as
Aegis (its "slots" design). We follow the pattern; we do not copy code (Aegis is GPL-3.0).

## 2. Modules (simplified from spec §10, see Decision D1)

| Module | Type | Holds | Why separate |
|---|---|---|---|
| `:app` | Android app | Compose screens, navigation, ViewModels, lock timer, clipboard, FLAG_SECURE. Feature folders as packages (`feature/onboarding`, `feature/dashboard`, …) | UI never touches raw keys |
| `:core:crypto` | Pure Kotlin/JVM | AES-256-GCM wrapper, Argon2id wrapper, key wrap/unwrap, secure random, byte wiping | Tested fast on the PC, no emulator needed |
| `:core:totp` | Pure Kotlin/JVM | RFC 4226/6238 code generation, Base32 decoder, `otpauth://` parser + validator | Pure maths, easy to test against RFC vectors |
| `:core:vault` | Pure Kotlin/JVM | Domain models, vault file format, serialisation, atomic writes, backup format, use cases | Storage + rules, no Android dependency |
| `:core:keystore` | Android library | Android Keystore key creation, biometric cipher, invalidation handling | Needs real Android; tested on emulator/phone |

Rule enforced by the Gradle module graph: `:app` talks to `:core:vault` use cases only. It can see
"unlock with this password", "list accounts", "current code for account X", never a key.

Tests live inside each module (`src/test`, `src/androidTest`), which is the Gradle convention,
rather than a separate top-level `testing/` folder.

## 3. Key management (APPROVAL GATE)

### 3.1 Vault file

Location: `context.noBackupFilesDir/vault.pv`. Android never includes this folder in backups.

```
Header (plaintext but tamper-evident):
  magic "PVLT" | formatVersion | vaultId (random 16 bytes)
  slots[]:
    PasswordSlot  { kdf=argon2id, argonVersion=0x13, memoryKiB, iterations, parallelism,
                    salt (32 random bytes), nonce (12), wrappedDek (32 + 16-byte tag) }
    BiometricSlot { keystoreAlias, iv (12, chosen by Keystore), wrappedDek (32 + 16) }   ← optional
Body:
  nonce (12 random bytes) | AES-256-GCM(DEK, plaintext = binary account list, AAD = the ENTIRE header above)
```

- **Every slot's wrap uses AAD = slot type + vaultId + formatVersion.** A wrapped key copied into
  a different slot, or into a different vault, fails to decrypt.
- **Header tampering is caught**: changing Argon2 settings or the salt gives a wrong KEK and the GCM
  tag check fails. Nothing is accepted unless the tag verifies.
- **Resource-exhaustion guard**: on read, Argon2 settings outside a sane range (for example memory
  above 1 GiB) are rejected before running, so a crafted file cannot freeze or crash the phone.
- **Writes always use current settings from code**, never settings copied from the file, so old
  weak settings can be upgraded on the next password change.
- **Body format is binary, not JSON** (`VaultBody.kt`): secrets stay as byte arrays that can be wiped
  instead of becoming immutable text. Every field is re-validated on read.
- **Body AAD = the whole header (changed in Phase 4).** The every-byte tamper test showed that with a
  smaller AAD, the *password* slot's settings could be altered undetected while unlocking by
  biometrics, silently breaking the password. Now any header change fails the body check.
- The biometric slot's AAD includes its Keystore alias, so renaming the alias breaks the slot.
- Byte-exact layout: see the comment at the top of `core/vault/.../VaultFormat.kt`.
- **Body version 2 (Phase 5)** adds a per-account icon colour. Version 1 bodies still load (colour 0);
  every save writes version 2. Tested with a hand-built version-1 body.

### 3.2 Nonces

Every encryption draws a fresh random 96-bit nonce from `SecureRandom`. For one key, random nonces
are safe up to about 4 billion encryptions (NIST SP 800-38D). A vault is saved maybe thousands of
times in its whole life, so this is far below the limit. The Keystore picks its own IV for the
biometric slot (we require randomised encryption). A unit test checks that two saves of identical
data never produce the same nonce or ciphertext.

### 3.3 Unlock with password
1. Read header, check the Argon2 settings are in range.
2. Normalise the password (Unicode NFC) → UTF-8 bytes → Argon2id(salt, settings) → 32-byte KEK.
3. AES-GCM unwrap DEK. Wrong password ⇒ tag failure ⇒ "Incorrect password" (one generic message).
4. Decrypt body with DEK, validate the JSON structure, open an in-memory `VaultSession`.
5. Wipe the password bytes and KEK arrays straight away.

### 3.4 Biometric key (Android Keystore)
Created only when the user turns biometrics on, which requires the master password:
- AES-256, GCM, `setUserAuthenticationRequired(true)`, auth required **for every use**
  (API 29: validity `-1`; API 30+: `setUserAuthenticationParameters(0, BIOMETRIC_STRONG)`).
- `setInvalidatedByBiometricEnrollment(true)`: adding a fingerprint kills the key.
- `setUnlockedDeviceRequired(true)`, plus StrongBox when the phone has it, falling back to the TEE.
- Used through `BiometricPrompt` with a `CryptoObject`, **Class 3 (strong) biometrics only**.
  Weak face unlock cannot unlock the vault.

### 3.5 Biometric invalidation / recovery
`KeyPermanentlyInvalidatedException` (new fingerprint, screen lock removed, etc.):
1. Delete only the BiometricSlot and its Keystore key. **The PasswordSlot is never touched.**
2. Tell the user that biometrics were reset for security and to unlock with the master password.
3. Offer to set biometrics up again.

### 3.6 Change master password
Unlock with old password → new random salt → new KEK → re-wrap the same DEK → write the new file to
`vault.pv.tmp` → **re-open the temp file with the new password and decrypt the body** → only then
atomically replace `vault.pv`. If any step fails, the old file is untouched. The vault body does not
need re-encrypting (same DEK), but we rewrite the whole small file anyway, which keeps the code simple.

### 3.7 Atomic, interruption-safe writes
Write `vault.pv.tmp` → `fsync` → `Files.move(ATOMIC_MOVE)` over `vault.pv`. On start-up, a left-over
`.tmp` is deleted (the real file is still the last good version). A test kills the write half-way
and checks the vault still opens.

### 3.8 Lock
`VaultSession.close()` overwrites the DEK and secret byte arrays with zeros, drops all decrypted
objects, clears UI state (all codes hidden) and returns to the unlock screen.

**Honest limitation:** Kotlin `String`s (Compose text fields, issuer names) cannot be wiped, and
the Java garbage collector may leave copies in memory. Secrets are kept as `ByteArray` and wiped
where we control them, but "zero copies in memory" cannot be guaranteed on Android. This is
recorded, not hidden.

### 3.9 Backups (Phase 6, built)
Separate file chosen by the user through Android's file picker (no storage permission):
`magic "PVBK" | version | Argon2 settings + fresh salt | nonce | AES-GCM(backupKey, accounts JSON, AAD = header)`.
Backup key = Argon2id(**backup password**, which must differ from the master password and be at least 12 characters).
Restore decrypts **in memory**, validates, shows a summary, asks for confirmation, then writes the
accounts with the *current* DEK and slots through the normal verified atomic write. A failed
restore never touches the current vault. Layout and details: `core/vault/.../VaultBackup.kt`.
- Backup AAD = the entire backup header (magic, version, Argon2 settings, salt).
- The backup password is checked against the master password (one Argon2 run) and refused if equal.
- The file is written through Android's file picker (no storage permission), then read back and
  decrypted again before the app says "saved". The picker sends the app to the background, so
  auto-lock gets a one-time grace of up to 2 minutes; it still locks if the user doesn't come back.
- The dashboard shows a reminder until the first backup exists (spec §7.3).

## 3.10 App-level flow (Phase 4)

`VaultController` (app) is the only holder of the unlocked `VaultSession`. States: NoVault → setup;
Locked → unlock screen; Unlocked → the app. Locking closes the session (wipes keys and secrets)
and removes the whole unlocked UI from composition. Auto-lock follows the whole-app
background signal (`ProcessLifecycleOwner`), so rotation and permission dialogs don't lock.
Wrong passwords are throttled after 5 attempts (30 s doubling to 15 min, stored across restarts).
A dead biometric slot (key invalidated or missing) is removed after the next password unlock;
the password slot is never touched. Turning biometrics on from the Security centre needs the
master password first, then a fingerprint.

## 3.14 Import and security report (ADR 0012)

`:core:vault` `importing/Importer.kt` reads Google Authenticator export QR codes (protobuf), Aegis and 2FAS
files (plain or encrypted via `ImportKdf` scrypt / PBKDF2 + AES-GCM), validates every entry, and returns
accounts plus skip reasons. `VaultSession.addAll` saves them in one verified write. The app's
`SecurityReport` turns live checks into plain-English report lines.

## 3.13 Rooted-device block (release builds, ADR 0011)

On each start `IntegrityGate` runs `DeviceIntegrity` (`:core:keystore`): a throwaway EC key with a random
32-byte attestation challenge → the chip-signed certificate chain → `AttestationVerifier`: every signature,
root key = one of Google's two attestation roots (`AttestationRoots.kt`, from the official list), challenge
matches, attestation in TEE/StrongBox, hardware-enforced RootOfTrust says **deviceLocked** and boot state
**Verified** or **SelfSigned**. Anything else → release shows `BlockedScreen` (vault untouched, "Check again");
debug shows a warning banner. Offline; nothing leaves the phone.

## 3.12 Operations always finish (Phase 7)

Every `VaultController` operation runs under one mutex **and** `NonCancellable`. Screens start these
operations from their own coroutine scopes, which are cancelled when the screen changes. Unlocking swaps the
unlock screen out, which used to abandon the unlock's follow-up step (removing a dead biometric slot) in
about 1 run in 3. Found by `BiometricRecoveryTest`; fix confirmed by repeated runs.

## 3.11 Display and account management (Phase 5)

- Codes: hidden by default, one revealed at a time, auto-hide after 10/30/60 s (default 30), hidden on leaving the app.
- Copy: clipboard entry marked sensitive (Android 13+ hides it in previews and keyboards), cleared after
  15/30/60 s (default 30) on a best-effort basis (see `SensitiveClipboard.kt` for the limits).
- Search by service/account name only (accent- and case-insensitive), never by secret.
- Manage: rename, icon colour, move up/down, delete with a warning dialog. The secret can't be edited (re-add instead).
- Letter icons, not logos: logos would need downloading, and the app has no internet access.
- Settings (non-secret, SharedPreferences): theme, reveal time, clipboard time, auto-lock.
- Whole window ignores touches while obscured by another app (tapjacking, R23).

## 4. Other security behaviour

| Area | Design |
|---|---|
| Network | **No `INTERNET` permission.** A build check fails if any library sneaks it into the merged manifest. |
| Android backup | `allowBackup="false"` + `dataExtractionRules` excluding everything (cloud + device transfer) + vault in `noBackupFilesDir`. Belt and braces. |
| Screenshots | `FLAG_SECURE` on the single activity (all screens), so nothing appears in screenshots, recordings or the recent-apps preview. |
| Clipboard | Marked sensitive (Android 13+ `EXTRA_IS_SENSITIVE`); cleared after the chosen time (default 30 s) on a best-effort basis (can fail if Android kills the app first; documented). |
| Components | One exported activity (the launcher). No services, receivers or providers exported. Incoming intents ignored except launch. |
| Camera | Permission asked only when the user taps "Scan QR". Frames processed on-device and never stored. |
| Logging | No logging of secrets anywhere. Release builds strip `Log` calls with R8 rules; a test greps the codebase for logging in crypto/vault/totp modules. |
| Brute force | Argon2id makes each guess cost ~0.5–1 s. In-app: increasing delay after 5 wrong attempts. |
| Root | No root detection in v1 (it can be bypassed, and the spec forbids claiming it protects). Documented as an accepted risk. |

## 5. Dependencies (all free and open source; exact versions pinned in `gradle/libs.versions.toml`)

| Need | Choice | Licence | Notes |
|---|---|---|---|
| UI | Jetpack Compose (BOM), Navigation Compose, Lifecycle | Apache-2.0 | Official Google |
| AES-GCM, HMAC, SecureRandom | Built into Android (`javax.crypto`, Conscrypt) | — | No extra library |
| Argon2id | **Bouncy Castle `bcprov-jdk18on` 1.87** (`Argon2BytesGenerator`), see D3 / ADR 0004 | MIT-style | Benchmarked on the Pixel 8 Pro: 64 MiB / 2 passes = 0.86 s |
| Biometrics | `androidx.biometric` **1.4.0** (stable by Dec 2026) | Apache-2.0 | Strong (Class 3) only, CryptoObject-bound |
| Camera | CameraX `camera-camera2`, `camera-lifecycle`, `camera-compose` (1.7.0) | Apache-2.0 | Official Google. Not `camera-view`: it drags in video + a network permission (ADR 0010) |
| QR decoding | **zxing-cpp Android wrapper** `io.github.zxing-cpp:android` (3.2.2) | Apache-2.0 | Fully offline, adds no permissions, native libraries 16 KB-aligned (checked). See D4 for why not ML Kit |
| Serialisation | `kotlinx.serialization`, for navigation routes only (the vault uses its own binary format) | Apache-2.0 | Official JetBrains |
| TOTP + Base32 | **Written in-house** on top of `javax.crypto.Mac` | — | ~150 lines, verified against RFC 6238 vectors. Not "custom crypto": HMAC comes from the platform |
| DI | **Manual constructor injection** (one `AppContainer`) | — | See D2 |
| Tests | JUnit, Robolectric (only if needed), AndroidX Test + Espresso/Compose test on emulator | EPL/Apache | |

Each dependency gets a version pin, Gradle dependency verification (checksums), and an OWASP
Dependency-Check / OSV scan in Phase 7.

## 6. Decisions (approved 2026-12-07; full records in [`docs/adr/`](adr/))

- **D1. Fewer modules than spec §10.** The spec lists about 15 modules. For one developer that's a
  lot of Gradle plumbing for no security gain. The important split (crypto/storage separate from UI,
  enforced by modules) is kept. Feature modules can be split out later if the app grows.
- **D2. Manual DI instead of Hilt.** Fewer dependencies, no code generation, easier to read.
  The spec allows DI "where it improves maintainability"; at this size it does not.
- **D3. Argon2id library.** Bouncy Castle (maintained, pure Java) is the default. In Phase 3 we
  benchmark it on your phone against the 64 MiB / 0.5–1 s target. Pure Java may be slower and
  uses the Java heap (risk of running out of memory on low-end phones). If it misses the target,
  switch to Argon2Kt (native). Both are checked against RFC 9106 test vectors.
- **D4. zxing-cpp, not Google ML Kit.** ML Kit's own data-disclosure page says its SDKs collect
  device, app and performance data for analytics. That conflicts with "no tracking", even though
  without an INTERNET permission it couldn't send anything. zxing-cpp is open source and fully offline.
- **D5. Own TOTP code.** RFC 6238 is short and fully specified with official test vectors. A library
  would add a dependency for less code than its own tests.
- **D6. Body + header in one file, rewritten whole on each save.** The file is a few KB, so this is
  simpler and safer than partial updates.
