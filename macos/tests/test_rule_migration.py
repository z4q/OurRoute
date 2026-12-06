"""Validate old privilege-rule shape without touching system sudoers."""
from pathlib import Path
import subprocess
import unittest

CHECK = Path(__file__).resolve().parents[1] / 'scripts/engine/mat-verify-rule.awk'
PATH_PREFIX = '/Library/Application\\ Support/OurRoute/engine/'

def check(rule):
    return subprocess.run(['/usr/bin/awk', '-v', 'account=alice', '-f', str(CHECK)],
                          input=rule, text=True, capture_output=True).returncode

def rule():
    parts = ['start.sh *', 'stop.sh', 'stop.sh *', 'launch.sh *', 'policy.sh *', 'identity.sh *', 'inspect.sh ""']
    return 'Cmnd_Alias OURROUTE = ' + ', '.join(PATH_PREFIX + p for p in parts) + '\nalice ALL=(root) NOPASSWD: OURROUTE\n'

class RuleMigrationTests(unittest.TestCase):
    def test_expected_rule(self):
        self.assertEqual(check(rule()), 0)

    def test_rejects_broader_or_other_rules(self):
        source = rule()
        for bad in [source.replace('alice ALL=', 'bob ALL='),
                    source.replace('start.sh *', '*'),
                    source.replace('stop.sh *', 'other.sh *'),
                    source + 'bob ALL=(ALL) NOPASSWD: ALL\n',
                    source.replace(PATH_PREFIX, '/tmp/', 1),
                    source.replace('inspect.sh ""', 'inspect.sh *')]:
            with self.subTest(rule=bad):
                self.assertNotEqual(check(bad), 0)
