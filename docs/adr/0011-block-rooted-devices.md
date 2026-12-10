# ADR 0011: Release builds refuse to open on rooted or unverifiable phones
Date: 2026-12-10. Status: Accepted (owner's decision, after the lock-out risk was explained).

**Decision:** on every start, the app asks the phone's security chip for a key-attestation proof (offline)
and checks it against Google's attestation root keys. The **release** app opens only if the chip proves a
**locked bootloader** and a **verified** (or locked, user-signed, e.g. GrapheneOS) system. Otherwise it shows
a block screen. **Debug** builds only show a warning, because emulators can never pass and all automated tests
run on them.

**Options considered:** warn only (recommended), block new setup only, block completely (chosen), none.
Google Play Integrity was rejected: it needs internet access and a server, which breaks the offline design.
Installation itself can't be blocked for sideloaded APKs.

**Safeguards:** the vault is never deleted; "Check again" button; backups restore on any other phone.

**Honest limits (spec §8, "do not claim root detection guarantees security"):**
- Detects an unlocked bootloader or modified system (needed by nearly all rooting). It doesn't detect a root
  exploit on a locked phone, and malware that already has root can tamper with the check itself.
- No revocation check (that list is online), so a leaked, revoked attestation key wouldn't be noticed.
- If Google adds a new attestation root, phones using it are blocked until the app is updated with that key.
- Lock-out risk: a phone that stops passing (e.g. bootloader unlocked later) can't open its vault; recovery
  is a backup restored on another phone.

**Tests:** 10 JVM tests on built chains (4 mutation checks caught); on-device check: emulators untrusted
(Android 10/17); the release build blocks on an emulator (`scripts/e2e-release-blocked-emulator.sh`);
debug warns (`IntegrityWarningTest`). Owner's Pixel 8 Pro: **Trusted** (2026-12-10), then rc2 installed as an update there.
