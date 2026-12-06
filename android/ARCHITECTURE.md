# OurRoute Android architecture and release notes

## Runtime structure

- `MainActivity` owns the Compose navigation and user actions. Profile/profile
  metadata live in `ProfileStore`; selected package identifiers and UI choices
  are in app-private preferences.
- `ProfileVault` uses AES-GCM and Android Keystore for encrypted profile,
  preset, and handshake-response benchmark files. Preset JSON version 1 reads
  migrate to version 2 with include-selected mode and auto-recovery enabled.
- `TunnelConfig` validates required peer, address, DNS and family-default
  routes, then emits Android WireGuard include, exclude, or unfiltered app
  rules. Include-selected is the default and rejects an empty list. Broader
  modes require a UI confirmation. Android excludes the VPN application's own
  process from its VpnService network.
- `Connection` coordinates calls to the WireGuard Android backend and the
  Compose-observed connection state. `ConnectionService` is the foreground
  owner while connected, gathers WireGuard stats, and monitors Android's
  default network. `DefaultNetworkObservationPolicy` handles network callback
  ordering: a replacement default triggers one rebind even if the old network's
  loss event arrives later, and a stale loss cannot erase the replacement.
  Initial availability alone does not trigger recovery. The default-network
  callback registration state is exposed in Network diagnostics; failures log
  only the exception class so missing handover monitoring is visible without
  logging network identifiers. Recovery
  is bounded to four attempts with 1, 2, and 4 second
  backoff delays, defined by `RecoveryRetryPolicy`. Recovery jobs carry a
  generation; invalidated jobs cannot clear the busy flag for a newer job. The
  configured 15–60 second initial-handshake timeout changes the displayed state
  to degraded if the first peer response does not arrive; it does not stop the
  tunnel. After a verified handshake, a fixed three-minute freshness window
  allows a quiet peer before the state becomes degraded. The service derives
  disconnected, awaiting-handshake, connected, and degraded states through
  `ConnectionHandshakeStatePolicy`, with boundary cases covered by JVM tests.
  When Android reports a default-network handover while the WireGuard
  interface remains up, OurRoute cycles the active tunnel down and up if
  automatic reconnection is enabled. The pinned `GoBackend` returns early
  when asked to set the same active tunnel/config to `UP`, so repeating that
  call alone would not restart the sockets on the new underlay. The UI stays in
  recovery until a recent peer handshake is observed. A network rebind keeps
  the displayed session start time while a real disconnect resets it; the
  brief tunnel transition is best effort and is not a kill-switch guarantee.
  With automatic reconnection off, OurRoute does not force this restart.
  After process restoration, the active WireGuard config is retained in memory
  so network-change and unexpected-drop callbacks can retry that tunnel.
- `OurRouteTileService` is the Quick Settings entry point. Include-selected
  presets can connect through the tile. Broad routing modes open the dashboard
  so the user sees the all-traffic warning. If a connected preset switch cannot
  tear down the current tunnel, the saved desired-connection flag is restored
  from the observed interface state so service restoration remains consistent.
  Failed disconnect, preset-switch, manual-reconnect, and app-access-withdrawal
  operations synchronously restore the saved connection intent from the
  observed tunnel state, so an active tunnel remains eligible for service
  recovery after process death.
- `MainActivity.refreshApps` is the only foreground launcher-inventory query.
  It requires accepted current Terms and a separately versioned app-list
  disclosure before calling `PackageManager.queryIntentActivities`. The notice
  explains local app-name/package-ID access, preference storage, and that the
  list is not sent to OurRoute. Its acceptance version and timestamp are stored
  locally. Any saved-connection restoration is blocked until the disclosure is
  accepted; the actual PackageManager query is skipped for all-app mode.
  Settings can display or withdraw the consent. Withdrawal requires a
  confirmed WireGuard `DOWN` transition before removing consent, then clears
  the visible app list and blocks connection entry until the user accepts
  again. `ConnectionConsentPolicy` centralizes Terms-before-app-list consent
  ordering for dashboard connection requests, Quick Settings connection, and
  saved-connection restoration; its precedence is covered by JVM tests.
  `ConnectionRestorePolicy` applies that gate before considering saved intent,
  retry preference, or an already-active status. The `UP` callback and each
  automatic recovery attempt recheck both Terms and app-list consent and tear
  the tunnel down if either is stale. App IDs in selections/favorites/presets
  remain local until reset.
- Legal copy is in `TermsAcceptance.kt` and `LegalDocuments.kt`; standalone
  privacy, acceptable-use and risk-disclosure files are in `legal/`. Review the
  code and documents together when updating the versioned legal copy.
- Secondary-display preference stores an Android display name, not its numeric
  ID, because IDs can change. It is applied once when the activity resumes;
  unavailable or renamed screens safely leave the dashboard where it is.

## Security and privacy boundaries

Profile and preset files are encrypted at rest with Keystore keys; the device
determines whether those keys are hardware-backed. `allowBackup` is false, and
legacy and modern Android backup rules explicitly exclude every app storage
domain from cloud, device-to-device, and supported cross-platform transfers;
restored ciphertext without its device-local Keystore key would be unusable.
Preferences, including selected package IDs and settings, are app-private but
not encrypted. No app analytics, ads, telemetry, remote accounts, or external
reporting services are configured. `FLAG_SECURE` is active during config entry,
profile review and QR scanning. System file pickers, keyboards, clipboard
managers and user-selected sharing targets remain outside OurRoute's control.

The diagnostic report contains local connection state, API/app version,
underlying transport class, the default network Android assigns to the
OurRoute app, route-presence booleans, aggregate app count, handshake age and
transfer counters. It excludes configuration text, keys, endpoint/DNS
addresses, app names and package identifiers. Network diagnostics show the
configured endpoint and DNS locally. The app-path indicator checks
`ConnectivityManager.activeNetwork` and `NetworkCapabilities.TRANSPORT_VPN`;
it reports only OurRoute's own default network and makes no remote probe. It
does not verify another selected app's route or its observed public IP. No
synthetic ping, jitter or packet-loss figures are generated: those metrics are
not currently measured. Connect-to-first-handshake timing includes local
setup and is not endpoint RTT or game-server latency.

## Platform limits and unverified work

Android may revoke or stop VpnService, terminate the service, or permit selected
apps to return to the normal network. Automatic retry and Connection Guard are
best effort, not a kill switch. Always-on lockdown is not enabled because it
can block unselected apps. Android itself supports per-app allow/disallow lists
for always-on VPN, so those routing modes are not inherently incompatible.
OurRoute currently opts out because it does not yet register the WireGuard
backend's `AlwaysOnCallback` to restore its saved profile and app rules when
Android starts the VPN service, and its regular disconnect controls do not yet
respect system-managed always-on state. Do not remove the manifest opt-out until
system-start restoration is consent-gated and tested, app/Quick Settings
controls respect Android's ownership of the connection, and the behavior is
verified with and without lockdown. Android lockdown can block traffic for
apps outside an included-app allowlist, as well as all other non-VPN traffic.
See the official [Android VPN lifecycle and per-app routing guide](https://developer.android.com/develop/connectivity/vpn)
and [WireGuard GoBackend callback](https://github.com/WireGuard/wireguard-android/blob/master/tunnel/src/main/java/com/wireguard/android/backend/GoBackend.java).
System and device-specific restrictions can change display behavior, process
restoration, background execution and controller navigation.

The AYN Thor runs Android 13. Earlier checks covered include-selected flows,
profile import, Quick Settings, preset storage, and a separate dual-display
gaming layout. The latest data-preserving instrumentation run passed all 22
tests and left the VPN off. A preceding Gradle connected-test run removed the
app installation and its private data; the app is now installed fresh, so the
previous on-device profile, settings, and acceptance state were not preserved.
The latest run does not verify real VPN traffic in exclude/all-app modes or on
Android 15 and 16. D-pad key-event focus was smoke-checked on the terms dialog,
but a physical controller and full-screen traversal still need hardware checks.
GameNative's individual games, Phase 3 broad-mode VPN traffic, network switching
recovery, and the diagnostic share UI also need dedicated checks.

The optional app lock uses AndroidX BiometricPrompt with Android biometrics or
device screen credential. The native prompt handles authentication; app state
stores only whether the lock is enabled. `FLAG_SECURE` protects screenshots and
recent-task snapshots while enabled. An active VPN service stays independent of
the UI lock, while Quick Settings cannot start a new connection until the app is
unlocked. Device-level authentication and lifecycle behavior need hardware tests.

## Release blockers

- Android module dependency versions are locked and artifact checksums are
  verified by Gradle. Update the lock and verification files only alongside a
  reviewed dependency change and refreshed license inventory.
- Public distribution needs a monitored privacy contact, a stable public
  privacy-policy URL, legal review for the publisher's jurisdiction, and
  completed Play Console policy and Data safety declarations.
- Google Play review must determine the app's VpnService eligibility and accept
  its listing disclosure. See `DEPENDENCY_AUDIT.md` for policy references.
- No production signing credentials are configured. Gradle accepts all four
  signing values through local properties or environment variables and fails
  on partial configuration; without them `assembleRelease` and the release
  script produce an unsigned APK. Keep signing credentials in local secure
  Gradle properties or CI secrets and never commit them. The GitHub workflow
  deliberately receives no signing secrets.
- The runtime dependency set has been scanned with OSV-Scanner 2.7.1, which
  reported no known advisories for the 109 locked release runtime coordinates
  on 5 December 2026. This is not an independent security penetration test or
  a scan of every build/test toolchain dependency; see `DEPENDENCY_AUDIT.md`.
- Biometric app lock is a convenience privacy barrier, not protection against a
  compromised device or privileged malware.
