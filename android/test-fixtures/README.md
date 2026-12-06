# Traffic probes

The `traffic-probe` project builds two separate test-only Android apps with
different package IDs and UIDs. They display the public IPv4 and IPv6 addresses
returned by ipify, the DNS servers reported by Android for their active network,
and the result of a system hostname lookup. They do not write those results to
the OurRoute log or ship in the OurRoute APK. Running a probe sends requests to
ipify and performs public DNS lookups; the destination services can see the
source address as usual.

Build and install the two debug variants on a disposable emulator:

```sh
cd android
./gradlew -p test-fixtures/traffic-probe assembleDebug
adb install -r test-fixtures/traffic-probe/app/build/outputs/apk/selected/debug/app-selected-debug.apk
adb install -r test-fixtures/traffic-probe/app/build/outputs/apk/unselected/debug/app-unselected-debug.apk
```

Open each probe before connecting to record its baseline, then import a test
profile, select only **OurRoute Probe Selected**, connect, and open both probes
again. The selected app should report the VPN IPv4 exit; the unselected app
should retain its baseline address. Check the selected app's reported DNS
configuration and lookup separately. IPv6 availability and addresses should be
compared before and after as well.

These observations are endpoint-specific and do not prove that all DNS or IP
traffic is leak-free. Use a distinct WireGuard peer per device when possible:
reusing a peer on two devices concurrently can move its endpoint and interrupt
the existing connection. Remove any temporary profile from shared emulator
storage after import and clear the test app's data when the test is finished.
