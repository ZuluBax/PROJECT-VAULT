# ADR 0009: Application ID `app.projectvault.android`
Date: 2026-12-10. Status: Accepted (owner's choice).

**Decision:** `applicationId` and the code namespace are both `app.projectvault.android` (keystore module:
`app.projectvault.android.keystore`). This replaces the first-draft `io.github.zulubax.projectvault`, which was never
uploaded anywhere.

**Known risk:** the ID reads as the domain `projectvault.app`, which is **registered to someone else**
(RDAP check 2026-12-10: registered 2025-11-01, expires 2027-11-01). Google Play doesn't verify domain ownership,
so the ID works, but if that owner publishes an app or objects, it could cause confusion. Mitigations: buy the
domain if it becomes available, or change the ID before the first Play upload. **The ID is locked forever after
the first Play upload**, so re-check this decision at Phase 8.
