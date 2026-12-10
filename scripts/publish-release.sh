#!/usr/bin/env bash
# Build the signed release APK and publish it as a GitHub release. Run from the repo root.
# The signing key stays on this machine (see docs/RELEASE.md); nothing secret is uploaded.
# Usage: scripts/publish-release.sh <tag> [--prerelease]
set -euo pipefail
cd "$(dirname "$0")/.."
TAG="${1:?usage: publish-release.sh <tag> [--prerelease]}"; PRE="${2:-}"
export JAVA_HOME="${JAVA_HOME:-$HOME/Applications/android-studio/jbr}"
./gradlew clean assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
VER=$("$HOME/Android/Sdk/build-tools/37.0.0/aapt2" dump badging "$APK" | grep -oE "versionName='[^']+'" | cut -d"'" -f2)
OUT="project-vault-$VER.apk"; cp "$APK" "$OUT"
# Must be signed and not debuggable before we publish it.
PATH="$JAVA_HOME/bin:$PATH" "$HOME/Android/Sdk/build-tools/37.0.0/apksigner" verify "$APK"
"$HOME/Android/Sdk/build-tools/37.0.0/aapt2" dump badging "$APK" | grep -q "application-debuggable" && { echo "refusing: debuggable build"; exit 1; }
SHA=$(sha256sum "$OUT" | cut -d' ' -f1)
NOTES=$(cat <<NOTE
Signed release build of Project Vault $VER.

**Install:** download \`$OUT\`, copy it to your Android phone (10+), open it, and allow installing from this source.
Project Vault will not run on a rooted device or one with an unlocked bootloader (by design).

**Verify:** \`sha256sum $OUT\` should be:
\`$SHA\`
Signing certificate SHA-256: \`12aa109420820d6bed183f790903b8446cf17957735a5f1a82075e9a5509d57a\`
NOTE
)
gh release create "$TAG" "$OUT" --title "Project Vault $VER" --notes "$NOTES" $([ "$PRE" = "--prerelease" ] && echo --prerelease)
rm -f "$OUT"
echo "published $TAG"
