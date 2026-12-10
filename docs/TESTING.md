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
| R8 (codes hidden) | `ManualEntryFlowTest`: hidden by default, one at a time, hidden again after leaving the app (mutation checked: removing hide-on-leave fails the test) | Done for Phase 2 (timers in Phase 5) |
| R11 (no secret in text output) | `TotpParametersTest.toStringNeverContainsSecret` (mutation checked) | Done |
| R19 (malicious QR / otpauth) | `OtpAuthUriParserTest` (14 tests, incl. 5,000 random inputs), `ProvisioningValidatorTest`, `QrCodeDecoderTest` on device | Done |
| TOTP correctness | `TotpTest`: all RFC 6238 + RFC 4226 vectors, plus 15 extra cases computed independently in Python | Done |
| R8 (screenshots) | `MainActivitySecurityTest.windowHasFlagSecure` (fails when FLAG_SECURE is removed, mutation checked 2026-12-07) + manual `adb screencap` shows a black frame | Done |
| R12 (no network) | `verify*ManifestSecurity` fails the build on INTERNET (checked by adding it temporarily) | Done |
| R13 (no Android backup) | Manifest gate checks allowBackup=false + dataExtractionRules; `bmgr` test due in Phase 7 | Partly |
| R14 (exported components) | Manifest gate: release allows only MainActivity + the OS-shell-only ProfileInstallReceiver | Done |
| R21 (supply chain) | `gradle/verification-metadata.xml` checksums; a tampered checksum fails the build (checked) | Done |
| Others | Phases 2–7 | To do |

## Results log
- 2026-12-07: `assembleDebug assembleRelease lint test` green. On-device tests 2/2 pass on Android 10 (API 29) and Android 17 (API 37) emulators. Not yet run on the Pixel 8 Pro.
- 2026-12-10: after the app ID rename, clean `assembleDebug assembleRelease lint test` green; on-device tests 2/2 on API 29 + API 37 emulators.
- 2026-12-10 (Phase 2): `:core:totp` 43/43 unit tests pass. RFC values cross-checked against Python's hmac. 8/8 deliberate bugs caught (mutation checks: sign mask, zero padding, 32-bit counter, secret in toString, no defensive copy, hidden-character check, duplicate parameters, Base32 bad characters).
  On-device 7/7 on Android 10 + Android 17 emulators. On the Pixel 8 Pro: the 3 QR-decoding tests + the screenshot test pass (arm64 native zxing-cpp works); the 3 Compose UI tests could not run because the phone was locked. **Re-run on the unlocked phone.**
  zxing-cpp/CameraX native libraries checked: all 16 KB page-aligned (Google Play requirement).
- 2026-12-10: Pixel 8 Pro (Android 17), unlocked: on-device tests **7/7 pass** (screenshot blocking, start screen, manual-entry flow incl. correct code + hide-on-leave, invalid entry, 3 QR decoding tests on arm64).
