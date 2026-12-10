# ADR 0004: Argon2id via Bouncy Castle, benchmarked on the Pixel 8 Pro
Date: 2026-12-07, benchmarked 2026-12-10. Status: **Accepted.**

**Decision:** use `org.bouncycastle:bcprov-jdk18on` `Argon2BytesGenerator` (lightweight API, not as a JCA provider, so it doesn't clash with Android's built-in BC). Verify against RFC 9106 vectors.
**Exit condition:** if 64 MiB costs more than ~1 s on the test phone, or memory errors appear, switch to Argon2Kt (native) and record it here.

**Benchmark (Pixel 8 Pro, Android 17, debug build, `Argon2BenchmarkTest`, median of 3):**

| Memory | Passes | Lanes | ms |
|---|---|---|---|
| 64 MiB | 1 | 1 | 441 |
| 64 MiB | 2 | 1 | 857 |
| 64 MiB | 3 | 1 | 1,260 |
| 64 MiB | 4 | 1 | 1,653 |
| 64 MiB | 3 | 4 | 1,271 (lanes run one after another in Bouncy Castle: no gain) |
| 128 MiB | 2 | 1 | 2,063 |

App heap limit: 256 MiB. Real vault (production settings) on the phone: unlock 850 ms, create 2.2 s (two derivations: make + verify).
Android 10 emulator: unlock 308 ms (x86_64 host, not representative of old phones).

**Result:** Bouncy Castle stays. Default = **64 MiB, 2 passes, 1 lane** (inside the spec's 0.5–1 s; far above OWASP's ~19 MiB minimum).
Out-of-memory during derivation is caught and reported (`NotEnoughMemoryException`), not a crash. Settings are stored per file and new slots always use the current default, so they can be raised later.
