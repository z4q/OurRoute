#!/bin/bash
# Create and configure one WireGuard tunnel. Per-app policy is handled separately.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit "${2:-1}"; }
[ "$#" -eq 3 ] && [ "$(id -u)" -eq 0 ] || fail 'usage: mat-connect.sh <user> profile|nord <profile-or-country>'
account=$1
mode=$2
argument=$3
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
case "$mode" in profile|nord) ;; *) fail 'invalid provider mode' ;; esac
engine=$(cd "$(dirname "$0")" && pwd -P)
# The installer places this root-owned helper beside the engine scripts.
. "$engine/mat-lock-guard.sh"
for binary in wg wireguard-go mat-provider-parser profile-parse process-check; do [ -x "$engine/bin/$binary" ] || fail 'required engine binary is missing'; done
[ -x "$engine/mat-app-launcher" ] || fail 'app launcher is missing'
user_home=$(/usr/bin/dscl . -read "/Users/$account" NFSHomeDirectory | /usr/bin/sed 's/^NFSHomeDirectory: //') || fail 'cannot determine account home'
case "$user_home" in /*) ;; *) fail 'invalid account home' ;; esac
config="$user_home/.config/ourroute"
root=/var/run/ourroute
state="$root/$account"
lock="$root/.lock-$account"
held=0
committed=0
created=0
child=''
interface=''
config_temp=''
profile_temp=''
lock_temp=''
name_file=''

secure_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]; }
secure_file() { [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]; }
valid_pid() { [[ "$1" =~ ^[0-9]+$ ]] && [ "$1" -gt 1 ] 2>/dev/null; }
valid_interface() { [[ "$1" =~ ^utun[0-9]+$ ]]; }
valid_ipv4() {
    [[ "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || return 1
    local a b c d item
    IFS=. read -r a b c d <<< "$1"
    for item in "$a" "$b" "$c" "$d"; do [ "$item" -le 255 ] 2>/dev/null || return 1; done
}
is_our_process() {
    valid_pid "$1" && "$engine/bin/process-check" "$1" "$engine/bin/wireguard-go" 0
}
release_lock() {
    [ -z "$lock_temp" ] || /bin/rm -f "$lock_temp"
    if [ "$held" -eq 1 ] && secure_dir "$lock"; then
        lock_guard_enter "$lock" || { lock_guard_leave; return 1; }
        if secure_file "$lock/pid" && [ "$(/bin/cat "$lock/pid" 2>/dev/null)" = "$$" ]; then
            /bin/rm -f "$lock/pid"
            /bin/rmdir "$lock" 2>/dev/null || true
        elif [ ! -e "$lock/pid" ] && [ ! -L "$lock/pid" ]; then
            /bin/rm -f "$lock"/.pid.*
            /bin/rmdir "$lock" 2>/dev/null || true
        fi
    fi
    lock_guard_leave
    held=0
}
cleanup() {
    local result=$?
    set +eu
    [ -z "$config_temp" ] || /bin/rm -f "$config_temp"
    [ -z "$profile_temp" ] || /bin/rm -f "$profile_temp"
    if [ "$created" -eq 1 ] && [ "$committed" -eq 0 ] && secure_dir "$state"; then
        if [ -z "$child" ]; then
            [ -z "$name_file" ] || /bin/rm -f "$name_file"
            /bin/rmdir "$state" 2>/dev/null || true
        elif secure_file "$state/.setup-pid"; then
            release_lock
            SUDO_USER="$account" "$engine/mat-disconnect.sh" "$account" >/dev/null 2>&1 || printf '%s\n' 'Tunnel cleanup needs attention; its state was retained.' >&2
        else
            # Before the PID is published the child may still be executing
            # nohup, so validate its parent rather than its command line.
            parent=$(/bin/ps -p "$child" -o ppid= 2>/dev/null | /usr/bin/tr -d '[:space:]')
            if [ "$parent" = "$$" ]; then
                /bin/kill -KILL "$child" 2>/dev/null || true
                wait "$child" 2>/dev/null || true
            fi
            printf '%s\n' 'Incomplete tunnel setup state was retained for recovery.' >&2
        fi
    fi
    release_lock
    exit "$result"
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

if [ ! -e "$root" ] && [ ! -L "$root" ]; then
    /bin/mkdir -m 700 "$root" || fail 'cannot create runtime directory'
    /usr/sbin/chown root:wheel "$root"
    /bin/chmod 700 "$root"
fi
secure_dir "$root" || fail 'unsafe runtime directory'
# If a prior tunnel is already healthy, leave it alone. A stale state may only
# be retired by the teardown command before acquiring the operation lock.
if [ -e "$state" ] || [ -L "$state" ]; then
    if observed=$(SUDO_USER="$account" "$engine/mat-inspect.sh"); then
        case " $observed " in
            *' tunnel=1 '*) printf '%s\n' 'ALREADY_UP'; exit 0 ;;
            *' tunnel=0 '*) SUDO_USER="$account" "$engine/mat-disconnect.sh" "$account" || fail 'Previous tunnel state could not be cleared.' ;;
            *) fail 'Existing tunnel state could not be verified.' ;;
        esac
    else
        SUDO_USER="$account" "$engine/mat-disconnect.sh" "$account" || fail 'Existing tunnel state could not be safely recovered.'
    fi
fi
lock_guard_enter "$lock" || fail 'BUSY: cannot acquire operation guard' 9
if ! /bin/mkdir -m 700 "$lock" 2>/dev/null; then
    # A crashed launcher may still be starting its child. Keep its policy in place.
    if [ -e "$lock/.launch-pending" ] || [ -L "$lock/.launch-pending" ]; then
        fail 'BUSY: an app launch is running or was interrupted; restart your Mac if this persists' 9
    fi
    secure_dir "$lock" || fail 'unsafe operation lock'
    if secure_file "$lock/pid"; then
        owner=$(/bin/cat "$lock/pid") || fail 'cannot inspect operation lock'
        valid_pid "$owner" || fail 'invalid operation lock'
        /bin/kill -0 "$owner" 2>/dev/null && fail 'BUSY: another operation is running' 9
    elif [ -e "$lock/pid" ] || [ -L "$lock/pid" ]; then
        fail 'unsafe operation lock state'
    else
        stamp=$(/usr/bin/stat -f '%m' "$lock") || fail 'cannot inspect operation lock'
        [ $(( $(/bin/date +%s) - stamp )) -ge 30 ] || fail 'BUSY: another operation is starting' 9
    fi
    /bin/rm -f "$lock/pid" "$lock"/.pid.*
    /bin/rmdir "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use' 9
    /bin/mkdir -m 700 "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use' 9
fi
held=1
/usr/sbin/chown root:wheel "$lock"
/bin/chmod 700 "$lock"
secure_dir "$lock" || fail 'cannot secure operation lock'
lock_temp=$(/usr/bin/mktemp "$lock/.pid.XXXXXX")
printf '%s\n' "$$" > "$lock_temp"
/bin/chmod 600 "$lock_temp"
/usr/sbin/chown root:wheel "$lock_temp"
/bin/mv -f "$lock_temp" "$lock/pid"
lock_temp=''
lock_guard_leave
[ ! -e "$state" ] && [ ! -L "$state" ] || fail 'BUSY: tunnel state changed; retry' 9
running=$(/bin/ps -ww -axo uid=,command=) || fail 'cannot inspect tunnel processes'
if printf '%s\n' "$running" | /usr/bin/awk -v cmd="$engine/bin/wireguard-go -f utun" '
    {uid=$1; sub(/^[[:space:]]*[0-9]+[[:space:]]+/, ""); if (uid == 0 && $0 == cmd) found=1} END {exit !found}'; then
    fail 'A tunnel process is already running; resolve its state before connecting.'
fi
config_temp=$(/usr/bin/mktemp /tmp/ourroute-config.XXXXXX)
/bin/chmod 600 "$config_temp"
candidates=''
client_ip=''
mtu=1420
label=''
private_key=''
write_provider_peer() {
    local endpoint="$1" public_key="$2"
    printf '[Interface]\nPrivateKey = %s\n[Peer]\nPublicKey = %s\nEndpoint = %s:51820\nAllowedIPs = 0.0.0.0/0\nPersistentKeepalive = 25\n' \
        "$private_key" "$public_key" "$endpoint" > "$config_temp"
}
case "$mode" in
    profile)
        case "$argument" in ''|*[!A-Za-z0-9._-]*) fail 'BADPROFILE: invalid profile name' ;; esac
        profile="$config/profiles/$argument.conf"
        /usr/bin/sudo -u "$account" /bin/test -f "$profile" 2>/dev/null || fail 'NOPROFILE: profile is not readable'
        profile_temp=$(/usr/bin/mktemp /tmp/ourroute-profile.XXXXXX)
        /bin/chmod 600 "$profile_temp"
        /usr/bin/sudo -u "$account" /bin/cat "$profile" > "$profile_temp" 2>/dev/null || fail 'BADCONFIG: profile could not be read'
        parsed=$("$engine/bin/profile-parse" "$profile_temp" "$config_temp" 2>&1) || fail "BADCONFIG: $parsed"
        read -r client_ip label mtu extra <<< "$parsed"
        [[ "$mtu" =~ ^[0-9]+$ ]] && [ "$mtu" -ge 576 ] && [ "$mtu" -le 65535 ] && [ -z "${extra:-}" ] || fail 'BADCONFIG: invalid tunnel MTU'
        ;;
    nord)
        case "$argument" in ''|*[!A-Za-z]*) fail 'BADCOUNTRY: invalid country code' ;; esac
        keyfile="$config/wg.key"
        /usr/bin/sudo -u "$account" /bin/test -f "$keyfile" 2>/dev/null || fail 'NOKEY: no readable WireGuard key'
        private_key=$(/usr/bin/sudo -u "$account" /bin/cat "$keyfile" 2>/dev/null) || fail 'NOKEY: WireGuard key could not be read'
        [[ "$private_key" =~ ^[A-Za-z0-9+/]{43}=$ ]] || fail 'NOKEY: invalid WireGuard key'
        client_ip=10.5.0.2
        countries=$(/usr/bin/curl -sf --max-time 15 https://api.nordvpn.com/v1/servers/countries) || fail 'NONET: provider directory could not be reached'
        country_id=$(printf '%s' "$countries" | "$engine/bin/mat-provider-parser" country-id "$argument") || fail 'BADCOUNTRY: provider country not found'
        [[ "$country_id" =~ ^[0-9]+$ ]] || fail 'BADCOUNTRY: invalid provider country'
        response=$(/usr/bin/curl -sf --max-time 15 "https://api.nordvpn.com/v1/servers/recommendations?filters\[country_id\]=$country_id&filters\[servers_technologies\]\[identifier\]=wireguard_udp&limit=5") || fail 'NONET: provider server list could not be reached'
        entries=$(printf '%s' "$response" | "$engine/bin/mat-provider-parser" nord-servers) || fail 'NOSERVER: no usable provider servers'
        total=$(printf '%s\n' "$entries" | /usr/bin/awk 'NF==3 {n++} END {print n+0}')
        [ "$total" -gt 0 ] || fail 'NOSERVER: no usable provider servers'
        offset=$((RANDOM % total))
        candidates=$(printf '%s\n' "$entries" | /usr/bin/awk -v offset="$offset" 'NF==3 {item[n++]=$0} END {for(i=0;i<n;i++) print item[(i+offset)%n]}')
        read -r label endpoint public_key <<< "$(printf '%s\n' "$candidates" | /usr/bin/head -n 1)"
        [ -n "$public_key" ] || fail 'NOSERVER: invalid provider record'
        write_provider_peer "$endpoint" "$public_key"
        ;;
esac
valid_ipv4 "$client_ip" || fail 'BADCONFIG: invalid tunnel address'
case "$label" in ''|*[[:space:]]*) fail 'BADCONFIG: invalid provider endpoint' ;; esac
if [ "$mode" = nord ]; then outer_host=$endpoint
else
    case "$label" in \[*\]:*) outer_host=${label#\[}; outer_host=${outer_host%%\]*} ;; *) outer_host=${label%:*} ;; esac
fi
outer_if=$(/sbin/route -n get "$outer_host" 2>/dev/null | /usr/bin/awk '/interface:/{print $2; exit}' || true)
case "$outer_if" in utun*|ppp*|ipsec*) fail 'CONFLICTVPN: another full-device VPN is active' ;; esac

/bin/mkdir -m 700 "$state" || fail 'cannot create tunnel state'
created=1
/usr/sbin/chown root:wheel "$state"
/bin/chmod 700 "$state"
secure_dir "$state" || fail 'cannot secure tunnel state'
write_state() {
    local name="$1" value="$2" temp prefix
    secure_dir "$state" || return 1
    case "$name" in .*) prefix="$state/$name" ;; *) prefix="$state/.$name" ;; esac
    temp=$(/usr/bin/mktemp "$prefix.XXXXXX") || return 1
    printf '%s\n' "$value" > "$temp" || return 1
    /bin/chmod 600 "$temp" || return 1
    /usr/sbin/chown root:wheel "$temp" || return 1
    /bin/mv -f "$temp" "$state/$name"
}
name_file=$(/usr/bin/mktemp "$state/.interface-name.XXXXXX")
/bin/chmod 600 "$name_file"
/usr/sbin/chown root:wheel "$name_file"
# Defer catchable signals until the new child is recorded; otherwise a signal
# between spawning and assigning $! could leave an untracked tunnel process.
setup_signal=0
trap 'setup_signal=129' HUP
trap 'setup_signal=130' INT
trap 'setup_signal=143' TERM
WG_TUN_NAME_FILE="$name_file" WG_NAT_SOURCE="$client_ip" /usr/bin/nohup "$engine/bin/wireguard-go" -f utun </dev/null >/dev/null 2>&1 &
child=$!
write_state '.setup-pid' "$child"
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
[ "$setup_signal" -eq 0 ] || exit "$setup_signal"
for _ in {1..50}; do
    [ ! -s "$name_file" ] || break
    /bin/kill -0 "$child" 2>/dev/null || fail 'WireGuard exited before creating an interface'
    /bin/sleep 0.1
done
[ -s "$name_file" ] || fail 'WireGuard did not report an interface'
interface=$(/bin/cat "$name_file")
valid_interface "$interface" && is_our_process "$child" || fail 'WireGuard interface or process identity is invalid'
write_state '.setup-interface' "$interface"
socket="/var/run/wireguard/$interface.sock"
for _ in {1..50}; do
    if [ -S "$socket" ] && [ ! -L "$socket" ] && [ "$(/usr/bin/stat -f '%u' "$socket" 2>/dev/null)" = 0 ] &&
       /sbin/ifconfig "$interface" >/dev/null 2>&1 && "$engine/bin/wg" show "$interface" >/dev/null 2>&1; then break; fi
    is_our_process "$child" || fail 'WireGuard stopped during setup'
    /bin/sleep 0.1
done
[ -S "$socket" ] && [ ! -L "$socket" ] && [ "$(/usr/bin/stat -f '%u' "$socket" 2>/dev/null)" = 0 ] &&
    /sbin/ifconfig "$interface" >/dev/null 2>&1 && "$engine/bin/wg" show "$interface" >/dev/null 2>&1 || fail 'WireGuard control socket was not ready'
"$engine/bin/wg" setconf "$interface" "$config_temp"
/sbin/ifconfig "$interface" inet "$client_ip" "$client_ip" netmask 255.255.255.255 mtu "$mtu" up

attempts=1
if [ "$mode" = nord ]; then attempts=$total; [ "$attempts" -le 3 ] || attempts=3; fi
attempt=1
while [ "$attempt" -le "$attempts" ]; do
    peers=$("$engine/bin/wg" show "$interface" peers) || fail 'NOHANDSHAKE: cannot read peers'
    [ -n "$peers" ] || fail 'NOHANDSHAKE: profile has no peers'
    configured_keepalives=$("$engine/bin/wg" show "$interface" persistent-keepalive) || fail 'cannot read peer keepalive settings'
    for peer in $peers; do "$engine/bin/wg" set "$interface" peer "$peer" persistent-keepalive 1; done
    latest=0
    for _ in {1..80}; do
        handshakes=$("$engine/bin/wg" show "$interface" latest-handshakes 2>/dev/null) || fail 'Cannot read VPN handshake status.'
        latest=$(printf '%s\n' "$handshakes" | /usr/bin/awk -f "$engine/mat-handshake.awk") || fail 'VPN handshake status is invalid.'
        [[ "$latest" =~ ^[0-9]+$ ]] && [ "$latest" -gt 0 ] && break
        is_our_process "$child" || fail 'WireGuard stopped while connecting'
        /bin/sleep 0.1
    done
    [[ "$latest" =~ ^[0-9]+$ ]] && [ "$latest" -gt 0 ] && break
    [ "$attempt" -lt "$attempts" ] || fail 'NOHANDSHAKE: the VPN server did not answer' 12
    attempt=$((attempt + 1))
    next=$(printf '%s\n' "$candidates" | /usr/bin/awk -v n="$attempt" 'NF==3 {i++; if(i==n) {print; exit}}')
    read -r label endpoint public_key <<< "$next"
    [ -n "$public_key" ] || fail 'NOHANDSHAKE: no usable provider fallback' 12
    write_provider_peer "$endpoint" "$public_key"
    "$engine/bin/wg" setconf "$interface" "$config_temp"
done
while read -r peer interval extra; do
    [ -n "${peer:-}" ] && [ -z "${extra:-}" ] || fail 'invalid peer keepalive settings'
    case "$interval" in off) interval=0 ;; *[!0-9]*|'') fail 'invalid peer keepalive interval' ;; esac
    "$engine/bin/wg" set "$interface" peer "$peer" persistent-keepalive "$interval" || fail 'cannot restore peer keepalive setting'
done <<< "$configured_keepalives"
is_our_process "$child" && [ -S "$socket" ] && [ ! -L "$socket" ] &&
    [ "$(/usr/bin/stat -f '%u' "$socket" 2>/dev/null)" = 0 ] && "$engine/bin/wg" show "$interface" >/dev/null 2>&1 || fail 'WireGuard tunnel could not be verified'
write_state pid "$child"
write_state client-ip "$client_ip"
write_state host "$label"
write_state interface "$interface"
/bin/rm -f "$state/.setup-pid" "$state/.setup-interface" "$name_file"
committed=1
printf 'CONNECTED interface=%s host=%s\n' "$interface" "$label"
