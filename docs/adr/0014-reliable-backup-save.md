# ADR 0014: Reliable backup save (fix silent "does nothing" on ColorOS)

Date: 2026-12-11. Status: Accepted (reported by an external trial user on a OnePlus 15 / ColorOS 17).

## Problem

A trial user could not create a backup: tapping "Create backup file" opened the system file picker, but
after choosing a location **nothing happened** — no file, no message. The file was also never in Google
Drive or any on-device file manager.

Root cause (verified in code, not guessed): the save did heavy work *after* returning from the picker, and
the vault could lock in between.

1. `VaultController.createBackup` called `requireSession()`, which throws `IllegalStateException` when the
   vault is locked. That exception was **not caught** — it propagated out of the screen's coroutine, so the
   save died silently with no message.
2. `onScreenOff()` (ADR 0013 #2) locked the vault **immediately, ignoring the picker grace window**. On
   ColorOS, opening Google Drive from the picker can briefly turn the screen off; combined with a user
   taking more than the 120 s grace to navigate, the vault locked while the picker was open.

So on that phone the two interacted: picker open → screen-off/timeout → vault locks → save throws → nothing.

## Decision

Three changes (`:app`), no change to the crypto or the vault format:

1. **Primary path writes straight to Downloads via MediaStore** — new button "Save backup to this phone".
   No system picker, so the app never backgrounds and the vault cannot lock mid-save, and the file always
   lands in the public `Download/` folder that every file manager can see. Needs **no storage permission**
   on Android 10+ (our minimum). It writes, reads back and byte-compares, then decrypts to verify, exactly
   as before. `writeToDownloads` + `saveBackupToDownloads` in `BackupRestoreScreen.kt`.
2. **The system picker stays as a secondary option** — "Choose where to save…" (renamed 2026-12-11: the picker opens on phone storage, so the old "(cloud, SD card)" label misled; a hint now explains the picker's ☰ menu) — for users
   who deliberately want Drive or a removable card. That path now also reports a clear message for every
   outcome, including the locked case, so it can never again do nothing.
3. **`createBackup` handles a locked vault** (returns new `BackupOutcome.Locked` instead of throwing), and
   **`onScreenOff` honours the picker grace window** (schedules the lock at the end of the window instead
   of locking instantly) while still never staying unlocked past it. The grace is lengthened 120 s → 300 s
   because cloud pickers are slow to navigate. `lock()` now also clears the grace.

## Addendum: no backups of an empty vault (owner request, 2026-12-11)

A vault with no accounts can't be backed up: there is nothing in it, and an "empty backup" would give false
reassurance. The screen checks first (before the passwords or the file picker, so the picker never opens and
no empty file is created) and shows "There's nothing to back up yet. Add an account first."
`createBackup` also returns `BackupOutcome.Empty` as a backstop. Tested by `EmptyVaultBackupTest` (2).

## Does this break spec §7 ("the app never chooses a cloud location: the user does")?

No. The intent of §7 is that a backup is never silently uploaded to the cloud. The MediaStore path writes
to **local** Downloads only; the file is encrypted before it is written, and the user still decides whether
to move or share it afterwards. The user also keeps full freedom of location through the secondary button.
Writing locally, visibly, by default is more private than steering people toward the picker's cloud default.

## Security trade-off (recorded in docs/SECURITY.md)

Honouring the grace window in `onScreenOff` slightly weakens the "screen off = lock now" guarantee, but only
inside the short, one-shot window that the app itself opens just before launching the picker, and never past
it. Outside that window (the normal case) screen-off still locks immediately — covered by
`ScreenOffLockTest`.

## Tested

On-device (API 37 emulator): `DownloadsBackupTest` (writes a real `.pvbak` to Downloads, confirms it is a
valid backup with no plaintext account names, then deletes it), `BackupLockRaceTest` (locked vault →
`Locked`, screen-off inside the grace does not lock), plus the existing `BackupRestoreFlowTest` (4),
`ScreenOffLockTest`, `AutoLockTest` (2) still green. JVM unit tests and lint pass.

Note: FLAG_SECURE means the app cannot be screen-recorded, which is why the trial user's video of the
problem showed only a black screen — the anti-screenshot protection working as intended.
