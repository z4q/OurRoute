# Engine verification plan

Run this plan when live testing is requested. Use a test profile and an app
whose network activity can be safely interrupted. Record failures without
sharing private keys or the contents of the profile.

## Build and offline checks

1. Run `./scripts/ourroute-build-engine.sh`; it builds the bundled helpers and runs the
   packet, profile, and firewall-rendering checks.
2. Run `./scripts/ourroute-build-app.sh` and open the resulting app. Confirm that a
   stale engine build is rejected if an engine source file changes.
3. Import a valid single-peer IPv4 profile. Confirm invalid keys, invalid
   addresses, missing `AllowedIPs`, and multiple peers show useful errors.

## Live connection and app routing

1. Set up the engine, connect the profile without selecting an app, and check
   that the Mac's default route and an unselected app's public address remain
   unchanged.
2. Enable routing for a test app and relaunch it. Check its public address
   against the VPN endpoint, and verify another app still uses the normal
   connection. Exercise both the dashboard and menu-bar launch controls.
3. Disconnect using the app. Confirm routed apps are relaunched normally and
   the tunnel reports disconnected. Check that no unexpected firewall or
   default-route changes remain.
4. With a routed app active, interrupt VPN connectivity. Confirm its traffic
   stops rather than falling back to the normal connection. Restore the VPN
   and confirm recovery or a clear error; check Diagnostics for any remaining
   protected or blocked processes.
5. Switch between two profiles and confirm the selected profile takes effect on
   the next connection. Remove an inactive profile and confirm the other one
   still connects.

## Failure and cleanup

1. Check an unreachable endpoint, malformed profile, and missing profile. Each
   should produce an actionable error without leaving an unowned tunnel.
2. Interrupt a setup and an app launch, then check that retries either recover
   safely or show the recovery instruction. Verify a still-running routed child
   cannot lose its firewall protection during a route change or uninstall.
3. With the tunnel disconnected and routed processes closed, uninstall the
   engine using `sudo "/Library/Application Support/OurRoute/engine/mat-remove.sh" "$USER"`.
   Confirm its own helper, firewall anchor, and groups are removed while saved
   profiles remain. Reinstall and connect again.

The app currently uses macOS DNS settings rather than applying DNS servers from
the profile. Verify DNS behavior separately if the VPN provider requires a
specific resolver. Packet reordering, high traffic, sleep/wake, and Intel Macs
also need coverage beyond these basic checks.
