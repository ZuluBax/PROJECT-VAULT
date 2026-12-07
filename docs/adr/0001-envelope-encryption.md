# ADR 0001: Envelope encryption with a password slot and an optional biometric slot
Date: 2026-12-07. Status: Accepted (owner approval).

**Context:** spec §3 requires AES-256-GCM, Argon2id, Android Keystore biometrics, password changes without re-adding accounts, and safe biometric invalidation.
**Decision:** a random 256-bit DEK encrypts the vault. Copy 1 of the DEK is wrapped by an Argon2id-derived KEK (password slot), and copy 2 by a non-exportable, auth-per-use Keystore AES key (biometric slot). Slots are bound to the vault by AAD. Full design: ARCHITECTURE.md §3.
**Consequences:** password change re-wraps the DEK only; biometric problems never affect the password slot; this design follows the same pattern as Aegis (design only, no code copied).
