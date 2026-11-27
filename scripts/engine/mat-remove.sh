#!/bin/bash
# Remove the privileged helper after every routed process has exited.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit 1; }
[ "$#" -le 1 ] && [ "$(id -u)" -eq 0 ] || fail 'usage: mat-remove.sh <user> (requires administrator privileges)'
account=${1:-${SUDO_USER:-}}
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
engine=$(cd "$(dirname "$0")" && pwd -P)
install_root='/Library/Application Support/OurRoute'
[ "$engine" = "$install_root/engine" ] || fail 'uninstaller must run from the installed engine'
[ -d "$install_root" ] && [ ! -L "$install_root" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$install_root")" = '0:0:755' ] || fail 'unsafe engine directory'
[ -d "$engine" ] && [ ! -L "$engine" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$engine")" = '0:0:755' ] || fail 'unsafe engine directory'
owner="$engine/OWNER"
[ -f "$owner" ] && [ ! -L "$owner" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$owner")" = '0:0:644' ] && [ "$(/bin/cat "$owner")" = "$account" ] || fail 'engine owner could not be verified'
sudoers=/etc/sudoers.d/ourroute
if [ -e "$sudoers" ] || [ -L "$sudoers" ]; then
    [ -f "$sudoers" ] && [ ! -L "$sudoers" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$sudoers")" = '0:0:440' ] || fail 'unsafe privilege rule'
    expected_rule=$(cat <<RULE
Cmnd_Alias OURROUTE = /Library/Application\\ Support/OurRoute/engine/mat-connect.sh *, /Library/Application\\ Support/OurRoute/engine/mat-disconnect.sh, /Library/Application\\ Support/OurRoute/engine/mat-disconnect.sh *, /Library/Application\\ Support/OurRoute/engine/mat-launch.sh *, /Library/Application\\ Support/OurRoute/engine/mat-policy.sh *, /Library/Application\\ Support/OurRoute/engine/mat-identity.sh *, /Library/Application\\ Support/OurRoute/engine/mat-inspect.sh ""
$account ALL=(root) NOPASSWD: OURROUTE
RULE
)
    [ "$(/bin/cat "$sudoers")" = "$expected_rule" ] || fail 'privilege rule does not match this installation'
fi
anchor='com.apple/ourroute'
state_root=/var/run/ourroute
state="$state_root/$account"
filter_state="$state_root/.pf-$account"

# Group allocation uses this same lock. Keep it through removal so another
# request cannot create a routing identity while the helper is being removed.
[ -d "$state_root" ] && [ ! -L "$state_root" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$state_root")" = '0:0:700' ] || fail 'unsafe runtime directory'
group_lock="$state_root/.group-lock"
group_lock_held=0
release_group_lock() {
    if [ "$group_lock_held" -eq 1 ] && [ -f "$group_lock" ] && [ ! -L "$group_lock" ] &&
       [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$group_lock" 2>/dev/null)" = '0:0:600' ] &&
       [ "$(/bin/cat "$group_lock" 2>/dev/null)" = "$$" ]; then
        /bin/rm -f "$group_lock"
    fi
}
trap release_group_lock EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
attempt=0
until /usr/bin/shlock -p "$$" -f "$group_lock" 2>/dev/null; do
    attempt=$((attempt + 1))
    [ "$attempt" -lt 50 ] || fail 'BUSY: app group allocation is in progress'
    /bin/sleep 0.1
done
group_lock_held=1
[ -f "$group_lock" ] && [ ! -L "$group_lock" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$group_lock")" = '0:0:600' ] || fail 'unsafe group lock'

# Check all users, not just this account: clearing a rule while a process is
# in its group could allow it to use the normal network.
read_groups() { /usr/bin/dscl . -list /Groups PrimaryGroupID | /usr/bin/awk '$1 ~ /^vpn_[0-9a-f]{12}$/ && $2 >= 7100 && $2 < 7900 {print $1, $2}'; }
assert_no_group_processes() {
    local table processes gid
    table=$(read_groups) || fail 'cannot inspect app groups'
    processes=$(/bin/ps -axo rgid=) || fail 'cannot inspect running processes'
    while read -r _ gid; do
        [ -n "${gid:-}" ] || continue
        if printf '%s\n' "$processes" | /usr/bin/awk -v id="$gid" '$1 == id {found=1} END {exit !found}'; then
            fail 'Quit all processes using VPN routing before uninstalling.'
        fi
    done <<< "$table"
}
assert_no_group_processes

# Refuse to remove groups that could still be referenced by the global ruleset.
main_rules=$(/sbin/pfctl -s rules 2>/dev/null) || fail 'cannot inspect the system firewall'
if printf '%s\n' "$main_rules" | /usr/bin/awk '
    {
        for (field = 1; field < NF; field++) {
            if ($field != "group") continue
            next_field = field + 1
            if ($(next_field) == "=") next_field++
            group_id = $(next_field)
            if ((group_id ~ /^[0-9]+$/ && group_id + 0 >= 7100 && group_id + 0 < 7900) ||
                (length(group_id) == 16 && group_id ~ /^vpn_[0-9a-f]+$/)) {
                matched = 1
                exit
            }
        }
    }
    END { exit !matched }
' ; then
    fail 'System firewall rules still reference VPN groups; uninstall stopped.'
fi
"$engine/mat-disconnect.sh" "$account" || fail 'tunnel teardown failed; engine retained'
[ ! -e "$state" ] && [ ! -L "$state" ] || fail 'tunnel state remains; engine retained'
processes=$(/bin/ps -ww -axo uid=,command=) || fail 'cannot inspect tunnel processes'
if printf '%s\n' "$processes" | /usr/bin/awk -v cmd="$engine/bin/wireguard-go -f utun" '
    {user=$1; sub(/^[[:space:]]*[0-9]+[[:space:]]+/, ""); if (user == 0 && $0 == cmd) found=1}
    END {exit !found}'; then
    fail 'tunnel process remains; engine retained'
fi
assert_no_group_processes
"$engine/mat-policy.sh" "$account" || fail 'cannot clear the app firewall anchor; engine retained'
for kind in rules nat; do
    contents=$(/sbin/pfctl -a "$anchor" -s "$kind" 2>/dev/null) || fail 'cannot inspect the app firewall anchor'
    [ -z "$(printf '%s' "$contents" | /usr/bin/tr -d '[:space:]')" ] || fail 'app firewall anchor is not empty'
done

# Only release references recorded in secure files owned by the helper. An
# incomplete or unrecognised record is retained for a safe manual recovery.
if [ -e "$filter_state" ] || [ -L "$filter_state" ]; then
    [ -d "$filter_state" ] && [ ! -L "$filter_state" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$filter_state")" = '0:0:700' ] || fail 'unsafe firewall state'
    for file in "$filter_state/pf-token" "$filter_state/pf-token.pending" "$filter_state"/.pf-token.*; do
        [ -e "$file" ] || [ -L "$file" ] || continue
        [ -f "$file" ] && [ ! -L "$file" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$file")" = '0:0:600' ] || fail 'unsafe firewall reference'
        token=$(/bin/cat "$file") || fail 'cannot read firewall reference'
        case "$token" in ''|*[!0-9]*) fail 'invalid firewall reference; engine retained' ;; esac
        references=$(/sbin/pfctl -s References 2>/dev/null) || fail 'cannot inspect firewall references'
        if printf '%s\n' "$references" | /usr/bin/grep -Eq "(^|[[:space:]])$token([[:space:]]|$)"; then
            /sbin/pfctl -X "$token" >/dev/null 2>&1 || fail 'cannot release firewall reference'
            references=$(/sbin/pfctl -s References 2>/dev/null) || fail 'cannot verify firewall references'
            if printf '%s\n' "$references" | /usr/bin/grep -Eq "(^|[[:space:]])$token([[:space:]]|$)"; then fail 'firewall reference remains'; fi
        fi
        /bin/rm -f "$file"
    done
    groups_file="$filter_state/routed-groups"
    if [ -e "$groups_file" ] || [ -L "$groups_file" ]; then
        [ -f "$groups_file" ] && [ ! -L "$groups_file" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$groups_file")" = '0:0:600' ] && [ ! -s "$groups_file" ] || fail 'unexpected firewall group state'
        /bin/rm -f "$groups_file"
    fi
    /bin/rmdir "$filter_state" || fail 'unexpected firewall state remains; engine retained'
fi
assert_no_group_processes
groups=$(read_groups) || fail 'cannot inspect app groups'
while read -r name gid; do
    [ -n "${name:-}" ] || continue
    /usr/sbin/dseditgroup -o delete "$name" >/dev/null || fail 'cannot remove app group'
done <<< "$groups"
[ -z "$(read_groups)" ] || fail 'app groups remain; engine retained'
if [ -e "$sudoers" ] || [ -L "$sudoers" ]; then
    [ -f "$sudoers" ] && [ ! -L "$sudoers" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$sudoers")" = '0:0:440' ] || fail 'unsafe privilege rule'
    /bin/rm -f "$sudoers" || fail 'cannot remove privilege rule'
fi
/bin/rm -rf "$install_root" || fail 'cannot remove engine'
[ ! -e "$install_root" ] && [ ! -L "$install_root" ] || fail 'engine directory remains'
printf '%s\n' 'Engine removed. Saved profiles and app settings were kept.'
