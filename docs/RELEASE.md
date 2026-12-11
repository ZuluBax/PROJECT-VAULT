# Release guide

## 1. The signing key (do this once, already done on the main PC on 2026-12-10)
- Location: `~/.config/projectvault-signing/` (`release.jks` + `keystore.properties`), owner-only permissions.
  **Not** in the repo, **not** in Google Drive (CLAUDE.md rule, threat model R22).
- `~/.gradle/gradle.properties` contains `projectvault.signing=<that folder>/keystore.properties`.
- RSA 4096, valid 30 years, subject "CN=Project Vault, O=Project Vault" (no personal details).
- **Back it up now** to somewhere offline and private (an encrypted USB stick or a password manager's
  file attachment). If this key is lost, installed copies can't be updated: you'd have to uninstall
  (after making a backup inside the app) and install a newly signed build.
- For Google Play later: enrol in **Play App Signing**. Google holds the app signing key, and this key
  becomes the *upload* key, which can be reset with Google if lost.

## Versioning
- While in development: `0.x.y-beta.N` (for example 0.9.0-beta.1, then beta.2, …), published as GitHub pre-releases.
- A release candidate (`-rc.N`) only when the app is feature-complete, fully tested and polished, and the owner
  agrees it is ready for the public. 1.0.0 is the first public release.
- `versionCode` goes up by 1 every release so updates install over the top. (1.0.0-rc1 to rc8, 2026-12-10/11,
  were mislabelled development builds; the ones published on GitHub, rc6 to rc8, carry a note saying so.)

## 2. Build and check a release
```
./gradlew clean assembleRelease bundleRelease lint test
scripts/check-dependencies.sh
PATH=$HOME/Applications/android-studio/jbr/bin:$PATH ~/Android/Sdk/build-tools/37.0.0/apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```
Expected: "Verifies", "Verified using v3 scheme: true", one signer, and the certificate SHA-256 recorded below. (v3 alone is correct: it covers Android 9+, and the app needs Android 10+.)
The manifest security gate runs automatically as part of `assembleRelease`.

Release certificate SHA-256 (public, safe to publish; lets anyone check an APK came from this key):
`12aa109420820d6bed183f790903b8446cf17957735a5f1a82075e9a5509d57a` (RSA 4096, "CN=Project Vault, O=Project Vault", APK Signature Scheme v3)

## 3. Install on the Pixel (personal release, spec §12 Phase 8)
1. Make an in-app **backup** first if the debug build holds anything you care about. A release build has
   a different signature, so Android won't install it over the debug build: uninstall the debug app,
   install the release, then restore.
2. `adb install app/build/outputs/apk/release/app-release.apk` (USB debugging on), or copy the APK to the
   phone and open it (Android will ask to allow installing from that source).

## 4. Trial period: run alongside your current authenticator
- **Don't move accounts yet.** Add 2FA to one or two **non-critical** accounts in *both* apps (most sites
  let you scan the same QR code into two apps at setup time, or show the setup key again).
- For a few weeks: compare codes, lock/unlock daily, test fingerprint and password, reboot the phone.
- Make a backup, then **restore it on a second device or emulator** to prove recovery works (spec §7.3).
- Keep each website's **recovery codes** somewhere safe for the whole trial.
- Only after that: consider moving important accounts, one at a time, keeping the old app until done.

## 5. Before any public (Play) release (spec §13, not in scope now)
Independent security review; fill PRIVACY.md placeholders and host it; Play Data safety form ("no data
collected or shared"); export-compliance answer for encryption; app ID domain check (ADR 0009); store
listing with tested claims only; in-app open-source licence list; TalkBack and large-font passes.
