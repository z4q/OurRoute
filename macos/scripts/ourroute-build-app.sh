#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [ -z "${DEVELOPER_DIR:-}" ] && [ -d /Applications/Xcode.app/Contents/Developer ]; then
    export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
fi
cd "$ROOT"
APP="${1:-$HOME/Applications/OurRoute.app}"
ENGINE="$ROOT/scripts/engine"
for REQUIRED in "$ENGINE/mat-app-launcher" "$ENGINE/bin/wg" "$ENGINE/bin/wireguard-go" "$ENGINE/bin/mat-provider-parser" "$ENGINE/bin/profile-parse" "$ENGINE/bin/policy-render" "$ENGINE/bin/process-check" "$ENGINE/bin/network-scope"; do
    if [ ! -x "$REQUIRED" ]; then
        echo "VPN engine is not built. Run ./scripts/ourroute-build-engine.sh first." >&2
        exit 1
    fi
done
if [ ! -f "$ENGINE/bin/.build-stamp" ] ||
   [ "$(cat "$ENGINE/bin/.build-stamp")" != "$(bash "$ROOT/scripts/ourroute-build-stamp.sh")" ]; then
    echo "VPN engine build is missing or out of date. Run ./scripts/ourroute-build-engine.sh first." >&2
    exit 1
fi
swift build -c release
BIN_DIR=$(swift build -c release --show-bin-path)
mkdir -p "$APP/Contents/MacOS"
cp "$BIN_DIR/OurRoute" "$APP/Contents/MacOS/OurRoute"
mkdir -p "$APP/Contents/Resources"
mkdir -p "$APP/Contents/Resources/engine"
/usr/bin/rsync -a --delete "$ENGINE/" "$APP/Contents/Resources/engine/"
cp "$ROOT/Sources/OurRoute/Resources/OurRoute.icns" "$APP/Contents/Resources/OurRoute.icns"
if [ -d "$ROOT/Localizations" ]; then
    /usr/bin/rsync -a "$ROOT/Localizations/" "$APP/Contents/Resources/"
fi
cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleExecutable</key><string>OurRoute</string>
  <key>CFBundleIdentifier</key><string>route.ourtech.my</string>
  <key>CFBundleName</key><string>OurRoute</string>
  <key>CFBundleDisplayName</key><string>OurRoute</string>
  <key>CFBundleIconFile</key><string>OurRoute</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleDevelopmentRegion</key><string>en</string>
  <key>CFBundleShortVersionString</key><string>0.1.0</string>
  <key>CFBundleVersion</key><string>1</string>
  <key>LSMinimumSystemVersion</key><string>13.0</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>NSPrincipalClass</key><string>NSApplication</string>
</dict>
</plist>
PLIST
xattr -cr "$APP" 2>/dev/null || true
# File-provider folders can restore FinderInfo on the bundle root as soon as
# xattr -cr finishes. That metadata makes ad-hoc codesign reject the app.
xattr -d com.apple.FinderInfo "$APP" 2>/dev/null || true
/usr/bin/codesign --force --deep --sign - "$APP" >/dev/null
printf 'Built %s\n' "$APP"
