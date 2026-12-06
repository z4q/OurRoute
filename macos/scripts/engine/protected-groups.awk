# Print only numeric groups covered by an unrestricted outbound quick block.
# Input is the canonical rule listing returned by pfctl -s rules.
$1 == "block" {
    direction = quick = interface = all_addresses = restricted = 0
    gid = ""
    for (i = 2; i <= NF; i++) {
        if ($i == "out") direction = 1
        if ($i == "quick") quick = 1
        if ($i == "on" && ($(i + 1) == "!lo0" || ($(i + 1) == "!" && $(i + 2) == "lo0"))) interface = 1
        if ($i == "all") all_addresses = 1
        if ($i == "from" && $(i + 1) == "any" && $(i + 2) == "to" && $(i + 3) == "any") all_addresses = 1
        if ($i == "inet" || $i == "inet6" || $i == "proto" || $i == "port" || $i == "user" || $i == "tagged" || $i == "tos" || $i == "flags") restricted = 1
        if ($i == "group" && $(i + 1) == "=" && $(i + 2) ~ /^[0-9]+$/) gid = $(i + 2)
    }
    if (direction && quick && interface && all_addresses && !restricted && gid != "") print gid
}
