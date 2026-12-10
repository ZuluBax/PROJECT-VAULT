# Project Vault

A security-first, offline Android authenticator (TOTP 2FA codes). No accounts, no cloud, no ads,
no tracking, no internet permission. Kotlin + Jetpack Compose, Android 10+.

**Status:** Phase 4 of 8 (encrypted vault, master password, biometric unlock, auto-lock). Still for testing only. Not ready for real accounts. See
[docs/DEVELOPMENT_STATUS.md](docs/DEVELOPMENT_STATUS.md).

## Design
- [Architecture and key management](docs/ARCHITECTURE.md): Argon2id + AES-256-GCM envelope encryption, Android Keystore biometrics
- [Threat model](docs/THREAT_MODEL.md) · [Security status](docs/SECURITY.md) · [Testing](docs/TESTING.md) · [Decisions](docs/adr/)

## Set up a PC
1. Install Android Studio (official download from developer.android.com) and the Android SDK (platform 37.2, build-tools 37).
2. Clone this repo **outside Google Drive**.
3. Open the folder in Android Studio, or build from a terminal:
   ```
   ./gradlew assembleDebug assembleRelease lint test
   ```
   Android Studio's bundled JDK works: `export JAVA_HOME=<android-studio>/jbr`.

### Dependency checksums
Every downloaded library is checked against `gradle/verification-metadata.xml`. After **changing a
dependency version**, or on a **new operating system** (Windows downloads different tool binaries),
refresh the file and review the diff before committing:
```
./gradlew --write-verification-metadata sha256 assembleDebug assembleRelease lint test :app:assembleDebugAndroidTest
```

## Licence
MIT, see [LICENSE](LICENSE).
