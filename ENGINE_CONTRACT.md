# OurRoute engine contract

This document describes the observable interface between the app and its
privileged helper. It is intended for implementation and review. It does not
establish the provenance or license status of any existing source file.

## App-visible operations

The app invokes a root-owned helper through a narrowly scoped privilege rule.
Commands return zero on success and a nonzero status with a useful error on
failure. They must not print profile private keys or other credentials.

| Operation | Input | Expected behavior |
| --- | --- | --- |
| Connect | Local account, profile identifier | Start a WireGuard tunnel using the saved profile; report failure if it cannot be verified. This can be done with no selected apps. |
| Disconnect | Local account | Stop only the tunnel owned by this helper. Keep protection for any processes that still carry a VPN routing identity. |
| Create group | Local account, app group name | Return a stable local group identity that does not share a numeric ID with another group. |
| Apply routes | Local account, selected group names | Apply VPN routing and a fallback block for each selected group. Existing routed processes must not lose their block while still running. |
| Apply blocks only | Local account, selected group names | Retain group blocks without forwarding those groups to the VPN. |
| Launch | Local account, group, absolute app or executable path | Start the new process with the requested identity only after verifying its firewall protection. A failed launch must not silently start it on the normal network. |
| Status | Calling account | Report tunnel state, interface, last handshake, firewall state, and protected group IDs; report uncertainty when protection cannot be verified. |
| Install/update | Local account | Install the helper, version, privilege rule, source notices, and bundled dependencies. Refuse an unsafe update while a tunnel or affected processes remain active. |
| Uninstall | Local account | Remove only the helper's own system resources after safe teardown; keep saved user profiles and preferences. |

The current app identifies an app group by hashing its bundle identifier, or
its path if no bundle identifier is available, and using a `vpn_` prefix with
12 lowercase hexadecimal characters. A compatible helper must accept this
identity and avoid collisions with existing local groups.

## Current command interface

The app expects these commands under
`/Library/Application Support/OurRoute/engine`. The account argument is
the local macOS user, and helper calls are made through non-interactive `sudo`
after administrator-approved installation.

```text
mat-connect.sh <account> profile <profile-id>
mat-disconnect.sh <account>
mat-identity.sh <account> <group-name>
mat-policy.sh <account> [--blocks-only] [--local-network] [group-name ...]
mat-launch.sh <account> <group-name> <absolute-app-or-executable> [arguments ...]
mat-inspect.sh
```

`mat-inspect.sh` obtains the calling account from `SUDO_USER`. `VERSION` contains a
nonnegative integer used by the app to detect helper updates. `GENERATION` distinguishes version sequences; installations without it use generation 1. The app compares
`mat-inspect.sh` fields by key, so field order is not significant. Zero groups in a
route request means the helper's own group policy should be cleared only when
doing so is safe.

The app currently discovers group IDs through the local directory service and
identifies a tunnel process by the command ending in
`engine/bin/wireguard-go -f utun`. If either representation changes, update
the app's discovery and session tracking as part of the same change. Group
allocation must avoid existing numeric IDs; the current engine uses the range
7100–7899.

The profile parser is also used during import without administrator privileges:

```text
bin/profile-parse <input-profile> <output-wireguard-config>
```

On success it writes a private output file and prints the selected IPv4 tunnel
address, endpoint, and MTU as three whitespace-separated fields. A saved profile is
stored at `~/.config/ourroute/profiles/<profile-id>.conf`; the app owns
selection and profile naming. Invalid input must fail before a profile is used.

The existing helper also accepts `mat-connect.sh <account> nord <country-code>` for an
optional provider-directory mode. Preserve this mode when replacing the
helper even though the current dashboard uses saved profiles. Its saved
WireGuard private key is `~/.config/ourroute/wg.key`; provider response
parsing must reject invalid endpoints and keys and must not expose the key.

## Status format used by the app

The current app reads a whitespace-separated `STATUS` record containing
`tunnel`, `interface`, `latest_handshake`, `pf`, and `anchor` fields. Tunnel
state is `0` or `1`; the interface is a validated tunnel name or `none`; the
handshake is a Unix timestamp or zero. Firewall state is `enabled`, `disabled`,
or `unknown`. `anchor` is a comma-separated list of numeric group IDs with
verified blocking protection, `none`, or `unknown`. A failed inspection must
not be represented as verified protection.

## Safety and compatibility requirements

- Do not change the Mac's default route or disable the global firewall during
  normal operation. Scope firewall changes to the helper's own anchor and
  release only resources it can identify as its own.
- Ensure app launch, route changes, tunnel setup, and teardown cannot race in a
  way that leaves a VPN-group process using the ordinary network unprotected.
- Validate inputs before privileged use. Keep runtime state and parsed configs
  inaccessible to other accounts. Clean up temporary secrets on failure.
- Profiles currently support one WireGuard peer and an IPv4 tunnel address.
  The app must clearly surface unsupported configurations. Profile MTU is honored when present. Profile DNS servers
  are not currently applied; macOS DNS may use its existing network path.
- Preserve the existing selected profiles and per-app choices across updates.
  Do not read or migrate retired configuration paths without an explicit user
  request.
- Bundle WireGuard with its applicable source and license notices. Other code
  and notices require their own provenance assessment.

## Verification

`ENGINE_TEST_PLAN.md` describes the later offline and live verification.
Passing a source comparison or compiling a binary is not sufficient to prove
that the routing, kill switch, recovery, or update behavior works.
