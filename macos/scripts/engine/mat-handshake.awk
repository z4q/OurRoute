# Extract the latest timestamp from WireGuard's peer handshake listing.
BEGIN { maximum = "0"; found = 0; bad = 0 }
NF == 0 { next }
NF != 2 || $2 !~ /^[0-9]+$/ { bad = 1; next }
{ found = 1; if (($2 + 0) > (maximum + 0)) maximum = $2 }
END {
    if (bad || !found) exit 1
    print maximum
}
