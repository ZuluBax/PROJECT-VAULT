# ADR 0005: zxing-cpp for QR decoding, not Google ML Kit
Date: 2026-12-07. Status: Accepted.

**Why:** Google's ML Kit data disclosure says its SDKs collect device/app/performance data for analytics, which conflicts with spec §1.2 "no tracking". zxing-cpp (Apache-2.0) is open source and fully offline.
**Watch:** it ships native code, so Phase 2 must confirm 16 KB page-size alignment (a Google Play requirement) and that its manifest adds no permissions (enforced by the manifest security check).
