#!/bin/bash
# Apply per-app routing and blocking in one private macOS PF anchor.
set -euo pipefail
export PATH=/usr/bin:/bin:/usr/sbin:/sbin LC_ALL=C
umask 077

fail() { printf 'ROUTE_ERROR: %s\n' "$1" >&2; exit "${2:-6}"; }
[ "$(id -u)" -eq 0 ] && [ "$#" -ge 1 ] || fail 'usage: mat-policy.sh <user> [--blocks-only] [--local-network] [groups...]'
account=$1
shift
case "$account" in ''|root|*[!A-Za-z0-9._-]*) fail 'invalid account' ;; esac
[ -z "${SUDO_USER:-}" ] || [ "$SUDO_USER" = root ] || [ "$SUDO_USER" = "$account" ] || fail 'account does not match caller'
/usr/bin/id "$account" >/dev/null 2>&1 || fail 'account does not exist'
engine=$(cd "$(dirname "$0")" && pwd -P)
# The installer places this root-owned helper beside the engine scripts.
. "$engine/mat-lock-guard.sh"
[ "$engine" = '/Library/Application Support/OurRoute/engine' ] || fail 'engine is not installed in its expected location'
[ -x "$engine/bin/policy-render" ] || fail 'firewall policy renderer is missing'
[ -x "$engine/bin/network-scope" ] || fail 'network scope helper is missing'
blocks=0
local_access=0
while [ "$#" -gt 0 ]; do
    case "$1" in
        --blocks-only) blocks=1; shift ;;
        --local-network) local_access=1; shift ;;
        --*) fail 'unknown routing option' ;;
        *) break ;;
    esac
done
groups=()
for group in "$@"; do
    [[ "$group" =~ ^vpn_[0-9a-f]{12}$ ]] || fail 'invalid app group'
    groups+=("$group")
done
num_groups=${#groups[@]}
root=/var/run/ourroute
state="$root/$account"
filter_state="$root/.pf-$account"
lock="$root/.lock-$account"
anchor='com.apple/ourroute'
held=0
lock_temp=''
policy=''
previous=''
token_work=''
references_before=''
references_after=''
enable_output=''
groups_temp=''
loaded=0
complete=0

private_dir() { [ -d "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:700' ]; }
private_file() { [ -f "$1" ] && [ ! -L "$1" ] && [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$1" 2>/dev/null)" = '0:0:600' ]; }
valid_pid() { [[ "$1" =~ ^[0-9]+$ ]] && [ "$1" -gt 1 ] 2>/dev/null; }
ipv4() {
    [[ "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || return 1
    local a b c d item
    IFS=. read -r a b c d <<< "$1"
    for item in "$a" "$b" "$c" "$d"; do [ "${#item}" -le 3 ] && [ "$item" -le 255 ] 2>/dev/null || return 1; done
}
ensure_dir() {
    if [ ! -e "$1" ] && [ ! -L "$1" ]; then
        /bin/mkdir -m 700 "$1" || fail 'cannot create runtime directory'
        /usr/sbin/chown root:wheel "$1"
        /bin/chmod 700 "$1"
    fi
    private_dir "$1" || fail 'unsafe runtime directory'
}
release_lock() {
    [ -z "$lock_temp" ] || /bin/rm -f "$lock_temp"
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
}
cleanup() {
    set +eu
    if [ "$loaded" -eq 1 ] && [ "$complete" -eq 0 ] && [ -n "$previous" ] && [ -f "$previous" ] && [ ! -L "$previous" ]; then
        if /sbin/pfctl -o none -n -a "$anchor" -f "$previous" >/dev/null 2>&1 && /sbin/pfctl -o none -q -a "$anchor" -f "$previous"; then
            printf '%s\n' 'ROUTE_WARNING: restored the previous firewall policy' >&2
        else
            printf '%s\n' 'ROUTE_CRITICAL: could not restore the previous firewall policy' >&2
        fi
    fi
    for file in "$policy" "$previous" "$references_before" "$references_after" "$enable_output" "$groups_temp"; do [ -z "$file" ] || /bin/rm -f "$file"; done
    # token_work is retained if publishing its value may be necessary for recovery.
    release_lock
}
trap cleanup EXIT
trap 'exit 129' HUP
trap 'exit 130' INT
trap 'exit 143' TERM
ensure_dir "$root"
ensure_dir "$filter_state"
lock_guard_enter "$lock" || fail 'BUSY: cannot acquire operation guard' 9
if ! /bin/mkdir -m 700 "$lock" 2>/dev/null; then
    # A crashed launcher may still be starting its child. Keep its policy in place.
    if [ -e "$lock/.launch-pending" ] || [ -L "$lock/.launch-pending" ]; then
        fail 'BUSY: an app launch is running or was interrupted; restart your Mac if this persists' 9
    fi
    private_dir "$lock" || fail 'unsafe operation lock'
    if private_file "$lock/pid"; then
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
private_dir "$lock" || fail 'cannot secure operation lock'
lock_temp=$(/usr/bin/mktemp "$lock/.pid.XXXXXX")
printf '%s\n' "$$" > "$lock_temp"
/bin/chmod 600 "$lock_temp"
/usr/sbin/chown root:wheel "$lock_temp"
/bin/mv -f "$lock_temp" "$lock/pid"
lock_temp=''
lock_guard_leave

# A numeric gid is the actual PF identity; reject collisions with any group.
gids=()
if [ "$num_groups" -gt 0 ]; then
    directory=$(/usr/bin/dscl . -list /Groups PrimaryGroupID) || fail 'cannot inspect app groups'
    for group in "${groups[@]}"; do
        gid=$(printf '%s\n' "$directory" | /usr/bin/awk -v name="$group" '$1 == name {print $2}')
        [[ "$gid" =~ ^[0-9]+$ ]] && [ "$gid" -ge 7100 ] && [ "$gid" -lt 7900 ] || fail 'invalid app group identity'
        matches=$(printf '%s\n' "$directory" | /usr/bin/awk -v id="$gid" '$2 == id {n++} END {print n+0}')
        [ "$matches" -eq 1 ] || fail 'app group identity is not unique'
        gids+=("$gid")
    done
fi

# Only a verified tunnel is eligible for routing. Unknown state yields a
# blocking policy rather than treating a foreign interface as our tunnel.
routed=0
owned=0
interface=none
client_ip=none
if [ "$num_groups" -gt 0 ] || [ -e "$filter_state/routed-groups" ]; then
    if result=$(SUDO_USER="$account" "$engine/mat-inspect.sh" 2>/dev/null); then
        case " $result " in
            *' tunnel=1 '*)
                interface=$(printf '%s\n' "$result" | /usr/bin/awk '{for(i=1;i<=NF;i++) if($i ~ /^interface=/) {sub(/^interface=/,"",$i); print $i}}')
                private_dir "$state" && private_file "$state/client-ip" || fail 'unsafe tunnel state'
                client_ip=$(/bin/cat "$state/client-ip")
                [[ "$interface" =~ ^utun[0-9]+$ ]] && ipv4 "$client_ip" || fail 'invalid tunnel state'
                owned=1
                if [ "$blocks" -eq 0 ] && [ "$num_groups" -gt 0 ]; then routed=1; fi ;;
        esac
    fi
fi
# Optional local access is limited to private directly connected IPv4 networks.
# A system proxy disables this exception to avoid proxying public traffic out.
routers=()
gateways=()
networks=()
local_pairs=()
if [ "$local_access" -eq 1 ]; then
    proxy=$(/usr/sbin/scutil --proxy 2>/dev/null </dev/null) || proxy=''
    case "$proxy" in '<dictionary> {'*) ;; *) local_access=0 ;; esac
    if printf '%s\n' "$proxy" | /usr/bin/grep -Eq '^[[:space:]]*(HTTPEnable|HTTPSEnable|SOCKSEnable|ProxyAutoConfigEnable|ProxyAutoDiscoveryEnable) : 1$'; then
        local_access=0
    fi
    if [ "$local_access" -eq 0 ]; then printf '%s\n' 'ROUTE_WARNING: local network access is unavailable while proxy settings are active or unknown' >&2; fi
fi
if [ "$local_access" -eq 1 ]; then
    interfaces=$(/sbin/ifconfig -a 2>/dev/null) || fail 'cannot inspect local interfaces'
    while read -r device ip mask; do
        case "$device" in ''|*[!a-z0-9]*) continue ;; esac
        ipv4 "$ip" || continue
        network=$("$engine/bin/network-scope" network "$ip" "$mask") || continue
        pair="$ip $network"
        duplicate=0
        if [ "${#local_pairs[@]}" -gt 0 ]; then for existing in "${local_pairs[@]}"; do [ "$existing" = "$pair" ] && duplicate=1; done; fi
        [ "$duplicate" -eq 0 ] || continue
        [ "${#local_pairs[@]}" -lt 16 ] || break
        local_pairs+=("$pair")
        duplicate=0
        if [ "${#networks[@]}" -gt 0 ]; then for existing in "${networks[@]}"; do [ "$existing" = "$network" ] && duplicate=1; done; fi
        [ "$duplicate" -ne 0 ] || networks+=("$network")
        dhcp=$(/usr/sbin/ipconfig getoption "$device" router 2>/dev/null </dev/null) || dhcp=''
        gateway=$(/sbin/route -n get -ifscope "$device" default 2>/dev/null </dev/null | /usr/bin/awk '$1=="gateway:" {print $2; exit}') || gateway=''
        for candidate in "$dhcp" "$gateway"; do
            ipv4 "$candidate" || continue
            "$engine/bin/network-scope" contains "$ip" "$mask" "$candidate" || continue
            pair="$ip $candidate"
            duplicate=0
            if [ "${#routers[@]}" -gt 0 ]; then for existing in "${routers[@]}"; do [ "$existing" = "$pair" ] && duplicate=1; done; fi
            [ "$duplicate" -ne 0 ] || routers+=("$pair")
            duplicate=0
            if [ "${#gateways[@]}" -gt 0 ]; then for existing in "${gateways[@]}"; do [ "$existing" = "$candidate" ] && duplicate=1; done; fi
            [ "$duplicate" -ne 0 ] || gateways+=("$candidate")
        done
    done < <(printf '%s\n' "$interfaces" | /usr/bin/awk '
        /^[^[:space:]]/ {split($1, x, ":"); device=x[1]}
        $1=="inet" && $3=="netmask" && device ~ /^(en|bridge)[0-9]+$/ {print device, $2, $4}')
fi

if [ "$num_groups" -gt 0 ]; then
    main_filter=$(/sbin/pfctl -s rules 2>/dev/null) || fail 'cannot inspect system firewall rules'
    printf '%s\n' "$main_filter" | /usr/bin/grep -E '^[[:space:]]*anchor "com\.apple/\*" all[[:space:]]*$' >/dev/null || fail 'system firewall anchor hook is unavailable'
    if [ "$routed" -eq 1 ]; then
        main_nat=$(/sbin/pfctl -s nat 2>/dev/null) || fail 'cannot inspect system firewall translations'
        printf '%s\n' "$main_nat" | /usr/bin/grep -E '^[[:space:]]*nat-anchor "com\.apple/\*" all[[:space:]]*$' >/dev/null || fail 'system firewall translation hook is unavailable'
    fi
fi
policy=$(/usr/bin/mktemp /var/run/ourroute-policy.XXXXXX) || fail 'cannot create firewall policy'
render_args=("$routed" "$interface" "$client_ip" "$local_access")
if [ "$num_groups" -gt 0 ]; then for group in "${groups[@]}"; do render_args+=(--group "$group"); done; fi
if [ "$local_access" -eq 1 ]; then
    if [ "${#routers[@]}" -gt 0 ]; then for pair in "${routers[@]}"; do read -r src dst <<< "$pair"; render_args+=(--router "$src" "$dst"); done; fi
    if [ "${#gateways[@]}" -gt 0 ]; then for item in "${gateways[@]}"; do render_args+=(--gateway "$item"); done; fi
    if [ "${#networks[@]}" -gt 0 ]; then for item in "${networks[@]}"; do render_args+=(--network "$item"); done; fi
    if [ "${#local_pairs[@]}" -gt 0 ]; then for pair in "${local_pairs[@]}"; do read -r src dst <<< "$pair"; render_args+=(--local "$src" "$dst"); done; fi
fi
"$engine/bin/policy-render" "${render_args[@]}" > "$policy" || fail 'cannot render firewall policy'
/bin/chmod 600 "$policy"
/usr/sbin/chown root:wheel "$policy"
/sbin/pfctl -o none -n -a "$anchor" -f "$policy" >/dev/null 2>&1 || fail 'firewall policy validation failed'

# Snapshot both rule classes so an incomplete transaction can be rolled back.
previous=$(/usr/bin/mktemp /var/run/ourroute-policy-before.XXXXXX) || fail 'cannot snapshot firewall policy'
/sbin/pfctl -a "$anchor" -s nat 2>/dev/null > "$previous" || fail 'cannot snapshot firewall translations'
/sbin/pfctl -a "$anchor" -s rules 2>/dev/null >> "$previous" || fail 'cannot snapshot firewall rules'
/bin/chmod 600 "$previous"
/usr/sbin/chown root:wheel "$previous"
/sbin/pfctl -o none -n -a "$anchor" -f "$previous" >/dev/null 2>&1 || fail 'previous firewall policy cannot be restored safely'

# macOS PF has shared enable references. Never disable PF globally or release
# a reference that is not recorded in our own root-protected state.
references=$(/sbin/pfctl -s References 2>/dev/null) || fail 'cannot inspect firewall references'
info=$(/sbin/pfctl -s info 2>/dev/null) || fail 'cannot inspect firewall status'
reference_is_active() {
    local wanted="$1"
    printf '%s\n' "$references" | /usr/bin/awk -v wanted="$wanted" '
        {pid=substr($0,1,8); token=substr($0,39,24); gsub(/^[[:space:]]+|[[:space:]]+$/, "", pid); gsub(/^[[:space:]]+|[[:space:]]+$/, "", token); if(pid ~ /^[0-9]+$/ && token == wanted) found=1}
        END {exit !found}'
}
firewall_enabled() { printf '%s\n' "$info" | /usr/bin/grep -Eq '^Status:[[:space:]]+Enabled'; }
read_reference() {
    local file="$1" max
    private_file "$file" || fail 'unsafe firewall reference file'
    max=$(/usr/bin/stat -f '%z' "$file") || fail 'cannot inspect firewall reference'
    [ "$max" -gt 0 ] && [ "$max" -le 128 ] || fail 'incomplete firewall reference; restart this Mac'
    /bin/cat "$file"
}
primary="$filter_state/pf-token"
pending="$filter_state/pf-token.pending"
primary_value=''
pending_value=''
extra=0
staged=''
staged_count=0
for candidate in "$filter_state"/.pf-token.*; do
    [ -e "$candidate" ] || [ -L "$candidate" ] || continue
    private_file "$candidate" || fail 'unsafe staged firewall reference'
    staged=$candidate
    staged_count=$((staged_count+1))
done
[ "$staged_count" -le 1 ] || fail 'ambiguous firewall reference state; restart this Mac'
if [ "$staged_count" -eq 1 ]; then
    [ ! -e "$pending" ] && [ ! -L "$pending" ] || fail 'ambiguous firewall reference state; restart this Mac'
    staged_value=$(read_reference "$staged")
    [[ "$staged_value" =~ ^[0-9]+$ ]] && reference_is_active "$staged_value" && firewall_enabled || fail 'unverifiable firewall reference; restart this Mac'
    /bin/mv -f "$staged" "$pending"
fi
if [ -e "$primary" ] || [ -L "$primary" ]; then
    primary_value=$(read_reference "$primary")
    [[ "$primary_value" =~ ^[0-9]+$ ]] || fail 'invalid firewall reference'
    if reference_is_active "$primary_value"; then
        firewall_enabled || fail 'firewall reference exists but PF is disabled'
    else
        /bin/rm -f "$primary"
        primary_value=''
    fi
fi
if [ -e "$pending" ] || [ -L "$pending" ]; then
    pending_value=$(read_reference "$pending")
    [[ "$pending_value" =~ ^[0-9]+$ ]] && reference_is_active "$pending_value" && firewall_enabled || fail 'unverifiable pending firewall reference; restart this Mac'
    if [ -z "$primary_value" ]; then
        /bin/mv -f "$pending" "$primary"
        primary_value=$pending_value
        pending_value=''
    elif [ "$primary_value" = "$pending_value" ]; then
        /bin/rm -f "$pending"
        pending_value=''
    else
        extra=1
    fi
fi

# Do not remove a rule while a process still carries that routing identity.
# The app normally relaunches it first; a detached child must not leak traffic.
previous_gids=$(/usr/bin/awk '{for(i=1;i+2<=NF;i++) if($i=="group" && $(i+1)=="=" && $(i+2) ~ /^[0-9]+$/) print $(i+2)}' "$previous" | /usr/bin/sort -u)
process_gids=$(/bin/ps -axo rgid=) || fail 'cannot inspect running process groups'
for prior_gid in $previous_gids; do
    retained=0
    if [ "$num_groups" -gt 0 ]; then for gid in "${gids[@]}"; do [ "$gid" = "$prior_gid" ] && retained=1; done; fi
    if [ "$retained" -eq 0 ] && printf '%s\n' "$process_gids" | /usr/bin/awk -v id="$prior_gid" '$1 == id {found=1} END {exit !found}'; then
        fail 'A process still uses a group being removed; quit or relaunch it before changing routing.'
    fi
done

# Load protection before enabling PF. Until completion, the EXIT trap rolls
# the anchor back to its previous snapshot if a later step fails.
loaded=1
/sbin/pfctl -o none -q -a "$anchor" -f "$policy" || fail 'cannot load app firewall policy'
if [ "$num_groups" -gt 0 ] && [ -z "$primary_value" ]; then
    references_before=$(/usr/bin/mktemp /var/run/ourroute-ref-before.XXXXXX)
    references_after=$(/usr/bin/mktemp /var/run/ourroute-ref-after.XXXXXX)
    enable_output=$(/usr/bin/mktemp /var/run/ourroute-enable.XXXXXX)
    printf '%s\n' "$references" > "$references_before"
    # An empty durable pending record prevents unsafe retry if enabling PF is
    # interrupted before the kernel returns a usable reference.
    token_work=$(/usr/bin/mktemp "$filter_state/.pf-token.XXXXXX")
    /bin/chmod 600 "$token_work"
    /usr/sbin/chown root:wheel "$token_work"
    /bin/mv -f "$token_work" "$pending"
    token_work=''
    /sbin/pfctl -E > "$enable_output" 2>&1 &
    enable_pid=$!
    if ! wait "$enable_pid"; then fail 'firewall enable failed; pending reference retained for recovery'; fi
    value=$(/usr/bin/awk '/Token[[:space:]]*:/ {print $NF; exit}' "$enable_output")
    # Persist a reported token before attempting any further inspection.
    publish_pending() {
        local token="$1"
        [[ "$token" =~ ^[0-9]+$ ]] || return 1
        token_work=$(/usr/bin/mktemp "$filter_state/.pf-token.XXXXXX") || return 1
        /bin/chmod 600 "$token_work" && /usr/sbin/chown root:wheel "$token_work" || return 1
        printf '%s\n' "$token" > "$token_work" || return 1
        /bin/mv -f "$token_work" "$pending" || return 1
        token_work=''
    }
    if [[ "$value" =~ ^[0-9]+$ ]]; then publish_pending "$value" || fail 'cannot record firewall reference; restart this Mac'; fi
    /sbin/pfctl -s References > "$references_after" 2>/dev/null || fail 'cannot inspect firewall reference; restart this Mac'
    if ! [[ "$value" =~ ^[0-9]+$ ]]; then
        value=$(/usr/bin/awk -v pid="$enable_pid" '
            {p=substr($0,1,8); name=substr($0,10,28); t=substr($0,39,24); gsub(/^[[:space:]]+|[[:space:]]+$/, "",p); gsub(/^[[:space:]]+|[[:space:]]+$/, "",name); gsub(/^[[:space:]]+|[[:space:]]+$/, "",t); if(p==pid && name=="pfctl" && t ~ /^[0-9]+$/) print t}
        ' "$references_after")
        count=$(printf '%s\n' "$value" | /usr/bin/awk 'NF {n++} END {print n+0}')
        if [ "$count" -ne 1 ]; then
            value=$(/usr/bin/awk '
                NR==FNR {p=substr($0,1,8); t=substr($0,39,24); gsub(/^[[:space:]]+|[[:space:]]+$/, "",p); gsub(/^[[:space:]]+|[[:space:]]+$/, "",t); if(p ~ /^[0-9]+$/ && t ~ /^[0-9]+$/) old[t]=1; next}
                {p=substr($0,1,8); t=substr($0,39,24); gsub(/^[[:space:]]+|[[:space:]]+$/, "",p); gsub(/^[[:space:]]+|[[:space:]]+$/, "",t); if(p ~ /^[0-9]+$/ && t ~ /^[0-9]+$/ && !old[t]) print t}
            ' "$references_before" "$references_after")
            count=$(printf '%s\n' "$value" | /usr/bin/awk 'NF {n++} END {print n+0}')
        fi
        [ "$count" -eq 1 ] && [[ "$value" =~ ^[0-9]+$ ]] || fail 'firewall reference is ambiguous; restart this Mac'
        publish_pending "$value" || fail 'cannot record firewall reference; restart this Mac'
    fi
    references=$(/bin/cat "$references_after")
    info=$(/sbin/pfctl -s info 2>/dev/null) || fail 'cannot verify firewall status; restart this Mac'
    reference_is_active "$value" && firewall_enabled || fail 'firewall reference could not be verified; restart this Mac'
    /bin/mv -f "$pending" "$primary" || fail 'cannot publish firewall reference; restart this Mac'
    primary_value=$value
fi

# Confirm the installed anchor contains a blocking rule for every requested
# numeric identity before announcing success.
if [ "$num_groups" -gt 0 ]; then
    installed_rules=$(/sbin/pfctl -a "$anchor" -s rules 2>/dev/null) || fail 'cannot verify app firewall rules'
    protected=$(printf '%s\n' "$installed_rules" | /usr/bin/awk -f "$engine/protected-groups.awk") || fail 'cannot verify app firewall rules'
    for gid in "${gids[@]}"; do
        printf '%s\n' "$protected" | /usr/bin/grep -Fx "$gid" >/dev/null || fail 'blocking firewall rule was not retained'
    done
fi

previous_groups="$filter_state/routed-groups"
removed=0
if [ -e "$previous_groups" ] || [ -L "$previous_groups" ]; then
    private_file "$previous_groups" || fail 'unsafe routing group state'
    size=$(/usr/bin/stat -f '%z' "$previous_groups") || fail 'cannot inspect routing group state'
    [ "$size" -le 32768 ] || fail 'invalid routing group state'
    while IFS= read -r old_group || [ -n "$old_group" ]; do
        [ -n "$old_group" ] || continue
        [[ "$old_group" =~ ^vpn_[0-9a-f]{12}$ ]] || fail 'invalid routing group state'
        present=0
        if [ "$num_groups" -gt 0 ]; then for group in "${groups[@]}"; do [ "$group" = "$old_group" ] && present=1; done; fi
        [ "$present" -eq 1 ] || removed=1
    done < "$previous_groups"
fi
if [ "$owned" -eq 1 ] && { { [ "$blocks" -eq 1 ] && [ "$num_groups" -gt 0 ]; } || [ "$removed" -eq 1 ]; }; then
    /sbin/pfctl -i "$interface" -F states >/dev/null 2>&1 || fail 'cannot close previous routed connections'
fi

# A previously allowed local connection can outlive its rule via PF state.
# Remove only matching source/destination state when that allowance disappears.
allowed=''
if [ "$num_groups" -gt 0 ] && [ "$local_access" -eq 1 ]; then
    allowed='|169.254.0.0/16 169.254.0.0/16||any 224.0.0.0/24|'
    if [ "${#local_pairs[@]}" -gt 0 ]; then
        for pair in "${local_pairs[@]}"; do read -r src dst <<< "$pair"; allowed="$allowed|$src ${dst%/32}|"; done
    fi
    if [ "${#routers[@]}" -gt 0 ]; then for pair in "${routers[@]}"; do allowed="$allowed|$pair|"; done; fi
fi
while read -r src dst; do
    [ -n "$src" ] || continue
    case "$allowed" in *"|$src $dst|"*) continue ;; esac
    case "$src" in
        any) case "$dst" in 169.254.0.0/16|224.0.0.0/24) src=0.0.0.0/0 ;; *) continue ;; esac ;;
        169.254.0.0/16) ;;
        *) ipv4 "$src" || continue ;;
    esac
    case "$dst" in
        */1[6-9]|*/2[0-9]|*/3[0-2]) ipv4 "${dst%/*}" || continue ;;
        */*) continue ;;
        *) ipv4 "$dst" || continue ;;
    esac
    /sbin/pfctl -k "$src" -k "$dst" >/dev/null 2>&1 || printf '%s\n' 'ROUTE_WARNING: previous local connections may take time to close' >&2
done < <(/usr/bin/awk '
    $1=="pass" && $2=="out" && $0 !~ /route-to/ {
        src=""; dst=""; for(i=1;i<NF;i++) {if($i=="from") src=$(i+1); if($i=="to") dst=$(i+1)}
        if(src!="" && dst!="") print src,dst
    }' "$previous" | /usr/bin/sort -u)
if [ "$num_groups" -gt 0 ] && [ "$local_access" -eq 1 ] && [ "${#routers[@]}" -gt 0 ]; then
    previously_blocked=$(/usr/bin/awk '$1=="block" && $0 !~ / port / {for(i=1;i<NF;i++) if($i=="to" && $(i+1)!="any") print "|" $(i+1) "|"}' "$previous")
    for pair in "${routers[@]}"; do
        read -r src dst <<< "$pair"
        case "$previously_blocked" in *"|$dst|"*) continue ;; esac
        /sbin/pfctl -k "$src" -k "$dst" >/dev/null 2>&1 || printf '%s\n' 'ROUTE_WARNING: previous router connections may take time to close' >&2
    done
fi

groups_temp=$(/usr/bin/mktemp "$filter_state/.routed-groups.XXXXXX") || fail 'cannot record app routing groups'
/bin/chmod 600 "$groups_temp"
/usr/sbin/chown root:wheel "$groups_temp"
if [ "$num_groups" -gt 0 ]; then for group in "${groups[@]}"; do printf '%s\n' "$group" >> "$groups_temp"; done; fi
if [ "$num_groups" -gt 0 ] && [ "$extra" -eq 1 ]; then
    references=$(/sbin/pfctl -s References 2>/dev/null) || fail 'cannot verify firewall references'
    info=$(/sbin/pfctl -s info 2>/dev/null) || fail 'cannot verify firewall status'
    reference_is_active "$primary_value" && firewall_enabled || fail 'primary firewall reference is not active'
    if reference_is_active "$pending_value"; then
        /sbin/pfctl -X "$pending_value" >/dev/null 2>&1 || fail 'cannot release extra firewall reference'
        references=$(/sbin/pfctl -s References 2>/dev/null) || fail 'cannot verify firewall references'
        reference_is_active "$pending_value" && fail 'extra firewall reference remains'
    fi
    /bin/rm -f "$pending"
fi
/bin/mv -f "$groups_temp" "$previous_groups" || fail 'cannot publish app routing groups'
groups_temp=''
complete=1
mode=full
[ "$blocks" -eq 0 ] || mode=blocks-only
if [ "$num_groups" -eq 0 ]; then
    printf 'ROUTES none tunnel=%s mode=%s local=0\n' "$owned" "$mode"
else
    printf 'ROUTES'
    for group in "${groups[@]}"; do printf ' %s' "$group"; done
    printf ' tunnel=%s mode=%s local=%s\n' "$owned" "$mode" "$local_access"
fi
