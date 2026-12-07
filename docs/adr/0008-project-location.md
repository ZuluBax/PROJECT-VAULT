# ADR 0008: Code lives in a local folder with GitHub as the backup, not in Google Drive
Date: 2026-12-07. Status: Accepted.

**Why:** the Drive sync doesn't skip Gradle's `build/` and `.gradle/` folders, which would mean thousands of churning files. Having a `.git` folder in Drive is also risky with two PCs. GitHub (`ZuluBax/PROJECT-VAULT`, public) holds the history; each PC clones it. Signing keys never go in Git or in Drive.
