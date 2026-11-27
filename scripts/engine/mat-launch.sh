#!/bin/bash
# Start an executable under an app routing group; PF supplies the policy.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit 1; }
[ "$#" -ge 3 ] || fail 'usage: mat-launch.sh <user> <group> <app-or-executable> [arguments...]'
[ "$(id -u)" -eq 0 ] || fail 'administrator privileges required'
account=$1
group=$2
target=$3
shift 3
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
[[ "$group" =~ ^vpn_[0-9a-f]{12}$ ]] || fail 'invalid app group'
case "$target" in /*) ;; *) fail 'an absolute app or executable path is required' ;; esac
engine=$(cd "$(dirname "$0")" && pwd -P)
# The installer places this root-owned helper beside the engine scripts.
. "$engine/mat-lock-guard.sh"
launcher="$engine/mat-app-launcher"
[ -x "$launcher" ] || fail 'app launcher is missing'

# Hold the same per-account lock as route changes and engine installation until
# the child has acquired its routing group. Otherwise a policy update could
# see no processes, remove the rule, and race a newly launched process.
runtime=/var/run/ourroute
lock="$runtime/.lock-$account"
held=0
temporary=''
child=''
launch_pending=0
launch_marker="$lock/.launch-pending"
private_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]; }
private_file() { [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]; }
release() {
    [ -z "$temporary" ] || /bin/rm -f "$temporary"
    if [ "$held" -eq 1 ] && private_dir "$lock"; then
        lock_guard_enter "$lock" || { lock_guard_leave; return 1; }
        if private_file "$lock/pid" && [ "$(/bin/cat "$lock/pid" 2>/dev/null)" = "$$" ]; then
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
    set +e
    # If launch was interrupted before the group was verified, do not leave a
    # child that can acquire the group after the operation lock is released.
    if [ "$launch_pending" -eq 1 ] && [ -n "$child" ]; then
        /bin/kill -KILL "$child" 2>/dev/null || true
        wait "$child" 2>/dev/null || true
    fi
    if [ "$held" -eq 1 ] && private_dir "$lock" && private_file "$launch_marker"; then
        /bin/rm -f "$launch_marker"
    fi
    release
    return "$result"
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
private_dir "$runtime" || fail 'VPN routing is not ready'
lock_guard_enter "$lock" || fail 'BUSY: cannot acquire operation guard' 9
if ! /bin/mkdir -m 700 "$lock" 2>/dev/null; then
    # A crashed launcher may still be starting its child. Keep its policy in place.
    if [ -e "$lock/.launch-pending" ] || [ -L "$lock/.launch-pending" ]; then
        fail 'BUSY: an app launch is running or was interrupted; restart your Mac if this persists' 9
    fi
    private_dir "$lock" || fail 'unsafe operation lock'
    if private_file "$lock/pid"; then
        owner=$(/bin/cat "$lock/pid") || fail 'cannot inspect operation lock'
        [[ "$owner" =~ ^[0-9]+$ ]] && [ "$owner" -gt 1 ] 2>/dev/null || fail 'invalid operation lock'
        /bin/kill -0 "$owner" 2>/dev/null && fail 'BUSY: another operation is running'
    elif [ -e "$lock/pid" ] || [ -L "$lock/pid" ]; then
        fail 'unsafe operation lock state'
    else
        stamp=$(/usr/bin/stat -f '%m' "$lock") || fail 'cannot inspect operation lock'
        [ $(( $(/bin/date +%s) - stamp )) -ge 30 ] || fail 'BUSY: another operation is starting'
    fi
    /bin/rm -f "$lock/pid" "$lock"/.pid.*
    /bin/rmdir "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use'
    /bin/mkdir -m 700 "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use'
fi
held=1
/usr/sbin/chown root:wheel "$lock"
/bin/chmod 700 "$lock"
private_dir "$lock" || fail 'cannot secure operation lock'
temporary=$(/usr/bin/mktemp "$lock/.pid.XXXXXX")
printf '%s\n' "$$" > "$temporary"
/bin/chmod 600 "$temporary"
/usr/sbin/chown root:wheel "$temporary"
/bin/mv -f "$temporary" "$lock/pid"
temporary=''
lock_guard_leave

# A group alone does not protect traffic. Confirm PF is enabled, the system
# invokes our anchor, and a catch-all block exists for the unique group ID.
directory=$(/usr/bin/dscl . -list /Groups PrimaryGroupID) || fail 'cannot inspect app groups'
gid=$(printf '%s\n' "$directory" | /usr/bin/awk -v name="$group" '$1 == name {print $2}')
[[ "$gid" =~ ^[0-9]+$ ]] && [ "$gid" -ge 7100 ] && [ "$gid" -lt 7900 ] || fail 'invalid app group identity'
count=$(printf '%s\n' "$directory" | /usr/bin/awk -v id="$gid" '$2 == id {n++} END {print n+0}')
[ "$count" -eq 1 ] || fail 'app group identity is not unique'
info=$(/sbin/pfctl -s info 2>/dev/null) || fail 'cannot inspect firewall status'
printf '%s\n' "$info" | /usr/bin/awk '$1 == "Status:" && $2 == "Enabled" {ok=1} END {exit !ok}' || fail 'VPN firewall protection is not enabled'
main_rules=$(/sbin/pfctl -s rules 2>/dev/null) || fail 'cannot inspect system firewall rules'
printf '%s\n' "$main_rules" | /usr/bin/grep -E '^[[:space:]]*anchor "com\.apple/\*" all[[:space:]]*$' >/dev/null || fail 'VPN firewall anchor is unavailable'
rules=$(/sbin/pfctl -a com.apple/ourroute -s rules 2>/dev/null) || fail 'cannot inspect VPN firewall protection'
protected=$(printf '%s\n' "$rules" | /usr/bin/awk -f "$engine/protected-groups.awk") || fail 'cannot verify VPN firewall protection'
printf '%s\n' "$protected" | /usr/bin/grep -Fx "$gid" >/dev/null || fail 'This app does not have VPN firewall protection'

if [[ "$target" == *.app ]] && /usr/bin/sudo -u "$account" /bin/test -d "$target"; then
    executable=$(/usr/bin/sudo -u "$account" /usr/bin/defaults read "$target/Contents/Info" CFBundleExecutable 2>/dev/null) || fail 'cannot read the app executable'
    case "$executable" in ''|.|..|*/*|*\\*|*$'\n'*|*$'\r'*) fail 'invalid app executable name' ;; esac
    binary="$target/Contents/MacOS/$executable"
    /usr/bin/sudo -u "$account" /bin/test -x "$binary" || fail 'app executable is not accessible'
    detached=1
else
    /usr/bin/sudo -u "$account" /bin/test -x "$target" || fail 'executable is not accessible'
    binary=$target
    detached=0
fi
# A forced termination can bypass shell traps. Mark this launch before the
# child exists so another operation will never reclaim the lock prematurely.
# The marker is removed only after the child enters its group or is reaped.
: > "$launch_marker"
/bin/chmod 600 "$launch_marker"
launch_signal=0
trap 'launch_signal=129' HUP
trap 'launch_signal=130' INT
trap 'launch_signal=143' TERM
if [ "$detached" -eq 1 ]; then
    "$launcher" "$account" "$group" "$binary" "$@" >/dev/null 2>&1 &
else
    "$launcher" "$account" "$group" "$binary" "$@" &
fi
child=$!
launch_pending=1
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
[ "$launch_signal" -eq 0 ] || exit "$launch_signal"
ready=0
for ((attempt=0; attempt<100; attempt++)); do
    actual=$(/bin/ps -p "$child" -o rgid= 2>/dev/null | /usr/bin/tr -d '[:space:]') || actual=''
    if [ "$actual" = "$gid" ]; then ready=1; break; fi
    /bin/kill -0 "$child" 2>/dev/null || break
    /bin/sleep 0.05
done
if [ "$ready" -ne 1 ]; then
    fail 'App could not start with VPN firewall protection'
fi
launch_pending=0
/bin/rm -f "$launch_marker"
release
if [ "$detached" -eq 1 ]; then
    printf 'LAUNCHED pid=%s\n' "$child"
else
    wait "$child"
fi
