# Compliance check (legal, privacy, honesty, accessibility)

Last updated: 2026-12-10 (Phase 7). Scope: offline Android authenticator, personal use now; possible
Google Play release later (UK first). Free, no sales, no accounts, collects no personal data.
**This is not legal advice.** Items marked "Needs solicitor" should be checked before a public release.

| # | Check | Status | Notes |
|---|---|---|---|
| 1 | Privacy policy | OK (draft) | docs/PRIVACY.md, written from the inventory below. Placeholders for developer name/contact must be filled before Play. Google Play requires a privacy policy URL even for apps collecting nothing. |
| 2 | Terms | N/A now | Free, no accounts, no user content. Before Play: short terms of use (no warranty beyond the law, open-source MIT licence). |
| 3 | Cookie policy | N/A | Not a website; no cookies or web storage. |
| 4 | Cookie consent | N/A | Nothing to consent to: no tracking of any kind. |
| 5 | Refund policy | N/A | Free. If ever sold: Play's refund rules plus Consumer Rights Act 2015. |
| 6 | Form consent | OK | The only "forms" are local (account entry, passwords); nothing is sent anywhere, so no lawful-basis text is needed. The no-recovery warning must be acknowledged (that's informed use, not GDPR consent). |
| 7 | Data minimisation | OK | Stores only what a TOTP code needs plus a name and colour. No email, phone or identifiers. |
| 8 | Analytics | OK | None. Build gate blocks the INTERNET permission, so none can be added by accident. |
| 9 | Third-party embeds/SDKs | OK | No data-collecting SDKs. ML Kit deliberately rejected because it collects usage data (ADR 0005). |
| 10 | ICO fee | N/A now | Personal, non-business project processing no one else's data. Re-check (ico.org.uk/fee) if it becomes a business. |
| 11 | Accessibility (WCAG 2.2 AA) | Partly | Spoken labels on every tappable element (test, mutation-checked), digit-by-digit code reading, 48 dp targets (Compose), text resizes with system font, works in light/dark. Screen-reader pass 2026-12-12 (code audit): repeated buttons name their account, code announced once, headings, spoken errors (ScreenReaderTest). **Open:** listening on the Pixel with TalkBack on; large-font (200%) layout check. |
| 12 | Alt text / labels | OK | Letter icons are decorative (hidden from screen readers; the name is read). Colour swatches have names ("Teal, selected"). |
| 13 | Colour contrast | OK | `ContrastTest`: all theme text pairs and 8 icon colours ≥ 4.5:1 (WCAG formula, checked against known values). |
| 14 | Keyboard/forms | Partly | Labelled fields, errors in text next to fields, whole-row checkbox toggle (fixed Phase 7), password keyboards. **Open:** external-keyboard navigation not tested. |
| 15 | Clear labels | OK | Buttons say what they do ("Create backup file", "Replace my accounts", "Delete account"). |
| 16 | Accessibility testing | Partly | Automated: own label/target checks on 10 screens. Google ATF tried and removed (missed planted faults). ScreenReaderTest (2026-12-12) checks the accessibility tree. Listening with TalkBack on a real phone: still to do. |
| 17 | Fake reviews | N/A | None. |
| 18 | Unsupported claims | OK | In-app and README claims are factual and tested (offline, encrypted, no tracking). Avoided: "unhackable", "military-grade", "certified". Store listing must keep to tested facts. |
| 19 | Business details | Open (before Play) | Google Play shows developer name, email and (for some accounts) address. Owner decision. |
| 20 | Asset licences | OK | No third-party images or fonts: launcher icon is our own vector padlock; system fonts. Open-source libraries listed in ARCHITECTURE §5 (Apache-2.0 / MIT-style / BSD). Before Play: in-app open-source licence list. |
| 21 | Local laws | OK | No user-generated content (Online Safety Act N/A), not for children, no regulated activity. Encryption: UK export of mass-market encryption software is generally exempt for publicly available software, but **Google Play's US export-compliance question** must be answered at upload: **Needs check (Phase 8 / Play).** |
| 22 | Outside UK | N/A now | Only matters if published. A Play release is worldwide by default; restrict countries or check EU/US rules then. |
| 23 | Other legal risk | OK | No impersonation (own name and icon), no scraping, no card or health data. App ID resembles a domain owned by someone else: ADR 0009, re-check before publishing. |
| 24 | Keep current | OK | This file and PRIVACY.md updated with each phase that changes data handling. |

## Data inventory
- **On the phone, encrypted:** vault file (accounts: id, service, account name, secret, algorithm, digits, period, icon colour).
- **On the phone, not secret:** SharedPreferences `project_vault_settings` (theme, reveal seconds, clipboard seconds, auto-lock, failed-attempt count + time, last backup time).
- **In the Android Keystore:** one biometric key (only if turned on).
- **Leaves the phone:** only user-exported encrypted backup files, to a place the user picks.
- **Third parties receiving data:** none. **Retention:** until the user deletes it or uninstalls.

## Verification
- Network: no INTERNET permission in the merged release manifest (build gate + aapt2 dump).
- Storage/backups: `bmgr backupnow` → "Backup is not allowed"; logcat search for secrets: 0 hits.
- Accessibility: automated checks above. Not done: TalkBack, external keyboard, 200% font.

## Open items for the owner
1. Developer name and contact email for the privacy notice (before any public release).
2. Decide whether to publish, which countries, and the export-compliance answer.
3. App ID domain question (ADR 0009).
4. Optional: solicitor review of the privacy notice and terms before publishing.

## Sources checked
Requirements taken from the user's legal-and-accessible standard (facts checked by that standard).
No new legal sources were consulted for this pass because nothing is being published yet; re-verify
before any Play release.
