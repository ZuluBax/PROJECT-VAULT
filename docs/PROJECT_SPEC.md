# PROJECT VAULT
## Android Authenticator – Full Development Specification

**Document version:** 1.0  
**Project status:** Approved for development  
**Initial platform:** Android  
**Minimum Android version:** Android 10 (API 29)  
**Development language:** Kotlin  
**UI framework:** Jetpack Compose  
**Primary development assistant:** Claude Code  
**Initial release:** Private personal-use application  
**Future objective:** Potential public release through Google Play

---

# 1. Project Overview

## 1.1 Vision

Build a standalone, security-focused Android authenticator that provides secure storage and generation of time-based one-time passwords (TOTP).

The application must operate independently, without mandatory accounts, cloud services, advertising, tracking or internet connectivity.

The application should be designed with future commercial distribution in mind, even though the initial release is strictly for personal use.

The primary objectives are:

- Strong encryption and secure key management.
- Reliable two-factor authentication code generation.
- Offline-first functionality.
- Secure local storage.
- Password and biometric authentication.
- Individual code visibility controls.
- Encrypted manual backups.
- Transparent security architecture.
- Maintainable, well-tested code.

**Core philosophy: Security first. Privacy by design. No unnecessary complexity.**

## 1.2 Product principles

1. Never store authentication secrets in plaintext on persistent storage.
2. Never store or log the user's master password.
3. Never transmit authentication secrets over a network.
4. Never introduce advertising or tracking.
5. Never implement custom cryptographic algorithms.
6. Never bypass Android's security mechanisms.
7. Never compromise security for convenience without documented approval.
8. Never claim security guarantees that cannot be demonstrated through testing.

---

# 2. Functional Requirements

## 2.1 Authentication dashboard

The main dashboard must display registered authentication accounts.

Each account should support:

- Service or issuer name.
- Account username or identifier.
- Service icon or user-selected icon.
- Current six- or eight-digit TOTP code.
- Countdown indicator.
- Individual reveal/hide control.
- Copy-to-clipboard action.
- Account editing.
- Account deletion.
- Account organisation.
- Search functionality.

### Code visibility

All codes must be hidden by default.

The user must individually reveal a code.

Requirements:

- Codes remain hidden when the application launches.
- Codes remain hidden when the vault is locked.
- Revealing one account must not reveal other accounts.
- A revealed code should automatically hide after a configurable short period.
- Switching applications should hide revealed codes.
- Returning from the background should require individual re-revealing.
- Clipboard contents should be cleared on a best-effort basis after a short configurable period.

Default reveal duration: 30 seconds.

## 2.2 Account management

Users must be able to add accounts through:

1. QR code scanning.
2. Manual account entry.

Account fields:

- Issuer.
- Account name.
- Secret key.
- Algorithm.
- Number of digits.
- Time period.

Default settings:

- Algorithm: SHA-1.
- Digits: 6.
- Period: 30 seconds.

Support:

- SHA-1.
- SHA-256.
- SHA-512.
- Six-digit codes.
- Eight-digit codes.
- Custom supported time periods.

Validate all imported provisioning data before accepting it.

Never log scanned QR contents or authentication secrets.

## 2.3 Authentication

The application must require a master password and support biometric authentication.

### Master password

- User creates a master password during initial setup.
- Minimum length: 12 characters.
- No arbitrary maximum that would prevent long passphrases.
- Password must never be stored directly.
- Password must be processed through Argon2id.
- Password changes must not require exporting or recreating accounts.

### Biometric authentication

Support Android BiometricPrompt.

Use Android Keystore authentication-bound cryptographic keys where supported.

Requirements:

- Biometric access must be explicitly enabled by the user.
- Biometric authentication must not replace the master password as the ultimate recovery method.
- Failed biometric authentication must not expose vault information.
- Biometric key invalidation must be handled safely.
- If biometrics become unavailable, the master password must remain usable.

### Automatic locking

Provide configurable locking:

- Immediately when the application enters the background.
- After 30 seconds.
- After 1 minute.
- After 5 minutes.

Default: Immediately when entering the background.

Locking must clear decrypted secrets and sensitive screen state as far as practical.

---

# 3. Cryptographic Architecture

This is the most critical component of the project.

Claude Code must not improvise cryptographic implementations.

Use established, maintained cryptographic libraries and Android security APIs.

## 3.1 Encryption standards

| Component | Standard |
|---|---|
| Vault encryption | AES-256-GCM |
| Key derivation | Argon2id |
| Vault encryption key | Random 256-bit key |
| Password salt | Cryptographically random |
| Encryption nonce | Unique 96-bit nonce |
| Biometric protection | Android Keystore |
| Authentication codes | RFC 6238 TOTP |
| Message authentication | GCM authentication tag |

Never reuse an AES-GCM nonce with the same encryption key.

Never create a custom encryption algorithm.

## 3.2 Key architecture

Implement envelope encryption.

Generate a random 256-bit Data Encryption Key (DEK).

This key encrypts the vault.

The DEK must have two independent protection mechanisms.

### Password protection

1. User enters master password.
2. Argon2id derives a Key Encryption Key (KEK).
3. KEK decrypts the password-protected copy of the DEK.
4. The DEK decrypts the vault.

### Biometric protection

1. Generate a separate Android Keystore key.
2. Require biometric authentication for its use.
3. Use it to protect a second copy of the DEK.
4. Authenticate through BiometricPrompt.
5. Retrieve the DEK after successful authentication.

Use an authenticated encryption mechanism for the DEK wrapping operation.

The biometric key must never be exported from Android Keystore.

### Password changes

Changing the master password must:

- Verify the existing password.
- Derive a new KEK with a fresh salt.
- Re-encrypt the DEK under the new KEK.
- Preserve the existing encrypted vault.
- Verify the new password works before completing the operation.

### Biometric invalidation

Handle biometric enrolment changes, device security changes and Keystore invalidation.

The user must be able to disable and reconfigure biometric access using the master password.

Never delete or overwrite the password-protected DEK during biometric recovery.

## 3.3 Argon2id requirements

Use a maintained Argon2id implementation.

Do not implement Argon2id manually.

Requirements:

- Unique random salt for every password derivation.
- Store derivation parameters with the encrypted key metadata.
- Benchmark memory and processing requirements on supported Android devices.
- Target approximately 64 MiB or more memory where device capability permits.
- Target an appropriate interactive derivation time, initially around 500–1000 ms.
- Increase cost where practical without making the application unusable.
- Provide safe handling of resource exhaustion.

All cryptographic parameters must be configurable through versioned metadata.

---

# 4. Local Data Storage

Use a local encrypted vault.

Preferred approach: a dedicated encrypted vault file with a versioned binary or structured format.

The vault must contain:

- Account identifiers.
- Issuers.
- Usernames.
- Authentication secrets.
- TOTP configuration.
- Account display preferences.
- Vault metadata.

All sensitive records must be encrypted using AES-256-GCM.

Use authenticated metadata as additional authenticated data (AAD) where appropriate.

Requirements:

- Never write plaintext secrets to disk.
- Never store authentication secrets in SharedPreferences or DataStore.
- Never put authentication secrets in application logs.
- Avoid unnecessary copies of decrypted secrets in memory.
- Use transactional file updates.
- Protect against interrupted writes.
- Use atomic replacement when updating the vault.
- Validate vault integrity before accepting decrypted data.

Exclude vault files, encryption metadata and other sensitive material from Android cloud backup and device-transfer backup.

---

# 5. TOTP Authentication Engine

Implement RFC 6238.

Use established cryptographic primitives and official test vectors.

Requirements:

- Support standard HOTP counter calculations as required by TOTP.
- Correct time-step calculations.
- Correct handling of Unix timestamps.
- Correct handling of supported HMAC algorithms.
- Correct code truncation and digit formatting.
- Automatic code refresh.
- Accurate countdown indicators.
- Handle device clock changes.
- Handle invalid account configuration safely.

TOTP generation must be completely offline.

Use the device's system clock.

Do not require an external time server.

### Testing

Test against official RFC 6238 test vectors.

Test all supported algorithms, digit counts and time periods.

Verify that generated codes match independently calculated reference results.

---

# 6. QR Code Scanning

Use CameraX and an appropriate maintained on-device barcode scanning library.

Requirements:

- Scan standard otpauth:// provisioning URIs.
- Support TOTP provisioning.
- Parse issuer, account name, secret, algorithm, digits and period.
- Validate required fields.
- Reject unsupported provisioning formats.
- Display an account preview before saving.
- Never automatically save invalid QR data.
- Never transmit QR contents externally.

Camera permission should only be requested when the user chooses QR scanning.

---

# 7. Backup and Recovery

Initial release must support manual encrypted backups only.

No automatic cloud backups.

No cloud synchronisation.

No unencrypted export by default.

## 7.1 Backup creation

The user can manually export their vault.

The backup must:

- Use a separate backup password.
- Use Argon2id for backup key derivation.
- Use AES-256-GCM encryption.
- Generate fresh random salts and nonces.
- Contain versioned format metadata.
- Contain all required account information.
- Exclude unnecessary sensitive application state.
- Be integrity-verified.

The backup password must not automatically be the same as the master password.

## 7.2 Backup restoration

Restoration must:

1. Allow the user to select a backup file.
2. Validate its format.
3. Request the backup password.
4. Derive the decryption key.
5. Authenticate and decrypt the backup.
6. Validate the decrypted structure.
7. Display a restoration summary.
8. Require confirmation.
9. Create a safe replacement vault.
10. Verify the restored vault can be unlocked.

A failed restore must never corrupt the existing vault.

## 7.3 Recovery policy

There must be no developer backdoor or master recovery key.

If the master password and backup password are both lost, recovery may be impossible.

Explain this clearly during initial setup.

Provide a reminder to test backup restoration.

---

# 8. Android Security Requirements

Minimum supported platform: Android 10 (API 29).

Use supported Android security APIs.

Requirements:

- Android Keystore integration.
- AndroidX Biometric.
- Secure random generation.
- FLAG_SECURE on sensitive screens.
- Appropriate clipboard protection.
- Disable unnecessary application components.
- Protect exported Android components.
- Validate all incoming intents and data.
- Use Android's encrypted transport defaults.
- No unnecessary network permissions.
- No unnecessary accessibility permissions.
- No unnecessary location permissions.
- No unnecessary contacts or storage permissions.

The application should not request internet access in its initial implementation.

If a future feature requires network access, it must be separately reviewed and approved.

Rooted or compromised devices should be treated as potentially unsafe environments.

Do not claim that root detection guarantees security.

---

# 9. User Interface and Design

Use Kotlin and Jetpack Compose.

The design should be premium, minimalist and security-focused.

## Required screens

### Screen 1 – Initial setup

- Welcome screen.
- Security explanation.
- Master password creation.
- Master password confirmation.
- Biometric setup.
- Backup and recovery warning.

### Screen 2 – Vault unlock

- Application branding.
- Password entry.
- Biometric unlock.
- Error handling.
- Unlock status.

### Screen 3 – Dashboard

- Account list.
- Individual hidden codes.
- Reveal controls.
- Countdown indicators.
- Search.
- Add account action.

### Screen 4 – Add account

- QR scanning.
- Manual account entry.
- Validation.
- Account preview.

### Screen 5 – Account management

- Edit account.
- Change display settings.
- Delete account.
- Confirm destructive actions.

### Screen 6 – Security centre

- Master password changes.
- Biometric settings.
- Automatic locking.
- Backup and recovery.
- Security information.

### Screen 7 – Application settings

- Dark theme.
- Light theme.
- Follow system appearance.
- (Lock timeout lives only in the Security centre, screen 6: it was in both and confused testers, 2026-12-11.)
- Code reveal duration.
- About and version information.

## Design requirements

- Modern minimalist interface.
- Clean typography.
- Consistent spacing.
- Accessible contrast.
- Clear security indicators.
- Smooth but restrained animations.
- No unnecessary visual clutter.
- Support different Android screen sizes.

Default appearance: Follow system theme.

---

# 10. Technical Architecture

Use a modular architecture with clear separation of responsibilities.

Proposed modules:

```text
ProjectVault/
│
├── app/
│
├── core/
│   ├── common/
│   ├── crypto/
│   ├── security/
│   ├── storage/
│   ├── totp/
│   └── backup/
│
├── feature/
│   ├── onboarding/
│   ├── authentication/
│   ├── dashboard/
│   ├── accounts/
│   ├── qrscanner/
│   ├── securitysettings/
│   └── preferences/
│
├── domain/
│   ├── models/
│   ├── repositories/
│   └── usecases/
│
└── testing/
    ├── unit/
    ├── integration/
    └── security/
```

Use MVVM with repository and use-case layers.

Keep cryptographic operations independent from UI components.

Do not allow UI components to access raw encryption keys directly.

Use dependency injection where it improves maintainability and testability.

All dependencies must be reviewed, version-pinned and checked for known vulnerabilities.

---

# 11. Testing Strategy

Testing is mandatory throughout development.

## Unit testing

Test:

- Argon2id key derivation.
- AES-256-GCM encryption and decryption.
- Key wrapping and unwrapping.
- Password verification.
- TOTP calculations.
- QR provisioning parsing.
- Backup generation.
- Backup restoration.
- Vault validation.

## Integration testing

Test:

- Initial vault creation.
- Password unlocking.
- Biometric unlocking.
- Password changes.
- Biometric invalidation.
- Account creation.
- Account deletion.
- Application locking.
- Backup and restore.
- Recovery after application termination.

## Security testing

Test:

- Incorrect passwords.
- Corrupted vault files.
- Modified encrypted data.
- Invalid authentication tags.
- Invalid backup passwords.
- Reused nonce prevention.
- Unauthorised component access.
- Sensitive information in logs.
- Sensitive information in backups.
- Screenshots and recent-app previews.
- Application interruption during vault updates.
- Device reboot and recovery behaviour.

## Device testing

Test on:

- Android 10.
- A recent Android version.
- A device with biometric hardware.
- A device without biometric hardware, where practical.
- A device with hardware-backed Keystore support.
- A device where hardware-backed protection is unavailable.

Do not assume all Android devices offer identical hardware security capabilities.

---

# 12. Development Roadmap

Development must be completed in controlled stages.

Do not move to the next stage until the current stage passes its acceptance criteria.

## Phase 1 – Project foundation

- Create Android Studio project.
- Configure Kotlin.
- Configure Jetpack Compose.
- Configure Gradle.
- Establish module structure.
- Configure Git.
- Configure unit testing.
- Create initial UI navigation.

**Acceptance criteria:** Application builds, launches and runs on Android 10 or newer.

## Phase 2 – TOTP engine

- Implement TOTP.
- Support SHA-1, SHA-256 and SHA-512.
- Support six- and eight-digit codes.
- Implement account models.
- Implement manual account creation.
- Implement QR provisioning.
- Test against official reference vectors.

**Acceptance criteria:** Correct authentication codes are generated and validated against reference tests.

## Phase 3 – Encryption engine

- Implement Argon2id.
- Implement AES-256-GCM.
- Implement random DEK generation.
- Implement password-based key wrapping.
- Implement encrypted vault storage.
- Implement secure file updates.
- Add cryptographic tests.

**Acceptance criteria:** Vault data remains unreadable without successful key recovery and authentication.

## Phase 4 – Authentication and Android integration

- Implement master password authentication.
- Integrate Android Keystore.
- Implement biometric key protection.
- Implement biometric unlocking.
- Implement biometric invalidation handling.
- Implement automatic locking.
- Implement secure screen behaviour.

**Acceptance criteria:** Both authorised unlocking methods work correctly, including recovery when biometric access becomes unavailable.

## Phase 5 – User interface

- Complete dashboard.
- Implement individual code visibility.
- Implement countdown indicators.
- Implement account management.
- Implement security settings.
- Implement dark and light themes.
- Improve accessibility.

**Acceptance criteria:** Complete application workflow works without exposing hidden codes unintentionally.

## Phase 6 – Backup and recovery

- Implement manual backup.
- Implement separate backup password.
- Implement encrypted backup format.
- Implement restore.
- Implement integrity validation.
- Test recovery on another device.

**Acceptance criteria:** Backup can be restored successfully without compromising the existing vault if restoration fails.

## Phase 7 – Security hardening

- Complete security testing.
- Conduct dependency audits.
- Review Android permissions.
- Review storage behaviour.
- Review cryptographic implementation.
- Assess against OWASP MASVS.
- Resolve critical and high-severity findings.

**Acceptance criteria:** No unresolved critical or high-severity security findings. Document any remaining limitations.

## Phase 8 – Personal release

- Generate signed release build.
- Install on personal Android device.
- Test with non-critical accounts.
- Verify manual backups.
- Verify restoration.
- Run alongside an existing authenticator.

**Acceptance criteria:** Application is stable, functional and suitable for controlled personal use.

---

# 13. Future Commercial Release

Public distribution is not part of the initial development scope.

However, the architecture should accommodate:

- Google Play distribution.
- Application signing and release management.
- Privacy policy.
- Security documentation.
- Independent security assessment.
- Dependency and vulnerability monitoring.
- Versioned database and backup migrations.
- User-facing security disclosures.
- Accessibility requirements.
- Support documentation.

Any future network-enabled functionality requires a separate security review.

No commercial features should compromise the original privacy-first architecture.

---

# 14. Definition of Done

Version 1.0 cannot be considered complete until:

- [ ] Application works on Android 10 or newer.
- [ ] TOTP generation passes reference tests.
- [ ] QR scanning works.
- [ ] Manual account creation works.
- [ ] AES-256-GCM vault encryption works.
- [ ] Argon2id password derivation works.
- [ ] Master password authentication works.
- [ ] Biometric authentication works on supported devices.
- [ ] Biometric recovery works.
- [ ] Individual code visibility works.
- [ ] Automatic locking works.
- [ ] Manual encrypted backups work.
- [ ] Backup restoration works.
- [ ] Application works offline.
- [ ] No authentication secrets appear in logs.
- [ ] Sensitive information is excluded from Android backups.
- [ ] No unresolved critical or high-severity security issues.
- [ ] Release build passes all acceptance tests.

---

# 15. Claude Code Development Instructions

Claude Code must operate as a virtual development team consisting of:

- Software architect.
- Android developer.
- Cryptography specialist.
- Application security engineer.
- QA automation engineer.
- Code reviewer.

## Working methodology

Follow this process for every development task:

1. Understand the requirement.
2. Inspect the existing project.
3. Identify affected components.
4. Explain the proposed implementation.
5. Identify security implications.
6. Write or update tests.
7. Implement the change.
8. Run relevant tests.
9. Review the code.
10. Document the result.

Do not skip testing to save time.

## Mandatory restrictions

- Do not invent cryptographic algorithms.
- Do not substitute encryption standards without approval.
- Do not introduce cloud services.
- Do not introduce advertising or analytics.
- Do not introduce unnecessary dependencies.
- Do not introduce network permissions without approval.
- Do not store plaintext authentication secrets.
- Do not log sensitive information.
- Do not silently change project architecture.
- Do not remove existing tests to make a build pass.
- Do not mark incomplete features as finished.
- Do not claim security certification without independent verification.

## Scope management

Build only what is approved in this specification.

If Claude identifies a potentially useful additional feature:

1. Explain why it is useful.
2. Identify its security implications.
3. Estimate its development impact.
4. Request approval before implementing it.

No scope creep.

## Documentation requirements

Maintain:

- README.md
- CLAUDE.md
- ARCHITECTURE.md
- SECURITY.md
- THREAT_MODEL.md
- TESTING.md
- CHANGELOG.md

Every significant architectural or cryptographic decision must be documented.

Use architecture decision records (ADRs) for significant changes.

## Git requirements

- Use meaningful commit messages.
- Keep changes focused.
- Do not commit secrets.
- Do not commit signing keys.
- Do not commit personal authentication data.
- Keep the main branch buildable.
- Review changes before merging.

---

# 16. First Task for Claude Code

Before writing application code, Claude must:

1. Inspect the development environment.
2. Check Android Studio and Android SDK availability.
3. Check installed JDK and Gradle versions.
4. Check Android 10 compatibility.
5. Research maintained dependencies for Argon2id, Android Keystore, QR scanning and TOTP.
6. Verify dependency licences and security status.
7. Propose the complete project structure.
8. Identify cryptographic implementation risks.
9. Create an initial threat model.
10. Produce a phased implementation plan.

**Do not begin implementing the encryption engine until the proposed key-management architecture has been reviewed and approved.**

The first deliverable should be the architecture and threat model, not a rushed application prototype.

---

# Final Project Principle

Project Vault must be built as a serious security application.

We are not trying to create an attractive imitation of an existing authenticator.

We are building an independent authentication product with transparent security, strong encryption, offline operation, reliable recovery and maintainable architecture.

Security must be demonstrated through implementation, testing and review.

**If a feature makes the application less secure, it does not belong in the initial release.**
