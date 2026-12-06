"""Offline checks for provider directory decoding with synthetic records."""

import base64
import json
import os
from pathlib import Path
import subprocess
import unittest


PARSER = Path(__file__).resolve().parents[1] / "scripts/engine/bin/mat-provider-parser"
KEY = base64.b64encode(bytes(range(32))).decode()


class ProviderParserTests(unittest.TestCase):
    def setUp(self):
        if not os.access(PARSER, os.X_OK):
            self.fail("Build the engine before running the provider parser checks")

    def parse(self, arguments, records):
        return subprocess.run([str(PARSER), *arguments], input=json.dumps(records),
                              capture_output=True, text=True, check=False)

    def test_country_lookup_skips_invalid_records(self):
        result = self.parse(["country-id", "my"], [None, {"code": "MY", "id": "wrong"},
                                                     {"code": "MY", "id": 123}])
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, "123\n")

    def test_servers_keep_only_valid_wireguard_records(self):
        technology = {"identifier": "wireguard_udp", "metadata": [None, {"value": KEY}]}
        records = [
            None,
            {"hostname": "bad host", "station": "192.0.2.1", "technologies": [technology]},
            {"hostname": "valid.example", "station": "999.0.0.1", "technologies": [technology]},
            {"hostname": "valid.example", "station": "192.0.2.1", "technologies": [technology]},
        ]
        result = self.parse(["nord-servers"], records)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, f"valid.example 192.0.2.1 {KEY}\n")

    def test_invalid_json_shape_and_absent_servers_fail(self):
        result = self.parse(["nord-servers"], {"not": "a list"})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Invalid provider response", result.stderr)
        result = self.parse(["nord-servers"], [{"hostname": "valid.example", "station": "192.0.2.1"}])
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("No usable WireGuard servers", result.stderr)


if __name__ == "__main__":
    unittest.main()
