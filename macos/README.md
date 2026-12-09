# OurRoute for macOS

OurRoute for macOS routes supported Mac application processes through a
WireGuard VPN while other Mac traffic keeps its normal route. It is useful
when you want a desktop app or game launcher to use a VPN without changing the
Mac's default route. OurRoute supplies the controls and routing engine; you
supply a working WireGuard profile and VPN server.

Use the dashboard to set up the engine, manage profiles, find installed apps,
inspect running processes, and review diagnostics. Use the menu-bar popover
for quick connection control and frequently used app routes. You can connect
the tunnel before choosing apps. After changing an app's route, launch or
relaunch it through OurRoute so macOS starts a new process with the selected
network identity.

## Requirements

- macOS 13 or newer and a WireGuard `.conf` profile.
- Go and Xcode Command Line Tools to build the engine from source.

## Languages and UI text

The macOS UI uses SwiftUI localization keys and ships its base English catalog
from `Localizations/en.lproj/Localizable.strings`. The app bundle declares
English as its development language and macOS selects a matching localized
`.lproj` catalog according to the user's preferred languages. Additional
locales can be added as `Localizations/<locale>.lproj/Localizable.strings`;
keep format placeholders such as `%1$@` intact and verify translated text in
both the dashboard and menu-bar popover. The shipped app currently has English
copy only; localization support does not mean other translations are already
available. Application names, profile names, endpoint values, process details,
and raw helper diagnostics are user or system data and remain as provided.

After changing SwiftUI copy, refresh the base string table from `macos/` with
Xcode's extractor, then review the generated entries before committing. Run
`./scripts/test-localization-catalog.sh` from `macos/` to compare the extracted
SwiftUI keys and values with the checked-in English catalog:

```sh
mkdir -p /tmp/ourroute-strings
xcrun extractLocStrings -SwiftUI -u -o /tmp/ourroute-strings \
  $(find Sources/OurRoute -name '*.swift' -print)
iconv -f UTF-16 -t UTF-8 /tmp/ourroute-strings/Localizable.strings \
  > Localizations/en.lproj/Localizable.strings
```

The extractor may print “Argument is not a literal string” for runtime-valued
`Text` views. User-provided names are not catalog text; runtime messages should
be localized when they are created, and SwiftUI date/number styles use the
system locale. Review any other extractor output before committing a refreshed
catalog.

SwiftUI date and number styles use the system locale. Product names, imported
profile names, package/app names, and technical protocol fields should not be
translated.

## Build

From the repository root:

```sh
cd macos
./scripts/ourroute-build-engine.sh
./scripts/ourroute-build-app.sh
open "$HOME/Applications/OurRoute.app"
```

Pass an output path to the app build script to choose another destination. The engine builds for the current Mac architecture; build separately for Apple silicon and Intel. Pinned WireGuard source archives are included in `scripts/engine/third-party`.

## First use

1. Open OurRoute and select **Set Up Engine**. macOS requests an administrator password to install the routing helper.
2. Import a WireGuard profile under **VPN profiles** and connect the VPN.
3. Enable routing for an app, then use **Launch** or **Relaunch** to start it with the selected route.

The switch saves a routing choice; an already running app must be relaunched to apply it. The engine applies firewall rules to configured VPN-group processes when the tunnel is unavailable. This is scoped app-group protection, not a system-wide kill switch; if OurRoute says protection is unknown or unverified, do not assume the affected process is blocked.

## Dashboard and menu bar

The dashboard is split into five work areas:

- **Overview** shows tunnel and profile status, protection warnings, and shortcuts to common actions.
- **Applications** lists supported installed apps, with pinned apps first,
  followed by most frequently launched apps, then the most recently used apps.
  Use the pin control to keep a favorite at the top. Search the list, refresh it
  after installing an app, select its VPN route, and launch or relaunch it.
- **Processes** shows running processes and process IDs to help identify which copy of an app is open. Selecting an app does not migrate a process that is already running.
- **VPN profiles** imports `.conf` files, selects the active profile, and manages saved profile names and entries.
- **Diagnostics** reports the observed tunnel and firewall protection state. If protection cannot be confirmed, the app displays that uncertainty instead of treating it as verified.

The menu-bar popover is for quick checks and frequently used app routes. It ranks pinned apps first, then launch counts, recent use, and running state. It supports search and provides a shortcut back to the dashboard. Launch counts and recent use are collected while OurRoute is running; pin an app to keep it at the top regardless. Use the dashboard for profile setup, app/process discovery, and detailed diagnostics.

### What each area is for

| Area | Use it to |
| --- | --- |
| **Overview** | See tunnel status, engine setup, protection warnings, and common actions. |
| **Applications** | Find an installed app, set the route for its next launch, refresh the list, and launch or relaunch it. |
| **Processes** | Identify running app copies and background processes that can keep using their previous route. |
| **VPN profiles** | Import and select a WireGuard `.conf` profile. Profile import does not install the privileged helper. |
| **Diagnostics** | Inspect tunnel and firewall state. Unknown or failed checks are not proof of protection. |
| **Menu bar** | Connect or disconnect and quickly search, rank, and route commonly used apps without opening the dashboard. |

**Applications** and **Processes** answer different questions: Applications
sets the desired route for a future launch; Processes helps explain why an
already-open app has not moved into that route. macOS does not move a live
process when its selection changes.

## App routing and connection behavior

OurRoute separates tunnel connection from app selection. You can connect the selected WireGuard profile first, then add apps to the VPN group. For an app to use a newly selected route, launch it through OurRoute or quit and relaunch it after changing the route. The engine associates routing identity with the process at launch.

When a selected app is still running, the dashboard identifies when it needs a relaunch. When the VPN is disconnected, configured VPN-group processes are expected to remain blocked by the engine firewall until their route is restored or their group selection is removed. A warning appears if a process lacks a verified firewall rule, or if the app cannot inspect the rule. Resolve those warnings before assuming that app traffic is protected.

### Applying a route change

1. Select the intended profile and connect it, or connect first and choose apps afterward.
2. Turn on routing for the app in **Applications** or the menu-bar list.
3. If OurRoute reports that the app is still running, quit every copy, including background copies, then use **Launch** or **Relaunch** from OurRoute.
4. Confirm the process is shown as using the VPN route. If it remains outside the tunnel, inspect **Processes** for another running copy and review **Diagnostics** before testing traffic.

The selected-app switch records the desired route; it cannot change the network identity of an existing macOS process. A browser may also use helper processes, and Safari/WebKit networking is not independently routable. For a reliable check, fully quit and relaunch the target, then use an app-level IP check while the tunnel is connected.

### Read the connection and protection status

Treat tunnel status, app routing, and firewall verification as separate
checks:

| What you see | What it tells you |
| --- | --- |
| **Connected** | The engine reports an active tunnel. Check Diagnostics for recent peer-handshake evidence before assuming the VPN server is responding. |
| **App is in VPN** | OurRoute sees the app process assigned to its VPN group. If the app was already open when you changed its route, quit and relaunch it before testing. |
| **Protection needs attention** | At least one routed process does not have a verified firewall rule, or the helper could not verify its rule. Resolve the warning before relying on blocking behavior. |
| **Not connected** | The VPN tunnel is not active. The engine is intended to restrict routed app processes with its firewall policy; check the protection status to see whether the rule was verified. |

OurRoute does not replace the Mac's default route. A successful check in one
app also does not prove that every helper process or system service uses the
tunnel. Test the exact app you need, including its sign-in or update helper if
those components matter to your use.

Profile import and engine setup are separate steps. The profile provides tunnel parameters and peer credentials; the engine installation provides the privileged routing/firewall helper and bundled WireGuard components. Updating or setting up the helper requires administrator authorization, and setup refuses unsafe operations while affected processes are active. The helper contract and exact command interface are documented in [ENGINE_CONTRACT.md](ENGINE_CONTRACT.md).

## Routing details

- Search and refresh installed apps, or inspect running processes by app and PID.
- Safari and other WebKit apps are shown but cannot be routed because their network traffic uses system processes.
- Profiles support one peer and an IPv4 tunnel address. IPv6-only tunnels and multiple peers are unsupported. Profile DNS settings are not applied; macOS keeps its existing DNS configuration. The profile MTU is used when provided, otherwise 1420.
- Imported profiles are stored with owner-only permissions. A changed profile takes effect on the next connection.
- App ranking uses local pins, launch counts, recent-use, and running information
  to sort both the Applications page and menu-bar quick-routing list. Launch
  counts and recent-use events are observed only while OurRoute is running. Pin
  an app to keep it at the top. This history stays on the Mac.
- The bundled engine and app are built for the architecture of the Mac doing the build. Separate Apple silicon and Intel builds are needed if distributing to both architectures.

## Troubleshooting

- **Engine setup fails:** close apps that are currently assigned to the VPN group, retry **Set Up Engine**, and review the detailed error in the dashboard. Do not manually delete system helper files while a tunnel or routed app is active.
- **An app still uses the old route:** quit all running copies of that app, refresh the app/process list, then start it with **Launch** or **Relaunch** from OurRoute.
- **An app is missing:** refresh the Applications list. System-managed or WebKit-based network processes may appear but still be unavailable for independent routing.
- **Protection needs attention:** inspect the warning and Diagnostics view. A reported failure to verify firewall protection means the app cannot confirm the rule; do not treat it as proof that protection is active.
- **VPN connects but traffic does not work:** verify that the profile has a supported peer, tunnel address, endpoint, and allowed routes. Current macOS support is limited to one peer and IPv4 tunnel addressing, and profile DNS values are not applied.
- **The public IP does not change in an app:** verify that the app is in the VPN group and was started after the route was selected. Check for a second process or app helper, and remember that WebKit/Safari traffic cannot be independently routed by this app.
- **A profile works elsewhere but is rejected here:** compare it with the supported profile format above. The current parser does not support multiple peers or IPv6 tunnel addressing, and DNS entries do not change macOS system DNS.

## Tests and documentation

Run `./scripts/ourroute-test.sh` from `macos/` for the Swift, localization,
Python and engine checks. These checks do not connect a VPN or modify the
firewall. `swift test` runs the Swift tests separately. If the selected command
line tools cannot load SwiftUI macros, use
`DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer swift test`.

The documented test script passed locally on 6 December 2026 on an Apple
silicon Mac. It built the bundled WireGuard tools and `wireguard-go`, passed the
Go package checks and all 37 Python tests, then passed all 5 Swift tests. It
also verified that the Xcode-extracted SwiftUI English strings match the
checked-in catalog, with the three runtime-valued text expressions reviewed
separately. This validates the current source, command-building, and catalog
checks; it does not install the privileged helper, change firewall rules,
establish a live tunnel, or verify app routing on another macOS version or
Intel hardware. Use the [engine test plan](ENGINE_TEST_PLAN.md) for those
system-level checks.

See [engine contract](ENGINE_CONTRACT.md), [test plan](ENGINE_TEST_PLAN.md), [provenance](ENGINE_PROVENANCE.md), and [third-party notices](THIRD_PARTY_NOTICES.md) for implementation and licensing details.
