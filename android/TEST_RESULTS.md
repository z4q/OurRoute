# Android test results

## Phase 3 acceptance status — 6 December 2026

This matrix summarizes current evidence rather than treating source code or a
successful build as proof of platform behavior.

| Phase 3 area | Status and evidence |
| --- | --- |
| Privacy, security, and legal | **Implemented; publisher review remains.** Versioned Terms and app-list consent, local privacy/use/risk documents, Keystore-backed encrypted profile/preset storage, backup exclusions, secure-window import surfaces, and sanitized-report tests are present. A public privacy-policy URL, monitored privacy contact, jurisdiction-specific legal review, and Play Console declaration need the publisher. |
| Routing presets | **Implemented; core flow verified.** Encrypted preset CRUD/migration and validation have JVM/instrumentation coverage. An AYN Thor run verified a selected-app preset connecting and launching Chrome after a WireGuard handshake. Other profiles, edit/migration edge cases, and failure paths still need broader device coverage. |
| App-routing modes | **Implemented; live evidence is partial.** Include/exclude/all policy construction and empty-include safeguards have unit tests. Independent probes verified selected versus unselected IPv4/DNS behavior for include-selected. Live exclude-selected and all-app traffic behavior has not been verified on a device. |
| Connection state and recovery | **Implemented; recovery evidence is partial.** State, consent, timeout, retry, stale-job, and callback-order policies have JVM tests. Thor evidence covers one VPN revocation and one app-process death; emulator evidence covers selected/unselected traffic across one airplane-mode interruption. Other network handovers, force-stop/reboot, repeated failure, and the new callback-order behavior need device runs. Recovery is explicitly best effort, not a kill switch. |
| Gaming and handheld support | **Implemented; device coverage is partial.** Handshake-gated launch and live tunnel stats are implemented. The AYN Thor showed portrait/landscape layouts and kept the VPN up while moving the dashboard between its displays. Full physical-controller traversal, GameNative behavior, and additional handhelds remain unverified. |
| Statistics and diagnostics | **Implemented with stated limits.** Handshake age, tunnel-wide byte/rate counters, configured endpoint/routes/DNS, local network-path classification, and sanitized export are present and unit-tested. Connect-to-first-handshake time is not endpoint RTT or game latency. The app does not claim packet RTT, jitter, packet loss, or per-app throughput. |
| Quick Settings | **Implemented; core device flow verified.** JVM presentation policies cover connection states and consent/setup priority. AYN Thor testing verified tile connect/disconnect and visible status changes. Other Android versions and vendor SystemUI behavior remain device-specific. |
| Settings and appearance | **Implemented; partial visual coverage.** Recovery, timeout, routing defaults, themes, secondary-display preference, app lock, data reset, support, and legal sections are present. Portrait/landscape and secondary-display behavior have some Thor evidence; full accessibility and vendor-specific review remains. |
| Build and release | **Locally verified.** Unit tests, lint, debug/instrumentation/release builds, reproducible local APK hashes, OSV runtime scan, workflow syntax/actionlint, release packaging, and bundle checksums have passed. Hosted GitHub workflow execution is unverified. The current release APK is unsigned because publisher signing credentials are unavailable. |
| Documentation and licensing | **Present and locally packaged.** User/developer guides, architecture notes, test results, dependency audit, privacy/legal documents, third-party notices, and checksummed APK bundle are included. The complete bundle must accompany redistribution. |
| Required validation | **Partial by design of current environment.** Existing AYN Thor and Android 16 emulator results are recorded below. No device is currently visible to ADB, so the newest network callback policy and remaining hardware scenarios could not be exercised in this run. |

## 6 December 2026 — Android toolchain and dependency upgrade

- Updated AGP to 9.4.1, Gradle to 9.6.0, Kotlin/Compose compiler plugin to
  2.5.0, Compose BOM to 2026.12.00, and Lifecycle Runtime KTX to 2.11.1.
  Migrated from `org.jetbrains.kotlin.android` to AGP's built-in Kotlin
  support. Compile SDK is API 37.2; target SDK remains 36.
- Regenerated the app dependency lock and SHA-256 verification metadata and
  refreshed `RUNTIME_COMPONENTS.txt` to 118 release runtime coordinates.
  Added an explicit Compose Material icon-core dependency used directly by the
  UI. Fixed configuration-aware Compose string lookup findings surfaced by
  the newer lint checks.
- A clean build with metadata-generation flags passed unit tests, lint, debug,
  instrumentation-test, and R8-shrunk unsigned release APK tasks. Repeated the
  same clean build without generation flags; it also passed.
- `scripts/verify-reproducible-build.sh` produced byte-identical debug and
  unsigned release APKs in this environment. Debug SHA-256:
  `04629b8e25677c37e8c83772d5b532969fc86c7373fd2a267c2ae35d180033fb`;
  unsigned release SHA-256:
  `f0b8f5a67a9aadbf16adcc91bf7d37b4fdaebfc28eb7f8b57e23e9027816183c`.
- Local ADB showed no connected device or emulator. On GitHub, the first clean
  build exposed a missing Linux AAPT2 verification checksum and the dependency
  scan exposed an artifact path rooted incorrectly; both were fixed. The
  updated build, workflow lint, and OSV scan pass. The emulator runner cannot
  install `platforms;android-37` from its SDK channel, so hosted instrumentation
  coverage is limited to API 35/36 while the app compiles against API 37.2.
  API 35/36 emulator tests and reproducible-build checks are still running.

### Remaining external or device-side checks

- Connect a supported Android device to run the pending live exclude/all-app,
  network-callback ordering, API 15/16, three-button navigation, full
  controller, multi-display lifecycle, and broader recovery scenarios. The
  recorded AYN Thor/emulator results cover specific test cases, not every
  Android build or device.
- Run the updated GitHub Actions workflows on the configured repository and
  verify hosted artifacts, emulator jobs, and SARIF upload behavior.
- The publisher must provide and protect the production signing identity,
  confirm developer-verification registration, provide a stable public privacy
  policy/contact, complete legal review and Play declarations, and obtain the
  platform's distribution decision. These tasks cannot be established by a
  local build.
- Always-on VPN remains disabled until system-start restoration is connected
  to saved-profile and consent checks and its behavior with split routing and
  lockdown is validated. The app does not claim measured RTT, jitter, or packet
  loss because its direct diagnostic path would not establish selected-app
  traffic latency.

## 6 December 2026 — Test network handover callback ordering

- Extracted Android's default-network callback bookkeeping into
  `DefaultNetworkObservationPolicy` and wired the foreground service to it.
  A replacement network triggers rebind whether it arrives before or after the
  old network's loss callback; a late loss for the old network cannot clear the
  new default. Initial availability and repeated callbacks for the same
  network do not trigger a redundant reconnect.
- Added five JVM cases for initial availability, replacement-before-loss,
  loss-before-replacement, stale loss after replacement, and duplicate
  availability.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 104 JVM tests passed with 0 failures, errors, or skips;
  lint reported 0 errors and 3 warnings; debug, instrumentation-test, and
  R8-shrunk unsigned release APKs built successfully.
- `adb devices -l` showed no connected device or emulator. The policy is
  covered on the JVM, but actual Android callback delivery, Wi-Fi/cellular
  handover, and VPN socket recovery were not exercised in this run. Release
  signing credentials and hosted GitHub Actions results remain unavailable or
  unverified.

## 6 December 2026 — Current full Android build validation

- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: the build completed successfully. All 99 JVM tests passed
  with 0 failures, errors, or skips. Lint reported 0 errors and 3 warnings:
  available Compose BOM and Lifecycle updates, plus the launcher icon
  silhouette warning.
- Debug APK, Android instrumentation-test APK, and R8-shrunk unsigned release
  APK were built. This compiles the instrumentation suite but does not execute
  it. `adb devices -l` showed no connected device or emulator, so no live VPN,
  package-routing, UI, or hardware test was performed in this run.
- Gradle emitted the existing SDK XML v4 compatibility warning because the
  installed command-line tools do not understand that metadata version. It did
  not prevent build or test completion.
- The README source map and connection-flow section were updated in the
  repository root. The Android guide and source were unchanged in this
  documentation pass. Release signing credentials and hosted GitHub Actions
  results remain unavailable/unverified.

## 6 December 2026 — Recheck unit tests, lint, and workflow syntax

- Ran `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug`: all 99 JVM tests passed with 0 failures, errors, or skips; lint
  reported 0 errors and 3 warnings. The warnings are newer Compose BOM and
  Lifecycle versions being available, plus the launcher icon silhouette.
- Parsed both GitHub Actions workflow files as YAML and ran `git diff --check`;
  both checks passed. This is a syntax check only; the GitHub workflows have
  not run on hosted runners.
- Ran actionlint v1.7.7 against both workflow files; it exited successfully
  with no findings. This does not replace a hosted GitHub Actions run.
- Added a dedicated workflow-lint job to Android CI and changed its path filters
  so edits anywhere under `.github/workflows/` trigger CI. Verified actionlint
  v1.7.12 against all workflow files with no findings and checked the official
  Linux release archive against its published SHA-256. The Linux binary could
  not execute on this macOS host; the source-built Go command provided the
  semantic lint result. The Android build/artifact job depends on this check.
  Hosted execution remains unverified.
- Replaced the direct OSV Docker action with Google's pinned reusable workflow:
  the filtered runtime lock now passes between prepare/scan jobs as a
  one-day artifact, and the reusable workflow generates and uploads SARIF.
  Code-scanning upload is disabled for pull-request events so fork PRs do not
  require write permissions; vulnerability findings still fail the scan. This
  behavior is source- and actionlint-reviewed but needs a hosted run to verify.
  The actionlint 1.7.12 run passed after this change. Runtime-lock exporter
  tests passed 4/4; a fresh OSV-Scanner 2.7.1 CLI run scanned the same filtered
  lock, found all 109 runtime packages, and reported no known issues.
- `adb devices -l` showed no connected Android device, so this run adds no
  instrumentation or live VPN traffic evidence. The Gradle command also
  emitted the existing SDK XML v4 compatibility warning.
- Rechecked Android's developer-verification timeline against Google's
  19 November 2026 update and revised `DEPENDENCY_AUDIT.md`: it now records the
  January 2027 broader rollout and current participating distributors. The
  app's production signing identity and registration still need publisher-side
  verification.

## 6 December 2026 — Rebuild the current Android distribution bundle

- Updated coroutines Android to 1.11.0 and Lifecycle Runtime KTX to 2.10.0,
  regenerated `app/gradle.lockfile` and `gradle/verification-metadata.xml`, and
  ran the full clean validation with and without metadata-generation flags.
  Both builds passed all 99 JVM tests with 0 failures, errors, or skips; lint
  reported 0 errors and 3 warnings; debug, instrumentation-test, and R8-shrunk
  unsigned release APKs built. The remaining warnings are the Compose BOM
  update notice, Lifecycle update notice, and launcher-icon silhouette.
- Kept Compose BOM 2025.08.00 and Lifecycle 2.10.0 for the API 36 / AGP 8.13
  baseline: trial upgrades to Compose BOM 2026.11.01 and Lifecycle 2.11.1
  require API 37 or newer and newer AGP; the Lifecycle trial failed AAR
  metadata validation. A trial Kotlin plugin 2.4.20 build made D8/R8 8.13.6
  emit Kotlin metadata rewrite errors, so the plugin remains at 2.2.10. The
  [official Compose release notes](https://developer.android.com/blog/posts/jetpack-compose-november-2026-release)
  list the newer SDK requirement; the [Lifecycle release notes](https://developer.android.com/jetpack/androidx/releases/lifecycle)
  describe the stable releases. D8/R8 requirements are listed in Google's
  [Kotlin compatibility table](https://developer.android.com/build/kotlin-support).
- Ran `./scripts/verify-reproducible-build.sh`: two clean debug and unsigned
  release builds were byte-identical in this Apple silicon / Gradle 8.14.8
  environment. Debug APK SHA-256:
  `fda458ba30b6c419594710aff086f7aca9581cf2026abcc4bb90666171b14adf`;
  unsigned release APK SHA-256:
  `b4016ff3189dfdfd770f984e95f4ee99ccdc7b5097aa9fa207360b68a64dc98a`.
- Updated `scripts/package-release.sh` to clean before packaging. Its debug and
  unsigned release APKs now match the reproducibility run byte-for-byte.
  Verified all 21 entries in `dist/OurRoute-Android-0.2.7/SHA256SUMS` and
  compared the bundled README, test record, and dependency audit byte-for-byte
  with their Android source copies.
- The release APK remains unsigned because no release signing credentials are
  configured. `adb devices -l` showed no attached device, so this run provides
  no new instrumentation or live VPN-routing evidence. Hosted GitHub Actions
  jobs remain unverified because the workflows have not run remotely.
- Reviewed the dependency-scan workflow against the current OSV-Scanner Action
  documentation and granted only `contents: read`, `actions: read`, and
  `security-events: write`, which the action documents for SARIF upload. The
  workflow still needs a hosted run to verify GitHub code-scanning integration.

## 6 December 2026 — Automate clean-build reproducibility check

- Added `scripts/verify-reproducible-build.sh`, which runs two clean debug and
  unsigned release builds, hashes both APKs with a portable SHA-256 utility,
  and fails on byte differences. Added a separate, pinned-action CI job and
  documented the environment-specific meaning of the result.
- Manually ran the same two clean builds with Gradle 8.14.8 on this Apple
  silicon Mac. Both builds succeeded and produced identical hashes: debug
  `fda458ba30b6c419594710aff086f7aca9581cf2026abcc4bb90666171b14adf` and
  unsigned release
  `b4016ff3189dfdfd770f984e95f4ee99ccdc7b5097aa9fa207360b68a64dc98a`.
- The repository's current HEAD has no hosted workflow runs, so this new GitHub
  Actions job has not been executed remotely. Cross-platform reproducibility
  and signed-release reproducibility remain unverified.

## 6 December 2026 — Verify clean APK reproducibility

- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  assembleDebug assembleRelease` twice on the same Apple silicon Mac with
  Gradle 8.14.8 and the checked-in dependency verification metadata. Both clean
  builds completed successfully and produced byte-identical APKs:
  - Debug: `fda458ba30b6c419594710aff086f7aca9581cf2026abcc4bb90666171b14adf`
  - Unsigned release: `b4016ff3189dfdfd770f984e95f4ee99ccdc7b5097aa9fa207360b68a64dc98a`
- This verifies repeatability in this workspace and toolchain. It does not
  establish byte-for-byte reproducibility on other operating systems, JDKs,
  Android SDK installations, or release-signing identities. No device was
  connected, and instrumentation tests were not run as part of these builds.

## 6 December 2026 — Unify VPN connection consent gates

- Added `ConnectionConsentPolicy` and routed dashboard connection requests,
  Quick Settings connections, and saved-connection restoration through the
  same Terms-before-app-list consent ordering. Existing UI prompts and service
  shutdown behavior remain entry-point-specific; the shared policy decides
  which consent must be satisfied first.
- Added unit coverage for Terms priority, the app-list gate, and the allowed
  case. Re-ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 99
  JVM tests passed with 0 failures, errors, or skips; lint reported 0 errors
  and 4 warnings; debug, instrumentation-test, and R8-shrunk unsigned release
  APKs built successfully. ADB reported no connected device, so the
  instrumentation APK was built but not run.

## 6 December 2026 — Upgrade the verified Gradle wrapper

- Updated the wrapper from Gradle 8.13 to 8.14.8 and pinned the binary
  distribution SHA-256 published by Gradle. Gradle 8.14.8 release notes list
  security fixes; the Android Gradle Plugin remains at 8.13.0 and the locked
  app dependency set is unchanged.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease` with the
  updated wrapper. All 96 JVM tests passed with 0 failures, errors, or skips;
  lint reported 0 errors and 4 warnings; debug, instrumentation-test, and
  R8-shrunk unsigned release APKs built successfully.
- ADB reported no connected device, so instrumentation tests were not run.
  Release signing credentials are unavailable. The wrapper download passed
  its configured checksum validation.

## 6 December 2026 — Migrate Kotlin JVM target configuration

- Replaced the deprecated `android.kotlinOptions` setting with Kotlin's typed
  `compilerOptions.jvmTarget` DSL while retaining JVM 17 bytecode to match the
  Java compile target. The Kotlin Gradle plugin deprecation warning no longer
  appears in the build output.
- Re-ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 96
  JVM tests passed with 0 failures, errors, or skips; lint reported 0 errors
  and 4 warnings; debug, instrumentation-test, and R8-shrunk unsigned release
  APKs built. There is still no Android device attached, and release signing
  credentials remain unavailable.

## 6 December 2026 — Show handshake state in Quick Settings

- Extracted Quick Settings subtitle selection into a testable policy. The tile
  now distinguishes a verified connection, a tunnel awaiting its first peer
  handshake, a degraded active tunnel, reconnection, interruption, and failure
  instead of showing the generic “Tunnel active” status for both waiting and
  degraded states. Current Terms, app-list consent, app lock, and in-progress
  actions retain priority over connection status.
- Android 8–9 do not expose `Tile.subtitle`; these versions now put the state
  in the tile label. Android 10+ retain the fixed OurRoute label and show the
  state in the subtitle.
- Added API 28 and API 29 boundary tests for the label/subtitle presentation
  policy so minimum-supported Android versions do not silently lose status.
- Added JVM coverage for consent and lock priority plus all connection-state
  mappings. This verifies status selection only; the AYN Thor is not attached
  in this validation run, so the expanded tile subtitle presentation has not
  been rechecked on-device.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`:
  all 96 JVM tests passed with 0 failures, errors, or skips; lint reported
  0 errors and 5 warnings; debug, instrumentation-test, and R8-shrunk unsigned
  release APKs built successfully. ADB reported no connected device, so the
  instrumentation APK was built but not run. Release signing credentials are
  unavailable.

## 6 December 2026 — Clarify handshake timeout and freshness behavior

- Settings now labels the 15–60 second control as the **initial handshake
  timeout** and explains how expiry marks the tunnel degraded. The screen also
  states that a later quiet peer can remain recent for up to three minutes,
  recovery is bounded, and the timeout is not a traffic-protection guarantee.
- Extracted the existing three-minute handshake-freshness rule into a named
  policy and added tests for no handshake, inside-window, exact stale boundary,
  and existing future-timestamp behavior. Updated the Android user and
  architecture guides to distinguish the initial wait from later peer
  freshness.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`:
  all 85 JVM tests passed with 0 failures, errors, or skips; lint reported
  0 errors and 5 warnings; debug, instrumentation-test, and R8-shrunk unsigned
  release APKs built successfully. ADB reported no connected device, so the
  instrumentation APK was built but not run. Release signing credentials are
  unavailable.

## 6 December 2026 — Limit scheduled vulnerability scan to shipped dependencies

- Removed the repository-directory target from the OSV-Scanner action input.
  It now scans only the generated lock containing `releaseRuntimeClasspath`
  dependencies, rather than also discovering the unfiltered Gradle lock and
  test/build-only dependencies.
- Ran the runtime-lock exporter tests: all 4 passed. Exported the current
  Gradle lock and confirmed it contains 109 release-runtime dependency
  coordinates. Ran OSV-Scanner 2.7.1 against that exact lockfile using
  `go run github.com/google/osv-scanner/v2/cmd/osv-scanner@v2.7.1 scan source
  --lockfile=app/build/osv/gradle.lockfile`; it found 109 packages and no known
  issues. The GitHub workflow itself has not yet run remotely, so hosted action
  execution and SARIF upload remain unverified. The workflow configuration
  follows the action's documented scan-specific-lockfile input.

## 6 December 2026 — Prevent hardcoded Compose UI copy

- Added a JVM source audit that scans Android Kotlin sources for literal text
  passed to Compose `Text`, accessibility `contentDescription`, and common
  Android text/notification setters. The only allowlisted text literal is the
  gaming controller glyph, which is an icon. This protects the existing
  string-resource localization approach from regressions.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain clean testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`:
  all 81 JVM tests passed with 0 failures, errors, or skips; lint reported
  0 errors and 5 warnings; debug, instrumentation-test, and R8-shrunk unsigned
  release APKs built successfully. ADB reported no connected devices, so the
  instrumentation APK was built but not run. The release APK is unsigned
  because production signing credentials are not configured.
- Ran `./scripts/package-release.sh` and verified every entry in
  `dist/OurRoute-Android-0.2.7/SHA256SUMS`: all 21 files matched their SHA-256
  digests. The bundle contains debug and unsigned release APKs with the
  supporting documentation, notices, dependency locks, and source archive.
- The audit checks source patterns and does not prove translated locale quality
  or runtime layout in other languages. English remains the only shipped UI
  language.

## 6 December 2026 — Report OurRoute's assigned network path

- Added a local diagnostic using `ConnectivityManager.activeNetwork` and
  `NetworkCapabilities.TRANSPORT_VPN` to show whether Android currently
  assigns OurRoute itself to the VPN network, the normal network, no network,
  or an unknown path. A default-network callback refreshes the result while
  the diagnostics screen is open. The sanitized diagnostic report includes
  the same path category. No external request is made.
- Added unit tests for all four classification results and extended the
  sanitized-report test to confirm the path is reported without app IDs,
  server addresses, or WireGuard configuration secrets.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 80
  JVM tests passed (0 failures, errors, or skips); lint had 0 errors and
  5 warnings; debug, instrumentation, and R8-shrunk unsigned release APKs
  built successfully.
- No Android device is attached, so behavior of `activeNetwork` under the
  device's per-app VPN routing and the live callback refresh remain unverified
  on hardware. This local category does not verify another app's traffic or
  public IP; perform an app-specific network test for that. Release signing
  credentials are unavailable.

## 6 December 2026 — Show the observed state in the VPN notification

- Replaced the generic foreground-service notification text with localized
  state-specific status. The text follows the same state machine as Home and
  Quick Settings, and marks the tunnel as connected only after the app's
  handshake verification. It contains no profile name, endpoint, or selected
  package names.
- Added a `snapshotFlow` observer owned by the foreground service so status
  updates continue when the activity is not visible. Notification permission
  revocation is handled without crashing the service. Added unit coverage for
  all eight connection states and removed the obsolete generic status string.
- Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 79
  JVM tests passed with 0 failures, errors, or skips; lint had 0 errors and
  5 warnings; debug, instrumentation, and R8-shrunk unsigned release APKs
  built successfully.
- No Android device is attached. The notification drawer presentation,
  Android 13+ notification-denial behavior, lock-screen privacy, and vendor
  notification differences were not verified on hardware. Release signing
  credentials are unavailable.

## 6 December 2026 — Preserve active sessions with recovery disabled

- Changed restore decision precedence so a busy connection operation or an
  active tunnel is never stopped solely because automatic reconnection is now
  disabled. The preference only suppresses restoring an inactive saved
  connection.
- When restoration is suppressed, OurRoute now commits the cleared reconnect
  request on an I/O dispatcher before stopping the service. If persistence
  fails, it surfaces an actionable error and leaves any existing service alone
  rather than stopping with a stale saved request that could trigger an
  unwanted restoration.
- Added JVM tests for busy and connected sessions with automatic reconnection
  disabled. Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 78
  JVM tests passed (0 failures, errors, or skips); lint reported 0 errors and
  5 warnings; debug and instrumentation APKs compiled, and the R8-shrunk
  unsigned release APK built successfully.
- `adb devices -l` reported no connected device. The instrumentation APK was
  not run on hardware; Android service restart behavior and preference-write
  failure handling remain unverified on a device. Release signing credentials
  are not configured.

## 6 December 2026 — Restore saved tunnel when dashboard opens

- Removed `MainActivity.onCreate` logic that cleared `desired_connected` whenever
  process memory started disconnected. That state is normal after Android kills
  OurRoute and could erase the intent before the sticky service or Quick
  Settings tile restored it.
- On activity resume, a new pure policy requests restoration only when a saved
  connection exists, no connection operation is busy, no tunnel is active, and
  the connection state is disconnected, interrupted, or failed. Connecting,
  awaiting-handshake, connected, degraded, and reconnecting states do not start
  a competing restore. The existing restore path still enforces current Terms,
  app-list consent, automatic-reconnect preference, VPN permission, and the
  saved profile/routing configuration.
- Added JVM cases for process-death restoration eligibility and for skipping
  missing, active, busy, handshake, degraded, and reconnecting states. This
  covers the activity decision only, not Android service scheduling or real
  process death.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 77 JVM tests passed with 0 failures, errors, or skips;
  lint completed with 0 errors and 5 warnings; debug, instrumentation-test,
  and R8-shrunk unsigned release APKs built successfully. The warnings are
  dependency/plugin update notices and the launcher-icon shape suggestion.
- `adb devices -l` reported no connected device. Instrumentation tests compiled
  but did not run, so restoration after process death and dashboard re-entry
  remain unverified on hardware. The release APK is unsigned because signing
  credentials are not configured.

## 6 December 2026 — Persist reconnect intent before tunnel operations

- The dashboard, Quick Settings tile, and manual reconnect now commit
  `desired_connected` synchronously on `Dispatchers.IO` before starting,
  stopping, or cycling the WireGuard backend. Preset switching and app-list
  access withdrawal also persist the disconnected intent before taking the
  tunnel down. If the commit fails, the requested tunnel operation is not
  started. This closes both the stale-false and stale-true windows that could
  otherwise trigger an unwanted disconnect or restoration after Android kills
  the process immediately after a user action.
- Dashboard/tile connection failures and service restoration/recovery failures
  now also synchronously clear reconnect intent before stopping the service,
  so a failed attempt does not rely on a deferred preference write to prevent
  an automatic retry after process death.
- Added an instrumentation test that verifies synchronous commits for both
  connect and disconnect intent. It compiled into the instrumentation APK but
  could not run because `adb devices -l` reported no attached device. The test
  does not simulate abrupt process death or prove that Android restarts the
  service; those remain device/runtime checks.
- `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` passed: 74 JVM tests, 0 failures/errors/skips; lint reported
  0 errors and 5 warnings; debug, instrumentation-test, and R8-shrunk unsigned
  release APKs built. Warnings are dependency/plugin update notices and the
  launcher-icon shape suggestion. Android SDK XML and native-library strip
  messages were separate non-failing toolchain notices.

## 5 December 2026 — Verify bounded network-recovery backoff

- Confirmed `RecoveryRetryPolicy` allows four total tunnel attempts per
  recovery job: an immediate attempt followed by delays of 1, 2, and 4 seconds.
  `RecoveryRetryPolicyTest` verifies the exact schedule, rejects an out-of-range
  attempt, and verifies that a newer operation or requested disconnect
  invalidates an older retry job. `Connection.scheduleRecovery` applies that
  policy to network rebinds and unexpected tunnel recovery. The separate stale
  handshake guard remains capped at two recovery jobs per continuous episode.
- The first incremental validation stopped before tests because stale generated
  resources under `app/build` included a duplicate file named
  `data_extraction_rules 5.xml`. A clean rebuild removed generated outputs and
  resolved the collision; no source resource was changed.
- `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` then passed: 74 unit tests, 0 failures/errors/skips; lint
  reported 0 errors and 5 warnings; debug, instrumentation-test, and
  R8-shrunk release APKs built. The five lint warnings are dependency/plugin
  update notices and the launcher-icon shape suggestion; the local SDK XML
  compatibility and native-library strip messages are separate build notices.
- `adb devices -l` listed no device, so instrumentation tests were compiled but
  not executed, and retry timing, network handover, traffic continuity, and
  peer recovery were not validated on Android hardware. The release APK is
  unsigned because no signing credentials were configured.

## 5 December 2026 — Require confirmation before broad app routing

- Found the existing broad-routing warning dialog had no caller. Connections
  using exclude-selected or all-app mode could proceed without showing its
  explanation. Routed app-initiated broad-mode connections, including preset
  activation, through the confirmation dialog; include-selected remains direct.
- Preset activation controls were disabled while connected, making the existing
  safe-switch confirmation unreachable. Enabled switch requests during an active
  tunnel while keeping preset edits disabled; labels now say Switch or
  Switch & launch. The existing confirmation warns about interruption before
  the old tunnel is brought down.
- Added unit coverage that only the two broader routing modes require
  confirmation. Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 74 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors and 5 warnings, and debug, instrumentation-test, and
  R8-shrunk release APKs built. No Android device was attached, so the dialog
  interaction and real traffic behavior remain unverified on hardware.

## 5 December 2026 — Reflect preset activation work in the Home controls

- Confirmed `usePreset` already blocks activation while profile work or a VPN
  operation is busy. Updated Home quick-connect controls to show disabled state
  during profile work as well, matching the existing internal guard.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleRelease`: all 73 JVM tests
  passed (0 failures, errors, or skips), lint reported 0 errors and 5 warnings,
  and the debug and R8-shrunk release APKs built successfully. This UI state
  change was build-validated; physical interaction was not tested because no
  Android device is attached.

## 5 December 2026 — Preserve VPN recovery intent after failed disconnect

- Found that the Quick Settings tile cleared `desired_connected` before
  disconnecting but did not restore it if WireGuard rejected the disconnect.
  The tile could then leave an active tunnel without saved recovery intent.
  Centralized a synchronous preference write based on observed tunnel state and
  applied it to tile/dashboard disconnects, preset-switch failures, manual
  reconnect failures, and app-access-withdrawal failures.
- Added an instrumentation test for restoring both connected and disconnected
  desired states while preserving the test device's prior preference value.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors and 5 warnings, and debug, instrumentation-test, and
  R8-shrunk release APKs built. The new instrumentation test compiled but could
  not be executed because `adb devices -l` showed no connected device.

## 5 December 2026 — Keep the runtime inventory in sync automatically

- Extended the Gradle lock exporter to also generate the sorted in-app runtime
  component list. Android CI now refreshes the inventory before building, and
  the release packager regenerates it before rebuilding both APKs. Added a
  regression test that verifies filtering, sorting, and runtime-only output.
- Ran all four exporter unit tests, Python compilation, and `bash -n` on the
  release packager successfully. Regenerated the current 109-coordinate runtime
  inventory and reran OSV-Scanner 2.7.1: no known issues were reported.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors and 5 warnings, and debug, instrumentation-test, and
  R8-shrunk release APKs built. Direct APK inspection confirms both APKs bundle
  the same 109-line inventory as the lock-derived source asset.
- Instrumentation tests compiled but were not run because no ADB device is
  attached. The release APK remains unsigned. SDK XML compatibility and native
  library strip notices remain environmental build warnings.

## 5 December 2026 — Refresh AndroidX and verify the runtime dependency set

- Updated `activity-compose` to 1.13.0 and AndroidX Test runner/JUnit to 1.7.0
  and 1.3.0. Regenerated Gradle dependency locks and SHA-256 verification
  metadata; runtime transitives now resolve to AndroidX Core 1.18.0, Lifecycle
  2.9.4, SavedState 1.3.3, and NavigationEvent 1.0.0.
- Regenerated `RUNTIME_COMPONENTS.txt` from the 109 locked
  `releaseRuntimeClasspath` coordinates. Ran pinned OSV-Scanner 2.7.1 locally
  against that generated lock: it scanned all 109 packages and reported no
  known issues. Maven license metadata and the two POMs without a license field
  were reviewed; notices remain bundled in the app.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors and 5 warnings, and debug, instrumentation-test, and
  R8-shrunk release APKs built. The remaining warnings are two Gradle/plugin
  version notices, two dependency update notices, and the launcher-icon shape
  suggestion. The SDK XML compatibility warning and native-library strip
  notices did not fail the build.
- Rebuilt the complete versioned release bundle and verified every entry in
  `SHA256SUMS`. The instrumentation APK compiled but was not run because
  `adb devices -l` showed no attached device. The release APK remains unsigned.

## 5 December 2026 — SharedPreferences lint cleanup and clean regression build

- Replaced safe `SharedPreferences.edit().apply()` chains with the AndroidX
  KTX `edit {}` extension while keeping them asynchronous. Consent recording
  and app-data reset still use explicit synchronous `commit()` because their
  callers depend on the commit result before continuing.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips);
  lint reported 0 errors and 8 warnings; debug, instrumentation-test, and
  R8-shrunk unsigned release APKs built successfully.
- The 8 lint warnings are 5 stable dependency update notices, Gradle and
  Kotlin/coroutines version notices, and the launcher-icon shape suggestion.
  The SDK XML schema warning and inability to strip `libwg-go.so` were also
  reported by the local toolchain but did not fail the build.
- Instrumentation tests were compiled but not run because no ADB device was
  attached and no emulator was started. This run does not establish runtime
  behavior on hardware or a live VPN server. The release APK remains unsigned.

## 5 December 2026 — Reduce Compose and Kotlin warnings

- Renamed five private composables to PascalCase and changed seven observable
  `Long` values from boxed Compose state to `mutableLongStateOf`. This removes
  the five Compose naming warnings and seven autoboxing hints without changing
  routing or connection behavior.
- Marked enum resource IDs explicitly on constructor parameters and getters,
  removing Kotlin's annotation-target migration warnings. Used Android KTX
  `String.toUri()` for the project release link.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors and 0 hints (44 existing warnings), and debug,
  instrumentation-test, and R8-shrunk release APKs built. Lint warnings are
  dependency update notices, SharedPreferences KTX suggestions, and the
  launcher-icon shape warning. The remaining SharedPreferences KTX warnings
  include several synchronous `commit()` paths, which were left unchanged to
  preserve their explicit durability checks.
- The instrumentation APK was compiled but not run because no Android device
  is attached. The release APK remains unsigned.

## 5 December 2026 — Clarify network diagnostic evidence

- Renamed the diagnostic section to **WireGuard peer response** and changed
  its result wording to say that a peer handshake was observed or remains
  unverified. The configured endpoint address is shown separately; the screen
  does not claim to run a generic endpoint ping.
- Clarified that connect-to-first-handshake is setup-response time, not packet
  RTT or game-server latency. WireGuard counters/rates are tunnel-wide rather
  than per-app throughput. OurRoute does not measure jitter or packet loss,
  and its own DNS/IP requests would use its direct network path rather than the
  selected-app tunnel.
- This is a UI wording change. The prior AYN Thor probes are the available
  selected/unselected routing evidence; no new device test was possible because
  `adb devices -l` showed no attached device. The local builds and source review
  do not establish endpoint reachability or per-app leak behavior by themselves.
- Re-ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed, lint reported 0 errors (50 warnings
  and 7 hints), and debug, instrumentation-test, and release APKs built. The
  release remains unsigned; the instrumentation APK compiled but was not run.

## 5 December 2026 — Keep import and timing messages localizable

- Removed the English-only handshake response formatter; Gaming, profile
  benchmarks, and diagnostics now use the localized Android resources for
  measured values and the “not measured” state.
- Removed duplicate English messages from typed WireGuard validation
  exceptions. Pasted configurations now show the same resource-backed,
  actionable validation reason as file and QR imports. QR-image decode failures
  use an error type carrying a resource ID; arbitrary configuration/parser
  messages remain hidden so imported private data cannot leak through errors.
- Added an instrumentation case asserting that an unreadable QR image maps to
  its localized message resource. The final hardcoded-visible-text source scan
  found only decorative controller emoji in Compose; remaining quoted Kotlin
  strings are internal keys, diagnostics/log labels, test data, or validation
  fallbacks caught and replaced by localized UI copy.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 73 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors (50 warnings and 7 hints), and debug,
  instrumentation-test, and R8-shrunk release APKs built. Instrumentation was
  compiled but not executed because no Android device is attached.
- No non-English translation is bundled. Locale switching and translated
  rendering still require translated resources and visual validation on
  portrait, landscape, compact, and secondary-display layouts.

## 5 December 2026 — Recover an active tunnel with a stale handshake

- Added automatic recovery for the case where Android still reports the
  WireGuard interface as up but no recent peer handshake has arrived by the
  configured degraded-state timeout. With automatic reconnection enabled,
  OurRoute re-establishes the tunnel at most twice during one continuous
  no-handshake episode. A fresh handshake or a user-started connection resets
  the allowance; after two attempts the tunnel remains degraded for manual
  reconnect. Recovery status warns that selected apps may use the normal
  network during the restart.
- Added unit tests for the recovery policy's state/config/consent intent,
  preference, busy-operation, and two-attempt limit gates.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 74 JVM tests passed (0 failures, errors, or skips),
  lint reported 0 errors (50 warnings and 7 hints), and debug,
  instrumentation-test, and R8-shrunk release APKs built. The build emitted
  the known Android SDK XML v4 compatibility warning, Kotlin annotation-target
  warnings, and native-library strip notices; required native libraries were
  packaged.
- `adb devices -l` showed no attached device. The stale-handshake recovery,
  its interaction with server outages, and live selected-app traffic during
  tunnel restart were not exercised on hardware. The instrumentation APK was
  built but its tests were not run. The release APK remains unsigned.

## 5 December 2026 — Recheck Google Play VPN declaration requirements

- Rechecked the current official Google Play Developer Program, User Data, and
  VpnService policy pages. Confirmed installed-app inventory is explicitly
  listed as personal and sensitive user data, supporting the separate
  app-inventory disclosure/consent gate. The policy still requires VpnService
  use to be disclosed in the Play listing, encrypted to the VPN endpoint, and
  submitted through the Play Console declaration.
- Recorded the declaration's current review-video instructions in
  `DEPENDENCY_AUDIT.md`: show launch, the complete disclosure (including
  scrolling), affirmative consent and Android VPN permission, plus decline and
  how to reopen the disclosure, in a video of no more than 90 seconds. Updated
  the Android README distribution note. OurRoute's category eligibility is
  unapproved and must be classified and reviewed by the publisher/Google Play.
- Sources: [Developer Program policy](https://support.google.com/googleplay/android-developer/answer/18265346),
  [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311),
  and [VpnService policy guidance](https://support.google.com/googleplay/android-developer/answer/12564964).

## 5 December 2026 — Replace stale files in release bundles

- Hardened `scripts/package-release.sh` to validate the Android semantic
  version before using it in an output path, remove the previous complete
  versioned bundle, and include the repository's OurRoute MIT license beside
  third-party license notices.
- Tested replacement behavior by placing an obsolete-file sentinel in the
  existing release directory, rerunning the packager, and confirming the
  sentinel was removed. Confirmed the bundled MIT license matches the source
  license and every file listed in `SHA256SUMS` verifies. `bash -n` passed;
  the packager's release build completed successfully. The bundle contains the
  unsigned release APK because no publisher signing credentials are configured.

## 5 December 2026 — Keep gaming launch targets inside the VPN route

- Fixed Gaming so its target list is derived from the effective route: included
  packages for include-selected, installed packages other than the excluded set
  for exclude-selected, and all listed packages for all-app mode. Changing the
  routing selection moves an invalid prior target to a routed choice; connect
  and launch stays disabled when no routed target is available.
- Routing preset editors now show launch targets that the preset will actually
  route. Saving or editing rejects an incompatible launch package, and
  activating an older preset with an un-routed launch target stops with the
  existing actionable invalid-app message instead of launching it outside the
  VPN. Updated Gaming copy to describe effective routed targets.
- Added unit coverage for package eligibility in all three modes and an
  instrumentation regression case for incompatible preset launch targets. Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 72 JVM tests passed (0 failures/errors/skips), lint
  reported 0 errors (50 warnings, 7 hints), and debug, instrumentation-test,
  and R8-shrunk release APKs built.
- No Android device was attached, so Gaming UI selection and actual routed
  traffic were not exercised. The instrumentation APK compiled but its tests
  were not run. `adb devices -l` returned no attached device. The release APK
  remains unsigned.

## 5 December 2026 — Localization audit for network diagnostics

- Removed embedded English network-type labels from the Android presentation
  helper. It now classifies transport state without user-facing wording, and
  diagnostics resolve Wi-Fi, cellular, VPN underlay, unavailable, and other
  labels from Android string resources. Updated the unit tests to verify the
  classifications independently of English copy.
- Audited Android Kotlin UI text: translatable interface copy is resource-backed
  in the default `values/strings.xml`; remaining string literals found in the
  UI are an emoji icon or internal route keys. Updated the Android README to
  state that the resource structure supports localization but no translated
  locale is included yet.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 69 JVM tests passed (0 failures/errors/skips), lint
  reported 0 errors, 50 warnings, and 7 hints, and debug, instrumentation-test,
  and R8-shrunk release APKs built. The build retained the known SDK XML
  version warning, Kotlin annotation-target warnings, and native-library strip
  notices.
- Refreshed `dist/OurRoute-Android-0.2.7/`; the pinned desugaring source
  archive passed its SHA-256 check. `adb devices -l` showed no connected
  device, so translated rendering, locale switching, and the responsive
  diagnostics layout were not visually checked. The instrumentation APK was
  built but not run. The release APK remains unsigned.

## 5 December 2026 — Settings and controller-navigation source audit

- Compared the Settings screen with the Phase 3 list: connection recovery,
  timeout, default routing mode, diagnostics/report export, notification
  settings, system/light/dark/AMOLED appearance, secondary-display preference,
  Legal documents/licenses, version information, biometric lock, and confirmed
  local-data reset controls are present.
- Reviewed interactive Compose controls across the main screens and dialogs;
  buttons, dropdown choices, preset/profile selectors, app-list rows, chips,
  switches, and dialog actions use the shared D-pad focus outline. This is a
  source review only; it does not establish complete focus traversal or
  controller compatibility on hardware.
- `adb devices -l` showed no attached Android device. Physical controller input,
  full-screen D-pad traversal, and secondary-display behavior were not retested.

## 5 December 2026 — Opt-in release signing and stale-artifact protection

- Added a release signing configuration that accepts all four keystore inputs
  through local Gradle properties or environment secrets. With no inputs, the
  normal release remains unsigned. Partial values fail during Gradle
  configuration, and a missing keystore path is rejected before packaging.
  Added `.gitignore` coverage for Android signing properties and Java
  keystores; no key or password is stored in the repository or release bundle.
- Updated the Android and root READMEs, architecture notes, and dependency
  audit with the signing inputs, storage guidance, unsigned CI behavior, and
  release artifact naming. The packager now deletes stale release variants,
  rebuilds using the credentials supplied for that invocation, and includes
  only the matching signed or unsigned APK.
- Ran a clean full validation:
  `./gradlew --no-daemon --max-workers=2 --console=plain clean testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`. All 69
  JVM tests passed (0 failures/errors/skips); lint reported 0 errors, 50
  warnings, and 7 hints. Debug, instrumentation-test, and R8-shrunk release
  APKs built. Gradle reported the known SDK XML v4 mismatch, Kotlin target
  deprecation/annotation warnings, and native libraries it cannot strip; the
  libraries remained packaged.
- Verified the signed path with an ephemeral test-only keystore outside the
  repository: `assembleRelease` produced `app-release.apk`, the packaging script
  included it as `release-signed.apk`, `apksigner verify` passed, and bundle
  checksums passed. The temporary keystore was deleted. Then ran the packager
  without signing inputs; it removed the signed outputs and bundle entry,
  rebuilt the unsigned APK, and verified the final bundle's checksums. The
  deliverable remains unsigned because no publisher key is configured.
- `adb devices -l` showed no attached Android device. Instrumentation tests were
  built but not run; signed installation, app behavior, and VPN routing remain
  unverified on hardware.

## 5 December 2026 — README platform guide and live handshake age

- Reorganized the root README into a feature-by-feature macOS and Android
  overview, with clearer descriptions of each dashboard area, profile imports,
  app routing, connection behavior, privacy boundaries, and the platform
  differences. The platform guides remain the detailed setup and troubleshooting
  references.
- Diagnostics now refreshes the displayed age of the most recent WireGuard
  handshake once per second while that screen is visible and the tunnel is
  connected. This updates only the age display; it does not synthesize a
  handshake or latency measurement.
- Ran `./gradlew --no-daemon --no-build-cache --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` after removing stale generated `app/build` outputs. All 69
  JVM tests passed (0 failures/errors/skips), lint reported 0 errors, 50
  warnings and 7 hints, and debug, instrumentation-test, and R8-shrunk unsigned
  release APKs built. The build emitted the known SDK XML/tool support warning.
- `git diff --check` passed. `adb devices -l` showed no attached device; the
  timer refresh, UI rendering, tunnel behavior, and instrumentation tests were
  not exercised on hardware in this pass. The instrumentation APK was built
  but not run.
- Rebuilt `dist/OurRoute-Android-0.2.7/` from these APKs and the updated
  documentation. The pinned desugaring source archive passed its upstream
  SHA-256 check, and all 20 files listed in the release bundle's `SHA256SUMS`
  verified. The release APK is still unsigned.
- Queried GitHub Actions for the current local `HEAD` commit
  (`7da07ad0517db0342d2c5368a67d5b872427c90e`) for both push and pull-request
  events; no runs were returned. This checkout has 90 uncommitted status
  entries, so remote CI cannot verify the current workspace changes. `gh` is
  not installed locally; do not treat the committed revision's status as
  validation of this worktree.

## 5 December 2026 — Gate local-data reset on confirmed VPN shutdown

- The Settings reset flow now commits reconnect intent off before attempting a
  WireGuard `DOWN`, and erases the profile vault and Keystore aliases only if
  the backend confirms that state. A failed shutdown keeps the vault and
  restores the previous reconnect intent. A cleanup failure is surfaced
  separately and clears stale in-memory profile data instead of showing it as
  usable.
- Reset synchronously clears all nine named SharedPreferences stores before
  deleting their files, avoiding stale values from Android's in-process
  preference cache after the Activity is relaunched. It verifies app-file and
  Keystore alias removal and reports incomplete cleanup.
- A centralized in-memory reset now also clears handshake age/timing, transfer
  counters and rates, interruption state, pending launch actions, benchmarks,
  staged WireGuard configuration text, pending app selections, active profile
  metadata, and controller/service status. A regression test asserts those
  transient values do not survive into the fresh session.
- The reset control is disabled while tunnel, profile, or preset work is busy,
  shows a disconnect-in-progress message, and the Android README documents
  what is retained when shutdown cannot be confirmed.
- Added coordinator tests for failed shutdown, successful shutdown, and
  cleanup failure. Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 69 JVM tests passed (0 failures/errors/skips), lint
  reported 0 errors (50 warnings and 6 hints), and debug, instrumentation-test,
  and R8-shrunk unsigned release APKs built. The SDK XML v4 warning remains.
- The first incremental run failed because a stale generated
  `app/build/.../ourroute_icon 3.png` violated Android resource filename rules.
  Removed only generated `app/build` outputs and reran the full validation
  successfully. `adb devices -l` showed no attached device, so the VPN reset
  behavior and Android Settings fallback were not exercised on hardware.

## 5 December 2026 — Platform README detail and localized fallbacks

- Expanded the root README with separate macOS and Android feature guides. They
  explain each platform's profile and routing model, helper/service behavior,
  app-launch requirements, diagnostics, local data handling, and device limits.
  Checked all 25 relative README links and heading anchors; no targets are
  missing.
- The Android localization review moved the profile-removal fallback and
  unknown-version fallback into default string resources. Existing app copy is
  resource-backed for localization; no translated locale is included yet.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleDebugAndroidTest assembleRelease`: all 65 JVM
  unit tests passed (0 failures/errors/skips), lint reported 0 errors (50
  warnings and 6 hints), and debug, instrumentation-test, and R8-shrunk
  unsigned release APKs built. The build emitted the known SDK XML v4/tool
  support warning.
- `adb devices -l` showed no attached device. Instrumentation tests were built
  but not run; this pass does not add live VPN or hardware evidence.

## 5 December 2026 — Consent gates on automatic tunnel paths

- Consolidated the saved-connection restore decision so both the current Terms
  version and the separate app-inventory consent are checked before saved
  connection intent, retry preferences, or an already-active restore request
  can authorize restoration. Missing app-list consent clears reconnect intent,
  stops the service, and triggers a tunnel shutdown when one is active.
- Added defense-in-depth checks in the WireGuard `UP` callback, initial
  automatic recovery, and each bounded recovery retry. Those paths stop or
  refuse the tunnel when either consent record is missing or outdated. The
  dashboard and Quick Settings entry checks remain in place.
- Added two restore-policy unit cases for missing app-list consent, including
  precedence over an active restore request. Ran
  `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: all 65 JVM unit tests passed (0 failures/errors/skips),
  lint reported 0 errors (50 warnings and 6 hints), and debug,
  instrumentation-test, and R8-shrunk unsigned release APKs built.
- Gradle printed the existing SDK XML version mismatch warning and reported
  that `libwg-go.so` and `libandroidx.graphics.path.so` could not be stripped;
  both libraries were packaged and the build completed. `adb devices -l` showed
  no attached device, so legal-flow UI and live tunnel shutdown on consent
  invalidation were not tested on hardware.

## 5 December 2026 — CI workflow credential hardening

- Audited `.github/workflows/android.yml` and
  `.github/workflows/android-dependency-scan.yml`. Both use top-level
  read-only `contents` permissions, immutable action commit references, and no
  signing secrets. Disabled persisted checkout credentials on all three
  checkouts; no downstream job step needs authenticated Git operations.
- Ruby's standard YAML parser accepted both workflow files, the three local
  runtime-lock exporter tests passed, and `git diff --check` passed. `actionlint`
  is not installed in this environment, and these workflows have not yet run on
  GitHub.
- Recorded the scope and remaining remote-validation gap in
  `DEPENDENCY_AUDIT.md`. The emulator job exercises Android 15/16 instrumentation
  but does not establish live WireGuard routing or hardware compatibility.

## 5 December 2026 — Always-on VPN compatibility assessment

- Reviewed the official Android VPN guide and the exact resolved
  `com.wireguard.android:tunnel:1.0.20260102` artifact. Android supports
  per-app allow/disallow routing with always-on VPN; its lockdown option can
  block apps excluded from the VPN. The WireGuard backend exposes
  `GoBackend.setAlwaysOnCallback`, which is invoked when Android starts its
  `VpnService` for always-on operation.
- OurRoute does not register that callback. Its separate foreground
  `ConnectionService` restores only when its locally saved desired-connection
  state and current Terms/app-inventory consent allow it. Normal dashboard and
  Quick Settings actions also offer disconnect. The VPN service manifest
  therefore continues to declare `SUPPORTS_ALWAYS_ON=false` until system-start
  restore, consent enforcement, and system-managed disconnect behavior are
  integrated and device-tested. This is an application lifecycle gap, not an
  Android per-app-routing limitation.
- Added an instrumentation regression check that verifies the resolved
  WireGuard `VpnService` component continues to expose the explicit opt-out
  while this integration is incomplete. A first incremental build failed on a
  stale generated `ourroute_icon 3.png`; after clearing only generated
  `app/build` outputs, `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebugAndroidTest` succeeded. All 63 JVM
  tests passed with zero failures/errors/skips, lint reported zero errors (51
  warnings and 6 hints), and the instrumentation APK including the new guard
  built successfully.
- No source behavior was changed in this assessment. The AYN Thor and emulators
  were not attached for boot, lockdown, or always-on testing. The setting stays
  unavailable; do not enable lockdown for split-tunnel use without checking
  whether the device will block unselected apps.
- References: [Android VPN lifecycle, always-on and per-app routing](https://developer.android.com/develop/connectivity/vpn),
  [Android `VpnService` always-on metadata](https://developer.android.com/reference/android/net/VpnService),
  [WireGuard `GoBackend` source](https://github.com/WireGuard/wireguard-android/blob/master/tunnel/src/main/java/com/wireguard/android/backend/GoBackend.java).

## 5 December 2026 — Sensitive-data handling review and validation rerun

- Reviewed app-owned logging calls in the Android source. Current messages use
  fixed lifecycle text, state flags, or exception class names; this source
  review found no app-owned log statement that emits WireGuard configuration
  text, private keys, endpoints, DNS addresses, selected app names, or package
  IDs. This does not inspect every Android or library log at runtime.
- Confirmed that configuration paste/review surfaces and the QR scanner apply
  Android `FLAG_SECURE` while sensitive configuration content can be visible.
  The diagnostic report model contains aggregate state and counters rather than
  profile text, network addresses, app names, or package IDs. The system file
  picker, keyboard, clipboard manager, and any third-party share target remain
  outside OurRoute's control; OurRoute does not read or clear clipboard content.
- Ran `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`. Build succeeded; all 63 JVM unit tests passed with zero
  failures/errors/skips. Lint reported zero errors, 51 warnings, and 6 hints.
  Debug, instrumentation-test, and R8-shrunk unsigned release APKs were built.
  `git diff --check` also passed. Gradle emitted a nonfatal SDK metadata warning:
  the processor understands SDK XML through version 3 but encountered version
  4. Build completion was unaffected; this local SDK/tooling version mismatch
  should be resolved before treating the toolchain as release-clean.
- `adb devices -l` showed no attached device for this rerun. The instrumentation
  APK compiled but was not run; screenshot blocking, recent-task previews,
  clipboard behavior, runtime logs, live VPN routing, and device UI behavior
  were not retested here. The release APK remains unsigned and public
  distribution requirements remain open.

## 5 December 2026 — App-list access disclosure and consent

- Added a separate, versioned first-use disclosure before OurRoute reads
  launcher-visible app names and package IDs. The copy explains local use,
  local preferences, the absence of OurRoute-side upload, and that selected
  traffic goes to the VPN endpoint configured by the user. **Allow app list** stores
  the consent version and timestamp locally; **Not now** leaves the app list
  unavailable and prevents dashboard/Quick Settings connections. The ordinary
  Terms and Conditions acceptance remains a separate requirement.
- Both launcher-inventory query sites are now guarded: `MainActivity` checks
  current Terms and app-list consent before loading or refreshing the list;
  saved VPN restoration is stopped until consent. The Quick Settings tile
  opens the dashboard to obtain consent rather than connecting around it.
  **Settings → Legal → App list access** now displays the notice and current
  consent state. Withdrawal is available only while disconnected. It sets the
  saved connection intent off, asks the WireGuard backend to transition down,
  and clears the consent record only after the backend confirms `DOWN`. A
  failed disconnect keeps consent enabled. Successful withdrawal clears the
  app-list UI and blocks new connections; saved app choices, favorites, and
  preset targets remain local until access is allowed again or app data is
  reset. Profiles are preserved.
  The Android privacy policy was updated to version 2 in the app and source
  document. Play-policy documentation now identifies installed-app inventory
  as sensitive and keeps publisher declarations/review as outstanding.
- Validation passed with
  `./gradlew --no-daemon --max-workers=2 --console=plain clean
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: 63 JVM unit tests passed (0 failures/errors/skips); lint
  reported 0 errors (53 warnings and 6 hints); debug APK, instrumentation APK,
  and R8-shrunk unsigned release APK built successfully. The new Android
  instrumentation test for consent persistence and revocation compiled into
  the test APK but was not executed. `adb devices -l` showed no attached
  device, so first-run, decline/reaccept, withdrawal, version-upgrade, and Quick
  Settings behavior still need UI/device validation.
- This improves user disclosure but does not determine Google Play approval or
  complete Data safety declarations. The publisher must verify the current
  Play VpnService requirements and capture any requested review material.

## 5 December 2026 — Repeatable unsigned release APK

- Ran two separate `./gradlew --no-daemon --max-workers=2 --console=plain
  clean assembleRelease` builds from the same worktree with the same installed
  SDK/JDK and locked dependencies. Both builds succeeded and produced
  byte-identical unsigned APKs with SHA-256
  `4b3ebf36b74d114045c7df7d2e18264c6c653c32667169bbb2aa2b07e6da1d19`.
- This verifies repeatability on this Mac with this toolchain; it does not
  prove reproducibility across different hosts, operating systems, SDK
  installations, or signing environments. The APK remains unsigned because
  production signing credentials are not configured.
- After the second clean build, `assembleDebug assembleDebugAndroidTest`
  succeeded. No Android device was attached, and no VPN runtime test was run.

## 5 December 2026 — Surface network-monitor registration status

- `ConnectionService` now records whether registering Android's default
  network callback succeeded. Network diagnostics reports Active, Unavailable,
  or Not running. Registration failure logs only the exception class and does
  not include network or profile data. The callback status clears when the
  service stops.
- A first incremental full build failed because old generated resource outputs
  still contained the invalid duplicate name `ourroute_icon 2.png`; the source
  icon is valid. Parsing `strings.xml` directly succeeded, and a clean build
  removed the stale intermediate and completed successfully:
  `clean testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`. All 62 unit tests passed, lint had zero errors (49
  warnings), and debug, instrumentation-test, and R8-shrunk unsigned release
  APKs were built.
- No Android device was attached, so callback registration failure has not
  been induced on-device and actual network handover remains unverified.

## 5 December 2026 — Restart tunnel sockets after network handover

- Inspected the resolved, checksum-verified WireGuard Tunnel 1.0.20260102
  AAR's `GoBackend.setState` implementation. When asked to set its current
  tunnel with the same config to `UP`, it returns early without invoking the
  backend transition. The prior default-network callback called this path, so
  it could report that it rechecked the VPN without actually restarting the
  tunnel sockets after Wi-Fi/cellular changes.
- Updated active-network recovery to perform a controlled `DOWN` then `UP`
  using the retained config when the connection is still desired and automatic
  reconnection is enabled. A callback guard preserves the desired profile and
  suppresses treating this intentional restart as an unexpected disconnect.
  The success message is shown only after the monitor observes a fresh
  handshake. If automatic reconnection is disabled, an active tunnel is left
  alone; loss/drop recovery still follows the existing setting.
- Added six unit tests for the network-change recovery decisions, including
  suppression while another connection operation is busy and session-time
  preservation across intentional rebinds. The clean
  command `./gradlew --no-daemon --max-workers=2 --console=plain
  testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` passed: all 62 JVM tests passed with zero failures/errors/
  skips, lint had zero errors (49 warnings), and debug, instrumentation-test,
  and R8-shrunk unsigned release APK tasks succeeded.
- `adb devices -l` reported no attached device for this validation. The
  implementation has not been exercised during an actual Wi-Fi/cellular
  handover, and the brief VPN rebind interval may permit ordinary-network
  fallback on some Android configurations. Android 13/AYN Thor and Android
  15/16 handover behavior still require device testing.

## 5 December 2026 — Controller focus visibility pass

- Extended the existing high-contrast focus ring to profile import choices,
  configuration review actions, appearance and routing choices, preset editor
  controls, profile confirmation actions, app favorites, legal/reset dialogs,
  app-launch choices, and QR scanner cancellation. This is a visual focus
  affordance change; it does not add controller-specific behavior or claim full
  physical-controller coverage.
- `./gradlew --no-daemon --max-workers=2 --console=plain testDebugUnitTest
  lintDebug assembleDebug assembleRelease` completed successfully. All 42 JVM
  tests passed, lint reported no errors (55 warnings remain), and debug and
  R8-shrunk unsigned release APKs were built.
- The 22 instrumentation tests also passed on the AYN Thor (Android 13/API 33)
  using the direct-runner method with `adb install -r`; the test package was
  removed afterward. After installing this updated build, `firstInstallTime`
  remained `2026-12-05 16:41:01` (last update `2026-12-05 18:01:41`), the app
  remained installed, and no `tun0` VPN interface was present. The tests did
  not accept the legal terms or start a VPN.
- An earlier incremental build invocation failed on a duplicate packaged APK
  entry (`assets/RUNTIME_COMPONENTS.txt`); a clean build of the same source
  then passed all requested build tasks without changing app source to work
  around the generated-output collision.
- Focus traversal beyond the terms dialog, physical controller behavior,
  compact/secondary-screen layouts, and Android 15/16 remain unverified on
  hardware.

## 5 December 2026 — Backup exclusions and safe Thor validation

- Added explicit legacy backup exclusions and Android 12+ data-extraction
  exclusions for cloud backup, device-to-device transfer, and the Android 16
  cross-platform transfer path. All nine private storage domains are excluded;
  `android:allowBackup="false"` remains enabled. The packaged debug manifest
  references both rule resources and still disables cleartext traffic.
- Normalized the recovery singleton and `GoBackend` to retain only
  `applicationContext`, removed a no-op unspecified scanner orientation
  declaration, and removed a redundant API 24 guard (the app minimum is API
  26). No connection or UI behavior is intended to change.
- A full clean `testDebugUnitTest lintDebug assembleDebug assembleRelease
  assembleDebugAndroidTest` run passed: 42 JVM tests, lint with no errors, and
  debug, test, and R8 release APKs. Lint reports 49 warnings and 6 hints,
  mostly style and dependency-version suggestions.
- On the AYN Thor (Android 13/API 33), all 22 instrumentation tests passed via
  the data-preserving direct runner. The app's `firstInstallTime` stayed
  unchanged at `2026-12-05 16:41:01`; the test package was removed afterward.
  No VPN or `tun0` was present, and terms were not accepted during the test.
- Verified the debug APK contains only one packaged `ourroute_icon.png` and no
  duplicate DEX intermediates after the clean build. Android 15/16 backup
  behavior and Android 16 QPR2 cross-platform transfer remain untested on
  hardware.

## 5 December 2026 — Clean build and release bundle validation

- The first incremental build stopped because stale generated Android resource
  intermediates contained duplicate `ourroute_icon 5.png` entries. The source
  tree contains only the valid `drawable-nodpi/ourroute_icon.png`; `./gradlew
  clean` removed the stale output, and a clean run of unit tests, lint, debug,
  and release builds succeeded. No source icon rename was needed.
- `testDebugUnitTest` passed 42 tests with no failures. `lintDebug` completed
  with no errors and reported 53 warnings and 6 hints, mainly KTX/style and
  version suggestions. Debug and R8-shrunk release APKs were built; release
  remains unsigned.
- The three standard-library OSV lock-exporter tests passed. The release bundle
  was regenerated and every listed artifact passed its SHA-256 check. This
  turn did not install an APK on the Thor or initiate a VPN connection.

## 5 December 2026 — Thor instrumentation rerun and install recovery

- `connectedDebugAndroidTest` passed all 20 instrumentation tests on the AYN
  Thor (Android 13/API 33). After the task completed, package manager no longer
  listed `my.ourtech.route`; its previous first-install timestamp was 14:48,
  but after reinstalling the same version 0.2.7 debug APK the timestamp was
  16:41. This indicates the original installation and its app-private data
  were removed during the device test run. The test task's exact uninstall
  step was not captured, so the causal mechanism is not confirmed.
- The app is installed again, but its prior local preferences, encrypted
  profile/preset files and associated Keystore aliases may have been deleted
  with the old app sandbox; they could not be recovered from the device. Do
  not run this connected instrumentation task on a user's populated install
  until a preservation method is verified. The reinstalled app was not opened,
  legal acceptance was not made, and no VPN was started (`tun0` was absent).
- The test report contains 20 tests with no failures, errors or skips. This
  validates the instrumented storage/parser/manifest cases, not live VPN
  routing, and does not outweigh the data-loss side effect above.

## 5 December 2026 — Data-preserving Thor instrumentation

- Rebuilt the debug and instrumentation APKs, installed both with `adb
  install -r`, then invoked `AndroidJUnitRunner` directly instead of Gradle's
  `connectedDebugAndroidTest` task. All 20 tests passed.
- The OurRoute package remained installed and its `firstInstallTime` was
  identical before and after the run (`2026-12-05 16:41:01`). The
  instrumentation package was removed afterward. Android reported no VPN
  network, `tun0` was absent, and no terms acceptance or connection was made.
- This confirms the repository's documented direct-runner method preserved the
  current app installation. The preceding Gradle connected-test run had
  removed the old installation; it did not restore the old app data. The
  previously supplied local profile file remains available for the user to
  reimport after completing the app's acceptance flow.

## 5 December 2026 — OSV runtime dependency scan

- Installed and ran the official OSV-Scanner CLI v2.7.1 against the generated
  Gradle lock data. A scan of the full 274-package lock found 83 advisories
  across 16 package/version combinations. Lockfile configuration mapping shows
  those coordinates are in Gradle `_internal-unified-test-platform-*`
  build/test configurations, not the shipped release runtime classpath.
- Added a standard-library Python exporter with three tests. It filters only
  `releaseRuntimeClasspath` entries from Gradle's lockfile; the current output
  contains 105 dependency versions. OSV-Scanner found no known advisories in
  that release runtime set.
- Added a weekly/push/PR GitHub Actions scan using the official OSV scanner
  action pinned to commit `0e457b42d0120153c352875e9b758b1e5c58c7e5`. Local
  Python tests, runtime export, and OSV scan passed. The new remote workflow has
  not run on GitHub yet.
- This checks OSV's current database for known advisories; it is not a complete
  security audit or substitute for review of the test/build toolchain findings.

## 5 December 2026 — Android distribution verification review

- Reviewed current official Android developer verification guidance and the
  Google Play Developer Program Policy. The verification rollout started on
  30 September 2026 for installs from participating stores in Brazil,
  Indonesia, Singapore, and Thailand on certified Android 8+ devices; Android
  says it plans wider expansion during 2027. This is a documentation review,
  not a package-registration check or Play submission.
- The Thor test APK was installed with ADB, so that test does not verify store
  registration. The project has no production signing credentials, and its
  release APK remains unsigned. Package/signing-key registration must be
  checked by the publisher in the relevant developer console before public
  distribution.

## 5 December 2026 — Cleartext network and backup flags

- Explicitly set `android:usesCleartextTraffic="false"` while retaining
  `android:allowBackup="false"`. Added a device instrumentation test that
  inspects the installed app manifest flags and fails if either protection is
  enabled.
- The locked clean build passed unit tests (42), lint, debug APK,
  instrumentation APK, and R8-shrunk unsigned release APK. `aapt` inspection of
  the packaged debug manifest confirmed both attributes are false.
- Installed version 0.2.7 (version code 9) on the AYN Thor with app data
  preserved. All 20 instrumentation tests passed, including the new manifest
  check. The encrypted profile SHA-256 remained
  `36b3ec62e0b1ecac186da571595e0461701fd4e828a07df61f02e734022bf739`, existing
  app preferences remained, the instrumentation package was removed, and
  `tun0` was absent. No VPN connection or legal acceptance was changed.

## 5 December 2026 — Dependency locking and checksum verification

- Enabled Gradle dependency locking for Android configurations and generated
  `app/gradle.lockfile` plus `gradle/verification-metadata.xml` for the current
  debug, test, lint, and release build graph. The verification file contains
  SHA-256 checks for dependency artifacts and metadata.
- A clean validation build using `--write-locks
  --write-verification-metadata sha256` completed successfully. Then the same
  clean test, lint, debug, instrumentation APK, and release build completed
  successfully again with no generation flags, so the normal build consumed
  the checked-in lock and verification metadata. All 42 JVM tests passed and
  lint passed.
- The lock and checksum files stabilize dependency resolution and detect
  artifact changes; they are not a CVE scan, source-code review, or proof that a
  dependency is free of vulnerabilities. The AYN Thor app and VPN state were
  not changed during this Gradle-only validation.
- Updated Android CI to publish the complete versioned release bundle produced
  by `scripts/package-release.sh`, including legal documents, license notices,
  dependency lock/checksum metadata, the pinned desugaring source archive, and
  its SHA-256 manifest. The updated packaging script passed locally; the
  updated GitHub Actions workflow has not yet run remotely.

## 5 December 2026 — Remembered dashboard display and Phase 3 build

- Added a Settings option to remember the last accessible dashboard display.
  It stores the display name rather than Android's changeable numeric display
  ID. On activity resume, the app moves only if a matching accessible display
  is present; a missing or renamed display leaves the app on the current
  screen. Display-add events defer the move until resume so they do not launch
  the activity from a background display callback.
- Four `PreferredDisplayPolicy` JVM tests cover disabled/already-applied,
  already-on-target, different target, and missing target cases.
- A clean build completed with
  `clean testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease`: 42 JVM tests passed, lint passed, and debug,
  instrumentation-test, and R8-shrunk unsigned release APKs were produced.
  The app version is 0.2.6 (version code 8).
- Installed the debug APK over the AYN Thor app with `adb install -r` and ran
  all 19 instrumentation tests directly. All passed. The encrypted
  `files/profile.enc` SHA-256 remained
  `36b3ec62e0b1ecac186da571595e0461701fd4e828a07df61f02e734022bf739`;
  the existing `connection.xml` and `selection.xml` preferences remained, the
  instrumentation APK was removed, and Android had no `tun0` interface.
  Legal acceptance was not changed.
- The device's Settings interaction for toggling and restoring the preferred
  display was not exercised. Its acceptance gate is still pending on this
  install, so we did not accept Terms or enter VPN functionality for testing.
  This feature is unit-tested and build-verified, but still needs a manual UI
  check on the AYN Thor. Android 15/16 and other multi-display devices remain
  untested.

## 5 December 2026 — App lock and import error privacy

- Added AndroidX Biometric 1.4.0 app lock using biometric authentication or the
  device screen credential. Authentication is requested by Android; OurRoute
  stores only the enabled preference and does not receive or persist biometric
  samples or the device credential. `FLAG_SECURE` is enabled while the lock is
  active. A locked app cannot start a new connection from Quick Settings, while
  disconnect remains available and an already-running VPN service may continue.
- Code review verified that enabling is persisted only after successful
  authentication, cancel/failure leaves a newly enabled lock off, backgrounding
  relocks the UI, and a canceled unlock requires an explicit retry. No device
  credential or biometric prompt was completed for this validation, so the
  prompt, lock/unlock lifecycle, and Quick Settings behavior remain unverified
  on hardware. The AYN Thor remained disconnected and legal acceptance was not
  changed.
- A resolved archive review found 41 embedded runtime `license.txt` files with
  identical Apache 2.0 text; the dependency inventory includes Biometric 1.4.0.
- QR-image import now maps parser failures to a fixed, actionable message,
  rather than exposing an arbitrary parser exception in the UI. Unit tests
  confirm a simulated exception containing a private-key value is redacted and
  controlled validation errors remain actionable.
- After the lifecycle and error-redaction changes,
  `testDebugUnitTest lintDebug assembleDebug assembleRelease` completed
  successfully: all 30 JVM unit tests
  passed with zero failures, lint passed, and both debug and R8-shrunk unsigned
  release APKs were produced. The Android app version is 0.2.3 (code 5). The
  debug APK was reinstalled over the existing AYN Thor install without clearing
  app data. Android reported no VPN transport and the recent log did not show
  an OurRoute crash. The
  protected screen could not be captured with Android screenshot tooling while
  `FLAG_SECURE` is active. No connected instrumentation tests were run in this
  pass because the connected-test runner previously cleared encrypted app data.

## 5 December 2026 — Diagnostic network identity

- Updated Network diagnostics and the sanitized report to distinguish a VPN
  transport from its underlying physical network. When Android reports an
  underlay, Wi-Fi, cellular or Ethernet is labeled as the VPN underlay; when it
  does not, the UI says the underlying network is unavailable instead of
  reporting the VPN interface as “Other.” Unit tests cover VPN-underlay,
  unavailable-underlay, no-active-network and direct physical-network labels.
- Android's official `ConnectivityManager` reference documents that
  `getActiveNetworkInfo()` returns an underlying network for an active VPN when
  its agent reports one. This API is deprecated; the app uses it only for that
  underlay type fallback and otherwise reads `NetworkCapabilities`.
- A clean `testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` passed: all 38 unit tests passed with zero failures, lint
  passed, and debug, instrumentation-test, and R8-shrunk unsigned release APKs
  were produced. Version is 0.2.5 (code 7). Reinstalled on the AYN Thor with
  app data preserved; Android reported no active VPN. The version and label
  mapping were tested, but the active-VPN underlay label was not observed on
  device because no tunnel was started. The complete release bundle and its
  checksum manifest verified after packaging version 0.2.5.

## 5 December 2026 — Data-preserving Thor instrumentation

- Replaced two connected tests that rewrote the app's live legal/connection
  preferences with pure restore-policy tests. This avoids changing the user's
  acceptance timestamp, saved reconnect state, or active tunnel during a test
  run. The encrypted-storage tests use random file names and Keystore aliases;
  Terms tests use unique preferences and delete them after each test.
- Installed the target and test APKs with `adb install -r` and ran
  `am instrument` directly, avoiding the Gradle connected-test install flow.
  All 19 Android instrumentation tests passed on the AYN Thor (Android 13/API
  33). The encrypted `profile.enc` SHA-256 was identical before and after the
  run, package version remained 0.2.5 (code 7), and Android reported no active
  VPN. A second run after adding preference cleanup also passed all 19 tests;
  `profile.enc` retained the same SHA-256, only the existing `connection.xml`
  and `selection.xml` preferences remained, and the instrumentation package was
  uninstalled afterward. The instrumentation did not accept terms or start a
  tunnel.
- Updated the GitHub Actions workflow to install the required API 36 compile
  SDK/build tools explicitly and run emulator instrumentation on API 35 and
  36. The workflow file was reviewed locally; GitHub-hosted job results are not
  available until a push or manual dispatch runs it. Actions are pinned to
  upstream commit IDs, and Dependabot is configured to check actions and Gradle
  dependencies weekly.

## 5 December 2026 — Phase 3 routing, legal, privacy, and release work

- Added include-selected (default), exclude-selected, and all-app WireGuard
  routing construction. Unit tests assert included/excluded package rules,
  explicitly unfiltered all-app mode, and fail-closed empty include mode.
  Real selected/unselected traffic was not run in the new modes because the
  on-device Terms acceptance was deliberately left unaccepted.
- Upgraded encrypted preset storage to version 2 with backward-compatible
  version-1 reads and defaults. Added preset editing, duplication, rename,
  deletion, app/profile/mode/launch/icon/recovery preferences, and Home quick
  connect. Instrumentation verifies encrypted CRUD and migration.
- Added on-device Privacy Policy, Acceptable Use Policy and VPN Risk Disclosure
  under Settings → Legal. Added `FLAG_SECURE` during private configuration
  entry/review and QR scanning, local data reset with confirmation, System/
  Light/Dark/AMOLED theme choices, update-page link, and a sanitized
  user-triggered diagnostic report share flow. The privacy policy distinguishes
  encrypted Keystore files from unencrypted app-private preferences.
- Added a default-network listener, best-effort network-return recovery,
  disableable automatic reconnection, configurable 15–60 second degraded-state
  threshold, manual reconnect control, and explicit connected/degraded/
  reconnecting/interrupted/failed display states. This is not fail-closed
  protection. Network switching recovery and manual reconnect were not exercised
  against a live tunnel in this run.
- On the AYN Thor (Android 13/API 33), verified the updated 0.2.0 settings
  screen shows the legal documents, appearance options, route-mode selector,
  and update/build information. Opened the in-app Privacy Policy. Kept current
  legal acceptance unset, restored `macmini-m4` and Chrome after the test run,
  removed the temporary plaintext config from Downloads, and confirmed Android
  had no active VPN network.
- `testDebugUnitTest` passed 28 tests; `connectedDebugAndroidTest` passed 21
  tests on the Thor (Android 13/API 33), including routing config generation,
  diagnostic redaction, preset migration/CRUD, and disabled recovery. A clean
  `lintDebug`, `assembleDebug`, and R8-shrunk `assembleRelease` passed. The
  release APK is unsigned. Android 15/16, controller navigation, physical
  GameNative routing, broad-mode live traffic, network recovery and report
  sharing with a third-party target remain unverified.
- Google Play review found policy requirements for VpnService eligibility,
  listing disclosure, encryption to the tunnel endpoint, and applicable user
  disclosures. This work is not a Play approval. Public release remains blocked
  on a monitored privacy contact, stable policy URL, qualified legal review,
  Play Console declarations/review, and release signing credentials; details
  are recorded in `DEPENDENCY_AUDIT.md` and `ARCHITECTURE.md`.

## 5 December 2026 — D-pad focus feedback

- Added a high-contrast focus outline to the main connect action, bottom
  navigation, app selection rows, profile/preset controls, gaming actions,
  settings actions, and terms/legal dialog actions. These remain usable by
  touch and keep Compose's regular click activation behavior.
- On the AYN Thor (Android 13/API 33), installed the updated debug build and
  used Android D-pad key events without accepting the terms or starting VPN.
  Focus moved from the dialog's current position to the unchecked agreement
  row, then to **Decline**, and the focus ring was visible on both targets.
  The acceptance remained unchecked and Android reported no VPN network.
- `testDebugUnitTest` (28 tests), `lintDebug`, and `assembleDebug` passed after
  this UI change. `assembleRelease` passed immediately before the last terms
  focus adjustment; a new release build is included in the current validation
  run. The test only covers D-pad focus on the terms dialog. Physical game
  controller behavior and navigation through all screens are not verified.
- Bumped the app version to 0.2.1 (version code 3).

## 5 December 2026 — Versioned terms acceptance gate on AYN Thor

- Added local, versioned Terms and Conditions (current version 1), the
  requested VPN-use disclaimer, explicit unchecked agreement checkbox, and
  **Accept and Continue** / **Decline** actions. Acceptance records the
  version and timestamp in local app preferences. Updated versions invalidate
  older acceptance.
- On the USB-connected AYN Thor (Android 13/API 33), launched the app with
  cleared app data and observed the legal screen before using the dashboard.
  The checkbox was unchecked and **Accept and Continue** was disabled. Chose
  **Decline**; VPN routing remained unavailable and the dashboard displayed
  the requirement to accept the current terms. Opened Settings → Legal →
  Terms and Conditions and verified the agreement still started unchecked.
  Pressing **Connect VPN** after declining reopened the terms prompt and did
  not create an Android VPN network. Acceptance was not made during testing.
- `testDebugUnitTest` covers persisted acceptance across store instances and
  re-acceptance after a version change. Instrumentation covers saved reconnect
  being cleared when current terms have not been accepted. `connectedDebugAndroidTest`
  passed all 18 instrumentation tests on the Thor.
- `lintDebug`, `assembleDebug`, and `assembleRelease` passed. The release APK
  is unsigned because no release signing credentials are configured.
- Service startup, Quick Settings connection, desired-connection recovery,
  and the WireGuard `UP` callback all enforce current acceptance. The
  restoration instrumentation test covers the no-acceptance recovery case.
  Quick Settings was not manually tapped during this legal-flow check.
- Real-device checks were on this Android 13 Thor only. Other Android versions,
  including Android 15/16, were not tested in this run.
- After instrumentation cleared app data, restored `macmini-m4` from the local
  configuration and selected Chrome. Removed the temporary plaintext config
  copy from device Downloads. Final device state: VPN disconnected, no Android
  VPN network, Settings → Legal terms dialog open, checkbox unchecked.

## 5 December 2026 — Persisted handshake-response comparison on AYN Thor

- A clean build passed `testDebugUnitTest`, `lintDebug`, `assembleDebug`, and
  `assembleRelease`. Unit tests cover median calculation, rolling retention of
  the latest ten samples, and invalid timing values. The encrypted-store
  instrumentation test is included in the Thor run below.
- Installed with `adb install -r` to retain app data, then connected the saved
  `macmini-m4` profile three times. Each connection reached a WireGuard
  handshake, and the Profiles page displayed three persisted samples with a
  rolling median and latest setup-response value. The comparison is measured
  from Connect to the first observed handshake; it includes local setup work
  and is not RTT, throughput, or game-server latency. Only one configured
  profile/server was available, so no multi-server ranking was verified.
- `connectedDebugAndroidTest` passed all 11 instrumentation tests on AYN Thor
  (Android 13/API 33), including encrypted benchmark-store persistence/removal.
  Gradle removed the target package during instrumentation, which cleared its
  encrypted app data. Restored `macmini-m4` from the existing local config,
  selected Chrome again, and confirmed OurRoute was disconnected with no
  `tun0`. The temporary config copy in device Downloads was deleted. The
  benchmark history was consequently reset by the test run.
- Reconnected once after restoration and observed a fresh WireGuard handshake,
  then disconnected normally. Final device state is `macmini-m4` selected,
  Chrome selected, VPN off, and no `tun0`. This repopulated one benchmark
  sample on the restored install. After an app force-stop and relaunch while
  disconnected, the Profiles page still showed that sample (latest/median
  465 ms), confirming the encrypted history survives an app process restart.
- Release signing remains unavailable; `assembleRelease` creates an unsigned
  APK.

## 5 December 2026 — Gaming dashboard, diagnostics, and live Thor routing

- Added a separate Gaming page with a launch-target picker limited to selected
  apps, a connect-and-launch action gated on a recent WireGuard handshake, and
  live session duration, handshake age, and WireGuard download/upload rate
  estimates. Landscape uses a compact two-column dashboard; portrait uses a
  vertical layout. Rate conversion has local unit tests for normal samples,
  initial samples, counter resets, and overflow.
- Added Network diagnostics showing configured IPv4/IPv6 default routes and
  DNS, WireGuard handshake state, interface counters, and current rates. It
  explicitly says that in-app pings and benchmarks would use a different path
  because OurRoute is outside the selected-app tunnel.
- On the AYN Thor, installed the debug APK, imported the existing
  `macmini-m4` profile, selected Chrome, and used **Connect & launch game**.
  WireGuard logged a handshake response, Android created `tun0`, and Chrome
  opened after verification. `tun0` had the configured IPv4 address and
  default route; Android's interface filter included Chrome's UID.
- Built and installed the two independent traffic-probe apps. Before connecting,
  both had an IPv4 result and both reported IPv6 unavailable. While connected,
  the selected probe's IPv4 differed from its baseline, its active-network DNS
  differed from baseline, and hostname lookup succeeded. The unselected probe
  retained its baseline IPv4 and DNS and also completed a hostname lookup.
  IPv6 remained unavailable for both probes, so this run provides no IPv6 leak
  comparison.
- Disconnected from OurRoute; Android reported that `tun0` no longer existed.
  The selected probe then returned to its baseline IPv4 and DNS. This verifies
  selected/unselected behavior for these apps and endpoints during this run,
  not all protocols, destinations, or DNS behavior.
- The built-in Thor display rendered the portrait Gaming layout. Screen-2
  rendered the landscape two-column Gaming layout. Settings moved OurRoute from
  the built-in screen to Screen-2 and back; the destination button updated on
  each display. A second run connected the saved profile, observed a WireGuard
  handshake, then moved OurRoute to Screen-2 and back while Chrome remained the
  routed app. Android retained the same VPN network and `tun0` interface at
  `10.88.0.2/32` through both moves. Disconnecting through OurRoute removed
  `tun0`. GameNative itself was not installed/tested.
- A clean debug build, unit tests, debug lint, and unsigned release build
  passed after the dashboard and diagnostics changes. The latest Thor
  `connectedDebugAndroidTest` run before the diagnostics-only screen change
  passed all 10 instrumentation tests. No release signing key was available;
  the release APK is unsigned.
- The Thor ADB setting `stay_on_while_plugged_in` is `3` (USB and AC power).
  Temporary profile and probe APK copies were removed after this run; the
  imported profile remains in OurRoute's encrypted app storage for continued
  testing.
- Follow-up UI validation on the connected Thor confirmed that portrait uses
  stacked dashboard cards and landscape uses a two-column layout. Landscape
  handshake text fits after reducing stat-value typography for that layout.
  ADB screenshots were captured on the built-in and Screen-2 displays, and
  Settings moved OurRoute to each display and back. After these UI changes, a
  clean `testDebugUnitTest`, `lintDebug`, `assembleDebug`, and `assembleRelease`
  run passed. The release APK remains unsigned.
- With the saved profile connected, Wi-Fi was disabled and re-enabled through
  ADB. Android kept `tun0` active while no underlay was available, then attached
  the VPN network to the restored Wi-Fi. Chrome, which remained selected for
  routing, loaded `api.ipify.org` and returned the known VPN exit address
  `192.3.211.108`. The captured log included a handshake initiation during the
  interruption but no later handshake response in the observation window, so
  this verifies one short Wi-Fi recovery and successful selected-app traffic,
  not recovery after a prolonged outage. Wi-Fi was restored and OurRoute was
  disconnected; `tun0` was absent afterward.

## 5 December 2026 — Thor portrait/landscape dashboard and handshake timing

- On the connected AYN Thor, confirmed OurRoute's Gaming page uses a vertically
  stacked portrait layout on the built-in 1080×1920 display and a two-column
  landscape layout on Screen-2 (1240×1080). The landscape launch/profile cards
  and live tunnel statistics remained readable; scrolling exposed the setup
  response card and its measurement limitations.
- Connected `macmini-m4` with Chrome selected. The dashboard reported
  **488 ms** from the connect action to the first observed WireGuard handshake.
  This is the setup response measured from WireGuard's handshake timestamp; it
  is not packet RTT or a game-server latency measurement.
- Kept the VPN active while moving OurRoute from the built-in screen to
  Screen-2 and back. Android retained `tun0` at `10.88.0.2/32` during both
  moves. Disconnected through OurRoute afterward and verified that `tun0` no
  longer existed. The saved profile and Chrome routing selection were retained.

## 5 December 2026 — Android VPN revocation recovery on the Thor

- Connected the saved `macmini-m4` profile with Chrome selected, then opened
  Android's VPN settings and disconnected OurRoute from the system UI. Android
  reported the VPN as stopped and removed the active tunnel; the foreground
  service observed the unexpected `DOWN` callback while the connection was still
  desired and restored the tunnel automatically.
- A new WireGuard handshake response arrived about 0.4 seconds after the
  recovery `UP` callback. The app displayed a recovery notice warning that
  selected apps may have used the normal network during the gap. This is a
  best-effort reconnect, not a no-leak guarantee; no independent traffic probe
  ran during the interruption.
- The initial implementation left a stale “VPN stopped unexpectedly” message
  after the new handshake. Fixed this to show “VPN reconnected after an
  interruption” while retaining the possible-traffic-gap warning. Rebuilt,
  reinstalled with `adb install -r` (preserving encrypted profile data), and
  repeated the system revocation on the updated build; the recovered notice
  appeared and a fresh handshake was observed.
- Disconnected normally through OurRoute after the retest and verified that
  `tun0` was removed. Force-stop, reboot, repeated revocations, and other Thor
  firmware remain untested.
- The updated build passed unit tests, debug lint, and debug and unsigned
  release APK builds. The release APK remains unsigned.

## 5 December 2026 — Thor routing preset and favorites

- Created a temporary **Thor chrome test** preset from the active `macmini-m4`
  profile and selected Chrome, with Chrome configured as the post-handshake
  launch target. The preset appeared with the correct profile, app count, and
  launch summary.
- Chose **Connect & launch**. OurRoute connected `tun0` at `10.88.0.2/32`,
  Android's VPN UID set included Chrome, and Chrome opened after the handshake.
  Chrome then loaded `https://api.ipify.org` and returned `192.3.211.108`, the
  expected VPN exit address. This verifies the preset-to-connect-to-launch
  flow with one app, one profile, and one server on this Thor.
- Toggled the active profile favorite and Chrome favorite on and off, observing
  the filled and unfilled star states. Removed the temporary preset afterward;
  the profile, Chrome selection, and disconnected state were retained.

## 5 December 2026 — AYN Thor handshake-gated launch and QR decoder

- Ran the debug app on the Thor with the saved `ayn` profile and Chrome
  selected. After pressing Connect, Android created the `tun0` interface and
  WireGuard logged a handshake response. OurRoute then displayed its
  post-handshake **Open Chrome** prompt; selecting it brought Chrome to the
  foreground while the VPN network remained active and Chrome's UID remained
  in the VPN UID set.
- The VPN service now samples WireGuard statistics itself, including when the
  dashboard is not actively polling. The connected state requires a handshake
  newer than 180 seconds; after 30 seconds without one, the UI reports a
  degraded tunnel. The successful handshake path was observed on hardware; the
  30-second degraded transition has not yet been forced on the Thor.
- `connectedDebugAndroidTest` passed all 9 instrumentation tests on the Thor,
  including a generated QR bitmap decode test and encrypted profile store
  tests. This exercises the decoder function, not the full system image-picker
  import flow.

## 5 December 2026 — AYN Thor Quick Settings tile

- Installed the current debug build and registered the OurRoute tile through
  Android's Quick Settings tile service on the USB-connected Thor (Android 13,
  API 33). SystemUI created `custom(my.ourtech.route/.OurRouteTileService)`.
- Invoked the tile with the saved `ayn` profile and Chrome selection. Android
  brought up `tun0` with the configured DNS servers and default IPv4 route;
  Chrome's UID was in the VPN UID range. WireGuard logged a handshake response.
  This verifies the tile's connect action on this device.
- Invoked the tile again. The VPN network disappeared from Android connectivity
  state, verifying the tile's disconnect action. The app was left disconnected.
- This command-driven check verifies service behavior, not visual placement or
  usability in the Thor's expanded Quick Settings panel.
- Follow-up on the Thor added the tile to the expanded Quick Settings panel.
  Its title and subtitle were visibly rendered as **OurRoute / Disconnected**;
  after tapping the tile, they changed to **OurRoute / Connected** and Android
  reported `tun0`. Tapping again showed **Disconnected** and removed `tun0`.
  The first title looked truncated because SystemUI retained the old dynamic
  label after the app update; removing and re-adding the tile refreshed its
  metadata. The app now uses a fixed short title and state subtitle.
- Follow-up also exercised the complete QR image-import flow on the Thor. A QR
  image made locally from the existing `macmini-m4` profile was selected from
  Android Downloads. OurRoute imported it as `qr-test`; the profile appeared in
  the profile picker and could be selected. The original `macmini-m4` profile
  was restored as active, `qr-test` was removed with the user's approval, and
  the temporary PNG was deleted from both the device and host. This verifies
  the system image picker, QR decoder, profile validation, and encrypted store
  together; camera scanning is not part of this flow.

## 5 December 2026 — AYN Thor process-death recovery

- With `macmini-m4` active and Chrome selected, connected OurRoute and confirmed
  Android had `tun0` at `10.88.0.2/32`.
- Killed the OurRoute app process with `SIGKILL` through `run-as` while the VPN
  was active. Android restarted `OurRouteTileService`; when SystemUI rebound to
  the tile, OurRoute started `ConnectionService` as a foreground service and
  restored the saved profile and app selection. Logs recorded the backend
  returning `UP`, and `tun0` reappeared.
- Opened `https://api.ipify.org` in the selected Chrome app after recovery. It
  returned `192.3.211.108`, the expected VPN exit address. This verifies one
  abrupt process-death recovery and a selected-app request on this Thor build.
- Disconnected through OurRoute afterward and confirmed `tun0` was removed.
- Android force-stop, reboot, repeated crashes, and other device firmware were
  not tested. This result is not a guarantee against traffic fallback for all
  process or service failures.
- A clean `testDebugUnitTest`, `lintDebug`, `assembleDebug`, and
  `assembleRelease` run passed for the tested build. The release APK remains
  unsigned.
- The Thor instrumentation run then passed all 10 tests. Gradle removed the
  target app package after the instrumentation run, which also cleared its
  encrypted profile and app-selection data. Reinstalled OurRoute and restored
  `macmini-m4` from the existing local config, selected Chrome again, and
  confirmed the app was disconnected with no `tun0`. The temporary plaintext
  config copy on the device was deleted. Avoid running this instrumentation
  task against the user's app data without first planning for that reset.

## 5 December 2026 — AYN Thor unavailable endpoint

- Imported a temporary profile copied from `macmini-m4` with its endpoint set
  to the reserved documentation address `192.0.2.1:51820`. The active test
  profile kept Chrome selected.
- After granting Android's VPN consent again, OurRoute created `tun0` but did
  not receive a WireGuard handshake. The dashboard displayed **VPN on · no
  recent handshake**, explained that the tunnel was active but the server had
  not completed a handshake, and warned that selected traffic might not work.
- Android's connectivity diagnostics reported the active VPN network on `tun0`
  and included Chrome's UID in the VPN UID set. Chrome's request to
  `api.ipify.org` remained blank with no response during the observation
  window. This supports that the selected app was assigned to the active
  interface in this case; it is not packet-capture proof that traffic can never
  fall back on every device or failure mode.
- Disconnected and confirmed `tun0` was removed. Removed the temporary profile,
  restored `macmini-m4` as active, confirmed Chrome remained selected, and
  deleted the temporary plaintext test file from the device.
- Always-on remains disabled in the manifest. [Android's VPN documentation](https://developer.android.com/develop/connectivity/vpn)
  explains that lockdown can block all traffic that does not use the VPN, which would affect the
  unselected apps in OurRoute's split-tunnel setup. Boot restoration and
  always-on behavior without lockdown have not been verified on this device.

## 5 December 2026 — AYN Thor, USB ADB

- Installed the debug build on the connected AYN Thor (Android 13, API 33).
  The device reports a built-in 1080×1920 display and a secondary
  1080×1240 display. The secondary display was off during this run.
- Connected the Thor's already-imported `ayn` profile with Chrome selected.
  Android reported the OurRoute VPN interface active with the configured
  tunnel DNS and IPv4 default route; IPv6 was configured unreachable.
- The post-connect prompt opened Chrome. Android's VPN UID set included
  Chrome's package UID. This verifies app launch and Android per-app route
  assignment, but does not independently verify Chrome's observed public IP or
  packet-level traffic path. No independent probe app or external endpoint
  capture was used on this run.
- Disconnected through OurRoute after the check; the VPN interface was no
  longer reported afterward. The emulator remained stopped.
- Installed the orientation-aware dashboard build on the Thor. The landscape
  dashboard rendered the connection card beside the profile and selected-app
  summaries, with Connect fixed and visible. An attempted rotation through
  Android's standard user-rotation setting did not rotate the Thor's active
  screen, so the portrait layout is not verified on this device.
- After the bounded-recovery changes, connected the saved profile again and
  confirmed Android assigned Chrome's UID to the VPN. Disconnected through
  OurRoute and confirmed the VPN network was absent afterward. This verifies
  normal connect/disconnect on the Thor; an unexpected-drop retry is still
  untested on hardware.

## 5 December 2026 — Android 16 emulator

- With the same live profile reused only inside the emulator, the selected
  traffic probe used the VPN IPv4 exit and the VPN's configured DNS resolver;
  its IPv6 probe was unavailable. The unselected probe retained its normal
  IPv4, IPv6, and system DNS results.
- A clean debug build, unit tests, all 8 connected instrumentation tests, debug
  lint, and the unsigned release build completed successfully after the
  recovery changes.
- While connected, the OurRoute app process was killed with `SIGKILL` from the
  emulator's root shell. Android restarted the sticky foreground service, the
  WireGuard tunnel re-established, and a fresh selected-probe request again
  used the VPN. A fresh unselected-probe request still used the ordinary
  network. This checks one emulator process-death scenario; it does not prove
  recovery on every Android device or after force-stop, reboot, or every network
  handover.
- The Mac tunnel remained disconnected. The temporary imported profile and
  test app data were removed from the emulator after the run.

## 4 December 2026 — Android 16 emulator

- Debug and unsigned release APKs built; debug lint and unit tests passed.
- Eight instrumented profile-storage tests passed on the API 36 emulator.
- A real WireGuard profile was imported into an emulator. A handshake was
  observed, and two independently installed test apps compared their IPv4
  addresses before and during the connection. The selected app's address
  changed; the unselected app's address stayed the same.
- In a further live test, the selected app returned to its original IPv4
  address after disconnecting, then returned to the VPN address after
  reconnecting. Returning to the app showed the connection as active. This
  does not establish recovery after process death or a network change.
- A separate live test enabled and disabled airplane mode on the emulator.
  After network access returned, the selected probe again used the VPN IPv4
  address and the unselected probe used its original IPv4 address. This is
  one interruption scenario, not a test of every Wi-Fi/cellular handover.
- The connection notification permission prompt and enabled state were checked
  on Android 16. Search remained reachable and returned a result after scrolling
  on a reduced emulator display.
- A temporary copy of the real profile with its DNS line removed was imported
  by explicitly choosing a resolver in the app. The VPN connected; the selected
  probe reported the chosen DNS server in Android's active network properties
  and resolved a hostname. The unselected probe's reported DNS configuration
  stayed unchanged. This checks configuration and lookup, not the network path
  of every DNS request or app-specific encrypted DNS behavior.
- After a connected app process was force-stopped and the app was reopened,
  the app displayed a warning that the previous connection had ended. This
  warns of possible fallback; it does not keep the VPN running or block traffic.
- Android's VPN settings were used to disconnect the active tunnel while the
  app was in the background. With notification permission granted, an
  interruption notification appeared, and returning to the app showed the
  unexpected-disconnect warning. This covers Android-initiated revocation
  while the app process remains alive, not abrupt process death.
- A separate user-requested disconnect did not post an interruption alert.
- With a temporary profile whose endpoint was replaced by a non-responsive
  documentation address, the selected probe could not reach its IPv4 endpoint,
  the unselected probe retained its normal IPv4 address, and the app displayed
  its no-recent-handshake status. This checks one unavailable-server scenario;
  it does not prove behavior for every failure or network transition.
- During the airplane-mode test, both probes obtained an IPv6 result before
  connection; neither obtained one during the IPv4-only VPN connection. This
  is evidence that the selected probe could not reach the IPv6 test endpoint in
  that run, but does not establish complete IPv6 leak protection. The unselected
  probe's IPv6 also failed during that run, so underlying connectivity may have
  changed. An earlier run saw IPv6 available to the unselected probe but not
  the selected one, although the latter's baseline was unavailable as well.
- In a later run both probes had IPv6 before connecting; the selected probe could
  not reach the IPv6 endpoint during the IPv4-only VPN, while the unselected
  probe could. This is a controlled observation for that endpoint, not a full
  IPv6 leak audit.
- The temporary imported profile and test app data were removed from the
  emulator after each run. The Mac tunnel was confirmed disconnected before
  the live tests.

## 5 December 2026 — Release bundle

- `scripts/package-release.sh` created `dist/OurRoute-Android-0.1.0/` from the
  already-built debug and unsigned release APKs. It included the user and
  developer documentation, dependency inventory, runtime component list,
  third-party notices, license texts, and the pinned upstream
  `desugar_jdk_libs` 2.1.5 source archive.
- The upstream source archive SHA-256 matched the pinned value, and every file
  in the bundle passed its generated `SHA256SUMS` check. The release APK remains
  unsigned; the debug APK is signed only with the local debug key.
- This verifies packaging and checksums, not installation or production signing
  of the release APK.

These tests do not establish DNS privacy, reliable behavior across every
network change or Android implementation, or compatibility with GameNative on
real hardware. Selected apps may fall back to the ordinary network if the VPN
stops. Process recovery was verified on an Android 16 emulator and once after
an app-process kill on the AYN Thor. Android force-stop behavior was verified
only on the emulator, where automatic restart remains disabled until the user
launches the app again.

## 5 December 2026 — Profile import and edge-to-edge UI

- On the AYN Thor (Android 13/API 33), imported the existing `macmini-m4.conf`
  through Android's document picker. The review dialog showed the profile name
  and generic validation status without rendering configuration secrets. Saved
  it, then confirmed the selected profile was available in OurRoute. The saved
  profile was restored after instrumentation tests removed the app package;
  Chrome was selected again and the VPN was left disconnected.
- Re-imported the same file and confirmed OurRoute offered the existing profile
  instead of creating a duplicate. Unit and device tests also verify that
  whitespace-normalized duplicates are rejected by encrypted profile storage.
- Pasted a complete synthetic WireGuard profile using reserved documentation
  keys and endpoint values, reviewed it, and saved it as an encrypted profile.
  It appeared in the profile catalog; I then removed that temporary profile
  and confirmed `macmini-m4` and the Chrome selection remained active. With the
  keyboard still open after entering the full configuration, **Review** was
  tappable and opened the review step. The synthetic endpoint was never
  connected.
- Pasted invalid text into the multiline editor. With the keyboard open, both
  **Cancel** and **Review** remained visible and reachable. Review displayed a
  generic WireGuard validation message and did not echo the pasted contents.
- Chose **Scan QR**, observed the Android runtime camera permission prompt, and
  denied it. OurRoute returned an actionable message pointing to QR image and
  paste alternatives. This device reports zero cameras through
  `dumpsys media.camera`, so live camera preview and live scanning could not be
  tested here. The rotated-frame and invalid-frame decoder tests use synthetic
  QR image data and do not replace a real camera scan test.
- Checked the main dashboard and profile page in portrait (1080×1920) and
  landscape (1920×1080) on the primary display. The status/header area and
  bottom app navigation remained within the safe content bounds. The paste
  dialog's actions remained visible with the keyboard open. Android reported
  gesture navigation mode 2; a temporary mode setting change was restored to 2.
  A complete visual test under a persistent three-button-navigation setup was
  not available on this device. Earlier AYN Thor tests verified moving the app
  to Screen-2 while connected and disconnected; this run did not repeat the
  connection/display lifecycle test.
- Validation after the final code changes: 24 JVM unit tests passed, debug lint
  completed, debug and unsigned release APKs built, and all 15 connected
  instrumentation tests passed on the Thor. The instrumentation suite includes
  bitmap, luminance-frame, rotated-frame, invalid-frame QR decoder cases and
  encrypted profile-store duplicate detection. No live WireGuard connection was
  attempted during this UI/import validation run.
- Android 15 and Android 16 edge-to-edge behavior was not exercised on a device
  in this run. The app uses AndroidX Activity's `enableEdgeToEdge` API and
  Compose safe-drawing/IME insets; system-enforced behavior on Android 15/16
  still needs validation on those OS versions. The release APK remains unsigned.

## 5 December 2026 — Android localization resources and platform overview

- Moved Android interface copy into default `values/strings.xml` resources across
  the dashboard, routing and profile editors, legal acceptance and documents,
  connection recovery, diagnostics, QR scanner, Quick Settings tile, foreground
  notifications, and diagnostic report export. Routing logic continues to use
  stable internal route/mode keys rather than translated labels.
- Added quantity-aware plurals for handshake ages and benchmark sample counts,
  and resource-backed formatting for rates, units, network names, and handshake
  timing. Connection recovery now tracks interruption state separately from
  rendered text so a locale change cannot break recovery messaging.
- XML and source-reference audit found 417 string/plural resources, no duplicate
  names or unresolved `R.string`/`R.plurals` references, and no hardcoded English
  `Text(...)` calls in Kotlin UI sources. The app currently contains only the
  English default locale; no translated locale or localized visual layout has
  been verified.
- `./gradlew :app:testDebugUnitTest lintDebug assembleDebug assembleRelease`
  passed: 42 JVM tests, lint with 0 errors (49 warnings and 6 hints), debug APK,
  and unsigned release APK. The lint warnings include existing non-blocking
  findings outside this localization change. The resource-format and Kotlin
  compilation paths were exercised for both debug and release variants.
- This pass did not install the build on the AYN Thor or repeat device VPN,
  navigation, or multi-display tests; it only changes Android text/resources,
  report labels and connection-message rendering. macOS source was not changed.

## 5 December 2026 — Recovery retry concurrency guard

- Extracted the bounded recovery schedule into a pure policy: four attempts with
  delays of 0, 1, 2, and 4 seconds, plus a generation/disconnect validity check.
  Recovery now rechecks the generation after the backend call, and only the
  current generation may clear the shared busy state. This prevents a stale
  attempt invalidated by a newer lifecycle operation from marking that newer
  operation idle prematurely.
- Added three JVM tests for the exact delay sequence, generation/disconnect
  invalidation, and out-of-range attempts. `testDebugUnitTest` passed all 45
  tests; `lintDebug` completed with 0 errors (49 warnings and 6 hints), and
  debug plus R8-shrunk unsigned release builds succeeded.
- No Android device was attached for this pass (`adb devices` returned no
  devices), so recovery during live network switching, VPN revocation, or
  process death was not re-tested on hardware. These tests validate the retry
  policy and stale-generation predicate, not backend/OS recovery behavior.
- Regenerated `dist/OurRoute-Android-0.2.7/` with the updated APKs and current
  documentation. The pinned `desugar_jdk_libs` source archive SHA-256 matched,
  and every file listed in the bundle's `SHA256SUMS` verified. The release APK
  remains unsigned.
- The `:app:assembleDebugAndroidTest` task also compiled and packaged the
  instrumentation APK successfully. It was not installed or run because no
  Android device/emulator was attached.

## 5 December 2026 — Handshake-derived connection status policy

- Extracted the foreground service's interface/handshake/timeout state decision
  into `ConnectionHandshakeStatePolicy`. It reports disconnected when the
  interface is down, connected only with a recent WireGuard handshake, degraded
  at the configured timeout boundary, and awaiting-handshake before that
  boundary or when no attempt timestamp is available. It does not stop or
  restart the VPN.
- Added five JVM tests for interface-down precedence, pre-timeout state,
  timeout boundary, successful recent handshake, and missing attempt timestamp.
- A clean `./gradlew --no-daemon --max-workers=2 --console=plain clean
  :app:testDebugUnitTest lintDebug assembleDebug assembleRelease` run passed:
  all 50 JVM tests, lint with 0 errors (49 warnings and 6 hints), debug APK,
  and R8-shrunk unsigned release APK. The instrumentation APK also compiled
  successfully with `:app:assembleDebugAndroidTest`.
- The first incremental run failed because a stale generated
  `ourroute_icon 3.png` remained under `app/build/intermediates`; source
  contains only `app/src/main/res/drawable-nodpi/ourroute_icon.png`. Cleaning
  generated build outputs resolved the collision without a source asset edit.
- Regenerated `dist/OurRoute-Android-0.2.7/` after the successful clean build;
  the pinned `desugar_jdk_libs` source archive checksum matched. The bundle's
  complete `SHA256SUMS` manifest was verified after packaging.
- Hardware validation remains outstanding: no Android device or emulator is
  currently attached to ADB. This policy unit coverage does not verify backend
  callbacks, live handshake timing, service recovery, or network fallback on a
  real device.

## 5 December 2026 — Sensitive-data handling source review

- Reviewed app-owned log calls: observed messages contain fixed lifecycle text,
  state flags, or exception class names; none include WireGuard profile text,
  private keys, endpoints, DNS addresses, selected app names, or package IDs.
  Import parser failures use fixed fallback text except controlled validation
  messages. `ProfileImportErrorsTest` verifies that a synthetic exception
  containing a private-key value is not rendered to the user.
- `SanitizedDiagnosticSnapshot` has no profile/configuration, endpoint, DNS,
  app-name, or package-ID fields. `DiagnosticReportTest` verifies the rendered
  report omits sentinel values for those categories. This is a source/model
  review and unit coverage, not observation of every OS/library log emitted at
  runtime.
- The paste and profile-review surfaces set `FLAG_SECURE`; the camera QR
  scanner also sets it. Paste UI warns that the keyboard or clipboard manager
  may retain copied text. OurRoute does not automatically read or clear the
  clipboard. System file pickers, keyboards, and clipboard managers remain
  outside the app's control.
- No device was attached for screenshot, recent-task preview, clipboard, or
  full runtime-log validation during this review. Existing AYN Thor checks
  cover other profile-import flows; these specific privacy surfaces need a
  manual device pass before release.

## 5 December 2026 — Preset-switch disconnect failure handling

- Reviewed the connected preset-switch path and found it cleared the saved
  desired-connection flag before disconnecting, but left it cleared if the
  backend failed while the existing tunnel remained active. The failure path
  now restores that flag from `Connection.connected`; if the tunnel is already
  down, it records the disconnected state. The existing error remains visible
  and the requested preset is not applied.
- Added `PresetSwitchFailurePolicy` with tests for both backend outcomes: retain
  desired state and the current connection status when the tunnel is still up;
  clear desired state and report disconnected when it is down. These tests
  cover the pure resolution rule, not a forced backend failure on device.
- A clean Android build passed after both the failure-path fix and policy tests:
  `clean :app:testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
  assembleRelease` completed successfully. All 52 unit tests passed; lint
  reported 0 errors, 49 warnings and 6 hints; debug, instrumentation-test, and
  R8-shrunk unsigned release APKs were built.
- No Android device was attached, so a forced backend-disconnect failure and
  subsequent service restoration still need device/backend integration testing.

## 5 December 2026 — Foreground-service manifest declaration review

- Reviewed Android's Android 14+ foreground-service type requirements and
  added an instrumentation assertion for the packaged `ConnectionService`
  type, special-use subtype property, and declared permission. The app starts
  this service before the WireGuard backend establishes the tunnel, so changing
  it to the `systemExempted` VPN-app type requires separate runtime-eligibility
  validation; no speculative type change was made.
- The assertion source still needs instrumentation execution on API 34+.
- `:app:assembleDebugAndroidTest` compiled and packaged the updated test APK.
  `aapt dump xmltree` on the built debug APK confirmed the packaged permission,
  `specialUse` type value `0x40000000`, and exact subtype property. The clean
  validation build passed all 52 JVM tests, lint (0 errors, 49 warnings and 6
  hints), and debug, instrumentation-test, and R8-shrunk unsigned release
  builds. The instrumentation assertion itself was not executed because no
  Android device/emulator was attached. Android 15/16 emulator CI may exercise
  it when the remote workflow runs; that workflow has not yet supplied evidence
  for this change. Play Console declaration and acceptance remain
  publisher-side checks.

## 5 December 2026 — Connection Guard row focus and tap target

- Made the complete Connection Guard setting row toggleable with checkbox
  semantics and the existing D-pad focus outline, instead of limiting
  keyboard/controller activation to the small checkbox. The visible text and
  checked state remain paired under one accessible control.
- A source audit found no hardcoded literal UI copy in Compose `Text` calls or
  content descriptions; remaining string literals found by the check are
  decorative emoji. This pass adds no locale resources.
- `:app:testDebugUnitTest lintDebug assembleDebug assembleRelease` completed
  successfully after the change: 52 JVM tests passed, lint reported 0 errors
  (49 warnings and 6 hints), and debug plus R8-shrunk unsigned release APKs
  were built. Physical D-pad and TalkBack interaction were not exercised
  because no Android device is attached.

## 5 December 2026 — Restore active config for subsequent recovery

- Source review found `restoreDesiredConnection` re-established a saved profile
  after process death but did not set `Connection.activeConfig`. The tunnel
  callback therefore had no config to pass to `scheduleRecovery` on a later
  network loss or unexpected tunnel drop. The restoration path now stores the
  exact routed config and profile ID in memory before it raises the tunnel.
- This is a code-path fix; no process-death-then-network-switch scenario has
  been run on hardware during this pass. The existing process-death test only
  proves the tunnel was restored once and selected traffic worked afterward.
- A clean `:app:testDebugUnitTest lintDebug assembleDebug
  assembleDebugAndroidTest assembleRelease` run passed: 52 JVM tests, lint
  with 0 errors (49 warnings, 6 hints), and debug, instrumentation-test, and
  R8-shrunk unsigned release APK builds. No Android device was attached, so
  this run does not exercise the subsequent recovery callback.

## 5 December 2026 — Preserve confirmed handshake on stats-read failure

- Extracted handshake timestamp selection into `HandshakeObservationPolicy`.
  If `GoBackend.getStatistics()` fails, the monitor retains the last confirmed
  handshake until it ages past the existing freshness window. If a stats
  sample is available but contains no handshake, it reports no handshake
  rather than preserving stale evidence.
- Added JVM tests for transient stats failure, a newer observed timestamp, an
  available sample without a handshake, and invalid negative observations.
  These cover selection logic, not a real backend statistics failure on device.
- A clean `:app:testDebugUnitTest lintDebug assembleDebug
  assembleDebugAndroidTest assembleRelease` build passed: all 56 unit tests,
  lint with 0 errors (49 warnings and 6 hints), and debug, instrumentation-test,
  and R8-shrunk unsigned release APKs. No Android device was attached, so
  `GoBackend.getStatistics()` failure behavior remains unverified on hardware.
