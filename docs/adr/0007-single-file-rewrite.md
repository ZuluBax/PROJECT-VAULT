# ADR 0007: Whole vault file rewritten atomically on every save
Date: 2026-12-07. Status: Accepted.

**Why:** the file is a few KB. Writing a temp file, fsync, then an atomic rename is simpler and safer than partial updates, and a power cut always leaves the last good file in place.
