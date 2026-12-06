#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REPO_ROOT="$(cd "$ROOT/.." && pwd)"
APP="$ROOT/app"
VERSION="$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' "$APP/build.gradle.kts" | head -n 1)"
if [[ -z "$VERSION" ]]; then
  echo "Could not read Android versionName from app/build.gradle.kts" >&2
  exit 1
fi
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+([+-][0-9A-Za-z.-]+)?$ ]]; then
  echo "Invalid Android versionName; expected a safe semantic version, got: $VERSION" >&2
  exit 1
fi

OUT="$ROOT/dist/OurRoute-Android-$VERSION"
SOURCE_URL="https://github.com/google/desugar_jdk_libs/archive/73170c345e6a762fc6a1f0301bb15218850023ef.tar.gz"
SOURCE_SHA256="4cd2faa88ecb2450522fd4f0dcd11d6df878d7197b2276fb35532c50267f7a64"

DEBUG_APK="$APP/build/outputs/apk/debug/app-debug.apk"
RELEASE_DIR="$APP/build/outputs/apk/release"
RELEASE_SIGNED_APK="$RELEASE_DIR/app-release.apk"
RELEASE_UNSIGNED_APK="$RELEASE_DIR/app-release-unsigned.apk"

# Keep the in-app inventory aligned with the same locked release runtime set
# used by the dependency scanner, then rebuild both APKs with that asset.
mkdir -p "$APP/build/osv"
python3 "$ROOT/scripts/export_osv_runtime_lock.py" \
  "$APP/gradle.lockfile" \
  "$APP/build/osv/gradle.lockfile" \
  --components-output "$APP/src/main/assets/RUNTIME_COMPONENTS.txt"

# Remove both variants so packaging cannot pick up an APK produced with older
# signing inputs, then rebuild from the credentials currently available.
rm -f "$RELEASE_SIGNED_APK" "$RELEASE_UNSIGNED_APK"
(cd "$ROOT" && ./gradlew --no-daemon --max-workers=2 --console=plain :app:clean :app:assembleDebug :app:assembleRelease)
if [[ -f "$RELEASE_SIGNED_APK" ]]; then
  RELEASE_APK="$RELEASE_SIGNED_APK"
  RELEASE_BUNDLE_NAME="OurRoute-Android-$VERSION-release-signed.apk"
  SIGNING_STATUS="The release APK was signed using credentials supplied at build time. The signing key and passwords are not included in this bundle."
elif [[ -f "$RELEASE_UNSIGNED_APK" ]]; then
  RELEASE_APK="$RELEASE_UNSIGNED_APK"
  RELEASE_BUNDLE_NAME="OurRoute-Android-$VERSION-release-unsigned.apk"
  SIGNING_STATUS="The release APK is unsigned because no release signing credentials were configured. The debug APK is installable for testing; do not distribute it as a production build."
else
  echo "Gradle did not produce a signed or unsigned release APK." >&2
  exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT/licenses" "$OUT/app" "$OUT/gradle"
cp "$DEBUG_APK" "$OUT/OurRoute-Android-$VERSION-debug.apk"
cp "$RELEASE_APK" "$OUT/$RELEASE_BUNDLE_NAME"
cp "$REPO_ROOT/LICENSE" "$OUT/OurRoute-LICENSE-MIT.txt"
cp "$ROOT/app/gradle.lockfile" "$OUT/app/gradle.lockfile"
cp "$ROOT/gradle/verification-metadata.xml" "$OUT/gradle/verification-metadata.xml"
cp "$ROOT/README.md" "$ROOT/TEST_RESULTS.md" "$ROOT/DEPENDENCY_AUDIT.md" "$ROOT/ARCHITECTURE.md" "$OUT/"
rm -rf "$OUT/legal"
mkdir -p "$OUT/legal"
cp "$ROOT/legal/"*.md "$OUT/legal/"
cp "$APP/src/main/assets/THIRD_PARTY_NOTICES.txt" "$APP/src/main/assets/RUNTIME_COMPONENTS.txt" "$OUT/"
cp "$APP/src/main/assets/licenses/"*.txt "$OUT/licenses/"

SOURCE_ARCHIVE="$OUT/licenses/desugar_jdk_libs-2.1.5-source.tar.gz"
curl -fL --retry 2 --silent --show-error -o "$SOURCE_ARCHIVE" "$SOURCE_URL"
printf '%s  %s\n' "$SOURCE_SHA256" "$SOURCE_ARCHIVE" | shasum -a 256 -c -

cat > "$OUT/SIGNING-STATUS.txt" <<EOF
Release signing status

$SIGNING_STATUS

Configure signing through local Gradle properties or environment secrets; never commit keys.
EOF

(cd "$OUT" && find . -type f ! -name SHA256SUMS -exec shasum -a 256 {} \; | sort > SHA256SUMS)
echo "Release bundle created at: $OUT"
