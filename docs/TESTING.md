# Testing

## How to run
| What | Command | Needs |
|---|---|---|
| Unit tests (fast, on the PC) | `./gradlew test` | nothing |
| Lint | `./gradlew lint` | nothing |
| Manifest security gate | `./gradlew :app:verifyReleaseManifestSecurity` (also runs on every `assemble`) | nothing |
| On-device tests | `./gradlew :app:connectedDebugAndroidTest` | a running emulator or a connected phone |
| Everything before a commit | `./gradlew assembleDebug assembleRelease lint test` | nothing |

Emulators: `pv_api29` (Android 10, minimum) and `pv_api37` (Android 17). On this PC, start them headless with
`emulator -avd pv_api29 -no-window -gpu guest` (the default `swiftshader_indirect` graphics mode crashes here).

## Rules
- Tests come first for crypto, vault, TOTP and parser code, and each one is checked against a broken version of the code ("mutation check").
- Never delete or weaken a test to make the build pass.
- Threat-model requirements (R1–R24) map to tests; the table below tracks that.

## Threat-model coverage
| Req | Test | Status |
|---|---|---|
| R8 (screenshots) | `MainActivitySecurityTest.windowHasFlagSecure` (fails when FLAG_SECURE is removed, mutation checked 2026-12-07) + manual `adb screencap` shows a black frame | Done |
| R12 (no network) | `verify*ManifestSecurity` fails the build on INTERNET (checked by adding it temporarily) | Done |
| R13 (no Android backup) | Manifest gate checks allowBackup=false + dataExtractionRules; `bmgr` test due in Phase 7 | Partly |
| R14 (exported components) | Manifest gate: release allows only MainActivity + the OS-shell-only ProfileInstallReceiver | Done |
| R21 (supply chain) | `gradle/verification-metadata.xml` checksums; a tampered checksum fails the build (checked) | Done |
| Others | Phases 2–7 | To do |

## Results log
- 2026-12-07: `assembleDebug assembleRelease lint test` green. On-device tests 2/2 pass on Android 10 (API 29) and Android 17 (API 37) emulators. Not yet run on the Pixel 8 Pro.
- 2026-12-10: after the app ID rename, clean `assembleDebug assembleRelease lint test` green; on-device tests 2/2 on API 29 + API 37 emulators.
