import ipaddress
import subprocess
import unittest
from pathlib import Path

HELPER = Path(__file__).resolve().parents[1] / 'scripts/engine/bin/network-scope'


def run(*args):
    return subprocess.run([str(HELPER), *args], capture_output=True, text=True)


class NetworkScopeTests(unittest.TestCase):
    def test_private_networks(self):
        for ip, mask, expected in [
            ('192.168.4.19', '0xffffff00', '192.168.4.0/24'),
            ('172.31.99.1', '0xffff0000', '172.31.0.0/16'),
            ('10.1.2.3', '0xffffffff', '10.1.2.3/32'),
        ]:
            with self.subTest(ip=ip):
                result = run('network', ip, mask)
                self.assertEqual(result.returncode, 0)
                self.assertEqual(result.stdout.strip(), expected)

    def test_every_allowed_prefix_matches_ipv4_network_calculation(self):
        for prefix in range(16, 33):
            for ip in ('10.255.254.253', '172.16.0.1', '172.31.255.254', '192.168.255.254'):
                with self.subTest(ip=ip, prefix=prefix):
                    expected = ipaddress.IPv4Network(f'{ip}/{prefix}', strict=False)
                    mask = f'0x{int(expected.netmask):08x}'
                    result = run('network', ip, mask)
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertEqual(result.stdout.strip(), str(expected))
                    self.assertEqual(run('contains', ip, mask, str(expected.broadcast_address)).returncode, 0)

    def test_private_address_boundaries(self):
        for ip in ('9.255.255.255', '11.0.0.1', '172.15.255.255', '172.32.0.1',
                   '192.167.255.255', '192.169.0.1'):
            with self.subTest(ip=ip):
                self.assertNotEqual(run('network', ip, '0xffffff00').returncode, 0)

    def test_invalid_or_public_networks(self):
        for ip, mask in [('8.8.8.8', '0xffffff00'), ('172.32.1.1', '0xffffff00'),
                         ('10.1.2.3', '0xff00ff00'), ('10.1.2.3', '0xff000000'),
                         ('10.1.2.3', '0xFFFFFF00'), ('10.1.2.3;id', '0xffffff00'),
                         ('10.1.2.3', 'bad')]:
            with self.subTest(ip=ip, mask=mask):
                self.assertNotEqual(run('network', ip, mask).returncode, 0)

    def test_gateway_must_be_in_same_subnet(self):
        self.assertEqual(run('contains', '192.168.4.19', '0xffffff00', '192.168.4.1').returncode, 0)
        for gateway in ('192.168.5.1', '8.8.8.8', '192.168.4.1 extra'):
            self.assertNotEqual(run('contains', '192.168.4.19', '0xffffff00', gateway).returncode, 0)


if __name__ == '__main__':
    unittest.main()
