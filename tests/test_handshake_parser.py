"""Exercise the same macOS awk parser used by connect and status."""
from pathlib import Path
import subprocess
import unittest

PARSER = Path(__file__).resolve().parents[1] / 'scripts/engine/mat-handshake.awk'

def parse(value):
    return subprocess.run(['/usr/bin/awk', '-f', str(PARSER)], input=value,
                          text=True, capture_output=True)

class HandshakeParserTests(unittest.TestCase):
    def test_latest_handshake(self):
        result = parse('peer1 0\npeer2 1795700000\npeer3 1795700010\n')
        self.assertEqual((result.returncode, result.stdout), (0, '1795700010\n'))

    def test_never_connected(self):
        result = parse('peer1 0\n')
        self.assertEqual((result.returncode, result.stdout), (0, '0\n'))

    def test_invalid_output_fails(self):
        for value in ('', 'peer\n', 'peer bad\n', 'peer 1 extra\n', 'peer 1\npeer bad\n'):
            with self.subTest(value=value):
                result = parse(value)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(result.stdout, '')
