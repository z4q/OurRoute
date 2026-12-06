#!/bin/bash
# Stop the root-owned tunnel for one local user. PF rules are not changed here.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit "${2:-1}"; }
[ "$#" -le 1 ] && [ "$(id -u)" -eq 0 ] || fail 'usage: mat-disconnect.sh <user>'
account=${1:-${SUDO_USER:-}}
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
engine=$(cd "$(dirname "$0")" && pwd -P)
# The installer places this root-owned helper beside the engine scripts.
. "$engine/mat-lock-guard.sh"
[ -x "$engine/bin/wireguard-go" ] && [ -x "$engine/bin/wg" ] && [ -x "$engine/bin/process-check" ] || fail 'WireGuard tools are missing'
root=/var/run/ourroute
state="$root/$account"
lock="$root/.lock-$account"
held=0
lock_temp=''

secure_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]; }
secure_file() { [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]; }
secure_socket() { [ -S "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u' "$1" 2>/dev/null)" = 0 ]; }
numeric_pid() { [[ "$1" =~ ^[0-9]+$ ]] && [ "$1" -gt 1 ] 2>/dev/null; }
interface_name() { [[ "$1" =~ ^utun[0-9]+$ ]]; }
is_our_process() {
    numeric_pid "$1" && "$engine/bin/process-check" "$1" "$engine/bin/wireguard-go" 0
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
}
trap release_lock EXIT
if [ ! -e "$root" ] && [ ! -L "$root" ]; then
    /bin/mkdir -m 700 "$root" || fail 'cannot create runtime directory'
    /usr/sbin/chown root:wheel "$root"
    /bin/chmod 700 "$root"
fi
secure_dir "$root" || fail 'unsafe runtime directory'
lock_guard_enter "$lock" || fail 'BUSY: cannot acquire operation guard' 9
if ! /bin/mkdir -m 700 "$lock" 2>/dev/null; then
    # A crashed launcher may still be starting its child. Keep its policy in place.
    if [ -e "$lock/.launch-pending" ] || [ -L "$lock/.launch-pending" ]; then
        fail 'BUSY: an app launch is running or was interrupted; restart your Mac if this persists' 9
    fi
    secure_dir "$lock" || fail 'unsafe operation lock'
    if secure_file "$lock/pid"; then
        owner=$(/bin/cat "$lock/pid") || fail 'cannot inspect operation lock'
        if numeric_pid "$owner" && /bin/kill -0 "$owner" 2>/dev/null; then fail 'BUSY: another tunnel operation is running' 9; fi
        timestamp=$(/usr/bin/stat -f '%m' "$lock/pid") || fail 'cannot inspect operation lock'
        if ! numeric_pid "$owner" && [ $(( $(/bin/date +%s) - timestamp )) -lt 30 ]; then fail 'BUSY: another tunnel operation is starting' 9; fi
    elif [ -e "$lock/pid" ] || [ -L "$lock/pid" ]; then
        fail 'unsafe operation lock state'
    else
        timestamp=$(/usr/bin/stat -f '%m' "$lock") || fail 'cannot inspect operation lock'
        [ $(( $(/bin/date +%s) - timestamp )) -ge 30 ] || fail 'BUSY: another tunnel operation is starting' 9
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

if [ ! -e "$state" ] && [ ! -L "$state" ]; then echo DISCONNECTED; exit 0; fi
secure_dir "$state" || fail 'unsafe tunnel state'
interface=''
socket=''
pid=''
if secure_file "$state/interface" && secure_file "$state/pid" && secure_file "$state/client-ip" && secure_file "$state/host"; then
    interface=$(/bin/cat "$state/interface")
    pid=$(/bin/cat "$state/pid")
    interface_name "$interface" && numeric_pid "$pid" || fail 'invalid tunnel state'
elif secure_file "$state/.setup-pid"; then
    pid=$(/bin/cat "$state/.setup-pid")
    numeric_pid "$pid" || fail 'invalid provisional tunnel state'
    if [ -e "$state/.setup-interface" ] || [ -L "$state/.setup-interface" ]; then
        secure_file "$state/.setup-interface" || fail 'unsafe provisional interface'
        interface=$(/bin/cat "$state/.setup-interface")
        interface_name "$interface" || fail 'invalid provisional interface'
    else
        candidate=''
        for file in "$state"/.interface-name.*; do
            [ -e "$file" ] || [ -L "$file" ] || continue
            [ -z "$candidate" ] && secure_file "$file" || fail 'ambiguous provisional interface'
            candidate=$file
        done
        if [ -n "$candidate" ] && [ -s "$candidate" ]; then
            interface=$(/bin/cat "$candidate")
            interface_name "$interface" || fail 'invalid provisional interface'
        fi
    fi
    if /bin/kill -0 "$pid" 2>/dev/null && ! is_our_process "$pid"; then
        fail 'BUSY: tunnel setup has not completed' 9
    fi
else
    fail 'incomplete tunnel state; setup must be recovered'
fi
[ -z "$interface" ] || socket="/var/run/wireguard/$interface.sock"
socket_id=''
if [ -n "$socket" ] && { [ -e "$socket" ] || [ -L "$socket" ]; }; then
    secure_socket "$socket" || fail 'unsafe tunnel socket'
    socket_id=$(/usr/bin/stat -f '%d:%i' "$socket") || fail 'cannot inspect tunnel socket'
fi
if is_our_process "$pid"; then
    if [ -n "$interface" ] && /sbin/ifconfig "$interface" >/dev/null 2>&1; then
        secure_socket "$socket" && "$engine/bin/wg" show "$interface" >/dev/null 2>&1 || fail 'tunnel socket could not be verified'
    fi
    # Recheck ownership immediately before signalling; never signal by name.
    is_our_process "$pid" || fail 'tunnel ownership changed'
    /bin/kill -TERM "$pid" 2>/dev/null || fail 'could not stop tunnel'
    for _ in {1..40}; do is_our_process "$pid" || break; /bin/sleep 0.1; done
    if is_our_process "$pid"; then
        /bin/kill -KILL "$pid" 2>/dev/null || fail 'could not stop tunnel'
        for _ in {1..20}; do is_our_process "$pid" || break; /bin/sleep 0.1; done
        is_our_process "$pid" && fail 'tunnel process did not stop'
    fi
fi
if [ -n "$interface" ]; then
    for _ in {1..20}; do /sbin/ifconfig "$interface" >/dev/null 2>&1 || break; /bin/sleep 0.1; done
    /sbin/ifconfig "$interface" >/dev/null 2>&1 && fail 'tunnel interface is still active'
fi
if [ -n "$socket" ] && { [ -e "$socket" ] || [ -L "$socket" ]; }; then
    [ -n "$socket_id" ] && secure_socket "$socket" &&
        [ "$(/usr/bin/stat -f '%d:%i' "$socket" 2>/dev/null)" = "$socket_id" ] || fail 'tunnel socket changed'
    /sbin/ifconfig "$interface" >/dev/null 2>&1 && fail 'tunnel interface was reused'
    /bin/rm -f "$socket" || fail 'could not remove tunnel socket'
fi
secure_dir "$state" || fail 'tunnel state changed'
/bin/rm -f "$state/interface" "$state/pid" "$state/client-ip" "$state/host" \
    "$state/.setup-pid" "$state/.setup-interface" "$state"/.setup-pid.* "$state"/.setup-interface.* \
    "$state"/.interface-name.* "$state"/.interface.* "$state"/.pid.* "$state"/.client-ip.* "$state"/.host.*
/bin/rmdir "$state" || fail 'unexpected files remain in tunnel state'
echo DISCONNECTED
