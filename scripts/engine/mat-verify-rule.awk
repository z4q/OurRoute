# Validate the narrowly scoped privilege rule written by an earlier installation.
NR == 1 {
    prefix = "Cmnd_Alias OURROUTE = "
    path = "/Library/Application\\ Support/OurRoute/engine/"
    if (index($0, prefix) != 1) exit 1
    count = split(substr($0, length(prefix) + 1), commands, ", ")
    if (count != 7) exit 1
    for (i = 1; i <= count; i++) {
        if (index(commands[i], path) != 1) exit 1
        names[i] = substr(commands[i], length(path) + 1)
    }
    if (names[1] !~ /^[a-z]+\.sh \*$/ || names[2] !~ /^[a-z]+\.sh$/ ||
        names[3] != names[2] " *" || names[4] !~ /^[a-z]+\.sh \*$/ ||
        names[5] !~ /^[a-z]+\.sh \*$/ || names[6] !~ /^[a-z]+\.sh \*$/ ||
        names[7] !~ /^[a-z]+\.sh ""$/) exit 1
    next
}
NR == 2 { if ($0 != account " ALL=(root) NOPASSWD: OURROUTE") exit 1; next }
{ exit 1 }
END { if (NR != 2) exit 1 }
