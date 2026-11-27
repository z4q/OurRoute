# Third-party notices

## Bundled routing engine

The routing engine includes adapted code licensed under MIT. The original copyright and license notice is included in [scripts/engine/licenses/prior-engine-MIT.txt](scripts/engine/licenses/prior-engine-MIT.txt).

## WireGuard tools (`wg`)

Version 1.0.20260223. Copyright (C) 2015–2026 Jason A. Donenfeld. Licensed under GPL-2.0-only. The full license is included at [`scripts/engine/licenses/wireguard-tools-GPLv2.txt`](scripts/engine/licenses/wireguard-tools-GPLv2.txt). The complete source archive is included at [`scripts/engine/third-party/wireguard-tools-1.0.20260223.tar.xz`](scripts/engine/third-party/wireguard-tools-1.0.20260223.tar.xz); the build checks its content hash before compiling it.

## wireguard-go

Version 0.0.20250522. Copyright (C) 2017–2025 WireGuard LLC. Licensed under MIT; the license is included at [`scripts/engine/licenses/wireguard-go-MIT.txt`](scripts/engine/licenses/wireguard-go-MIT.txt). The complete upstream source archive is included at [`scripts/engine/third-party/wireguard-go-0.0.20250522.tar.xz`](scripts/engine/third-party/wireguard-go-0.0.20250522.tar.xz). The build verifies the source and adds the OurRoute overlay before compiling it.

## Go runtime and modules

The bundled `wireguard-go` binary includes Go runtime code and the `golang.org/x/crypto` v0.37.0, `golang.org/x/net` v0.39.0, and `golang.org/x/sys` v0.32.0 modules. Copyright © 2009 The Go Authors. Their BSD 3-Clause license and additional patent grant are included in [`scripts/engine/licenses/go-BSD-3-Clause.txt`](scripts/engine/licenses/go-BSD-3-Clause.txt) and [`scripts/engine/licenses/go-PATENTS.txt`](scripts/engine/licenses/go-PATENTS.txt).

WireGuard is a registered trademark of Jason A. Donenfeld. OurRoute is not affiliated with or endorsed by the WireGuard project or VPN providers.
