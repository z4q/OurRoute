#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENGINE="$ROOT/scripts/engine"
mkdir -p "$ENGINE/bin"
rm -f "$ENGINE/bin/.build-stamp"
inputs_before=$(bash "$ROOT/scripts/ourroute-build-stamp.sh" --inputs)

WIREGUARD_TOOLS_ARCHIVE="$ENGINE/third-party/wireguard-tools-1.0.20260223.tar.xz" \
    "$ENGINE/mat-build-wg.sh"
WIREGUARD_GO_ARCHIVE="$ENGINE/third-party/wireguard-go-0.0.20250522.tar.xz" \
    "$ENGINE/mat-build-wireguard.sh"
clang -O2 -Wall -Wextra -o "$ENGINE/mat-app-launcher" "$ENGINE/mat-app-launcher.c"
clang -O2 -Wall -Wextra -o "$ENGINE/bin/process-check" "$ENGINE/process-check.c"
swiftc -O "$ENGINE/mat-provider-parser.swift" -o "$ENGINE/bin/mat-provider-parser"
swiftc -O "$ENGINE/profile-parse.swift" -o "$ENGINE/bin/profile-parse"
swiftc -O "$ENGINE/policy-render.swift" -o "$ENGINE/bin/policy-render"
swiftc -O "$ENGINE/network-scope.swift" -o "$ENGINE/bin/network-scope"
python3 -m unittest discover -s "$ROOT/tests"
[ "$inputs_before" = "$(bash "$ROOT/scripts/ourroute-build-stamp.sh" --inputs)" ] || {
    echo 'Engine sources changed during the build. Run ./scripts/ourroute-build-engine.sh again.' >&2
    exit 1
}
stamp=$(bash "$ROOT/scripts/ourroute-build-stamp.sh")
printf '%s\n' "$stamp" > "$ENGINE/bin/.build-stamp"

printf 'Built standalone VPN engine resources in %s\n' "$ENGINE"
