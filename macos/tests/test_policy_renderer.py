"""Offline checks for the rule renderer; no firewall commands are run."""

import os
from pathlib import Path
import subprocess
import unittest


RENDERER = Path(__file__).resolve().parents[1] / "scripts/engine/bin/policy-render"
INSPECTOR = Path(__file__).resolve().parents[1] / "scripts/engine/protected-groups.awk"
GROUP = "vpn_0123456789ab"
OTHER_GROUP = "vpn_abcdef012345"


class PolicyRendererTests(unittest.TestCase):
    def setUp(self):
        if not os.access(RENDERER, os.X_OK):
            self.fail("Build the engine before running the offline firewall checks")

    def render(self, *arguments):
        return subprocess.run([str(RENDERER), *arguments], capture_output=True, text=True, check=False)

    def test_connected_policy_routes_and_then_blocks_each_group(self):
        result = self.render("1", "utun17", "10.88.0.2", "0", "--group", GROUP, "--group", OTHER_GROUP)
        self.assertEqual(result.returncode, 0, result.stderr)
        lines = result.stdout.splitlines()
        for group in (GROUP, OTHER_GROUP):
            route = next(i for i, line in enumerate(lines) if "route-to (utun17 10.88.0.2)" in line and f"group {group}" in line)
            block = next(i for i, line in enumerate(lines) if line.startswith("block return") and f"group {group}" in line)
            self.assertLess(route, block)
        self.assertEqual(len(lines), 4)

    def test_disconnected_policy_has_no_pass_rule(self):
        result = self.render("0", "none", "none", "0", "--group", GROUP)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.splitlines(), [f"block return out quick on ! lo0 from any to any group {GROUP}"])

    def test_local_exception_preserves_a_final_group_block(self):
        result = self.render("1", "utun7", "10.88.0.2", "1", "--group", GROUP,
                             "--local", "192.168.1.5", "192.168.1.0/24",
                             "--gateway", "192.168.1.1")
        self.assertEqual(result.returncode, 0, result.stderr)
        lines = result.stdout.splitlines()
        self.assertTrue(any("from 192.168.1.5 to 192.168.1.0/24" in line for line in lines))
        self.assertEqual(lines[-1], f"block return out quick on ! lo0 from any to any group {GROUP}")

    def test_untrusted_arguments_are_rejected_without_partial_rules(self):
        bad_inputs = [
            ("1", "utun7\npass all", "10.88.0.2", "0", "--group", GROUP),
            ("1", "utun7", "999.1.1.1", "0", "--group", GROUP),
            ("0", "none", "none", "0", "--group", GROUP + "\npass all"),
            ("0", "none", "none", "0", "--local", "192.168.1.5", "192.168.1.0/24"),
            ("1", "utun7", "10.88.0.2", "1", "--network", "10.0.0.0/8"),
        ]
        for args in bad_inputs:
            with self.subTest(args=args):
                result = self.render(*args)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(result.stdout, "")

    def test_only_full_quick_blocks_count_as_protection(self):
        rules = "\n".join([
            "pass out quick on ! lo0 inet proto tcp from any to any group = 7100",
            "block return out quick on ! lo0 all group = 7101",
            "block return out quick on !lo0 from any to any group = 7102",
            "block return out quick on ! lo0 inet from any to any group = 7103",
            "block return out quick on ! lo0 proto tcp from any to any group = 7104",
            "block return out on ! lo0 from any to any group = 7105",
            "block return out quick on en0 from any to any group = 7106",
            "block return out quick on ! lo0 from any to 192.0.2.1 group = 7107",
            "block return out quick on ! lo0 from any to any port 443 group = 7108",
        ]) + "\n"
        result = subprocess.run(["/usr/bin/awk", "-f", str(INSPECTOR)], input=rules,
                                capture_output=True, text=True, check=False)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.splitlines(), ["7101", "7102"])


if __name__ == "__main__":
    unittest.main()
