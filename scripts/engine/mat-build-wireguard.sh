#!/bin/bash
# Build the pinned WireGuard userspace tunnel with the bundled routing patch.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin:/opt/homebrew/bin:/usr/local/go/bin LC_ALL=C
umask 077
engine=$(cd "$(dirname "$0")" && pwd -P)
version=0.0.20250522
archive=${WIREGUARD_GO_ARCHIVE:-"$engine/third-party/wireguard-go-$version.tar.xz"}
expected=c7eeffb13e5eb43b93e54a21d78dd71414771af9e07112da5275690493695c9c
expected_tree=d02a8fa9fd9e2b06dcdc3757e876e60235a0ebb2990bcc593a6e1f8398eb4853
go_binary=$(command -v go || true)
[ -n "$go_binary" ] && [ -x "$go_binary" ] || { echo 'Go is required to build the tunnel' >&2; exit 1; }
case $(/usr/bin/uname -m) in
    arm64) architecture=arm64 ;;
    x86_64) architecture=amd64 ;;
    *) echo 'Unsupported Mac architecture' >&2; exit 1 ;;
esac
python3 "$engine/source-verify.py" archive "$archive" "$expected" || exit 1
tmp=$(/usr/bin/mktemp -d /tmp/ourroute-wireguard-go-build.XXXXXX)
cleanup() { case "$tmp" in /tmp/ourroute-wireguard-go-build.*) /bin/chmod -R u+w "$tmp" 2>/dev/null || true; /bin/rm -rf "$tmp" ;; esac; }
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
/usr/bin/tar -xf "$archive" -C "$tmp"
source="$tmp/wireguard-go-$version"
[ -f "$source/go.mod" ] || { echo 'WireGuard source archive layout is invalid' >&2; exit 1; }
python3 "$engine/source-verify.py" tree "$source" "$expected_tree" || exit 1
/usr/bin/patch -d "$source" -p1 --forward -s < "$engine/wireguard-overlay/main-hook.patch"
/bin/cp "$engine/wireguard-overlay/packet_translation.go" "$source/ourroute_translation.go"
/bin/cp "$engine/wireguard-overlay/packet_translation_test.go" "$source/ourroute_translation_test.go"
/bin/cp "$engine/wireguard-overlay/network_wake_darwin.go" "$source/conn/ourroute_wake_darwin.go"
/bin/cp "$engine/wireguard-overlay/network_wake_darwin_test.go" "$source/conn/ourroute_wake_darwin_test.go"
/bin/mkdir -p "$tmp/gocache" "$tmp/gomodcache" "$engine/bin"
env GOOS=darwin GOARCH="$architecture" CGO_ENABLED=1 GOTOOLCHAIN=local GOCACHE="$tmp/gocache" GOMODCACHE="$tmp/gomodcache" MACOSX_DEPLOYMENT_TARGET=13.0 \
    "$go_binary" -C "$source" build -buildvcs=false -trimpath -ldflags='-s -w -buildid=' -o "$tmp/wireguard-go" .
env GOOS=darwin GOARCH="$architecture" CGO_ENABLED=1 GOTOOLCHAIN=local GOCACHE="$tmp/gocache" GOMODCACHE="$tmp/gomodcache" \
    "$go_binary" -C "$source" test .
env GOOS=darwin GOARCH="$architecture" CGO_ENABLED=1 GOTOOLCHAIN=local GOCACHE="$tmp/gocache" GOMODCACHE="$tmp/gomodcache" \
    "$go_binary" -C "$source" test -run TestTunnelSocketWakeSetting ./conn
"$tmp/wireguard-go" --version 2>&1 | /usr/bin/grep -Fq "wireguard-go v$version" || { echo 'Unexpected WireGuard version' >&2; exit 1; }
/usr/bin/install -m 0755 "$tmp/wireguard-go" "$engine/bin/wireguard-go"
printf 'Built wireguard-go %s\n' "$version"
