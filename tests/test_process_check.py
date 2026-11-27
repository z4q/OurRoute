"""Offline checks of macOS process identity verification."""

import os
from pathlib import Path
import subprocess
import tempfile
import unittest


CHECKER = Path(__file__).resolve().parents[1] / "scripts/engine/bin/process-check"


class ProcessCheckTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not os.access(CHECKER, os.X_OK):
            raise RuntimeError("Build the engine before running process checks")
        cls.directory = tempfile.TemporaryDirectory(prefix="ourroute-process-test-")
        root = Path(cls.directory.name)
        source = root / "fixture.c"
        cls.fixture = root / "fixture"
        source.write_text("#include <unistd.h>\nint main(void) { sleep(30); return 0; }\n")
        subprocess.run(["clang", str(source), "-o", str(cls.fixture)], check=True)
        # Match the tunnel's Go runtime and an installation path with spaces.
        go_source = root / "fixture.go"
        go_source.write_text('package main\nimport "time"\nfunc main() { time.Sleep(30 * time.Second) }\n')
        go_dir = root / "App Support"
        go_dir.mkdir()
        cls.go_fixture = go_dir / "wireguard-go"
        subprocess.run(["go", "build", "-o", str(cls.go_fixture), str(go_source)], check=True)

    @classmethod
    def tearDownClass(cls):
        cls.directory.cleanup()

    def launch(self, final_argument="utun"):
        process = subprocess.Popen([str(self.fixture), "-f", final_argument])
        self.addCleanup(self.stop, process)
        return process

    @staticmethod
    def stop(process):
        if process.poll() is None:
            process.terminate()
        process.wait()

    def check(self, pid, path, uid):
        return subprocess.run([str(CHECKER), str(pid), str(path), str(uid)],
                              capture_output=True, text=True, check=False)

    def test_matching_process_and_symlinked_parent(self):
        process = self.launch()
        result = self.check(process.pid, self.fixture, os.getuid())
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, "")

    def test_wrong_path_uid_and_arguments_are_rejected(self):
        process = self.launch("different")
        self.assertNotEqual(self.check(process.pid, self.fixture, os.getuid()).returncode, 0)
        valid = self.launch()
        self.assertNotEqual(self.check(valid.pid, "/bin/false", os.getuid()).returncode, 0)
        other_uid = 1 if os.getuid() == 0 else 0
        self.assertNotEqual(self.check(valid.pid, self.fixture, other_uid).returncode, 0)

    def test_go_process_with_spaces_in_path_is_identified(self):
        process = subprocess.Popen([str(self.go_fixture), "-f", "utun"])
        self.addCleanup(self.stop, process)
        result = self.check(process.pid, self.go_fixture, os.getuid())
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, "")

    def test_invalid_or_missing_process_is_rejected(self):
        self.assertNotEqual(self.check(-1, self.fixture, os.getuid()).returncode, 0)
        self.assertNotEqual(self.check(2**31 - 1, self.fixture, os.getuid()).returncode, 0)


if __name__ == "__main__":
    unittest.main()
