"""Offline contract checks for the bundled WireGuard profile parser.

Run after building the engine: python3 -m unittest discover -s tests
These checks use temporary, synthetic profiles and never start a tunnel.
"""

import base64
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


PARSER = Path(__file__).resolve().parents[1] / "scripts/engine/bin/profile-parse"
PRIVATE_KEY = base64.b64encode(bytes(range(32))).decode()
PUBLIC_KEY = base64.b64encode(bytes(range(32, 64))).decode()
PROFILE = f"""[Interface]
PrivateKey = {PRIVATE_KEY}
Address = 10.88.0.2/32

[Peer]
PublicKey = {PUBLIC_KEY}
Endpoint = example.net:51820
AllowedIPs = 0.0.0.0/0
"""


class ProfileParserTests(unittest.TestCase):
    def setUp(self):
        if not os.access(PARSER, os.X_OK):
            self.fail("Build the engine before running the offline profile checks")
        self.directory = tempfile.TemporaryDirectory(prefix="ourroute-profile-test-")
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.input = self.root / "input.conf"
        self.output = self.root / "output.conf"

    def parse(self, profile):
        self.input.write_text(profile, encoding="utf-8")
        return subprocess.run(
            [str(PARSER), str(self.input), str(self.output)],
            capture_output=True, text=True, check=False,
        )

    def test_default_keepalive_and_private_output(self):
        result = self.parse(PROFILE)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), "10.88.0.2 example.net:51820 1420")
        self.assertIn("PersistentKeepalive = 0\n", self.output.read_text())
        self.assertEqual(self.output.stat().st_mode & 0o777, 0o600)
        self.assertNotIn(PRIVATE_KEY, result.stdout + result.stderr)

    def test_explicit_keepalive_and_repeated_lists(self):
        profile = PROFILE.replace("Address = 10.88.0.2/32", "Address = fd00::2/128\nAddress = 10.88.0.2/32")
        profile += "AllowedIPs = 192.0.2.0/24\nPersistentKeepalive = 37 # seconds\n"
        result = self.parse(profile)
        self.assertEqual(result.returncode, 0, result.stderr)
        output = self.output.read_text()
        self.assertIn("AllowedIPs = 0.0.0.0/0,192.0.2.0/24\n", output)
        self.assertIn("PersistentKeepalive = 37\n", output)

    def test_profile_mtu_is_reported_but_not_written_to_wg_config(self):
        result = self.parse(PROFILE.replace("Address = 10.88.0.2/32", "Address = 10.88.0.2/32\nMTU = 1380"))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), "10.88.0.2 example.net:51820 1380")
        self.assertNotIn("MTU", self.output.read_text())

    def test_invalid_mtu_is_rejected(self):
        for value in ("0", "575", "65536", "-1", "abc", ""):
            with self.subTest(value=value):
                result = self.parse(PROFILE.replace("Address = 10.88.0.2/32", f"Address = 10.88.0.2/32\nMTU = {value}"))
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("invalid MTU", result.stderr)
                self.assertFalse(self.output.exists())

    def test_multiple_peers_are_rejected_without_writing_output(self):
        result = self.parse(PROFILE + f"\n[Peer]\nPublicKey = {PUBLIC_KEY}\n")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("multiple Peer sections", result.stderr)
        self.assertFalse(self.output.exists())
        self.assertNotIn(PRIVATE_KEY, result.stderr)

    def test_invalid_keepalive_values_are_rejected(self):
        for value in ("-1", "65536", "abc"):
            with self.subTest(value=value):
                result = self.parse(PROFILE + f"PersistentKeepalive = {value}\n")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("invalid PersistentKeepalive", result.stderr)
                self.assertFalse(self.output.exists())

    def test_missing_allowed_ips_and_invalid_address_prefix_are_rejected(self):
        missing_range = PROFILE.replace("AllowedIPs = 0.0.0.0/0\n", "")
        result = self.parse(missing_range)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("missing AllowedIPs", result.stderr)
        for address in ("10.88.0.2/33", "10.88.0.2/bad", "10.88.0.2/"):
            with self.subTest(address=address):
                result = self.parse(PROFILE.replace("10.88.0.2/32", address))
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("invalid IPv4 Address prefix", result.stderr)
                self.assertFalse(self.output.exists())

    def test_invalid_allowed_ip_entries_are_not_silently_discarded(self):
        for value in ("0.0.0.0/0,garbage::/64", "0.0.0.0/0,192.0.2.0/33", "0.0.0.0/0,,192.0.2.0/24"):
            with self.subTest(value=value):
                result = self.parse(PROFILE.replace("0.0.0.0/0", value))
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("invalid AllowedIPs", result.stderr)
                self.assertFalse(self.output.exists())

    def test_ipv6_only_and_duplicate_private_key_are_rejected(self):
        ipv6_profile = PROFILE.replace("10.88.0.2/32", "fd00::2/128")
        result = self.parse(ipv6_profile)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("no IPv4 Address", result.stderr)
        duplicated = PROFILE.replace("Address =", f"PrivateKey = {PRIVATE_KEY}\nAddress =")
        result = self.parse(duplicated)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("repeats Interface setting", result.stderr)
        self.assertNotIn(PRIVATE_KEY, result.stderr)

    def test_output_symlink_is_not_followed(self):
        target = self.root / "untouched"
        target.write_text("keep", encoding="utf-8")
        self.output.symlink_to(target)
        result = self.parse(PROFILE)
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(target.read_text(), "keep")

    def test_replacing_output_does_not_truncate_a_hard_link(self):
        target = self.root / "other-link"
        target.write_text("keep", encoding="utf-8")
        os.link(target, self.output)
        result = self.parse(PROFILE)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(target.read_text(), "keep")
        self.assertIn("[Peer]", self.output.read_text())
        self.assertEqual(self.output.stat().st_mode & 0o777, 0o600)


if __name__ == "__main__":
    unittest.main()
