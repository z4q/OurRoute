# OurRoute

**Your route, by Ourtech.** OurRoute lets you choose which apps use a WireGuard VPN. This repository contains two native applications: a SwiftUI app for macOS and a Kotlin/Jetpack Compose app for Android.

OurRoute is a routing client, not a VPN provider. It does not supply VPN servers, accounts, or WireGuard credentials. Import a WireGuard configuration from a provider or server you trust. Routing, permissions, and service behavior are controlled by each operating system, so the two apps have different capabilities and limitations.

## Choose your platform

| Platform | Project | Quick start | Detailed guide |
| --- | --- | --- | --- |
| macOS 13+ | [`macos/`](macos/) | Build the engine and app, then install the helper from the app | [macOS setup and routing details](macos/README.md) |
| Android 8+ (API 26+) | [`android/`](android/) | Build with the Gradle wrapper and import a WireGuard profile | [Android setup, features and validation](android/README.md) |

## How the apps route traffic

The main difference is what the operating system lets OurRoute select. On
macOS, the selection applies to a **process when it starts**. On Android, it
applies to an **app package when the VPN is established**. This changes the
setup steps and what you should check after changing a route.

### OurRoute for macOS: route desktop processes

Use the Mac app when you want supported desktop apps to use a WireGuard tunnel
while the rest of the Mac keeps its normal route. Set up the privileged helper
once (macOS asks for administrator authorization), import a `.conf` profile,
then connect. You can choose apps before or after connecting. The Applications
view controls each app's next launch; Processes helps find copies that are
still running. Quit and relaunch an app from OurRoute after changing its route
so macOS starts a new process with that choice. The menu-bar popover is for
quick status and common app actions; use the dashboard for profiles, process
checks, helper setup, and detailed warnings. This does not independently route
Safari or other WebKit traffic, and it is not a whole-Mac kill switch.

### OurRoute for Android: route Android packages

Use the Android app when you want a phone, tablet, or handheld to route Android
apps through a WireGuard tunnel. Import a profile from a file, QR code, QR
image, or pasted text; choose packages; then connect using **Include selected**,
**Exclude selected**, or **All apps**. Include-selected is the default and
requires at least one package. Broader modes require confirmation. Android
keeps the VPN service separate from the screen, and its Quick Settings tile can
control the saved supported setup. A recent WireGuard handshake is used to
confirm that the peer responded; merely seeing a VPN interface is not enough.
If the service is stopped or revoked, recovery is best effort and selected
apps may return to their regular network. The Gaming screen can open a selected
Android package after connection, but GameNative is routed as one package and
individual Windows games inside it cannot be selected.

See the [macOS guide](macos/README.md) and [Android guide](android/README.md)
for screen-by-screen instructions, build steps, profile limits, and test
evidence. The two versions have separate settings and profile storage; there
is no synchronization between them.

## Which app should I use?

- **Use OurRoute for macOS** when you want supported Mac applications to use a
  WireGuard tunnel while the rest of the Mac keeps its usual route. The Mac
  version is useful when you need to manage app launches and inspect running
  processes from a desktop dashboard or the menu bar. It needs an administrator
  password once to install or update its routing helper.
- **Use OurRoute for Android** when you want to route Android packages on a
  phone, tablet, or handheld. It supports saved routing presets, app include
  and exclude modes, Quick Settings access, and a compact gaming screen. The
  Android system asks you to authorize OurRoute as its active VPN app.
- **Use both only as separate installations.** Profiles, selected apps,
  presets, and preferences do not sync between Mac and Android. Import your
  WireGuard profile into each device separately and keep the original
  configuration somewhere safe.

OurRoute is for applying your own WireGuard configuration to app traffic. It
does not create an account, provide a VPN server, or choose a server location.
You need a working profile from a VPN provider or a WireGuard server you
administer. See the platform guides for supported profile formats and setup
limits.

## What each app can do

These are two separate native applications. They share the OurRoute name and
WireGuard profile format, but do not share source architecture, routing engine,
profile storage, or identical platform behavior. Neither app provides VPN
servers or WireGuard credentials.

### macOS app

OurRoute for Mac is for routing supported Mac applications while other Mac
traffic keeps its normal route. Its SwiftUI dashboard includes:

- **Overview** for connection status, engine setup, protection notices, and
  common actions.
- **Applications** to search installed apps, refresh the list, set their route,
  and launch or relaunch them. Pin frequently used apps to keep them at the top;
  other apps rank by launch count, recent use, and running state. Counts are
  observed while OurRoute is running.
- **Processes** to find a running copy by process and diagnose why a route change
  has not taken effect yet.
- **VPN profiles** to import and manage WireGuard `.conf` profiles and select
  the profile used for the tunnel. A profile can be selected before connecting;
  profile management is separate from installing the privileged engine.
- **Diagnostics** to inspect tunnel state, handshake information, and whether
  the helper can verify firewall protection.

The [macOS guide](macos/README.md#read-the-connection-and-protection-status)
explains how to interpret tunnel state, the app's process route, and firewall
verification separately.

The menu-bar popover offers connection controls, search, and a ranked app list
that ranks pinned apps first, followed by launch counts and recent use. Launch
counts are observed while OurRoute is running. You can connect the
tunnel before selecting any apps. macOS binds an app's routing identity when
its process starts, so a route change requires quitting and launching that app
again through OurRoute. Installing or updating the privileged helper requires
administrator authorization. Protection is scoped to configured app processes;
it is not a whole-Mac kill switch. Safari and other WebKit traffic cannot be
independently routed, and profile DNS settings are not applied. The parser also
has peer and address-family limits documented in the [Mac guide](macos/README.md#routing-details).

### Android app

OurRoute for Android is for routing Android packages through Android's native
`VpnService`. Its Compose app includes:

- **Home** to connect a profile or preset, inspect the connection state, and
  access recovery controls.
- **Apps** to search and refresh launcher-visible packages, mark favorites, and
  choose **Include selected**, **Exclude selected**, or **All apps** routing.
  Favorites help keep commonly routed packages near the top of the list.
- **Profiles** to import WireGuard configuration from a file, camera QR scan,
  QR image, or pasted text, then review and store it securely.
- **Routing presets** to save a profile, app selection, routing mode, and
  optional app to open after a verified connection. Presets can be created,
  edited, duplicated, renamed, deleted, and activated. Launch targets must be
  inside the preset's effective VPN route.
- **Gaming** for a compact connect-and-launch dashboard with handshake age,
  session duration, and real WireGuard transfer counters.
- **Settings** for recovery preferences, appearance, app lock, legal and privacy
  documents, network diagnostics, and sanitized report export.

Android appearance options include system, light, dark, and AMOLED themes.
Settings also groups VPN recovery controls, optional biometric app lock, local
data reset, legal documents, and open-source notices. Legal acceptance and
app-list access are separate local consent steps. Profiles and presets are
encrypted with an Android Keystore-backed key; package selections and ordinary
preferences stay in app-private storage. Clearing app data or reinstalling can
make the encrypted profiles unavailable because the installation's Keystore
key is removed.

The [Android guide](android/README.md#understand-the-connection-states) explains
the connection states and what each app-routing mode includes.

Android may ask for VPN authorization before the first connection. Before app
inventory is read, OurRoute also shows its local app-list access notice; Terms
and app-list permission are separate choices. Profile and preset data are
encrypted with an Android Keystore-backed key, while app selections remain in
app-private storage. Android's Quick Settings tile is a shortcut for the saved
profile and include-selected app list. Changing package rules re-establishes
the VPN, and older app connections may need to be closed and reopened. Broader
routing modes require explicit confirmation; an empty include list never
silently becomes all-app routing.

Recovery is best effort. If Android terminates or revokes the VPN service,
selected apps may return to their normal network; OurRoute does not guarantee a
kill switch or complete leak prevention. The Gaming screen can open an app
after a recent WireGuard handshake, but cannot force-stop it. GameNative is
routed as one Android package, not as individual Windows games. Handheld and
secondary-display behavior is device-dependent; see the [Android guide](android/README.md)
and [test record](android/TEST_RESULTS.md) for what has actually been tested.

| Capability | macOS | Android |
| --- | --- | --- |
| VPN implementation | OurRoute privileged helper and bundled WireGuard components | Android `VpnService` and WireGuard Android tunnel library |
| Routing unit | Supported app process, assigned when it starts | Android package, applied when the VPN is established |
| Choose apps | App and running-process views; launch/relaunch to apply changes | Launcher-visible package list with include, exclude, or all-app modes |
| Organize frequent apps | Pin apps; running, pinned, and recent apps rank higher in the menu-bar list | Favorite apps and profiles to keep them easier to find |
| Import profile | WireGuard `.conf` file | `.conf` file, camera QR, QR image, or pasted configuration |
| Quick access | Menu-bar popover | Android Quick Settings tile |
| Save routing choices | No reusable routing presets; select the profile and app routes separately | Presets save a profile, app list, routing mode, and optional launch target |
| Appearance and privacy | macOS appearance follows system settings; local profile files use restrictive permissions | System/light/dark/AMOLED themes, optional biometric lock, encrypted profiles and presets |
| Connection proof | Tunnel/handshake and observable firewall state | Recent WireGuard handshake and tunnel counters |
| Interface language | English base catalog in `macos/Localizations`; additional `.lproj` catalogs can be added | English UI in Android string resources; translation files can be added per locale |
| Main limitation | Safari/WebKit cannot be routed independently; current parser omits profile DNS | VPN service termination can permit normal-network fallback; no guaranteed kill switch |

The Android app also adapts its Compose screens to portrait, landscape, and
compact windows. AYN Thor secondary-display placement and physical controller
navigation remain device-level checks; see the Android test record before
assuming those behaviors work on a particular handheld. The macOS dashboard
and menu-bar popover share local configuration, while the Android Quick
Settings tile is a shortcut for the saved supported VPN setup. Neither quick
control replaces the platform's main settings and permission flows.

### Feature-by-feature guide

| Feature | OurRoute for macOS | OurRoute for Android |
| --- | --- | --- |
| **Install and authorize** | Build the app and engine, then choose **Set Up Engine**. macOS asks for administrator authorization to install its routing helper. | Install the APK, accept the current Terms and app-list notice, then approve Android's VPN permission when connecting. No administrator access or Android Studio is needed to build. |
| **Select apps** | The Applications page lists supported Mac apps; Processes helps identify open copies and background processes. An app is assigned to its route when launched. | The Apps page lists launcher-visible Android packages. Include-selected is the default; exclude-selected and all-app modes are available with explicit confirmation. |
| **Apply a route change** | Quit every running copy, then use **Launch** or **Relaunch** in OurRoute. macOS keeps the existing process's network group until that process exits. | Re-establish the VPN after changing packages or routing mode. Close and reopen an app if it keeps older network connections. |
| **Choose a profile** | Import a WireGuard `.conf` file and select the profile for the tunnel. Profile import is separate from helper installation. | Import from a `.conf` file, camera QR scan, QR image, or pasted configuration. Review and name the profile before saving it to encrypted local storage. |
| **Save a group of choices** | There are no reusable routing presets; app routing choices and the active profile are managed separately. | A routing preset saves a profile, routing mode, app list, and optional launch target together. It can be activated from Home. |
| **Launch after connecting** | Launch or relaunch an app from the dashboard or menu-bar list after choosing its route. | Gaming and presets can open an eligible Android app after a recent WireGuard handshake. Android resumes/opens the app but OurRoute cannot force-stop it. |
| **Quick controls** | The menu-bar popover provides VPN controls, search, ranked apps, and a link to the dashboard. | The Quick Settings tile reports connection/handshake state and toggles the saved profile with the supported include-selected list. Broader modes and incomplete setup are handled in the main app. |
| **Check connection** | Overview and Diagnostics show tunnel/handshake observations and whether the helper can verify app firewall rules. | Home, Gaming, and Network diagnostics show handshake state, session duration, tunnel-wide transfer counters, and configured routes/DNS. Setup-to-handshake is not RTT; OurRoute does not measure jitter or packet loss. Diagnostics also shows whether Android assigns OurRoute itself to the VPN network; this does not verify another app's traffic. |
| **Keep using the app UI** | The menu-bar app can control the tunnel without keeping the dashboard open. The helper and engine operate separately from the window. | The foreground VPN service is separate from the activity, so navigating away does not intentionally stop the VPN. Android can still terminate or revoke the service; recovery is best effort. An active tunnel with a stale handshake is re-established at most twice per no-handshake episode when automatic recovery is enabled. |
| **Store data** | Profiles and engine configuration are local to the Mac and stored with restrictive file permissions. | Profiles and presets use an Android Keystore-backed encrypted vault. App selections and preferences are local app data; reinstalling or clearing data can make encrypted profiles unrecoverable. |

The two versions are designed for the same basic task but expose different
controls because macOS routes processes and Android routes package IDs. For a
Mac app that must be restarted to change its route, use the macOS workflow. For
profiles with QR/paste import, reusable app groups, or handheld layouts, use
the Android app. Each installation has its own profiles and settings; there is
no profile synchronization between platforms.

## Platform-specific behavior to plan for

### macOS app: process and helper model

The Mac dashboard and menu-bar popover are two entry points to the same local
configuration. Use the dashboard when installing the helper, importing a
profile, refreshing the installed-app list, inspecting active processes, or
reading a protection warning. The menu-bar popover is intended for quick
connect/disconnect and common app routes. App ranking and recent-use ordering
are local conveniences; they do not change which processes the engine routes.

The helper needs administrator authorization because it installs and controls
the routing engine. Once an app is assigned to the VPN group, macOS applies
that identity when a new process starts. If the app is already open, switching
its route only saves the intended choice; quit every copy and start it again
from OurRoute. Some app helpers can remain open after the main window closes,
so check **Processes** if the app still appears outside the tunnel. The helper
is not a system-wide VPN switch: unrelated Mac traffic keeps its normal route.

The current Mac profile parser supports one WireGuard peer and an IPv4 tunnel
address. It does not apply the profile's DNS values, and Safari/WebKit traffic
cannot be isolated as an ordinary app process. Build outputs target the
architecture of the Mac used for the build; distributing to both Apple silicon
and Intel requires separate compatible builds. See the
[macOS requirements and limitations](macos/README.md#routing-details) before
using a profile that depends on unsupported fields.

### Android app: package and system VPN model

Android applies app rules through its system VPN service. **Include selected**
is useful when only a few apps should use the tunnel; **Exclude selected** and
**All apps** intentionally route a wider set and require confirmation. Android
may restrict which system packages can be included, and the app list focuses on
packages exposed as launchable apps. GameNative is selected as one package, so
OurRoute cannot route a particular Windows game inside it.

The Android app keeps the service separate from its visible screens and offers
a Quick Settings tile for the saved supported setup. Android can still stop or
revoke the service, which may let selected apps fall back to their usual
network. Recovery attempts are bounded and best effort; OurRoute does not
promise a kill switch. Android's **Block connections without VPN** option is
controlled by the operating system and can block apps that were not selected,
so review its effect before enabling it with split routing.

Profiles can be imported from a file, camera QR scan, QR image, or pasted
configuration. Profile and preset secrets are encrypted with Android Keystore,
while selected package IDs and preferences are local app data. Reinstalling or
clearing app data can make encrypted profiles unavailable; keep the original
configuration in a secure place. The Gaming screen can open an Android app
after a recent WireGuard handshake, but cannot force-stop that app or guarantee
that its existing network connections were recreated. Handheld, controller,
and secondary-display behavior depends on the device; consult the
[Android validation record](android/TEST_RESULTS.md) for tested hardware and
known gaps.

## What “route an app” means

The platform decides the unit OurRoute can route. On macOS, the engine applies a network identity and firewall policy to a process when it starts. That is why switching an app on does not move an already-running copy: use **Relaunch** from OurRoute, and check that duplicate/background copies have exited. The app selection is a saved rule; it does not prove the process has restarted under that rule.

On Android, `VpnService` applies routing rules to Android package IDs when the tunnel is established. The app normally does not need to be relaunched just because its package was selected, but the VPN must be re-established after changing the selected packages or routing mode. A running app can keep connections opened before the change, so close/reopen it if you need a clean connection test. GameNative is one Android package; OurRoute cannot choose individual Windows games hosted inside it.

In both apps, a connected interface alone is not proof that the remote peer is responding. Android waits for a recent WireGuard handshake; macOS diagnostics report what the engine can verify about the tunnel and process firewall rules. Read a warning as a request to inspect status, not as a guarantee that traffic is either blocked or protected.

## What to expect while using each app

### macOS: route on process launch

The Mac workflow has two separate setup steps: install the privileged helper,
then import and connect a WireGuard profile. The helper is used for routing
and firewall operations that need elevated access; the dashboard and menu-bar
controls remain the everyday interface. You can connect the tunnel first and
choose apps later. After changing an app's route, quit every running copy and
launch it from OurRoute so macOS starts a new process with the selected
network identity. This works at the supported application-process level, not
for every system service: Safari/WebKit traffic cannot be isolated in this
way. Review a protection warning in the dashboard before assuming the helper
has verified a firewall rule.

### Android: route packages through the system VPN

Android uses one system VPN service for the active OurRoute tunnel. Choose a
WireGuard profile, select packages, and use **Include selected** for a narrow
route. **Exclude selected** and **All apps** send a broader set of traffic
through the VPN and require confirmation. Rules are applied when the tunnel is
established; changing them re-establishes the VPN, and an app with existing
connections may need to be closed and reopened. The service can continue when
you leave the screen, but Android can stop or revoke it. Network recovery is
best effort and makes at most four attempts per recovery job, with delays of
0, 1, 2, and 4 seconds. This is not a guaranteed kill switch. Quick Settings
is a shortcut for the saved profile and supported app selection; use the main
app to review setup, permissions, and broader routing choices.

For Android handhelds, the Gaming screen combines connection status with a
launch target. OurRoute opens that Android package only after observing a
recent WireGuard handshake; it cannot force-stop the target or select a
Windows game running inside GameNative. Display placement, controller input,
and compact secondary-screen behavior depend on the device and should be
checked against the [Android test record](android/TEST_RESULTS.md).

## How the platform apps are put together

### OurRoute for macOS

The Mac app has three cooperating parts. The SwiftUI dashboard and menu-bar
popover are the controls you use. A separately installed privileged helper
performs operations that need administrator access, such as creating the
tunnel and applying the app-scoped firewall policy. Bundled WireGuard
components provide the tunnel implementation. The helper does not replace the
Mac's default route: OurRoute associates selected application processes with
the tunnel while other Mac traffic keeps its ordinary route.

The dashboard is organized around the tasks you perform:

- **Overview** is the place to check whether the engine is installed, whether
  the tunnel is connected, and whether the helper can verify protection for
  VPN-group processes.
- **Applications** is the installed-app view. Search or refresh it, set an
  app's desired route, and launch or relaunch the app so macOS starts it with
  that route.
- **Processes** is the runtime view. It helps find multiple copies or
  background processes that can keep an app on its old route.
- **VPN profiles** manages local WireGuard configuration files and the profile
  used for the next connection. Profile import does not install the helper.
- **Diagnostics** shows what the engine can observe about the tunnel,
  handshake, and firewall rules. An unknown result means the state could not
  be verified; it should not be read as a successful protection check.

The menu-bar popover is for quick connect/disconnect and frequently used app
routes. Its ordering uses local pinning, running/recent app state, and launch
counts to surface likely choices. Use the full dashboard when you need to
inspect processes, change profiles, or understand a warning. macOS's process
model is the key constraint: changing an app's switch does not move an already
running process into a different network group. Relaunch it from OurRoute and
check for helper processes that may still be open. The supported profile
format and unsupported cases are listed in [macos/README.md](macos/README.md).

### OurRoute for Android

The Android app is a native Compose interface over Android's `VpnService` and
the WireGuard tunnel library. Android owns the VPN interface and package
allow/deny rules; OurRoute supplies the selected profile and asks the system
service to establish or re-establish the tunnel. The foreground service is
separate from the screen, so closing or moving the dashboard does not
intentionally disconnect it. Android can still stop or revoke a VPN service.

The screens support different stages of setup and use:

- **Home** shows the selected profile, routing summary, current connection
  state, and recovery actions. A tunnel is considered responsive only after a
  recent WireGuard handshake, not merely because Android created an interface.
- **Apps** maps installed, launcher-visible packages to VPN rules. Include
  selected keeps the route narrow; exclude selected and all apps send more
  traffic through the VPN and show an explicit warning before applying.
- **Profiles** imports configuration from a file, QR scan, QR image, or pasted
  text. The same parser and validation are used for each method; saved profile
  credentials are encrypted locally with a key held by Android Keystore.
- **Routing presets** save a profile and its app/mode choices together, with
  an optional app to open after the tunnel responds. A preset is a convenience
  for applying those choices, not a guarantee that an app's own network
  connections are fresh.
- **Gaming** puts connect, status, and launch controls into a compact layout
  for handheld use. It can open an Android app after handshake verification;
  it cannot force-stop an app or choose an individual Windows game inside
  GameNative.
- **Settings and Quick Settings** provide diagnostics, appearance and
  accessibility options, legal/privacy documents, and a tile for the saved
  profile and supported routing selection. Some broader routing choices still
  need confirmation in the main app.

Android routes at package granularity. If a selected app opened sockets before
a rule change, reconnecting the tunnel may not reset those sockets; close and
reopen the app when checking a routing change. App-list access and Terms
acceptance are separate local gates. Profiles and presets are encrypted, but
app selections and ordinary preferences are held in app-private storage. A
reinstall or data reset can remove the local encryption key, so keep an
original copy of each VPN configuration. Read [android/README.md](android/README.md)
for device-specific behavior, build instructions, and the current validation
record.

### Shared concepts, separate implementations

Both apps use standard WireGuard configuration input, let you choose which
traffic to send through a tunnel, and distinguish setup from evidence that a
peer is responding. They do not share connection state or synchronize
profiles, selected apps, presets, or preferences. macOS routes supported
processes and relies on its bundled helper; Android routes package IDs through
the Android VPN service. This difference affects how rule changes take effect,
what permissions are required, and what protection can be verified. A profile
must be imported and managed separately on each device.

## Common questions

### Does OurRoute provide the VPN or a server?

No. OurRoute uses the WireGuard profile you import. Your VPN provider or
WireGuard server supplies the endpoint and credentials; OurRoute does not
create an account, sell server access, or choose a location for you. Keep a
separate, secure copy of the original profile because the apps do not sync or
recover it from another device.

### What does selecting an app actually change?

On **macOS**, it sets the route for a new process. If the app is already open,
quit every copy and launch it again from OurRoute so macOS starts it with the
new network identity. On **Android**, it changes the package rules used when
the VPN is established; OurRoute reconnects after routing changes, but an app
may keep old network connections until you close and reopen it. The two
platforms therefore have different steps for applying the same choice.

### Does connecting route the whole device?

The macOS app is designed to route supported selected processes while the
rest of the Mac uses its ordinary route. Safari and other WebKit traffic
cannot be routed independently. Android's default **Include selected apps**
mode routes only selected packages. **Exclude selected apps** and **All apps**
are broader modes and can send unrelated app traffic through the VPN; review
the mode shown in the app before connecting.

### Does “connected” prove that an app is using the VPN?

No. An operating system can create a VPN interface before the remote WireGuard
peer has responded, and tunnel-wide byte counters do not prove the path used
by one app. OurRoute checks handshake or engine evidence, but a routing test
for a specific app should also be made from that app after its route has been
applied. See the platform test records for what has and has not been verified.

### What happens if I switch platforms or reinstall?

macOS and Android keep separate profiles, app choices, and settings. A
reinstall or Android data reset can remove the Keystore key needed to decrypt
stored profiles. Keep the original WireGuard configuration outside the app
so it can be imported again if local app data is lost.

### Can Android choose a Windows game inside GameNative?

No. Android routes packages, so OurRoute can route the GameNative app as one
package. It cannot identify individual Windows games running inside it. The
compact Gaming screen can open an Android package after connection evidence
is available, but Android and device-specific handheld behavior still need
real-device validation; see [Android test results](android/TEST_RESULTS.md).

## How to use each app

### macOS workflow

1. Build and open the Mac app, then choose **Set Up Engine**. The privileged helper is installed separately and requires an administrator password.
2. Import a WireGuard `.conf` file, select the profile, and connect. The tunnel can be connected before choosing any apps.
3. Open **Applications** to search installed apps, or **Processes** to inspect running processes. Choose the apps that should use the tunnel.
4. Use **Launch** or **Relaunch** from OurRoute to start selected apps under the new route. macOS fixes an app's network group at process start, so a running app cannot be moved by switching its selection alone.
5. Use the menu-bar popover for quick status and app routing, or open the dashboard for profile management, diagnostics, and engine setup.

If a routed app remains open while the VPN disconnects, the engine is designed to keep its VPN-group traffic blocked until the tunnel is restored or the app is removed from that group. Check the dashboard's **Protection needs attention** warning if OurRoute cannot verify the firewall state. This is not a promise that every kind of Mac traffic is protected: Safari/WebKit is not independently routable, and the current profile parser has the constraints listed in the macOS guide.

### Android workflow

1. Install the debug APK or a properly signed release APK. On first use, review and accept the versioned Terms and Conditions, then separately review the app-list access notice before OurRoute reads launcher-visible app names/package IDs; declining either keeps app-routing connections unavailable.
2. Open **Profiles** and import a WireGuard configuration from a file, a QR code or QR image, or pasted text. Review the profile name and validation result before saving. The app does not provide VPN servers or credentials.
3. Open **Apps** to choose installed apps and a routing mode. **Include selected apps** is the default and needs at least one app. **Exclude selected apps** and **All apps** send traffic from more apps through the tunnel and require confirmation.
4. Return to **Home** and connect, or create a **Routing preset** that saves a profile, app list, routing mode, and optional launch target together.
5. Use **Gaming** for a compact connect-and-launch view, or add the OurRoute tile in Android's Quick Settings editor for a saved-profile shortcut. The service is intended to keep running when the dashboard closes.
6. Check connection state and diagnostics in the app. A live WireGuard handshake is the evidence OurRoute uses to distinguish an active interface from a responding VPN peer; configuration presence alone does not prove connectivity.

Android may terminate or revoke the VPN service, and OurRoute cannot guarantee that selected apps will never fall back to their ordinary network. Recovery is best effort. Android's system VPN lockdown can also affect apps outside the selected list. Review the full [Android guide](android/README.md) and [test record](android/TEST_RESULTS.md) before relying on a device-specific behavior.

## What is stored on your device

The apps do not share a cloud account or synchronize app selections. On macOS, imported profiles and local engine configuration are stored in the current user's OurRoute configuration directory with restrictive file permissions. On Android, WireGuard profiles, routing presets, and connection-response samples are encrypted with an Android Keystore-backed key; selected package IDs and app preferences are stored in app-private preferences. Android adds no analytics, ads, telemetry, or remote account service. See each platform guide and the Android [privacy policy](android/legal/PRIVACY_POLICY.md) for details and limits.

## Language and localization

The Android app keeps user-facing text in Android string resources, including
connection states, dialogs, notifications, legal copy, and diagnostic labels.
Android can select a translated resource set automatically when a locale is
added. English is currently the only supplied language; localization support
does not mean translations are already available. The macOS interface uses a
SwiftUI localization catalog copied into the app bundle; it also currently
ships English only. WireGuard configuration keys and values, app package
identifiers, and protocol errors remain in their required technical formats
on both platforms. See the
[Android localization notes](android/README.md#languages-and-ui-text) for the
Android translation workflow and [macOS language notes](macos/README.md#languages-and-ui-text).
Android unit tests scan Compose text, accessibility labels, and service
notification setters for hardcoded literals; the macOS guide provides an
Xcode-based check that compares extracted SwiftUI text against its base
catalog. These guards keep UI copy translatable but do not provide translations.

## Permission and setup differences

The apps ask the operating system for different kinds of access because they
use different routing mechanisms:

- **macOS** installs OurRoute's routing helper after an administrator approves
  setup. The helper applies app-process routing and firewall rules; importing
  a profile alone does not install it. App route changes take effect when an
  app process starts, so OurRoute offers launch and relaunch actions to apply
  the new choice.
- **Android** asks the user to approve OurRoute as the active VPN service.
  Separate local Terms acceptance and app-list access consent gates apply
  before connecting and reading installed app names/package IDs. Android
  applies package rules when its VPN is established, and can request a fresh
  connection after rule changes.

Neither platform shares a system VPN permission, profile vault, or app list
with the other. An Android APK cannot install the Mac helper, and the Mac app
cannot configure Android package routing. Use the platform-specific guides for
full setup steps and recovery instructions.

## Build from source

### macOS

Requires macOS 13+, Go, and Xcode Command Line Tools. From the repository root:

```sh
cd macos
./scripts/ourroute-build-engine.sh
./scripts/ourroute-build-app.sh
open "$HOME/Applications/OurRoute.app"
```

On first launch, choose **Set Up Engine** and authorize installation of the helper. Then import a profile, connect, and choose the apps to route. The engine is built for the current Mac architecture; build separately for Apple silicon and Intel. See [macOS build and first use](macos/README.md#build).

### Android

Requires a JDK and Android SDK command-line tools; Android Studio is not required. Install Android SDK Platform 36 and Build Tools, set `JAVA_HOME` and `ANDROID_HOME`, then run:

```sh
cd android
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. To build the debug, instrumentation, and release APKs and package their documentation/checksums:

```sh
./gradlew assembleDebugAndroidTest
./scripts/package-release.sh
```

The packaging script refreshes the locked runtime inventory and builds both debug and release APKs using the credentials present, then bundles the matching artifacts with checksums. The release APK is unsigned by default. Configure local Gradle properties or environment secrets to sign it; see [Android release signing](android/README.md#release-signing). For safe device testing and the data-preserving instrumentation procedure, follow [Android build and test instructions](android/README.md#build-and-test).

## Privacy, safety and validation

The Android app includes versioned Terms and Conditions acceptance plus a separate app-list access notice before it reads installed launcher-app names and package IDs. It also includes privacy and acceptable-use text, encrypted WireGuard profile storage, and optional diagnostics export with sensitive profile and app identifiers omitted. The detailed Android privacy behavior and external release requirements are documented in [`android/README.md`](android/README.md) and [`android/DEPENDENCY_AUDIT.md`](android/DEPENDENCY_AUDIT.md).

Neither platform promises anonymity, uninterrupted service, or complete traffic leak prevention. A VPN profile is only as trustworthy and available as its provider/server. Review the applicable platform guide before using broad routing modes or routing apps whose service terms restrict VPN use.

Automated checks and manual device evidence are recorded separately:

- [Android test results and remaining validation gaps](android/TEST_RESULTS.md)
- [macOS engine contract and test plan](macos/ENGINE_CONTRACT.md) and [macOS test plan](macos/ENGINE_TEST_PLAN.md)

Build success does not establish live VPN routing correctness on every device, macOS version, or network. Read the test records for what has actually been exercised and what still needs hardware or external credentials.

## Repository layout

- `macos/` — native SwiftUI app, bundled routing engine, build scripts, and tests.
- `android/` — native Kotlin app, Gradle project, legal text, fixtures, and test records.
- `.github/workflows/` — Android automated build, test, lint, dependency-scan and packaging jobs.
- `dist/` — local build artifacts; ignored by Git.

### Where each app's work happens

The platform folders are independent products with separate build systems,
runtime services, tests, settings, and local profile stores. The shared part is
the WireGuard configuration format and OurRoute's user-facing purpose; code,
profiles, and app selections are not shared between devices.

| Area | macOS | Android |
| --- | --- | --- |
| User interface | `macos/Sources/OurRoute/Views/` contains the SwiftUI dashboard, menu-bar popover, app rows, and diagnostics. | `android/app/src/main/java/my/ourtech/route/` contains the Kotlin and Jetpack Compose screens, including Home, app selection, profiles, presets, settings, and Gaming. |
| Connection control | `macos/Sources/OurRoute/Models/VPNModel.swift` coordinates UI state and requests to the installed helper. The helper is installed separately and runs the privileged routing operations. | `android/app/src/main/java/my/ourtech/route/Connection.kt` coordinates VPN requests; `ConnectionService.kt` owns the Android foreground VPN service and WireGuard tunnel lifecycle independently of the visible screen. |
| App routing | `macos/scripts/engine/` contains OurRoute's macOS routing helper, firewall policy, profile parsing, and process-launch support. macOS assigns the app's network identity when its process starts. | `android/app/src/main/java/my/ourtech/route/ApplicationRoutingPolicy.kt` and related policy classes translate include/exclude/all choices into Android package rules when `VpnService` establishes the tunnel. |
| Profiles and saved choices | Profile handling and local engine configuration are managed by the Mac app/helper; profile import is separate from helper installation. | `android/app/src/main/java/my/ourtech/route/ProfileStore.kt`, `PresetStore.kt`, and `ProfileVault.kt` handle profile/preset persistence, with secret material encrypted using an Android Keystore-backed key. |
| Automated checks | `macos/SwiftTests/` and `macos/tests/` cover Swift behavior and engine/parser/policy helpers without installing the privileged helper or changing the firewall. | `android/app/src/test/` covers JVM policy and app logic; `android/app/src/androidTest/` covers Android instrumentation. USB-device routing checks are separate from those automated tests. |

### What happens during a connection

**macOS:** the app reads the selected local profile and asks the installed
privileged helper to start the tunnel. The helper applies the supported
WireGuard settings, then the app can launch a selected application with the
configured process route. A running process keeps its existing network group;
OurRoute must quit/relaunch it to apply a changed selection. Diagnostics can
report the tunnel and the firewall state the helper was able to inspect. A
successful tunnel check does not establish that every helper process or
system service used the VPN.

**Android:** the app obtains Android's VPN authorization, starts its
foreground `VpnService`, and passes the selected profile plus package-routing
mode to the WireGuard tunnel implementation. Android applies package rules as
the VPN is established. OurRoute waits for recent WireGuard handshake evidence
before presenting a responding connection; an interface alone is only a
setup state. Changes to the selected packages or mode require a VPN
re-establishment, and apps may need to reopen existing network connections.
The service can outlive the screen, but Android can stop or revoke it, so
recovery cannot guarantee that traffic stays blocked.

For both systems, the connection indicator and tunnel counters describe the
tunnel, not a specific app's path. To verify one app, check its assigned route,
apply the change using the platform's required restart/reconnect behavior, and
run an app-level network check while connected. See each platform's test
record for the difference between automated evidence and hardware/system
validation.

## Licensing

OurRoute-authored code is licensed under [MIT](LICENSE). Bundled and linked third-party components retain their own licenses. Review the [macOS third-party notices](macos/THIRD_PARTY_NOTICES.md) and [Android third-party notices](android/app/src/main/assets/THIRD_PARTY_NOTICES.txt) before redistributing a build.
