#!/bin/bash
# Read the tunnel and packet-filter state without changing either.
set -uo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

error() { printf '%s\n' 'Tunnel status could not be verified.' >&2; exit 1; }
[ "$#" -eq 0 ] && [ "$(id -u)" -eq 0 ] || error
account=${SUDO_USER:-}
case "$account" in ''|root|*[!A-Za-z0-9._-]*) error ;; esac
root=/var/run/ourroute
state="$root/$account"
engine=$(cd "$(dirname "$0")" && pwd -P) || error

filter=unknown
if info=$(/sbin/pfctl -s info 2>/dev/null); then
    filter=$(printf '%s\n' "$info" | /usr/bin/awk -f "$engine/mat-firewall-status.awk") || filter=unknown
fi
anchor=unknown
if main_rules=$(/sbin/pfctl -s rules 2>/dev/null) &&
   printf '%s\n' "$main_rules" | /usr/bin/grep -Eq '^[[:space:]]*anchor "com\.apple/\*" all[[:space:]]*$' &&
   rules=$(/sbin/pfctl -a com.apple/ourroute -s rules 2>/dev/null) &&
   protected=$(printf '%s\n' "$rules" | /usr/bin/awk -f "$engine/protected-groups.awk" | /usr/bin/sort -un | /usr/bin/paste -sd, -); then
    anchor=${protected:-none}
fi
report() { printf 'STATUS tunnel=%s interface=%s latest_handshake=%s pf=%s anchor=%s\n' "$1" "$2" "$3" "$filter" "$anchor"; }
safe_directory() {
    [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]
}
safe_file() {
    [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]
}
if [ ! -e "$root" ] && [ ! -L "$root" ]; then report 0 none 0; exit 0; fi
safe_directory "$root" || error
if [ ! -e "$state" ] && [ ! -L "$state" ]; then report 0 none 0; exit 0; fi
safe_directory "$state" || error
for name in interface pid client-ip host; do safe_file "$state/$name" || error; done
interface=$(/bin/cat "$state/interface") || error
pid=$(/bin/cat "$state/pid") || error
address=$(/bin/cat "$state/client-ip") || error
host=$(/bin/cat "$state/host") || error
[[ "$interface" =~ ^utun[0-9]+$ ]] || error
[[ "$pid" =~ ^[0-9]+$ ]] && [ "$pid" -gt 1 ] || error
[[ "$address" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || error
IFS=. read -r a b c d <<< "$address"
for octet in "$a" "$b" "$c" "$d"; do [ "$octet" -le 255 ] 2>/dev/null || error; done
case "$host" in ''|*[[:space:]]*) error ;; esac
[ -x "$engine/bin/wg" ] && [ -x "$engine/bin/wireguard-go" ] && [ -x "$engine/bin/process-check" ] || error
if ! /sbin/ifconfig "$interface" >/dev/null 2>&1; then report 0 none 0; exit 0; fi
"$engine/bin/process-check" "$pid" "$engine/bin/wireguard-go" 0 || error
socket="/var/run/wireguard/$interface.sock"
[ -S "$socket" ] && [ ! -L "$socket" ] && [ "$(/usr/bin/stat -f '%u' "$socket" 2>/dev/null)" = 0 ] || error
"$engine/bin/wg" show "$interface" >/dev/null 2>&1 || error
handshakes=$("$engine/bin/wg" show "$interface" latest-handshakes 2>/dev/null) || error
latest=$(printf '%s\n' "$handshakes" | /usr/bin/awk -f "$engine/mat-handshake.awk") || error
report 1 "$interface" "$latest"
