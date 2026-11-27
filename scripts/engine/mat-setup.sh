#!/bin/bash
# Install a root-owned helper for one local account.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf '%s\n' "$1" >&2; exit "${2:-1}"; }
[ "$(id -u)" -eq 0 ] || fail 'administrator privileges required'
[ "$#" -le 1 ] || fail 'usage: mat-setup.sh <user>'
account=${1:-${SUDO_USER:-}}
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
source_dir=$(cd "$(dirname "$0")" && pwd -P)
. "$source_dir/mat-lock-guard.sh"
install_root='/Library/Application Support/OurRoute'
engine="$install_root/engine"
sudoers=/etc/sudoers.d/ourroute
runtime=/var/run/ourroute
version=$(/bin/cat "$source_dir/VERSION") || fail 'missing engine version'
[[ "$version" =~ ^(0|[1-9][0-9]{0,8})$ ]] || fail 'invalid engine version'
generation=$(/bin/cat "$source_dir/GENERATION") || fail 'missing engine generation'
[[ "$generation" =~ ^[1-9][0-9]{0,8}$ ]] || fail 'invalid engine generation'

private_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]; }
public_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:755' ]; }
private_file() { [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]; }
valid_pid() { [[ "$1" =~ ^[0-9]+$ ]] && [ "$1" -gt 1 ] 2>/dev/null; }
if [ ! -e "$runtime" ] && [ ! -L "$runtime" ]; then
    /bin/mkdir -m 700 "$runtime" || fail 'cannot create runtime directory'
    /usr/sbin/chown root:wheel "$runtime"
    /bin/chmod 700 "$runtime"
fi
private_dir "$runtime" || fail 'unsafe runtime directory'
global_lock="$runtime/.install-lock"
user_lock="$runtime/.lock-$account"
locks=()
stage=''
backup=''
sudoers_temp=''
committed=0
published=0

unlock_all() {
    local lock
    lock_guard_leave
    for lock in "${locks[@]}"; do
        lock_guard_enter "$lock" || { lock_guard_leave; continue; }
        if private_dir "$lock" && private_file "$lock/pid" && [ "$(/bin/cat "$lock/pid" 2>/dev/null)" = "$$" ]; then
            /bin/rm -f "$lock/pid"
            /bin/rmdir "$lock" 2>/dev/null || true
        elif private_dir "$lock" && [ ! -e "$lock/pid" ] && [ ! -L "$lock/pid" ]; then
            /bin/rm -f "$lock"/.pid.*
            /bin/rmdir "$lock" 2>/dev/null || true
        fi
        lock_guard_leave
    done
}
cleanup() {
    set +eu
    if [ "$committed" -eq 0 ] && [ "$published" -eq 1 ] && public_dir "$engine"; then
        /bin/rm -rf "$engine"
    fi
    if [ "$committed" -eq 0 ] && [ -n "$backup" ] && [ -d "$backup" ] && [ ! -L "$backup" ]; then
        if [ ! -e "$engine" ] && [ ! -L "$engine" ]; then /bin/mv "$backup" "$engine"; fi
    fi
    case "$stage" in "$install_root"/.engine-stage.*) [ ! -L "$stage" ] && /bin/rm -rf "$stage" ;; esac
    case "$sudoers_temp" in /etc/sudoers.d/.ourroute.*) [ ! -L "$sudoers_temp" ] && /bin/rm -f "$sudoers_temp" ;; esac
    unlock_all
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM

acquire() {
    local lock="$1" owner stamp now temporary
    lock_guard_enter "$lock" || fail 'BUSY: cannot acquire operation guard' 9
    if ! /bin/mkdir -m 700 "$lock" 2>/dev/null; then
        # A crashed launcher may still be starting its child. Keep its policy in place.
        if [ -e "$lock/.launch-pending" ] || [ -L "$lock/.launch-pending" ]; then
            fail 'BUSY: an app launch is running or was interrupted; restart your Mac if this persists' 9
        fi
        private_dir "$lock" || fail 'unsafe installation lock'
        if private_file "$lock/pid"; then
            owner=$(/bin/cat "$lock/pid") || fail 'cannot read installation lock'
            valid_pid "$owner" || fail 'invalid installation lock'
            /bin/kill -0 "$owner" 2>/dev/null && fail 'BUSY: another operation is running' 9
        elif [ -e "$lock/pid" ] || [ -L "$lock/pid" ]; then
            fail 'unsafe installation lock state'
        else
            stamp=$(/usr/bin/stat -f '%m' "$lock") || fail 'cannot inspect installation lock'
            now=$(/bin/date +%s) || fail 'cannot inspect installation lock'
            [ "$((now - stamp))" -ge 30 ] || fail 'BUSY: another operation is starting' 9
        fi
        /bin/rm -f "$lock/pid" "$lock"/.pid.*
        /bin/rmdir "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use' 9
        /bin/mkdir -m 700 "$lock" 2>/dev/null || fail 'BUSY: operation lock is in use' 9
    fi
    locks+=("$lock")
    /usr/sbin/chown root:wheel "$lock"
    /bin/chmod 700 "$lock"
    private_dir "$lock" || fail 'cannot secure installation lock'
    temporary=$(/usr/bin/mktemp "$lock/.pid.XXXXXX") || fail 'cannot create installation lock'
    printf '%s\n' "$$" > "$temporary"
    /bin/chmod 600 "$temporary"
    /usr/sbin/chown root:wheel "$temporary"
    /bin/mv -f "$temporary" "$lock/pid"
    lock_guard_leave
}
acquire "$global_lock"
acquire "$user_lock"

if [ ! -e "$install_root" ] && [ ! -L "$install_root" ]; then
    /bin/mkdir -m 755 "$install_root" || fail 'cannot create engine directory'
    /usr/sbin/chown root:wheel "$install_root"
    /bin/chmod 755 "$install_root"
fi
public_dir "$install_root" || fail 'unsafe engine directory'
if [ -e "$engine" ] || [ -L "$engine" ]; then
    public_dir "$engine" || fail 'unsafe installed engine'
    owner="$engine/OWNER"
    [ -f "$owner" ] && [ ! -L "$owner" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$owner")" = '0:0:644' ] &&
        [ "$(/bin/cat "$owner")" = "$account" ] || fail 'installed engine owner could not be verified'
    old_version="$engine/VERSION"
    [ -f "$old_version" ] && [ ! -L "$old_version" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$old_version")" = '0:0:644' ] || fail 'installed engine version could not be verified'
    installed=$(/bin/cat "$old_version")
    [[ "$installed" =~ ^(0|[1-9][0-9]{0,8})$ ]] || fail 'installed engine version is invalid'
    old_generation="$engine/GENERATION"
    installed_generation=1
    if [ -e "$old_generation" ] || [ -L "$old_generation" ]; then
        [ -f "$old_generation" ] && [ ! -L "$old_generation" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$old_generation")" = '0:0:644' ] || fail 'installed engine generation could not be verified'
        installed_generation=$(/bin/cat "$old_generation")
        [[ "$installed_generation" =~ ^[1-9][0-9]{0,8}$ ]] || fail 'installed engine generation is invalid'
    fi
    [ "$installed_generation" -lt "$generation" ] || { [ "$installed_generation" -eq "$generation" ] && [ "$installed" -le "$version" ]; } || fail 'installed engine is newer'
fi
# A helper swap must not race a tunnel or any process tagged with an app group.
[ ! -e "$runtime/$account" ] && [ ! -L "$runtime/$account" ] || fail 'Disconnect the tunnel before setting up the engine.'
groups=$(/usr/bin/dscl . -list /Groups PrimaryGroupID | /usr/bin/awk '$1 ~ /^vpn_[0-9a-f]{12}$/ {print $2}') || fail 'cannot inspect app groups'
processes=$(/bin/ps -axo rgid=) || fail 'cannot inspect running processes'
for gid in $groups; do
    [[ "$gid" =~ ^[0-9]+$ ]] || fail 'invalid app group'
    if printf '%s\n' "$processes" | /usr/bin/awk -v id="$gid" '$1 == id {found=1} END {exit !found}'; then
        fail 'Quit all apps using VPN routing before setting up the engine.'
    fi
done
running=$(/bin/ps -ww -axo uid=,command=) || fail 'cannot inspect tunnel processes'
if printf '%s\n' "$running" | /usr/bin/awk -v cmd="$engine/bin/wireguard-go -f utun" '
    {uid=$1; sub(/^[[:space:]]*[0-9]+[[:space:]]+/, ""); if (uid == 0 && $0 == cmd) found=1}
    END {exit !found}'; then fail 'Disconnect the tunnel before setting up the engine.'; fi

# Prepare and validate the exact narrowly scoped sudo rule before publication.
sudoers_temp=$(/usr/bin/mktemp /etc/sudoers.d/.ourroute.XXXXXX)
cat > "$sudoers_temp" <<RULE
Cmnd_Alias OURROUTE = /Library/Application\\ Support/OurRoute/engine/mat-connect.sh *, /Library/Application\\ Support/OurRoute/engine/mat-disconnect.sh, /Library/Application\\ Support/OurRoute/engine/mat-disconnect.sh *, /Library/Application\\ Support/OurRoute/engine/mat-launch.sh *, /Library/Application\\ Support/OurRoute/engine/mat-policy.sh *, /Library/Application\\ Support/OurRoute/engine/mat-identity.sh *, /Library/Application\\ Support/OurRoute/engine/mat-inspect.sh ""
$account ALL=(root) NOPASSWD: OURROUTE
RULE
/usr/sbin/visudo -cf "$sudoers_temp" >/dev/null || fail 'invalid privilege rule'
if [ -e "$sudoers" ] || [ -L "$sudoers" ]; then
    [ -f "$sudoers" ] && [ ! -L "$sudoers" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$sudoers")" = '0:0:440' ] || fail 'unsafe existing privilege rule'
    if ! /usr/bin/cmp -s "$sudoers" "$sudoers_temp"; then
        # Only migrate a verified single-owner earlier installation's scoped rule.
        [ -n "${installed:-}" ] && [ "$installed" -le 57 ] &&
            /usr/bin/awk -v account="$account" -f "$source_dir/mat-verify-rule.awk" "$sudoers" ||
            fail 'existing privilege rule belongs to another installation'
    fi
fi
/usr/sbin/chown root:wheel "$sudoers_temp"
/bin/chmod 440 "$sudoers_temp"

stage=$(/usr/bin/mktemp -d "$install_root/.engine-stage.XXXXXX")
/bin/mkdir -m 755 "$stage/bin" "$stage/licenses" "$stage/third-party" "$stage/wireguard-overlay"
for script in mat-connect.sh mat-disconnect.sh mat-launch.sh mat-policy.sh mat-identity.sh mat-inspect.sh mat-remove.sh mat-lock-guard.sh; do
    /usr/bin/install -m 755 "$source_dir/$script" "$stage/$script"
done
for executable in wg wireguard-go mat-provider-parser profile-parse policy-render process-check network-scope; do
    /usr/bin/install -m 755 "$source_dir/bin/$executable" "$stage/bin/$executable"
done
/usr/bin/install -m 755 "$source_dir/mat-app-launcher" "$stage/mat-app-launcher"
/usr/bin/install -m 644 "$source_dir/LICENSE" "$source_dir/THIRD-PARTY-NOTICES.txt" "$stage/"
/usr/bin/install -m 644 "$source_dir/protected-groups.awk" "$source_dir/mat-handshake.awk" "$source_dir/mat-firewall-status.awk" "$stage/"
/usr/bin/install -m 644 "$source_dir/source-verify.py" "$stage/"
/usr/bin/install -m 644 "$source_dir/licenses/prior-engine-MIT.txt" "$source_dir/licenses/wireguard-tools-GPLv2.txt" "$source_dir/licenses/wireguard-go-MIT.txt" "$source_dir/licenses/go-BSD-3-Clause.txt" "$source_dir/licenses/go-PATENTS.txt" "$stage/licenses/"
/usr/bin/install -m 644 "$source_dir/third-party/wireguard-go-0.0.20250522.tar.xz" "$source_dir/third-party/wireguard-tools-1.0.20260223.tar.xz" "$stage/third-party/"
/usr/bin/install -m 644 "$source_dir/wireguard-overlay/main-hook.patch" "$source_dir/wireguard-overlay/packet_translation.go" "$source_dir/wireguard-overlay/packet_translation_test.go" "$source_dir/wireguard-overlay/network_wake_darwin.go" "$source_dir/wireguard-overlay/network_wake_darwin_test.go" "$stage/wireguard-overlay/"
/usr/bin/install -m 755 "$source_dir/mat-build-wg.sh" "$source_dir/mat-build-wireguard.sh" "$stage/"
printf '%s\n' "$account" > "$stage/OWNER"
/usr/bin/install -m 644 "$source_dir/VERSION" "$source_dir/GENERATION" "$stage/"
/usr/sbin/chown -R root:wheel "$stage"
/bin/chmod 755 "$stage" "$stage/bin" "$stage/licenses" "$stage/third-party" "$stage/wireguard-overlay"
/bin/chmod 644 "$stage/OWNER"
if [ -e "$engine" ]; then
    backup=$(/usr/bin/mktemp -d "$install_root/.engine-backup.XXXXXX")
    /bin/rmdir "$backup"
    /bin/mv "$engine" "$backup"
fi
/bin/mv "$stage" "$engine"
stage=''
published=1
/bin/mv -f "$sudoers_temp" "$sudoers"
sudoers_temp=''
committed=1
if [ -n "$backup" ]; then
    case "$backup" in "$install_root"/.engine-backup.*) [ ! -L "$backup" ] && /bin/rm -rf "$backup" ;; esac
fi
printf '%s\n' INSTALLED
