#!/bin/bash
# Allocate a stable local group for an application's routing identity.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit "${2:-1}"; }
[ "$#" -eq 2 ] || fail 'usage: mat-identity.sh <user> <group>'
[ "$(id -u)" -eq 0 ] || fail 'administrator privileges required'
account=$1
identity=$2
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
[[ "$identity" =~ ^vpn_[0-9a-f]{12}$ ]] || fail 'invalid app group'

state=/var/run/ourroute
lock="$state/.group-lock"
if [ ! -e "$state" ] && [ ! -L "$state" ]; then
    /bin/mkdir -m 700 "$state" || fail 'cannot create runtime directory'
    /usr/sbin/chown root:wheel "$state"
    /bin/chmod 700 "$state"
fi
[ -d "$state" ] && [ ! -L "$state" ] &&
    [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$state")" = '0:0:700' ] || fail 'unsafe runtime directory'

held=0
release() {
    if [ "$held" -eq 1 ] && [ -f "$lock" ] && [ ! -L "$lock" ] &&
       [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$lock" 2>/dev/null)" = '0:0:600' ] &&
       [ "$(/bin/cat "$lock" 2>/dev/null)" = "$$" ]; then
        /bin/rm -f "$lock"
    fi
}
trap release EXIT
attempt=0
until /usr/bin/shlock -p "$$" -f "$lock" 2>/dev/null; do
    attempt=$((attempt + 1))
    [ "$attempt" -lt 50 ] || fail 'BUSY: app group allocation is in progress' 9
    /bin/sleep 0.1
done
held=1
[ -f "$lock" ] && [ ! -L "$lock" ] &&
    [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$lock")" = '0:0:600' ] || fail 'unsafe group lock'

# Check the complete local group table, including non-app groups. A numeric ID
# shared with another group would make its traffic match the same firewall rule.
table=$(/usr/bin/dscl . -list /Groups PrimaryGroupID) || fail 'cannot read groups'
existing=$(printf '%s\n' "$table" | /usr/bin/awk -v name="$identity" '$1 == name { print $2 }')
if [ -n "$existing" ]; then
    case "$existing" in *[!0-9]*|'') fail 'invalid existing group id' ;; esac
    [ "$existing" -ge 7100 ] && [ "$existing" -lt 7900 ] || fail 'group id outside allowed range'
    count=$(printf '%s\n' "$table" | /usr/bin/awk -v gid="$existing" '$2 == gid {n++} END {print n+0}')
    [ "$count" = 1 ] || fail 'group id is shared with another group'
    printf 'GID %s\n' "$existing"
    exit 0
fi

chosen=$(printf '%s\n' "$table" | /usr/bin/awk '
    $2 ~ /^[0-9]+$/ { used[$2]=1 }
    END { for (i=7100; i<7900; i++) if (!used[i]) {print i; exit} }
')
[ -n "$chosen" ] || fail 'app group range is full'
/usr/sbin/dseditgroup -o create -i "$chosen" -r 'OurRoute app group' "$identity" >/dev/null || fail 'could not create app group'
verified=$(/usr/bin/dscl . -list /Groups PrimaryGroupID) || fail 'could not verify app group'
printf '%s\n' "$verified" | /usr/bin/awk -v name="$identity" -v gid="$chosen" '
    $2 == gid {n++; if ($1 == name) matched++}
    END {exit !(n == 1 && matched == 1)}
' || fail 'new app group could not be verified'
printf 'GID %s\n' "$chosen"
