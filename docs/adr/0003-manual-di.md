# ADR 0003: Manual dependency injection instead of Hilt
Date: 2026-12-07. Status: Accepted.

**Decision:** constructor injection wired by one `AppContainer`. **Why:** no extra dependencies or code generation, and it is easier to read. Revisit if the object graph grows past what one file can show clearly.
