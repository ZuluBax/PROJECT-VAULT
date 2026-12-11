# Project Vault: instructions for Claude

Offline Android TOTP authenticator (Kotlin, Jetpack Compose, min API 29). Personal use first.

Code lives at ~/Projects/ProjectVault (NOT Google Drive); GitHub ZuluBax/PROJECT-VAULT is PUBLIC.
Commit as ZuluBax <29615490+ZuluBax@users.noreply.github.com>; no personal data in commits.

Commands (JAVA_HOME=~/Applications/android-studio/jbr):
- Build + checks: `./gradlew assembleDebug assembleRelease lint test`
- On-device tests: `./gradlew :app:connectedDebugAndroidTest` (emulators pv_api29 / pv_api37; start with `-gpu guest`)
- New permission? Add it to `allowedPermissions` in app/build.gradle.kts ONLY with an approved reason.
- Changed a dependency? Regenerate gradle/verification-metadata.xml (see README).

Helper scripts: `scripts/check-dependencies.sh` (OSV scan of shipped libraries), `scripts/e2e-biometric-emulator.sh`
and `scripts/e2e-biometric-invalidation-emulator.sh` (Android 10 emulator with PIN 1111 + fingerprint; unlock it and
`adb shell svc power stayon true` before UI tests or they hang on the lock screen).
Release signing: key in ~/.config/projectvault-signing (never in repo or Drive), see docs/RELEASE.md.
Vault operations in VaultController must go through `critical { }` (mutex + NonCancellable).

Owner's Pixel 8 Pro: connect over **Wi-Fi debugging** (Wireless debugging, found by mDNS; serial = `ip:port`, which
changes). Pick it with `adb devices | awk '$2=="device" && $1!~/^emulator/'`, never `adb -d` (USB only).
**Never `adb -e`** for the emulator: `-e` means "any network device" and also matches the Pixel on Wi-Fi.
Target emulators by name (`-s emulator-5554`); the scripts refuse to run without one.
The Pixel holds the owner's REAL release install (0.9.0-beta.1 since 2026-12-11, real vault): NEVER run `:app:connectedDebugAndroidTest`,
`pm clear`, uninstall or debug installs there without asking. App UI tests run on emulators. `:core:keystore`
tests are safe on the Pixel (separate package and key alias).

Read first: `docs/DEVELOPMENT_STATUS.md` ("Where we left off"), then `docs/ARCHITECTURE.md`
and `docs/THREAT_MODEL.md`. The full requirements are in `docs/PROJECT_SPEC.md` (§15 = rules for Claude).

Hard rules (from the spec, never break):
- No hand-rolled crypto; no swapping algorithms without approval (AES-256-GCM, Argon2id, Keystore, RFC 6238).
- No INTERNET permission, cloud, analytics, ads or crash-reporting SDKs.
- Never log or write plaintext secrets, QR contents or passwords.
- Never touch the password slot when handling biometric problems.
- Tests first for crypto, vault, TOTP and parser code. Never weaken or delete a test to pass.
- New features outside the spec: explain, give the security impact, and ask first.
- Secrets never go in navigation arguments, `rememberSaveable` or `SavedStateHandle`: Android can write those to disk.
- Signing keys never go in the repo or in Google Drive.
- Load the `secure-by-default` skill for security work; results go in `docs/SECURITY.md`.
- Versions: `0.x.y-beta.N` while in development. Only call a build a release candidate (`-rc`) when it is
  feature-complete, fully tested and polished, and the owner agrees it is ready for the public. Bump `versionCode` every release.
- Load the `plain-english-copy` skill when adding, changing or reviewing any text a user can see.
