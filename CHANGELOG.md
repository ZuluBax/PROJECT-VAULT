# Changelog

## 0.1.0 (unreleased): Phase 1 project skeleton
- Gradle project: `:app`, `:core:crypto`, `:core:totp`, `:core:vault`, `:core:keystore`. Min Android 10 (API 29), targets Android 17 (API 37).
- Application ID and code package: `app.projectvault.android` (ADR 0009).
- Compose navigation skeleton for the 7 spec screens (placeholders that say which phase fills them).
- Security: screenshot blocking on all screens, Android backup and device transfer disabled, a build gate that fails on INTERNET or unexpected exported components, release log stripping, and dependency checksum verification.
