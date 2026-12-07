# ADR 0004: Argon2id via Bouncy Castle, benchmarked on the Pixel 8 Pro
Date: 2026-12-07. Status: Accepted (provisional until the Phase 3 benchmark).

**Decision:** use `org.bouncycastle:bcprov-jdk18on` `Argon2BytesGenerator` (lightweight API, not as a JCA provider, so it doesn't clash with Android's built-in BC). Verify against RFC 9106 vectors.
**Exit condition:** if 64 MiB costs more than ~1 s on the test phone, or memory errors appear, switch to Argon2Kt (native) and record it here.
