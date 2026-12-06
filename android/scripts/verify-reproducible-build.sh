#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd -P)
TEMP_DIR=$(mktemp -d "${TMPDIR:-/tmp}/ourroute-reproducibility.XXXXXX")
trap 'rm -rf "$TEMP_DIR"' EXIT

hash_apks() {
    cd "$ROOT"
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum \
            app/build/outputs/apk/debug/app-debug.apk \
            app/build/outputs/apk/release/app-release-unsigned.apk
    elif command -v shasum >/dev/null 2>&1; then
        shasum -a 256 \
            app/build/outputs/apk/debug/app-debug.apk \
            app/build/outputs/apk/release/app-release-unsigned.apk
    else
        echo "A SHA-256 utility (sha256sum or shasum) is required." >&2
        return 1
    fi
}

for build in 1 2; do
    "$ROOT/gradlew" --no-daemon --max-workers=2 --console=plain \
        -p "$ROOT" clean assembleDebug assembleRelease
    hash_apks > "$TEMP_DIR/build-$build.sha256"
done

if ! diff -u "$TEMP_DIR/build-1.sha256" "$TEMP_DIR/build-2.sha256"; then
    echo "Clean APK builds were not byte-identical." >&2
    exit 1
fi

cat "$TEMP_DIR/build-2.sha256"
echo "Clean debug and unsigned release APKs are byte-identical in this environment."
