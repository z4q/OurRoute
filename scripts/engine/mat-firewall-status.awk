# Extract the packet filter state from pfctl's status output.
$1 == "Status:" && $2 == "Enabled" { state = "enabled" }
$1 == "Status:" && $2 == "Disabled" { state = "disabled" }
END {
    if (state == "") print "unknown"
    else print state
}
