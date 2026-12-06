"""Offline tests for the source archive and extracted-tree verifier."""

import hashlib
from pathlib import Path
import subprocess
import tempfile
import unittest


VERIFY = Path(__file__).resolve().parents[1] / "scripts/engine/source-verify.py"


class SourceVerifyTests(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory(prefix="ourroute-source-test-")
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)

    def verify(self, kind, path, expected):
        return subprocess.run(["python3", str(VERIFY), kind, str(path), expected],
                              capture_output=True, text=True, check=False)

    def test_archive_checksum_and_mutation(self):
        archive = self.root / "archive"
        archive.write_bytes(b"synthetic source")
        expected = hashlib.sha256(b"synthetic source").hexdigest()
        self.assertEqual(self.verify("archive", archive, expected).returncode, 0)
        archive.write_bytes(b"changed source")
        self.assertNotEqual(self.verify("archive", archive, expected).returncode, 0)

    def test_tree_matches_manifest_format_and_rejects_changes(self):
        (self.root / "nested").mkdir()
        (self.root / "nested" / "item").write_bytes(b"one")
        (self.root / "top").write_bytes(b"two")
        rows = (hashlib.sha256(b"one").hexdigest() + "  ./nested/item\n" +
                hashlib.sha256(b"two").hexdigest() + "  ./top\n").encode()
        expected = hashlib.sha256(rows).hexdigest()
        self.assertEqual(self.verify("tree", self.root, expected).returncode, 0)
        (self.root / "top").write_bytes(b"different")
        self.assertNotEqual(self.verify("tree", self.root, expected).returncode, 0)

    def test_archive_symlink_and_empty_tree_are_rejected(self):
        target = self.root / "target"
        target.write_bytes(b"data")
        link = self.root / "link"
        link.symlink_to(target)
        expected = hashlib.sha256(b"data").hexdigest()
        self.assertNotEqual(self.verify("archive", link, expected).returncode, 0)
        empty = self.root / "empty"
        empty.mkdir()
        self.assertNotEqual(self.verify("tree", empty, "0" * 64).returncode, 0)


if __name__ == "__main__":
    unittest.main()
