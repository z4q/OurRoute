# Dependency inventory and license checks

The 118 locked release runtime dependency coordinates resolved on 6 December
2026 are listed in `app/src/main/assets/RUNTIME_COMPONENTS.txt`. The list is
generated from Gradle's release runtime lock before CI builds and release
packaging; a regression test checks that it contains only sorted runtime
coordinates. It includes platform variants and metadata coordinates used to
resolve the APK. The bundled notice and license texts are also available from
the app's **Licenses** screen.

- Maven metadata for the resolved runtime components declares Apache 2.0; the
  two components whose own POMs omit a license field (Guava ListenableFuture
  and ZXing Core) were checked against their upstream license information and
  are also covered by the bundled Apache 2.0 text. The resolved AndroidX
  Biometric 1.4.0 dependency and its AndroidX transitives declare Apache 2.0.
  Forty-one `license.txt` entries found across the resolved AAR/JAR artifacts
  had identical Apache 2.0 terms. The bundled Apache text includes those terms
  and its optional appendix.
- The WireGuard Android tunnel library is distributed under Apache 2.0. Its
  release APK contains `libwg-go.so` and `libandroidx.graphics.path.so` for
  `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`. The Go binary reports Go
  1.24.3, WireGuard revision `f333402bd9cb`, and `golang.org/x/crypto` 0.38.0,
  `x/net` 0.40.0, and `x/sys` 0.33.0. The LICENSE and PATENTS files for those
  exact Go module versions match the bundled Go license and patent grant byte
  for byte. The AndroidX native library is covered by the Apache 2.0 notice.
- Core library desugaring also packages `com.android.tools:desugar_jdk_libs`
  2.1.5, which is resolved on a separate configuration from the runtime
  classpath. Its POM specifies GPLv2 with the Classpath Exception. The bundled
  license matches upstream's `LICENSE` at commit
  `73170c345e6a762fc6a1f0301bb15218850023ef`; that commit sets the JDK 11 Maven
  artifact version to 2.1.5 and builds the jar from `jdk11/src`. The exact
  source tree is available at the immutable upstream commit linked in
  `THIRD_PARTY_NOTICES.txt`. The APK does not embed that source, but
  `scripts/package-release.sh` includes the pinned source archive beside both
  APKs and writes a checksum manifest. Distribution must preserve the full
  bundle alongside the release APK.
- The Go library and runtime notices are bundled separately. The APK excludes
  the WireGuard command-line tool native libraries; the tunnel library remains.

This audit covers the dependency set and native files in the current APK, and
the local release bundle includes OurRoute's MIT license, the dependency lock,
artifact verification metadata, and desugaring source archive. Repeat the
inventory after dependency updates and distribute the complete bundle with the
release APK. Gradle has an opt-in signing configuration that reads local
Gradle properties or environment secrets and rejects partial credentials. No
production signing identity is configured here, so the current release APK is
unsigned.

## Current Android build library versions

The Android app uses Kotlin/Compose compiler plugin 2.5.0, AGP 9.4.1, Gradle
9.6.0, Compose BOM 2026.12.00, Lifecycle Runtime KTX 2.11.1, and Kotlin
coroutines Android 1.11.0. It compiles against API 37.2 while keeping
`targetSdk` at 36 so runtime platform behavior does not change as part of this
toolchain update. The release runtime inventory contains 118 locked
coordinates.

AGP 9's built-in Kotlin support replaced `org.jetbrains.kotlin.android`; the
Compose compiler plugin remains explicitly pinned at 2.5.0. Kotlin's published
compatibility table lists AGP through 9.4.1 for Kotlin 2.5.0, so this project
uses AGP 9.4.1 instead of the incompatible 9.5.3 proposed by Dependabot PR #1.
AGP 9.4 requires Gradle 9.6 and supports API 37.2. The Compose 2026.12.00 BOM
and Lifecycle 2.11.1 now pass AAR metadata checks at API 37.2. The app also
declares `material-icons-core` directly because its UI imports those APIs.
See the official [Kotlin/AGP compatibility table](https://kotlinlang.org/docs/gradle-configure-project.html),
[AGP 9.4 release notes](https://developer.android.com/build/releases/agp-9-4-0-release-notes),
[AGP built-in Kotlin migration guide](https://developer.android.com/build/migrate-to-built-in-kotlin),
[Compose dependency setup](https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler),
and [Lifecycle release notes](https://developer.android.com/jetpack/androidx/releases/lifecycle).

The app's dependency lock, Gradle plugin/artifact SHA-256 verification
metadata, and runtime inventory were regenerated and consumed successfully by
a second clean build without generation flags. The Kotlin 2.4.20 / older AGP
trial recorded below is historical; the new Kotlin 2.5.0, AGP 9.4.1 and
Gradle 9.6.0 stack now passes both debug compilation and R8 release shrinking.

## CI dependency update controls

The root Android Actions workflow pins each third-party action to an immutable
upstream commit SHA. The commit IDs were checked against their upstream release
tags on 5 December 2026. Root Dependabot configuration checks GitHub Actions and
the Android Gradle dependencies weekly. Android module dependency versions are
recorded in `app/gradle.lockfile`, and `gradle/verification-metadata.xml`
verifies resolved dependency artifacts using SHA-256 on every build. These files
pin the versions and bytes used by CI and local builds; they do not establish
that a dependency is vulnerability-free. Dependency scanning is handled
separately below; locking and checksum verification are not an independent
audit of upstream action code.

The Android CI workflow also runs `scripts/verify-reproducible-build.sh` after
the main build job. It performs two clean debug and unsigned release builds
and compares their APK SHA-256 hashes in the same runner environment. This
guards repeatability for a fixed CI toolchain; it does not prove identical
artifacts across OS/JDK/SDK environments or release-signing identities. Its
hosted result remains unverified until GitHub runs the updated workflow.

The Gradle Wrapper is pinned to Gradle 9.6.0 with the official binary
distribution SHA-256; AGP 9.4 requires at least Gradle 9.6. See the
[9.6.0 release notes](https://docs.gradle.org/9.6.0/release-notes.html) and
[published distribution checksums](https://gradle.org/release-checksums/).

The separate `.github/workflows/android-dependency-scan.yml` checks the
`releaseRuntimeClasspath` lock entries weekly and on relevant changes. The
runtime lock is derived from Gradle's generated lock file so test-runner and
build-plugin configurations are not reported as shipped app dependencies.
The workflow exports the filtered lock and uploads it as a short-lived artifact,
then calls OSV-Scanner's reusable workflow with that artifact as its only scan
target. It does not scan the repository directory or the unfiltered Gradle
lock, following OSV-Scanner's [specific-lockfile action guidance](https://github.com/google/osv-scanner/blob/main/docs/github-action.md#scan-specific-lockfiles).
The reusable workflow generates SARIF and uploads it to GitHub code scanning on
push, schedule, and manual runs. Code-scanning upload is disabled on
`pull_request` runs so forked pull requests can run the vulnerability check
without a write-capable token; the report remains available as a workflow
artifact and findings still fail the scan. Only the scan job grants
`contents: read`, `actions: read`, and `security-events: write`; it has no
repository write, package, or deployment permissions. This follows the
[OSV-Scanner reusable-workflow guidance](https://google.github.io/osv-scanner/github-action/#scheduled-scans).

Profile QR scanning uses the existing ZXing Core dependency to decode Camera2
YUV frames and QR images. Camera access uses Android's platform Camera2 APIs;
no camera framework dependency was added. `android.permission.CAMERA` is
optional at install time and requested at runtime only when the user chooses
**Scan QR**. File, image, and paste imports do not require camera permission.

## Privacy, storage, and permissions review

- `android:allowBackup="false"` is paired with `fullBackupContent` rules for
  Android 11 and lower and `dataExtractionRules` for Android 12 and newer. The
  rules explicitly exclude all app storage domains from cloud backup,
  device-to-device transfer, and supported cross-platform transfer. This is
  important because encrypted profile files depend on device-local Keystore
  keys and would not be portable if restored without those keys. See Google's
  [backup and restore guidance](https://developer.android.com/identity/data/autobackup).
  Profile contents, presets, and handshake
  response samples use AES-GCM in app-private files with separate Android
  Keystore keys. Keystore hardware backing is device-dependent and is not
  asserted. SharedPreferences hold selected package names and user settings in
  app-private, unencrypted storage.
- `android:usesCleartextTraffic="false"` explicitly disables cleartext HTTP
  for app networking. The tunnel uses encrypted WireGuard transport, and the
  only app-provided web link opens the HTTPS project release page.
- Configuration-entry/review UI and the camera QR scanner set `FLAG_SECURE` so
  Android screenshots and the recent-task preview are protected while secrets
  are visible. File pickers and third-party keyboards/clipboard managers are
  system or third-party surfaces; OurRoute cannot control their retention.
  OurRoute does not read the clipboard automatically. No crash-reporting,
  analytics, ads, telemetry, or remote account SDK is included.
- Permissions currently declared: `INTERNET` (WireGuard tunnel networking),
  `ACCESS_NETWORK_STATE` (network-change recovery and report transport label),
  `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE` (user-initiated
  persistent VPN service), `POST_NOTIFICATIONS` (optional alerts), and
  `CAMERA` (optional QR scanning). Launcher-app visibility is declared through
  a narrow `<queries>` intent; there is no `QUERY_ALL_PACKAGES` permission.
  `PACKAGE_USAGE_STATS` is optional and is used only when the user explicitly
  grants Usage Access in Android Settings. It reads recent foreground-use times
  locally to rank the app chooser; OurRoute does not persist or upload this
  history. The in-app prompt explains the purpose before opening Usage Access
  settings. Android requires this special access to query `UsageStatsManager`;
  review its distribution disclosure alongside installed-app visibility before
  any Play release ([API reference](https://developer.android.com/reference/android/app/usage/UsageStatsManager)).
  The Storage Access Framework handles profile and QR-image selection without
  storage permissions. Always-on VPN is currently opted out in the VPN service
  manifest. Android supports per-app routing with always-on; OurRoute has not
  yet integrated the WireGuard backend's system-start callback with saved
  profile restoration, its Terms/app-inventory consent gates, or system-owned
  disconnect behavior. Lockdown can also block unselected apps. Keep the opt-out
  until those lifecycle paths are implemented and device-tested. See the
  [Android VPN guide](https://developer.android.com/develop/connectivity/vpn)
  and the [WireGuard backend callback API](https://github.com/WireGuard/wireguard-android/blob/master/tunnel/src/main/java/com/wireguard/android/backend/GoBackend.java).
- Play treats installed-app inventory as sensitive user data. Before the app
  queries launcher-visible package names and IDs, it displays a separate
  in-app disclosure and records the user's affirmative action with a version
  and timestamp in local preferences. Declining prevents the app list from
  loading and blocks VPN connection entry points, including saved-connection
  restoration. This is a project-side privacy
  control, not a determination that Play will accept the Data safety or
  VpnService declarations. The publisher must describe package visibility and
  tunnel use accurately in Play Console and confirm whether additional
  disclosure material is required for its release. Users can review or
  withdraw access under Settings → Legal → App list access while disconnected;
  withdrawal stops future reads/connections and retains saved package choices
  locally until consent is restored or app data is reset.
- `ConnectionService` declares the Android 14+ `specialUse` foreground-service
  type and the subtype `Keep the user-initiated VPN connection running`. This
  service starts before WireGuard establishes the tunnel and owns status
  monitoring and recovery. Android also documents `systemExempted` for eligible
  VPN apps configured through system VPN settings; OurRoute's runtime
  eligibility for that category and the appropriate transition point have not
  been validated on Android 14+. Keep the current declaration until that
  lifecycle is proven, and include the special-use subtype in the publisher's
  Play Console foreground-service declaration/review. The manifest assertion
  test verifies metadata presence, not Play policy acceptance.
- Reset app data deletes app-private files/preferences and the known app
  Keystore aliases after the user confirms and disconnects. Uninstalling also
  removes local profile access; retain a source configuration before reset if
  the user needs to import it again.

## Google Play VpnService distribution review

Rechecked Google's [Developer Program policy](https://support.google.com/googleplay/android-developer/answer/18265346),
[User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311),
and [VpnService policy guidance](https://support.google.com/googleplay/android-developer/answer/12564964)
on 5 December 2026.
Google Play limits `VpnService` to apps whose core functionality is VPN or a
listed exception, requires the VPN use to be documented in the Play listing,
and requires traffic between the device and VPN endpoint to be encrypted. Its
User Data and prominent-disclosure rules also apply when sensitive data is
accessed or collected. OurRoute is a network-routing/VPN utility and uses
WireGuard encryption, but this audit is not a Play eligibility or policy
approval. The publisher must accurately answer whether VPN is the app's core
functionality or identify a permitted exception; a general network-tool label
does not itself establish eligibility. Google Play can reject a use that does
not fit an allowed category.

The declaration guidance asks for a review video no longer than 90 seconds
showing app launch, the full in-app VpnService disclosure (scroll slowly if
needed), the consent path including the Android VPN permission prompt, and the
decline path followed by how to reopen the disclosure. Capture this from the
actual release build and confirm its wording explains why OurRoute needs the
VPN service and how it routes traffic through the user's WireGuard endpoint.
The listing, Data safety form, stable privacy-policy URL, developer identity
and privacy contact, disclosure wording, declaration, and complete release
package must be reviewed and submitted by the publisher. Policy text and Play
review decisions can change; this source audit does not substitute for Play
Console review.

## CI workflow security review

The Android build/test workflow declares `contents: read` and runs a dedicated
actionlint job whenever Android source or any workflow file changes. It
downloads the pinned actionlint 1.7.12 Linux archive and verifies its published
SHA-256 before execution; the build and artifact jobs depend on this check. The separate
runtime-dependency scan workflow declares `contents: read`, `actions: read`,
and `security-events: write` for SARIF upload. Both use immutable action
commit references and neither requests production signing credentials. Each
checkout sets `persist-credentials: false` because subsequent Gradle, emulator,
packaging, and scan steps do not need authenticated Git commands. CI can produce
an unsigned release APK and checksums, but it cannot produce a publisher-signed
release because the workflow intentionally has no signing secrets. Local builds
can use the opt-in release-signing configuration documented in `README.md`.
The API 35/36 emulator job runs instrumentation tests against emulated
platform behavior; it does not verify real VPN traffic or handheld hardware.
The workflows still need their first successful run on GitHub before their
runner and artifact behavior is considered remotely validated.

## Remaining distribution review

License notices and the pinned desugaring source archive are bundled with the
release artifacts. The previous OSV-Scanner 2.7.1 report covered the old 109
locked release runtime dependency versions; rerun the filtered scan for the
current 118-coordinate inventory before distribution. An earlier scan of the full 274-package
Gradle lock file found 83 advisories across 16 package/version combinations,
all mapped to `_internal-unified-test-platform-*` build/test configurations
and absent from `releaseRuntimeClasspath`; these are toolchain findings and
remain separate from the shipped APK inventory. OSV's database coverage does
not replace a manual review or penetration test. Public distribution remains
blocked on a monitored privacy contact, stable public privacy-policy URL,
qualified legal review, completed Play Console declarations, and valid
release signing keys.

Android developer verification is a separate distribution readiness item.
See the current [Android developer verification overview](https://developer.android.com/developer-verification),
the [November 2026 rollout update](https://developer.android.com/blog/posts/android-developer-verification-2027),
and [Google Play Developer Program Policy](https://support.google.com/googleplay/android-developer/answer/18265346).
As of 6 December 2026, Google's 19 November update says protections went live
on 30 September for participating stores in Brazil, Indonesia, Singapore, and
Thailand on certified Android devices. A broader rollout begins in January
2027 with Google Play, Galaxy Store, Honor, Oppo, Xiaomi, Transsion, and Vivo;
protections will then gradually expand across countries and installation
sources over several months. This is a changing rollout, not proof of this
app's registration or Play compliance. The current ADB-installed Thor test
build does not establish registration. Before publishing, the app owner should
check registration for package `my.ourtech.route` and its production signing
identity in Play Console or Android Developer Console and confirm the active
rollout scope. The current APK is unsigned, so its production signing identity
and registration are not yet established.
