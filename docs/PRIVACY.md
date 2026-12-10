# Privacy notice: Project Vault (draft)

Last updated: 2026-12-10. **Draft for a possible future Google Play release.** It describes what the
app actually does today; it must be re-checked against the code before publishing, and the
`[[...]]` placeholders filled in. Not legal advice.

## Who we are
Project Vault is made by [[DEVELOPER NAME: ask owner]]. Contact: [[CONTACT EMAIL: ask owner]].

## The short version
Project Vault does not collect, send or share any personal data. It has no internet access.

## What the app stores, and where
- **Your 2FA accounts** (service name, account name, secret key, code settings, icon colour): stored
  only on your phone, encrypted with AES-256-GCM. Only your master password, or your fingerprint/face
  if you turn that on, can unlock them.
- **App settings** (theme, how long codes show, auto-lock time, failed-unlock counter, date of last
  backup): stored only on your phone. They contain no secrets.
- **Camera images** while scanning a QR code: processed on the phone in memory and never stored or sent.
- **Device security check:** at each start the app asks the phone's security chip whether the bootloader is
  locked and the system is genuine. This happens entirely on the phone; nothing is stored or sent.

- **Imports:** if you import from another authenticator, its export file or QR code is read on the phone
  only. Nothing is uploaded. The app offers to delete the export file afterwards.

## What leaves your phone
Nothing, unless **you** create a backup. A backup is an encrypted file protected by a backup password
you choose, saved to a location you pick (for example your own cloud drive). We never receive it. The
app's data is excluded from Android's automatic cloud backup and phone-to-phone transfer.

## What we don't do
No account, no analytics, no advertising, no tracking, no crash reporting, no third-party SDKs that
collect data, no selling or sharing of data. The app cannot connect to the internet.

## Permissions
- **Camera:** only to scan a 2FA QR code, and only after you tap "Scan QR code".
- **Biometrics:** only if you turn on fingerprint/face unlock. Android handles your fingerprint; the
  app never sees it.

## Your rights
Because we hold no data about you, there is nothing for us to access, correct or delete. You can
delete everything yourself: delete accounts in the app, or use Android Settings → Apps → Project Vault →
Clear storage. Questions or complaints: contact us at the address above. In the UK you can also complain
to the Information Commissioner's Office (ico.org.uk).

## Children
The app is not aimed at children and collects no data from anyone.

## Changes
If the app's data practices ever change (for example a feature that needs the internet), this notice
will be updated first, and the change will be explained in the app.
