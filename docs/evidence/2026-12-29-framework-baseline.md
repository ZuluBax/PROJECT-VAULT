# 2026-12-29: framework baseline (ISO 27001 / SOC 2 / HIPAA alignment)

Done by Claude Code for the owner. First pass; nothing was backdated.

## Checked
- Read `docs/SECURITY.md`, `docs/THREAT_MODEL.md`, `docs/MASVS.md`, `docs/TESTING.md`: threat model, mobile security checklist and pentest notes already exist and map closely to the framework controls.
- Not re-run today: Gradle build, JVM tests, 46 on-device tests, OSV scan (last recorded 2026-12-10/12: 152 shipped libraries, 0 vulnerabilities). A re-run needs the emulator and is the first item to do before the next release.

## Changed
- Added `docs/SECURITY_POLICIES.md` and the framework section in `docs/SECURITY.md`. No app code changed.

## Not verified
- MFA on GitHub and the signing-key holder accounts, device encryption, off-site copy of the signing key.
