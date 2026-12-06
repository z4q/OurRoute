# OurRoute privileged engine

This directory contains the privileged routing helper bundled with OurRoute.
`SOURCE-MANIFEST.sha256` records the pinned source snapshot.

The engine:

- requests a free `utunN` interface and validates its process and socket state;
- changes only its dedicated PF anchor during normal use;
- routes selected app groups without changing the Mac’s default route;
- applies the app’s local network policy while keeping other destinations in the tunnel;
- tears down only a tunnel verified through its root-owned state.

The engine includes adapted code and retains its license. WireGuard tools and
wireguard-go are third-party components. See `THIRD-PARTY-NOTICES.txt` for
copyright and license details.
