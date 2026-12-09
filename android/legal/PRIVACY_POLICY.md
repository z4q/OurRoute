# OurRoute Android Privacy Policy

**Version 4 · December 9, 2026**

OurRoute is a local network-routing utility. On Android it uses the system VpnService to create a tunnel and apply the application-routing rules that you choose. It sends routed app traffic only through the WireGuard VPN configuration and endpoint that you provide. The VPN server operator can observe traffic that reaches the endpoint; their handling of that traffic is governed by their own policies. OurRoute does not operate or select a VPN server, or run an OurRoute service that receives your routed traffic.

WireGuard configurations, including private keys, are stored in app-private files encrypted with AES-GCM using a non-exportable key held by Android Keystore. Presets and connection benchmark history are also encrypted in app-private storage. Android backup is disabled for this app. Deleting app data or uninstalling may permanently remove the encryption key and stored profiles. Android Keystore may be hardware-backed when the device provides that capability; OurRoute does not verify hardware backing.

Before reading the launcher-visible app list, OurRoute shows a separate in-app notice explaining that app names and package identifiers are read on this device so you can choose routing targets. Continuing records the notice version and acceptance time in app-private SharedPreferences. You can review or withdraw app-list access under Settings → Legal → App list access. Withdrawing blocks future list reads and VPN connections; saved app choices, favorites, and preset targets remain local until you allow access again or reset app data. OurRoute does not send this app list to OurRoute servers.

Selected application package names and local preferences such as favorites, notification choice, routing mode, automatic recovery choice, app-lock setting, and desired connection state are stored in app-private SharedPreferences. These preferences are not encrypted by OurRoute. Your app selections are not shared with an OurRoute server.

Android Usage Access is optional. If you enable it in Android Settings, OurRoute reads the last-used time for launcher-visible apps solely to rank the app list on your device. The usage data is neither saved by OurRoute nor sent to OurRoute servers. Without Usage Access, the list uses favorites, current selections, and app names for its ordering.

If you enable app lock, Android handles biometric or device-credential authentication. OurRoute stores only whether app lock is enabled and does not receive, store, or transmit biometric samples or device credentials.

Connection diagnostics read local Android VPN state and WireGuard counters. Handshake-response samples are stored locally in encrypted storage. A diagnostic report is generated only when requested and shared through Android's system share sheet. It omits profile text, keys, endpoint addresses, DNS addresses, app names, and package identifiers. If you choose a third-party sharing app, that app's own privacy policy applies.

OurRoute contains no analytics, advertising SDK, telemetry service, account system, or OurRoute-operated collection endpoint. The operating system, VPN provider, selected apps, keyboard, clipboard manager, and sharing target may independently process data according to their own settings and policies. OurRoute does not read the clipboard automatically. Pasting a configuration may leave copied text in the keyboard or clipboard manager; clear it there when appropriate.

This policy describes the current Android implementation. No monitored privacy contact has been designated in this project yet. Public distribution is blocked on adding one and publishing this policy at a stable URL. Have the policy reviewed for the operator's jurisdiction and distribution model before release.
