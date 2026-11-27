# OurRoute

**OurRoute** is a native macOS app for sending selected apps through a WireGuard VPN. The app bundles its own routing engine.

## Requirements

- macOS 13 or newer
- An imported WireGuard `.conf` profile
- Go and Xcode Command Line Tools when building the engine from source

## Build

Build the bundled helpers from the pinned source archives, then build the app:

```sh
./scripts/ourroute-build-engine.sh
./scripts/ourroute-build-app.sh
open "$HOME/Applications/OurRoute.app"
```

Pass an output path to `ourroute-build-app.sh` to build somewhere else. The source archives are included under `scripts/engine/third-party`. The build verifies their content hashes and applies the WireGuard source patch required by providers that validate tunnel source addresses.

The engine is built for the current Mac architecture; build separately on Apple silicon and Intel Macs when distributing to both.

## Tests

Run the app and engine unit checks with:

```sh
./scripts/ourroute-test.sh
```

This builds the engine and runs the Swift, Python, and Go tests. The tests do not connect a VPN or change the firewall. To run only the Swift app tests, use `swift test`; if your selected developer tools cannot load SwiftUI macros, select Xcode with `DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer swift test`. To run the Python checks separately after building the engine, use `python3 -m unittest discover -s tests`.


## First use

1. Open OurRoute and choose **Set Up Engine**. macOS asks for an administrator password to install the root-owned routing helper and its narrowly scoped sudo rule.
2. Import a WireGuard `.conf` file in the **VPN config** tab.
3. Choose **Connect VPN**.
4. Turn on an app’s VPN switch, or use **Launch**/**Relaunch** beside it to start it with its selected route.

The switch saves the app’s routing choice. Launch/Relaunch explicitly opens the app using that choice. When an app is running through the VPN, disconnect first reopens it normally before bringing down the tunnel. A kill switch keeps any remaining VPN-group processes offline if teardown cannot move them.

## App routing

- Search and refresh installed apps; inspect running processes by app and PID.
- Safari and other WebKit apps remain visible but disabled for routing because macOS sends their network traffic through system processes.
- Existing profile and per-app selection data is preserved across upgrades. Imported configs are stored with owner-only file permissions.
- Imported configs become active on the next connection.
- Profiles must contain one WireGuard peer and an IPv4 tunnel address. IPv6-only tunnels and multiple peers are not supported. Profile DNS settings are not applied; macOS continues to use its existing DNS configuration. The tunnel uses the profile’s MTU when specified, or 1420 by default.

## Engine

The bundled helper manages the tunnel, PF firewall, app groups, and app launching directly. It does not change the Mac’s default route. WireGuard tools and `wireguard-go` retain their own licenses; see [third-party notices](THIRD_PARTY_NOTICES.md).

## Licensing

OurRoute’s original code is licensed under the MIT License in [LICENSE](LICENSE). The adapted routing engine and bundled WireGuard components retain their respective licenses and notices.
