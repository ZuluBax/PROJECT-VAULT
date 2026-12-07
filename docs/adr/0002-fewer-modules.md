# ADR 0002: Five Gradle modules instead of the ~15 in spec §10
Date: 2026-12-07. Status: Accepted.

**Decision:** `:app`, `:core:crypto`, `:core:totp`, `:core:vault` (pure JVM) and `:core:keystore` (Android). Feature screens are packages inside `:app`. Tests sit inside each module.
**Why:** keeps the security-relevant split (UI cannot reach keys) while avoiding build plumbing a solo developer has to maintain. Features can move into their own modules later without changing the crypto boundary.
