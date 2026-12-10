# Security status

Scope: offline Android app with no server, no network, no accounts, no cookies and no database
server, so web checks (HTTPS, CORS, CSRF, headers, cookies, SQL, RLS) are N/A. Full 27-point pass
with the `secure-by-default` skill in Phase 7. Last updated 2026-12-10 (Phase 6).

| # | Check | Status | Notes |
|---|---|---|---|
| 1 | Authentication | OK | Master password (Argon2id, 12+ chars) + optional strong biometrics via Keystore (StrongBox on Pixel); one generic error for any wrong password |
| 2 | Hide keys | OK | No API keys exist. Signing keys are git-ignored (`*.jks`, `*.keystore`, `keystore.properties`) |
| 3, 4, 7, 9, 10, 13–17, 19 | Web/DB/payment checks | N/A | No web server, browser, database server or payments |
| 6 | Input validation | Partly | otpauth parser + manual entry: strict, length-capped, hidden-character and duplicate-parameter checks, fuzz-tested (Phase 2). Backup parser: Phase 6 |
| 8 | Log suspicious activity | Open | Will log locally without secrets only; release strips `android.util.Log` (R8 rules) |
| 11 | Env/secrets | OK | `.gitignore` covers `local.properties`, keystores, `.env` |
| 12 | Rate limiting | OK | 5 free attempts, then 30 s doubling to 15 min, persisted (commit) across restarts; applies to unlock, password check and change. Moving the clock forward skips the wait (documented; Argon2 remains the main defence) |
| 18 | Upload limits | OK | Backup import capped at 16 MiB with a bounded read; magic/size checked before any password work |
| 20 | Debug off | OK | Release: minified, Log calls stripped, debug-only tooling absent (manifest gate) |
| 21 | Update dependencies | OK | All latest stable as of 2026-12-10 (incl. Bouncy Castle 1.87, released 2026); vulnerability scan tool to be added in Phase 7 |
| 22 | Remove unused packages | OK | Only Compose/AndroidX/serialization so far |
| 23 | Exposed files | N/A | No server |
| 24 | Scan Git history | OK | gitleaks run before the first push |
| 25 | Revoke leaked keys | N/A | None leaked |
| 26 | Full review | Open | Phase 7 (OWASP MASVS) |
| 27 | Test + report | In progress | See TESTING.md |

Permissions: CAMERA (QR) and USE_BIOMETRIC; legacy USE_FINGERPRINT removed from the merged manifest. Earlier: CAMERA only (QR scanning, asked for at the moment of use). The gate caught and blocked `ACCESS_NETWORK_STATE` from camera-view (ADR 0010).

Encryption engine (connected to the app in Phase 4): Argon2id + AES-256-GCM envelope encryption, tamper-evident format, atomic verified writes. See TESTING.md for the R1–R24 evidence.

Phase 5: sensitive clipboard with timed clearing, auto-hiding codes, tapjacking filter on the whole window, delete confirmation.

App-specific controls already active: no INTERNET permission (build-enforced), FLAG_SECURE on all
screens, no Android backup/device transfer, release exports only the launcher, dependency checksums.
