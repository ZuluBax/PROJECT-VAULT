# ADR 0006: In-house RFC 6238 TOTP on top of javax.crypto.Mac
Date: 2026-12-07. Status: Accepted.

**Why:** the algorithm is short, fully specified and has official test vectors. HMAC comes from the platform, so no cryptographic primitive is hand-written. One fewer dependency to audit.
