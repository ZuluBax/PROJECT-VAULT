# ADR 0013: Four security-hardening features
Date: 2026-12-10. Status: Accepted (owner request: "security must be the top priority").

The pentest (docs/PENTEST.md) showed the master password is the single gate and the only real residual
on a normal phone. These four features strengthen that gate and shrink the unlocked window.

## 1. Stronger password rules (the highest-value change)
`PasswordStrength` (`:core:vault`) rejects weak/common master and backup passwords and shows a live
strength meter. Blocklist: the 10,000 most common passwords (SecLists, MIT; lowercased, de-duplicated,
gzip-compressed to ~30 KB at `core/vault/src/main/resources/passwords/common.txt.gz`). Also blocks
trivial patterns (all-same, sequences like `123456789012`, repeated units) and catches light leetspeak
(`P@ssw0rd1234` → `password`). Enforced in the core (`PasswordPolicy.checkStrength`) at create, change
and backup — not just the UI. It is a heuristic, not cryptography; it never sends anything anywhere.

## 2. Lock when the screen turns off
A runtime `ACTION_SCREEN_OFF` receiver (not exported) locks the vault immediately — stronger than the
auto-lock timeout. `VaultController.onScreenOff()`.

## 3. Erase after N wrong passwords (opt-in, off by default)
`WIPE_OPTIONS` (off/10/20/30). After N consecutive wrong master passwords the vault file and the
biometric key are deleted (`VaultManager.deleteVault`), and the app returns to onboarding. Gated behind
a prominent warning and a backup reminder, because with no backup this is irreversible. The unlock
screen shows attempts remaining. Throttling still applies, so reaching the threshold takes real time.

## 4. Maximum encryption option
`KdfProfile` {Standard, Maximum}. Maximum = Argon2id 64 MiB / **4 passes** (same memory as Standard, so
no new out-of-memory risk; ~1.65 s vs ~0.86 s on a Pixel 8 Pro). `VaultManager.forApp` reads the live
setting; new or changed passwords use it. Applied to an existing vault by changing the master password.

**Tested:** `PasswordStrengthTest` (8), core enforcement + `VaultWipeTest`, on-device `ScreenOffLockTest`,
`WipeTest`, `MaximumKdfTest`; mutation checks on the password block. Verified on Android 10/17 emulators,
the rooted OnePlus 6 and the Pixel.
