# OurRoute for Android

OurRoute for Android is intended for people who want a phone, tablet, or
gaming handheld to send chosen Android packages through their own WireGuard
server. Android owns the VPN interface and package rules; OurRoute manages the
profiles, selections, connection service, and controls around that system VPN.
The app is independent of the SwiftUI macOS app and does not use its routing
engine.

## What you can do in the app

| Area | What it is for |
| --- | --- |
| **Home** | Connect a profile or preset, confirm which apps and routing mode are active, and recover an interrupted tunnel. |
| **Apps** | Search and refresh the available package list, mark favorites, and choose which packages are included or excluded. |
| **Profiles** | Import from a configuration file, camera QR scan, QR image, or pasted text; validate, name, favorite, select, and remove profiles. |
| **Routing presets** | Save a profile, routing mode, app list, and optional launch target together so the choices can be reused. |
| **Gaming** | Use a compact handheld-oriented screen to connect and open an eligible app after a recent WireGuard handshake. |
| **Network diagnostics** | Inspect the live handshake, configured tunnel routes and DNS, counters, and the default network Android assigns to the OurRoute app. |
| **Settings** | Adjust recovery and appearance, inspect diagnostics, export a sanitized report, manage legal choices, reset local data, and review licenses. |
| **Quick Settings tile** | Check status and toggle the saved supported setup without opening the app. It distinguishes connected, waiting for a handshake, degraded, interrupted, reconnecting, and failed states. Android 8–9 show the state in the tile label; Android 10+ use the subtitle. Broader routing modes still require dashboard confirmation. |

Profiles are encrypted locally with an Android Keystore-backed key. The app
does not provide VPN servers, synchronize profiles, or send analytics.
Android's VPN service is independent of the visible activity, but Android can
stop or revoke it; recovery is best effort, not a guaranteed kill switch. The
rest of this guide covers build setup, routing behavior, data handling,
limitations, and the validation record.

While the foreground VPN service is active, its persistent notification follows
the observed connection state. It distinguishes connecting, waiting for a
WireGuard handshake, connected and responding, degraded, reconnecting,
interrupted, and failed states. The notification does not include a profile
name, endpoint, or app list. Android's notification permission and vendor UI
can affect where or how it appears.

Network diagnostics reads Android's current default network and checks whether
its capabilities include `TRANSPORT_VPN`; it does not send a network probe.
This tells you whether Android assigns OurRoute itself to the VPN network at
that moment. It does not prove that another selected app uses the tunnel or
show the public IP a remote server sees. Android's [ConnectivityManager
API](https://developer.android.com/reference/android/net/ConnectivityManager#getActiveNetwork())
provides the current default network, and the diagnostic refreshes as that
network changes. Verify a selected app separately from that app.

## Languages and UI text

All translatable Android interface copy is defined in
`app/src/main/res/values/strings.xml` (including dialog copy, connection
messages, notification text, routing labels, legal documents, and diagnostic
report labels and underlying-network labels). Connection type detection returns
platform-neutral categories; the UI resolves their wording from Android string
resources rather than formatting English phrases in Kotlin. English is the
default language. Android selects localized
resources automatically when a translation directory such as
`app/src/main/res/values-ms/strings.xml` is added. When contributing a
translation, keep every default string resource name, placeholder, plural
quantity, and legal-version value in sync; do not translate protocol keys,
package IDs, preference keys, logs, or WireGuard configuration syntax. Verify
long text in portrait, landscape, compact and secondary-display layouts before
shipping a locale. No non-English translation is included yet; the current
resource structure provides localization support but does not itself translate
the app. Profile validation and QR-image failures carry resource IDs rather
than exposing exception text, so the import screens can show localized,
actionable messages without echoing source configuration or private keys.
The JVM suite also scans Kotlin sources for hardcoded `Text(...)`, accessibility
labels, and Android notification text setters; the gaming glyph is allowlisted
as an icon rather than prose.

## Build and test

Install a JDK and Android SDK command-line tools, then set `JAVA_HOME` and
`ANDROID_HOME`. No Android Studio is required. With Android SDK Platform 36 and
Build Tools installed:

```sh
cd android
./gradlew assembleDebug testDebugUnitTest
# With an authorized Android device connected over USB:
./gradlew connectedDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To run two clean debug and unsigned release builds and verify that their APK
SHA-256 hashes match in the current environment, use
`./scripts/verify-reproducible-build.sh`. The Android CI workflow runs this
check as a separate job; identical hashes on one environment do not establish
reproducibility across different operating systems or signing identities.

The build uses `app/gradle.lockfile` as its dependency source of truth. CI and
`scripts/package-release.sh` regenerate the in-app `RUNTIME_COMPONENTS.txt`
from the locked `releaseRuntimeClasspath` before building, so the Licenses
screen's inventory stays aligned with the scanned runtime set.

On the AYN Thor, `connectedDebugAndroidTest` removed the target package and its
app-private data. Treat this task as destructive on a device with profiles or
settings. To preserve an existing install, build the target and test APKs,
install both with replacement, then invoke the runner directly:

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r my.ourtech.route.test/androidx.test.runner.AndroidJUnitRunner
adb uninstall my.ourtech.route.test
```

Android module dependency versions are locked in `app/gradle.lockfile`, and
Gradle dependency verification checks downloaded artifacts against SHA-256
values in `gradle/verification-metadata.xml`. When intentionally updating
dependencies, review both generated files alongside the dependency audit and
license inventory. Regenerate them together by running the full validation
build with `--write-locks --write-verification-metadata sha256`; then rerun the
same build without those flags to verify the checked-in metadata.
The Gradle Wrapper also pins its distribution SHA-256, so use `./gradlew`
instead of a separately installed Gradle version. It currently runs Gradle
9.6.0 to meet AGP 9.4's minimum; see the dependency audit for the full
toolchain compatibility details.

The current instrumentation tests use isolated preferences, random vault files,
and unique Keystore aliases. Check the device's VPN status before and after any
connected test run.

For a physical device already authorized in `adb devices`, install a debug
build with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. This
replaces the app package while retaining app data where Android permits. Do
not uninstall OurRoute to troubleshoot a profile unless you have kept the
original WireGuard configuration: reinstalling or clearing app data removes
the local encrypted vault, and its Keystore key is device/app-install scoped.
OurRoute cannot recover a profile from a lost local key.

## App navigation and common tasks

- **Home** is the standard connection dashboard. Select a profile, choose the
  apps and routing mode under **Apps**, then connect. The default
  include-selected mode intentionally refuses to connect with an empty app
  list. To connect before choosing an app, use a saved preset with a broader
  mode only after reviewing its warning.
- **Apps** searches and refreshes launcher-visible packages, marks favorites,
  and lets you choose include-selected, exclude-selected, or all-app routing.
  The list refreshes on resume and after an explicit refresh. With optional
  Android Usage Access, recently used apps rise to the top; Usage Access is read
  locally only for sorting. Without it, favorites and selected apps come first,
  then apps are sorted by name. Newly installed apps might not appear until
  Android exposes them to the launcher query.
- **Profiles** imports, selects, favorites, renames, and removes WireGuard
  profiles. Import options are file, QR scan/image, and paste. A profile can be
  active without connecting; changing the profile used by a live tunnel
  requires a safe reconnect.
- **Gaming** is a condensed dashboard with profile selection and handshake,
  session, and transfer information. Choose an eligible launch target and use
  connect-and-launch; the target picker follows the active include/exclude/all
  routing mode so the selected target is actually routed through the VPN.
  OurRoute waits for a recent handshake before opening the target. Android
  resumes/opens the selected app but does not force-stop it.
- **Settings** contains connection recovery and timeout choices, appearance,
  privacy lock, diagnostics/report export, data reset, legal documents, and
  open-source licenses. **Settings → Legal** keeps the accepted terms and
  current policy text available after onboarding.

The **Reset app data** action first saves reconnect-off, then waits for
WireGuard to confirm that the tunnel is down before clearing profiles, presets,
preferences, legal acceptance, and the vault's Keystore keys. If OurRoute cannot
confirm the disconnect, it keeps the encrypted profile data and asks you to
disconnect from Android VPN settings before retrying. If local cleanup itself
fails, the app reports that some data may remain instead of presenting the old
in-memory profiles as usable.

### What happens when you connect

Android asks the user to authorize OurRoute as a VPN. The app starts its
foreground `VpnService`, applies the selected package rules to the WireGuard
tunnel, and waits for peer handshake evidence before treating the connection
as verified. Closing the activity does not intentionally stop the service.
Android may still revoke or terminate it; OurRoute attempts bounded recovery
when possible and reports interruptions, but cannot guarantee a fail-closed
system-wide kill switch. For a recoverable network handover or tunnel failure,
the recovery worker makes at most four tunnel attempts: one immediately, then
after 1, 2, and 4 seconds if earlier attempts fail. A newer recovery request
or a user disconnect invalidates the older retry sequence. The Settings timeout
is the initial-handshake wait, adjustable from 15 to 60 seconds. If no first
peer response arrives before it expires, OurRoute marks the tunnel degraded.
After a successful handshake, the peer response remains recent for a fixed
three-minute window; a longer quiet period marks the tunnel degraded regardless
of the initial timeout setting. When automatic reconnection is enabled,
OurRoute can re-establish the tunnel up to twice for a continuous no-handshake
episode. A fresh handshake or a user-started connection resets this retry
allowance. After two unsuccessful recoveries, the app leaves the tunnel marked
degraded and offers manual reconnect; it does not retry indefinitely. Selected
apps may use the normal network during a restart.
Switching app rules or routing modes also requires re-establishing the VPN and
may create a brief transition interval.

Before dashboard or Quick Settings connect/disconnect actions, preset switches,
manual reconnects, and app-list access withdrawal change the tunnel, OurRoute
synchronously saves the desired connection state on an I/O thread. This
reduces the window where Android could kill OurRoute after a tunnel operation
starts but before the service-restoration preference reaches disk. It cannot
guarantee restoration if Android terminates storage or revokes the VPN. When a
connection or recovery attempt fails, OurRoute also durably clears reconnect
intent before stopping its service so a failed attempt does not depend on a
deferred preference write to prevent a retry after process death.

The retry schedule bounds app-initiated recovery work; it does not guarantee
reconnection, continuous traffic protection, or that every outage is detected.
Hardware behavior still depends on Android's network callbacks, service
lifecycle, the VPN peer, and the device vendor. See [TEST_RESULTS.md](TEST_RESULTS.md)
for the latest unit/build evidence and the real-device scenarios that remain
untested.

### Understand the connection states

The app reports tunnel setup and peer response as different stages. **Connecting**
means Android is starting the VPN; **Awaiting handshake** means the interface
exists but OurRoute has not yet observed a recent WireGuard handshake. **Connected**
means a recent handshake was observed. **Degraded** means that response has
become stale, while **Reconnecting** means a bounded recovery attempt is in
progress. **Interrupted** and **Connection failed** report a lost or failed
attempt; **Disconnected** means no active tunnel is reported. These states do
not prove that a particular app used the tunnel. Check the selected package,
mode, and a separate app-level traffic test as well.

### Choose the routing mode

| Mode | Traffic scope | When to use it |
| --- | --- | --- |
| **Include selected apps** | Only the selected packages are assigned to OurRoute's VPN. The selection cannot be empty. | Use this as the default when only a few apps need the tunnel. |
| **Exclude selected apps** | Eligible apps are routed through the VPN except the selected packages. | Use only when you want most eligible apps routed and have checked the exceptions. |
| **All apps** | Eligible app traffic is routed through the VPN, subject to Android/system exclusions. | Use when you intend broad device routing; OurRoute asks for confirmation first. |

Android applies these rules when it establishes the VPN. A change to the app
list or mode re-establishes the tunnel and can interrupt traffic briefly. Apps
may keep existing sockets, so close and reopen the target when validating a
change. The OurRoute process itself is excluded from its VPN network to avoid
routing its own service traffic into the tunnel.

### Before routing a game or work app

Check the selected package in **Apps** and confirm the active profile and
routing mode on **Home**. In exclude-selected or all-app mode, unrelated app
traffic may also use the VPN. For GameNative, the selected package is the
GameNative Android app; OurRoute cannot separately select a Windows game
running inside its environment. Confirm behavior with a network test on the
target device rather than inferring it from the connected icon or tunnel
counters.

## Troubleshooting

- **Connect stays on connecting or becomes degraded:** open **Home** or
  **Settings → Network diagnostics** and check for a recent handshake. A VPN
  interface can exist without the peer responding. Verify the selected profile,
  endpoint availability, network access, and server-side peer configuration.
  The local profile test does not prove that the remote server is reachable.
- **The app's traffic does not use the VPN:** check that the package is selected
  in **Apps**, the expected routing mode is active, and the connection was
  established after the last routing change. Reconnect after changing packages
  or mode, then close and reopen the app to discard older connections. Verify
  with a separate traffic/IP probe; tunnel byte counters include other tunnel
  traffic and are not proof for one package.
- **An app is missing from the list:** return to **Apps** and use its refresh
  control after installing the app. The current list is based on packages
  Android exposes as launcher-visible; apps without a launchable activity may
  not appear.
- **Quick Settings does not connect:** check that current Terms are accepted,
  a profile is selected, VPN permission has been granted, and the include list
  is not empty. Broader routing modes need confirmation in the main dashboard.
- **A network change interrupts the tunnel:** keep OurRoute's foreground
  service running and inspect its connection status. Recovery is best effort;
  Android may let selected apps use the normal network during an interruption.
  Do not use the connection indicator as evidence of leak-free recovery.
- **Imported profiles disappear after reinstall or data reset:** app data and
  the encrypted profile vault are local to this installation. Reimport from
  your original `.conf`, QR code, or saved configuration source; OurRoute does
  not sync or back up private profiles.

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. Check a USB
device is visible with `adb devices` before installing or running device tests;
no Android Studio or local emulator is required. Run
`./scripts/package-release.sh` to refresh the runtime inventory, rebuild the
debug and release APKs, and create
`dist/OurRoute-Android-<version>/` with the APKs, documentation, license files,
legal documents, OurRoute's MIT license, the pinned desugaring source archive,
and `SHA256SUMS`. Packaging replaces the complete versioned output directory
so files from earlier builds cannot remain in the release bundle. The release
APK is unsigned by default.

## Release signing

Release signing is optional and stays off unless all four inputs are provided.
Keep the keystore outside the repository and store credentials in
`~/.gradle/gradle.properties` or a secret manager. The supported Gradle property
names are:

```properties
ourrouteReleaseStoreFile=/absolute/path/to/ourroute-release.jks
ourrouteReleaseStorePassword=...
ourrouteReleaseKeyAlias=...
ourrouteReleaseKeyPassword=...
```

Restrict the local properties file to your user (`chmod 600
~/.gradle/gradle.properties` on macOS/Linux), and do not copy signing
credentials into the project. The repository ignores Android signing property
files and Java keystores as a second safeguard.

Equivalent environment variables are `OURROUTE_RELEASE_STORE_FILE`,
`OURROUTE_RELEASE_STORE_PASSWORD`, `OURROUTE_RELEASE_KEY_ALIAS`, and
`OURROUTE_RELEASE_KEY_PASSWORD`. A partial set fails the build rather than
silently producing an unsigned release. With all four set,
`./gradlew :app:assembleRelease` produces the signed `app-release.apk`; without
them, it produces `app-release-unsigned.apk`. The release packaging script
removes stale output variants, rebuilds using the credentials present for that
invocation, and includes only the matching APK in its checksummed bundle. The
GitHub workflow intentionally has no signing secrets, so its release artifact
remains unsigned.

The root workflow `.github/workflows/android.yml` runs unit tests, lint,
debug/release builds, Android 15/16 emulator instrumentation, and packages the
complete release bundle with APK and supporting-file checksums on pushes, pull
requests, and manual dispatch. The emulator does not replace the real-device
VPN traffic checks in `TEST_RESULTS.md`. CI actions are pinned to upstream
commit IDs; Dependabot checks GitHub Actions and Gradle dependencies weekly.
CI uses the same dependency locks and checksum verification as local builds. A
separate weekly OSV scan checks the locked release runtime dependencies; it
does not treat Android build/test platform components as app-shipped code.

## Current prototype

- On first launch, OurRoute displays its versioned Terms and Conditions and
  VPN-use risk disclaimer. VPN connections stay unavailable until the user
  checks the agreement box and chooses **Accept and Continue**; the box starts
  unchecked. Choosing **Decline** leaves VPN routing disabled. The locally
  stored acceptance includes the terms version and timestamp. A version update
  requires acceptance again. Version 2 adds a distinct **Why OurRoute uses
  Android VPN access** section that explains the system service and the path
  routed traffic takes, so existing users are prompted to review it. The
  current legal text is always available under
  **Settings → Legal → Terms and Conditions**. Consent is stored only on the
  device and is not sent to a service.
- Before reading the launcher-visible app list, OurRoute shows a separate
  **Access to your app list** notice. It explains that app names and package
  IDs are read locally for routing choices, that app-list data is not sent to
  OurRoute servers, and that selected app traffic goes to the VPN endpoint you
  configure. **Allow app list** records the notice version and timestamp locally;
  **Not now** leaves the app list unavailable and prevents VPN connections
  until you accept. The notice appears again if its version changes. Android's
  Terms/VPN-risk acceptance and the app-list notice are separate decisions.
  **Settings → Legal → App list access** lets you review the disclosure or
  withdraw access while disconnected; saved choices and preset targets remain
  local until you accept again or reset app data.
- Settings → Legal also includes versioned Privacy, Acceptable Use, VPN Risk,
  and third-party license documents. The privacy copy documents that profile,
  preset, and benchmark files are encrypted with AES-GCM using Android Keystore,
  while application selections and preferences remain in app-private
  unencrypted SharedPreferences. OurRoute adds no analytics, ads, telemetry,
  account service, or remote collection endpoint. See `legal/` and the in-app
  text. Untrusted parser exception text is not shown for QR imports, to prevent
  malformed input from echoing a private key into the UI. Optional biometric
  app lock uses Android authentication and protects screenshots/recents; it
  does not stop an active VPN service. Android cleartext traffic is explicitly
  disabled in the app manifest. App data is excluded from legacy backup, cloud
  backup, device transfer, and supported cross-platform transfer paths because
  encrypted profile files depend on device-local Keystore keys. Public
  distribution still needs a monitored privacy contact, a stable policy URL,
  and qualified legal review. Google Play also requires the publisher to
  complete the current VpnService declaration; its review guidance asks for a
  video of up to 90 seconds showing the disclosure, consent and VPN permission
  flow, and the decline/reopen flow. Eligibility and approval are decisions for
  Google Play, not established by a successful local build.
- Imports WireGuard profiles from `.conf` files, pasted configuration text,
  camera-scanned QR codes, or QR-code images. Each method uses the same parser,
  validation, profile review, optional DNS prompt, and encrypted Android
  Keystore storage. Imported settings are not displayed in the review. A
  matching configuration is detected and the existing profile can be selected
  instead of saving a duplicate. Camera access is requested only when scanning;
  devices without a usable camera can use a file, QR image, or pasted text.
- The application and QR scanner use Android edge-to-edge window layout. App
  content draws behind system bars while safe drawing insets protect controls;
  the keyboard resizes the main screen and the paste dialog keeps its actions
  reachable while the configuration text scrolls. Portrait, landscape, cutout,
  navigation-mode, and secondary-display layouts depend on the device's Android
  window implementation.
- Saves favorite apps and profiles. Encrypted routing presets support create,
  edit, duplicate, rename, delete, profile selection, routing mode, selected
  apps, optional icon/emoji, post-handshake launch target, and best-effort
  reconnection preference. Launch targets must be inside the effective route:
  an included package for include-selected mode, a non-excluded package for
  exclude-selected mode, or any installed package for all-app mode. Invalid
  old presets are refused until edited. Version-1 presets migrate to
  include-selected mode.
  Home offers one-tap preset connection. Switching while connected asks before
  disconnecting; selected apps may use the ordinary network during transition.
- Supports **Include selected apps** (default), **Exclude selected apps**, and
  **All apps** modes using Android `VpnService` application rules. An empty
  include list is rejected. All-app and empty exclusion modes require an
  explicit warning confirmation; Quick Settings routes those choices through
  the dashboard confirmation. Android excludes OurRoute itself from its VPN.
  Changing modes requires reconnecting.
- The Profiles page compares each profile's median connect-to-first-handshake
  response over its last ten completed samples. Samples are stored encrypted
  with an Android Keystore key. This includes local setup time; it is not a
  packet round-trip test, throughput benchmark, or game-server latency test.
- For safety, a profile currently needs at least one peer, a tunnel address,
  an explicit DNS server, and a default route for every IP address family
  enabled by an address, route, or DNS server. When an imported profile has no
  DNS server, the user can enter one explicitly; partial-route profiles are
  rejected to avoid silently routing traffic outside the tunnel.
- Lists launcher-visible Android apps. Include-selected requires at least one
  app; an empty list is rejected instead of silently tunneling everything.
  Exclude-selected and all-app modes require an explicit mode choice and a
  warning confirmation before the broader route is applied. The list refreshes
  when the app resumes and can also be refreshed manually after installation.
  Connecting is disabled until the list has loaded.
- Android requires the VPN to be re-established to change routing rules, so
  disconnect before changing the mode or app selection.
- After the server completes a recent WireGuard handshake, choose a selected
  app to open. Android can resume an existing app process; OurRoute cannot
  force-stop another app. If an app needs a fresh start, close it yourself
  before opening it. A tunnel with no recent handshake is not evidence of a
  working VPN server; the dashboard marks a missing handshake as degraded.
- Interactive navigation controls use a visible focus outline for keyboard and
  D-pad focus, including routing/preset editors and profile import actions.
  Physical controller traversal across every screen still needs device testing.
- The Gaming page has a handheld layout that changes with orientation. It can
  connect and launch a selected app after a recent handshake, and displays
  handshake age, session duration, WireGuard transfer rates, and the time from
  Connect until the first observed WireGuard handshake. That setup-response
  measurement is sampled every 250 ms for 30 seconds and then every second; it
  is not game-packet latency. An in-app ping would bypass the selected-app
  tunnel and would not measure game traffic.
- Settings includes Network diagnostics for the active profile's configured
  IPv4/IPv6 default routes and DNS, the latest WireGuard handshake, and tunnel
  counters. The underlying network label distinguishes Android's VPN transport
  from the reported Wi-Fi/cellular/ethernet underlay and says when Android does
  not report an underlay. It also reports whether Android accepted OurRoute's
  default-network change callback; if registration failed, automatic network
  handover detection may not work. These are configuration and interface observations,
  not a full per-app leak test, DNS audit, or speed benchmark. Use a separately
  installed selected/unselected probe pair to compare application traffic. A
  recent WireGuard handshake is evidence that a peer responded; it is not a
  generic endpoint ping. The app does not measure packet RTT, jitter, or loss,
  and transfer rates are tunnel-wide rather than per-app throughput.
- Settings can export a user-requested diagnostic report through Android's
  share sheet. It contains app/API version, connection state, network type,
  routing mode, selected-app count, tunnel duration, handshake age, transfer
  counters, and configured default-route flags. It excludes profile text,
  keys, endpoint and DNS addresses, app names, and package IDs. Choosing a
  third-party sharing app shares the report with that app.
- On Android 13 and later, use **Enable connection notifications** if you want
  the VPN service notification in the notification drawer. Declining notification
  permission does not prevent connecting; notification settings can be changed
  later in Android settings.
- OurRoute provides a Quick Settings tile. Add it from Android's tile editor;
  it shows connection, waiting-for-handshake, degraded, interrupted,
  reconnecting, and failure states below a fixed **OurRoute** title on Android
  10 and newer. Android 8–9 show the status in the tile label. The tile toggles
  the saved profile and include-selected app list. All-app and exclude-selected
  modes open the dashboard for explicit confirmation. If VPN permission is
  missing or setup is incomplete, the tile opens OurRoute to finish setup. If a
  disconnect or preset switch fails while the tunnel remains active, OurRoute
  restores the saved connection intent so service recovery remains available
  after process death.
- If Android restarts the app's sticky foreground service after process death,
  OurRoute makes a best-effort attempt to restore the last active profile and
  selected-app list. If restoration fails, it warns that selected apps may use
  the normal network. Android's force-stop action prevents automatic restart;
  launch OurRoute again to reconnect. When the dashboard opens with a saved
  connection request but no active or in-progress tunnel, it asks the service
  to restore that request; the service checks current Terms and app-list
  consent before connecting. Recovery after an abrupt app-process kill
  was verified once on the AYN Thor: the Quick Settings tile service restarted
  the foreground VPN service, and the selected Chrome app returned the VPN exit
  address. This does not cover force-stop, reboot, or every Android build.
- If Android stops the tunnel while the app process is still running, OurRoute
  shows an interruption warning and, when notifications are enabled, posts an
  alert. On the AYN Thor, revoking OurRoute in Android VPN settings triggered a
  best-effort service reconnect and a fresh WireGuard handshake; OurRoute then
  warned that selected apps may have used the normal network during the gap.
  Abrupt process termination can prevent an alert from being delivered, and
  reconnection does not guarantee that traffic never used the normal network.
- The connection service observes Android default-network changes and attempts
  bounded best-effort recovery when connectivity returns. Automatic recovery
  can be disabled, and the initial-handshake timeout set from 15 to 60 seconds.
  A verified handshake is treated as recent for three minutes; after that, a
  quiet active tunnel becomes degraded and OurRoute attempts up to two tunnel
  re-establishments per continuous no-handshake episode. A fresh handshake
  resets the allowance. After two attempts without a response, the app remains
  degraded for manual reconnect. A manual reconnect control is also available
  for a degraded active tunnel. When automatic reconnection is turned off, an
  active connection is left alone; after a later process/service restart,
  OurRoute clears the saved
reconnect request durably before stopping its service. If that preference
write fails, it reports the failure and leaves any existing service alone
instead of stopping with a stale request that could restore the tunnel
unexpectedly.
These controls do not provide a guaranteed kill switch.
- Configuration paste/review and the QR scanner use Android's secure-window
  flag while private data is visible, protecting screenshots and recent-task
  previews. The system file picker, keyboard, and clipboard manager are outside
  OurRoute's control; the app does not read clipboard content automatically.
- Settings supports System, Light, Dark, and AMOLED themes, a confirmed local
  data reset, an update link, and optional biometric/device-credential app
  lock. The lock hides app screens, protects screenshots/recents, and blocks
  new Quick Settings connections while locked; an active VPN service continues
  and Quick Settings can disconnect it. Authentication is handled by Android;
  OurRoute does not receive or store biometric data.
- Open-source notices and the current dependency inventory are accessible from
  Settings → Legal. The dependency and licensing inventory and Play VpnService
  distribution review are in `DEPENDENCY_AUDIT.md`.
- GameNative can be selected as an Android app. Whether an individual Windows
  game inside it uses the VPN must be tested on the target device; selecting
  GameNative may include its other games as well.
- Main navigation, routing controls, app rows, presets, gaming actions and
  settings controls expose a bright focus outline for keyboard/D-pad use. AYN
  Thor D-pad key-event smoke checks confirmed focus can move through the terms
  acceptance row and legal actions. Physical-controller navigation across all
  screens still needs real-use validation.
- When Android exposes another accessible display, a **Move OurRoute** button
  lets you move the dashboard there. Compact layouts adapt to smaller displays.
- **Remember dashboard display** in Settings stores the last selected display
  name and moves the dashboard there on the next launch when Android exposes an
  accessible match. If the display is unavailable or renamed, the app remains
  on the current screen. Android display IDs are not persisted.
  On the AYN Thor, the built-in screen showed the vertical layout and Screen-2
  showed the landscape, two-column Gaming dashboard. Moving the app in
  both directions through Settings was verified with the VPN disconnected and
  connected. During the connected run, Android kept the same VPN network and
  `tun0` interface active across both display moves. The VPN service is designed
  to run independently of the activity and display lifecycle.

This is a development build, not a verified privacy or kill-switch product.
Selected apps may use the ordinary network if the VPN stops. Android's
block-without-VPN setting can also block unselected apps. Android supports
always-on VPN with per-app routing, but OurRoute currently opts out: system-start
restoration is not yet connected to the saved profile, app-list and Terms gates,
and app/Quick Settings controls have not been adapted for a system-managed
tunnel. Do not enable lockdown with split routing unless you intend Android to
block apps outside the VPN. Thor tests cover selected and
unselected IPv4 routing, one Wi-Fi interruption, and movement between its two
displays while connected. They do not establish full IPv6 or DNS leak
protection, recovery from every outage or process death on the Thor, or
GameNative compatibility on real hardware. Exclude/all-app routing, preset
migration and edit flows, network-change recovery, diagnostic report sharing,
controller navigation, and Android 15/16 behavior need separate validation
before public release. One abrupt app-process recovery was
verified on the Thor; this does not establish recovery from every process death
or outage. See TEST_RESULTS.md for verified results and remaining limits.

Current Android version is **0.2.7 (version code 9)**. The release APK is
unsigned until release signing credentials are configured. Google Play review
must confirm VpnService eligibility, listing disclosure, Data safety answers,
and the final public privacy policy before distribution; see
`DEPENDENCY_AUDIT.md`.
