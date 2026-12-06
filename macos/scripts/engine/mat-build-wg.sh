#!/bin/bash
# Build the pinned WireGuard command from the bundled source archive.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077
engine=$(cd "$(dirname "$0")" && pwd -P)
version=1.0.20260223
archive=${WIREGUARD_TOOLS_ARCHIVE:-"$engine/third-party/wireguard-tools-$version.tar.xz"}
expected=af459827b80bfd31b83b08077f4b5843acb7d18ad9a33a2ef532d3090f291fbf
expected_tree=cb77b0f08753fe7bd5c321b73bce221bef8466b666ed55cd0c63b12f95bfed8b
python3 "$engine/source-verify.py" archive "$archive" "$expected" || exit 1
tmp=$(/usr/bin/mktemp -d /tmp/ourroute-wg-build.XXXXXX)
cleanup() { case "$tmp" in /tmp/ourroute-wg-build.*) /bin/rm -rf "$tmp" ;; esac; }
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
/usr/bin/tar -xf "$archive" -C "$tmp"
source="$tmp/wireguard-tools-$version"
[ -d "$source/src" ] || { echo 'WireGuard tools archive layout is invalid' >&2; exit 1; }
python3 "$engine/source-verify.py" tree "$source" "$expected_tree" || exit 1
env MACOSX_DEPLOYMENT_TARGET=13.0 CFLAGS='-O2 -mmacosx-version-min=13.0' /usr/bin/make -C "$source/src" wg
/bin/mkdir -p "$engine/bin"
/usr/bin/install -m 0755 "$source/src/wg" "$engine/bin/wg"
printf 'Built WireGuard tools %s\n' "$version"
