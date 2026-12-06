# Engine source review record

This record identifies the material and evidence relevant to the engine's
third-party notices. It is a technical review aid; the comparison does not
establish authorship or determine whether an attribution can be removed.

## Material included

- The application engine is in `scripts/engine`, with build scripts in
  `scripts/` and offline checks in `tests/`.
- The WireGuard source archives, license texts, build scripts, and the local
  WireGuard overlay are included separately. Their notices are listed in
  `THIRD_PARTY_NOTICES.md`.
- The current engine's `SOURCE-MANIFEST.sha256` lists its text source and
  license files. The build scripts also verify the bundled WireGuard archives.
- `ENGINE_CONTRACT.md` records the app-visible interface and safety requirements
  for an independent implementation or technical review.

## Text comparison

The comparison below was run against the `app-engine` directory from reference
revision `62b4d15dc07fd55375bec8cef52e4eb8aac8c115`:

```text
Compared 24 engine files with 14 reference files.
Matching spans: 0
```

The tool reports exact, contiguous matching lines, with default thresholds of
four lines and 140 characters. It excludes binaries, bundled third-party
archives, and license texts. It does not detect noncontiguous or transformed
copies, similarities of structure, or earlier development history.

At the time of this comparison, SHA-256 values were:

```text
SOURCE-MANIFEST.sha256  c18447f4722131b90ea96ffe524e081a9838931c9548d4d1b28cfb5c699db2a8
audit-engine-overlap.py b05b41ecb7351c66b296852582a092710148863a5738f37c2fedcfc207afe8e8
```

To repeat it against a local reference snapshot:

```sh
python3 scripts/audit-engine-overlap.py /path/to/reference/app-engine
```

## Token comparison

A later comparison against the same reference revision included the firewall
rule inspector and used `--tokens` in addition to the line comparison. It
reported no line spans at the default threshold and 11 file pairs sharing at
least one 30-token window. The matching pairs included parser, build, route,
status, and WireGuard hook files. Some identified sequences are ordinary
system-call patterns; each match still needs contextual review.

The token scan preserves identifiers and literal values but ignores whitespace
and uses a simple cross-language lexer. It can miss transformed code, and
common code can produce matches. Overlapping windows are not independent matches.
Context inspected in the reported matches included standard Swift and POSIX
file operations, a process-identity command, source-archive checksum pipelines,
an IPv4 netmask calculation, and the WireGuard device-construction hook. The
hook's surrounding context comes from the separately licensed WireGuard source.
The netmask calculation and profile allowed-range parser were subsequently
changed; run the audit again for the current source. These observations are
not a conclusion about authorship or attribution.
The inputs for this later comparison had these SHA-256 values:

```text
SOURCE-MANIFEST.sha256  9b96ac668fb0fb652a736ab3352d75053710f00cd821b663d4e7fd1507789c75
audit-engine-overlap.py 27b39604d3e068b0514db97f1af6ff380a0c92aaf6c009f6870cf9a2e4c79c9a
```

Repeat the token scan with:

```sh
python3 scripts/audit-engine-overlap.py /path/to/reference/app-engine --tokens
```

After the profile writer and netmask changes, the same scan compared 25 engine
files with the same 14 reference files. It reported no matching line spans at
the default threshold and 10 file pairs with at least one 30-token window.
The remaining reported contexts include the WireGuard hook, archive-checksum
commands, process inspection, and short Swift utility patterns. These findings
are still subject to the limitations above.

The corresponding snapshot hashes, including inputs outside the engine
manifest, were:

```text
SOURCE-MANIFEST.sha256  55dc4c678d19b177f6d2e8e20c610fee3cda49192f023f196d2c75e82b65494c
audit-engine-overlap.py 27b39604d3e068b0514db97f1af6ff380a0c92aaf6c009f6870cf9a2e4c79c9a
engine-build-script (historical)         74452ffe067ac665d7d41d3c138abed08dd2a167a10972c31ba042ea2b943737
build-fingerprint-script (historical)   2bac3331b3b0abe7afad7e954e1f30aa03c809da262a6d4efc0eb9ac451fd020
test_profile_parser.py  c1cf634d6c0a00221e01f1d28de6a4055f6142c4ca81b38bfc35d0bdb8a425d1
test_policy_renderer.py 053477b83c10b52f5432b2e4d5ff5fb1ac08030afabce826a290d9cc1acaed70
```

After the provider parser and archive-verification changes, a further scan
compared 28 engine-related files with the same 14 reference files. It found no
matching line spans at the default threshold and six file pairs with a shared
30-token window. The reported contexts were Swift error and address parsing
patterns, a process-inspection command, a build `PATH`, and the WireGuard
device-construction hook. The hook includes context from the separately
licensed WireGuard source. The audit remains a review aid, not an authorship
or licensing determination.

The corresponding snapshot hashes were:

```text
SOURCE-MANIFEST.sha256  0503e8f1258af7f2250b8104a85dfdbe78c2b19299c90ccfca18389db4a03ee6
audit-engine-overlap.py fb5af11a7d007fa24a82d73cc454d1960c792e6af710444355ddb2ca9f9ffdfc
engine-build-script (historical)         74452ffe067ac665d7d41d3c138abed08dd2a167a10972c31ba042ea2b943737
build-fingerprint-script (historical)   b235303f46017d25b6cd25687db97e06ec2f089d75a0bee461e6eb4eabd5fc85
test_profile_parser.py  c1cf634d6c0a00221e01f1d28de6a4055f6142c4ca81b38bfc35d0bdb8a425d1
test_policy_renderer.py 053477b83c10b52f5432b2e4d5ff5fb1ac08030afabce826a290d9cc1acaed70
test_provider_parser.py de3cf4b13fb804703134a0934d793ae138fbdfede70e5569316df468337d2d16
test_source_verify.py   ec07b354d9f0ff3d1fbd4d5ab7330ad8e55fc95f1db66444d3ebdc83c1ffdd5e
```

Review the actual source, development history, and applicable notices before
changing attribution. The existing notices remain in place. These comparisons
do not validate engine behavior.

## Version 55 comparison

On 2026-11-27 the comparison was repeated against reference revision
`62b4d15dc07fd55375bec8cef52e4eb8aac8c115`, including both exact-token
and normalized structural scans. It compared 32 current files with 14
reference files: no line spans at the default threshold, three file pairs
sharing 30-token windows, and twelve pairs sharing normalized 60-token
windows. The exact-token pairs concern profile validation, the WireGuard
construction hook, and the build environment; structural matches also
include installer rules and common process and state checks. The normalized
scan deliberately ignores names and literals and is prone to coincidental
matches. These results neither prove independence nor justify removing a
copyright notice; the historical development process also matters.

```text
SOURCE-MANIFEST.sha256 caefc918a0441dec025e0ae01dfc047eb68a1af56b78f7bdd55a134a161841e2
audit-engine-overlap.py 5e5239437acb3b6ebd47978de8658fe1fb3e95f05c4cb7c76077b73b526fb9c8
build-fingerprint-script (historical) cd0fc2a125e0d5746df9e6d46fdc16538ba1cb7930d36388d4cc7f38afc3536d
test_network_scope.py b4030c75a6f1b263a1550cc54c4b8dbf2b2cca4b4b160d3f6e1f2a7185866a5c
```

## Offline build verification

On 2026-11-27, engine version 50 built successfully on Apple silicon. The
WireGuard packet checks, socket-option check, and 20 Python checks passed. The
app bundle was built from the resulting stamped engine. No live VPN connection
or privileged helper installation was performed.

```text
SOURCE-MANIFEST.sha256 c730c314ccf8757f11405391a41c4d4c251f675a99251dddd17b09b4a38832eb
engine build stamp     fa49357b829b18e674822fdc54ee1bc19b178182fbe5ced519b43a82c45987ae
wireguard-go           456f907fdaa68af34aaebfb66ad24c63438cbc51a32eba74d21e517878bdd06c
wg                     5f7839a48b82f42ca61a1b2f1dc7723354af3f74e03e12fadfae6c8fc7b9a2b9
```

Version 53 adds native process-identity verification. Its offline engine build,
WireGuard checks, and 23 Python checks passed; its app signature verified.
A source scan against the same reference revision compared 30 current files
with 14 reference files. It found no matching line spans at the default
threshold and three file pairs with a shared 30-token window: Swift utility
patterns, the WireGuard hook, and a build `PATH`. This scan has the limitations
described above and does not decide attribution.

```text
SOURCE-MANIFEST.sha256 e855b5eaf89743e4487d90a73b13e909f427877c9f672500e241651224c8c685
audit-engine-overlap.py 71f58b4e6b05332249d6b8e6b9225f830a038588b5b00802ec474f8d0ba0c1a0
engine build stamp     cf4ce85d08479230b0dec04c3cc92dfa3e568ed5c7521326582275b86842b550
wireguard-go           c3a8bdc989730ba964d7a91a95d54c24392c531caf6e04016cbdc6139bad523d
process-check          c4de6d2282f05cef947f69824131bfa7571cd116a24954d87cd1532f8e9cf132
```

The version 53 offline build was later rerun with an additional Go-process
fixture whose executable path contains spaces. All 24 Python checks and the
WireGuard checks passed; the app signature verified. The engine source manifest
was unchanged. The updated test and build-stamp hashes were:

```text
test_process_check.py 03f468bfbdecfcb28aa23bb73d29f9fb1a0ea999030c8c7c09de108da9558469
engine build stamp    df055097fc7fb8b096030be37b0b32d678ccebebc8d5026641d40ed0a0480321
```

Version 54 adds the Go runtime and module license notices to the bundled and
installed helper. The Apple silicon build and all 24 Python checks passed.
`go version -m` identified the three Go modules listed in the third-party
notice. A source-header scan of the selected `golang.org/x` package files for
both macOS architectures found no copyright lines naming other holders in the
first 30 lines. That limited scan is not a complete license audit. The Intel
dependency listing was inspected, but an Intel Mac build was not run.

```text
SOURCE-MANIFEST.sha256 6b4cfd3bbc2a720002b306630adf42a80938247b66737dde06019ca33686692e
engine build stamp     24ca29ec5e9b049e9c78227b9f08c011e6a3f41de0f5f139dff0420d377ca4d8
wireguard-go           c3a8bdc989730ba964d7a91a95d54c24392c531caf6e04016cbdc6139bad523d
go-BSD-3-Clause.txt     911f8f5782931320f5b8d1160a76365b83aea6447ee6c04fa6d5591467db9dad
go-PATENTS.txt          96f408bfae65bf137fc2525d3ecb030271c50c1e90799f87abf8846d8dd505cc
```

Version 55 moves private-subnet eligibility and gateway membership checks into
`network-scope.swift`. The Apple silicon engine build, WireGuard checks and
29 Python checks passed. The subnet checks compare all supported prefix lengths
against Python's IPv4 network calculation and cover private-address boundaries.
The helper is included in the engine installation and build fingerprint. These
offline checks do not exercise PF or demonstrate independent authorship.

```text
SOURCE-MANIFEST.sha256 caefc918a0441dec025e0ae01dfc047eb68a1af56b78f7bdd55a134a161841e2
test_network_scope.py  b4030c75a6f1b263a1550cc54c4b8dbf2b2cca4b4b160d3f6e1f2a7185866a5c
engine build stamp     0405879f3b53817ebfbc8af3085e4c65d3be4f81cc9447d5a603d5d8f614e6d7
```

These checks do not establish authorship or verify live routing and recovery.

Version 52 subsequently built on the same Mac. The Go packet checks, including
the race-enabled run, and the 20 Python checks passed; the app signature was
also verified. A string scan of the six compiled engine executables found no
occurrences of the retired project name or its author's name. This scan does
not prove source provenance. No live VPN or helper installation was performed.

```text
SOURCE-MANIFEST.sha256 d83869f1d4de3e462bd85d102c3652df601abf747ac6875c219a403d964c73b8
engine build stamp     92f620f0de5c824966f5d29170aaf564e20f307487ac753e4456ec991be1c4ab
wireguard-go           c3a8bdc989730ba964d7a91a95d54c24392c531caf6e04016cbdc6139bad523d
wg                     5f7839a48b82f42ca61a1b2f1dc7723354af3f74e03e12fadfae6c8fc7b9a2b9
```

For review, the [MIT license text](https://opensource.org/license/mit) states
the notice condition for copies or substantial portions. The
[U.S. Copyright Office's derivative-work guidance](https://www.copyright.gov/eco/help-limitation.html)
describes how transformed or adapted material may relate to a prior work. These
references do not decide the provenance of this engine or the law applicable
to a particular distribution.
