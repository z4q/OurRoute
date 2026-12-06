#!/bin/bash
# Verify that every literal SwiftUI string is present in the base catalog.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd -P)
if [ -z "${DEVELOPER_DIR:-}" ] && [ -d /Applications/Xcode.app/Contents/Developer ]; then
    export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
fi

if ! xcrun --find extractLocStrings >/dev/null 2>&1; then
    echo "error: extractLocStrings requires a full Xcode installation; set DEVELOPER_DIR to Xcode.app/Contents/Developer" >&2
    exit 2
fi

TEMP_DIR=$(mktemp -d)
trap 'rm -rf "$TEMP_DIR"' EXIT

cd "$ROOT"
# The current source paths contain no whitespace. Keep this invocation aligned
# with Xcode's extractor so the generated table is directly comparable.
xcrun extractLocStrings -SwiftUI -u -o "$TEMP_DIR" $(find Sources/OurRoute -name '*.swift' -print) > "$TEMP_DIR/extractor.log" 2>&1 || {
    cat "$TEMP_DIR/extractor.log" >&2
    exit 1
}

# Xcode reports these dynamic Text expressions as extractor errors even though
# it exits successfully and writes the literal-string catalog. They are
# reviewed separately: history messages are localized when recorded, and the
# two relative/timer date views use SwiftUI's locale-aware styles. A changed
# count forces review when another dynamic Text is introduced or removed.
NONLITERAL_COUNT=$(grep -c 'Argument is not a literal string' "$TEMP_DIR/extractor.log" || true)
ERROR_COUNT=$(grep -c 'extractLocStrings: error:' "$TEMP_DIR/extractor.log" || true)
if [ "$NONLITERAL_COUNT" -ne 3 ] || [ "$ERROR_COUNT" -ne 3 ]; then
    cat "$TEMP_DIR/extractor.log" >&2
    echo "error: review changed dynamic SwiftUI Text extraction results before updating this guard" >&2
    exit 1
fi

iconv -f UTF-16 -t UTF-8 "$TEMP_DIR/Localizable.strings" > "$TEMP_DIR/Localizable.utf8.strings"

if ! diff -u Localizations/en.lproj/Localizable.strings "$TEMP_DIR/Localizable.utf8.strings"; then
    echo "error: the English localization catalog is out of sync with SwiftUI source; regenerate and review Localizable.strings" >&2
    exit 1
fi

echo "macOS English localization catalog matches extracted SwiftUI strings."
