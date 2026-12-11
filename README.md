# Project Vault

A security-first, offline Android authenticator (TOTP 2FA codes). No accounts, no cloud, no ads,
no tracking, no internet permission. Kotlin + Jetpack Compose, Android 10+.

### 📥 [Download for Android](https://github.com/ZuluBax/PROJECT-VAULT/releases)

<img src="docs/images/releases-qr.png" alt="QR code that opens the Project Vault releases page" width="150" align="right">

Get the signed app from the [Releases page](https://github.com/ZuluBax/PROJECT-VAULT/releases), copy it to
your phone and open it to install. See [Install on an Android phone](#install-on-an-android-phone) for the
steps and how to verify the download. (Won't run on a rooted phone — by design.)

**On a phone:** scan the QR code to open the releases page, then download the APK.

**Status:** 0.9.0-beta.1, a beta still in development and testing. Keep using your current authenticator alongside it
and keep a backup until the trial in [docs/RELEASE.md](docs/RELEASE.md) is done. See
[docs/DEVELOPMENT_STATUS.md](docs/DEVELOPMENT_STATUS.md).

## Design
- [Architecture and key management](docs/ARCHITECTURE.md): Argon2id + AES-256-GCM envelope encryption, Android Keystore biometrics
- [Threat model](docs/THREAT_MODEL.md) · [Security status](docs/SECURITY.md) · [Testing](docs/TESTING.md) · [Decisions](docs/adr/)

## Download

See **Install on an Android phone** below for the ready-to-install app, or build it yourself under **Set up a PC**.

## Install on an Android phone

Download the signed app from the [Releases page](https://github.com/ZuluBax/PROJECT-VAULT/releases),
copy it to your phone, and open it to install. Android will ask you to allow installing from this source.

**Requirements and notes**
- Android 10 or newer.
- Project Vault **will not run on a rooted device or one with an unlocked bootloader** — this is deliberate
  (a security app shouldn't run where its memory can be read). You'll see a "can't open on this phone" screen.
- Sideloaded apps don't auto-update: to update, download the newer APK and install it over the old one
  (your vault is kept, as long as it's signed with the same key — all official releases are).

**Verify the download (recommended).** Check the file's SHA-256 matches the one on the release page:
```
sha256sum project-vault-<version>.apk      # Linux/macOS
certutil -hashfile project-vault-<version>.apk SHA256   # Windows
```
Every official release is signed with the same certificate (SHA-256 fingerprint
`12AA1094 20820D6B ED183F79 0903B844 6CF17957 735A5F1A 82075E9A 5509D57A`). Android refuses to install an
update whose signature doesn't match, so a tampered or fake build can't replace a genuine install.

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
