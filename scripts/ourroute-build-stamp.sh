#!/bin/bash
# Fingerprint the inputs and outputs of the bundled native engine build.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd -P)
cd "$ROOT"
inputs=(
    scripts/ourroute-build-engine.sh scripts/ourroute-build-stamp.sh \
    scripts/engine/mat-build-wg.sh scripts/engine/mat-build-wireguard.sh scripts/engine/source-verify.py scripts/engine/mat-verify-rule.awk scripts/engine/mat-handshake.awk scripts/engine/mat-firewall-status.awk \
    scripts/engine/LICENSE scripts/engine/THIRD-PARTY-NOTICES.txt scripts/engine/VERSION scripts/engine/GENERATION \
    scripts/engine/licenses/prior-engine-MIT.txt scripts/engine/licenses/wireguard-tools-GPLv2.txt scripts/engine/licenses/wireguard-go-MIT.txt \
    scripts/engine/licenses/go-BSD-3-Clause.txt scripts/engine/licenses/go-PATENTS.txt \
    scripts/engine/mat-app-launcher.c scripts/engine/process-check.c scripts/engine/mat-provider-parser.swift \
    scripts/engine/profile-parse.swift scripts/engine/network-scope.swift scripts/engine/policy-render.swift scripts/engine/protected-groups.awk \
    scripts/engine/wireguard-overlay/main-hook.patch \
    scripts/engine/wireguard-overlay/packet_translation.go \
    scripts/engine/wireguard-overlay/packet_translation_test.go \
    scripts/engine/wireguard-overlay/network_wake_darwin.go \
    scripts/engine/wireguard-overlay/network_wake_darwin_test.go \
    tests/test_profile_parser.py tests/test_policy_renderer.py tests/test_provider_parser.py tests/test_source_verify.py tests/test_process_check.py tests/test_network_scope.py tests/test_rule_migration.py tests/test_handshake_parser.py tests/test_firewall_status.py \
    scripts/engine/third-party/wireguard-go-0.0.20250522.tar.xz
    scripts/engine/third-party/wireguard-tools-1.0.20260223.tar.xz
)
outputs=(scripts/engine/mat-app-launcher scripts/engine/bin/wg scripts/engine/bin/wireguard-go
         scripts/engine/bin/mat-provider-parser scripts/engine/bin/profile-parse scripts/engine/bin/policy-render scripts/engine/bin/process-check scripts/engine/bin/network-scope)
case "${1:-}" in
    --inputs) [ "$#" -eq 1 ] || exit 1; files=("${inputs[@]}") ;;
    '') [ "$#" -eq 0 ] || exit 1; files=("${inputs[@]}" "${outputs[@]}") ;;
    *) exit 1 ;;
esac
{
    # A copied build must not be accepted on a different CPU architecture.
    /usr/bin/uname -m
    /usr/bin/shasum -a 256 "${files[@]}"
} |
    /usr/bin/shasum -a 256 | /usr/bin/awk '{print $1}'
