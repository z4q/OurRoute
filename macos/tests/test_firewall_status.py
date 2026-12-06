"""Check parsing with the system awk; no firewall command is executed."""
from pathlib import Path
import subprocess
import unittest

PARSER = Path(__file__).resolve().parents[1] / 'scripts/engine/mat-firewall-status.awk'

class FirewallStatusTests(unittest.TestCase):
    def test_status(self):
        for value, expected in [('Status: Enabled for 10 days\n', 'enabled'),
                                ('Status: Disabled\n', 'disabled'),
                                ('unrecognized output\n', 'unknown')]:
            with self.subTest(value=value):
                result = subprocess.run(['/usr/bin/awk', '-f', str(PARSER)], input=value,
                                        text=True, capture_output=True, check=True)
                self.assertEqual(result.stdout.strip(), expected)
