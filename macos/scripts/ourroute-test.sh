#!/bin/bash
# Run the app and engine checks without changing VPN or firewall state.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd -P)
if [ -z "${DEVELOPER_DIR:-}" ] && [ -d /Applications/Xcode.app/Contents/Developer ]; then
    export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
fi
cd "$ROOT"
"$ROOT/scripts/ourroute-build-engine.sh"
swift test
"$ROOT/scripts/test-localization-catalog.sh"
