# Serialize creation, stale recovery, and release of operation lock directories.
# This file is sourced by privileged engine commands after validating /var/run.
lock_guard_path=''

lock_guard_enter() {
    local candidate="${1}.guard" attempt=0
    [ -z "$lock_guard_path" ] || { [ "$lock_guard_path" = "$candidate" ]; return; }
    until /usr/bin/shlock -p "$$" -f "$candidate" 2>/dev/null; do
        attempt=$((attempt + 1))
        [ "$attempt" -lt 50 ] || return 1
        /bin/sleep 0.1
    done
    lock_guard_path=$candidate
    [ -f "$candidate" ] && [ ! -L "$candidate" ] &&
        [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$candidate" 2>/dev/null)" = '0:0:600' ] &&
        [ "$(/bin/cat "$candidate" 2>/dev/null)" = "$$" ]
}

lock_guard_leave() {
    local candidate="$lock_guard_path"
    [ -n "$candidate" ] || return 0
    if [ -f "$candidate" ] && [ ! -L "$candidate" ] &&
       [ "$(/usr/bin/stat -f '%u:%g:%Lp' "$candidate" 2>/dev/null)" = '0:0:600' ] &&
       [ "$(/bin/cat "$candidate" 2>/dev/null)" = "$$" ]; then
        /bin/rm -f "$candidate"
    fi
    lock_guard_path=''
}
