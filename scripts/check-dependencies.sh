#!/usr/bin/env bash
# Checks every library that SHIPS in the release app against the OSV vulnerability database (osv.dev, free).
# Build-tool libraries (AGP, lint) don't ship; scan those with: osv-scanner scan source -L gradle/verification-metadata.xml
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain -q 2>/dev/null \
  | grep -oE '[a-zA-Z0-9_.-]+:[a-zA-Z0-9_.-]+:[0-9][^ ()]*( -> [^ ()]+)?' \
  | sed -E 's/:[^:]+ -> /:/' | sort -u \
  | python3 -I scripts/osv_check.py
