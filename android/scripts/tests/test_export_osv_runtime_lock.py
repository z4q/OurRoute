import tempfile
import unittest
from pathlib import Path

from scripts.export_osv_runtime_lock import export_runtime_lock


class ExportRuntimeLockTest(unittest.TestCase):
    def test_includes_only_release_runtime_coordinates(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "gradle.lockfile"
            output = root / "out" / "gradle.lockfile"
            source.write_text(
                "# generated\n"
                "androidx:runtime:1.0=debugRuntimeClasspath,releaseRuntimeClasspath\n"
                "com.example:debug-only:2.0=debugRuntimeClasspath\n"
                "com.example:tooling:3.0=kotlinCompilerClasspath\n",
                encoding="utf-8",
            )

            self.assertEqual(1, export_runtime_lock(source, output))
            self.assertEqual(
                "# Generated from app/gradle.lockfile; do not edit.\n"
                "androidx:runtime:1.0=releaseRuntimeClasspath\n",
                output.read_text(encoding="utf-8"),
            )

    def test_generates_sorted_component_inventory_from_runtime_lock(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "gradle.lockfile"
            output = root / "osv.lockfile"
            components = root / "assets" / "RUNTIME_COMPONENTS.txt"
            source.write_text(
                "z.group:zeta:2=releaseRuntimeClasspath\n"
                "a.group:alpha:1=releaseRuntimeClasspath,debugRuntimeClasspath\n"
                "b.group:build-only:5=debugRuntimeClasspath\n",
                encoding="utf-8",
            )

            self.assertEqual(2, export_runtime_lock(source, output, components))
            self.assertEqual(
                "a.group:alpha:1\nz.group:zeta:2\n",
                components.read_text(encoding="utf-8"),
            )

    def test_rejects_missing_runtime_configuration(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "gradle.lockfile"
            source.write_text("com.example:debug-only:2.0=debugRuntimeClasspath\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "No releaseRuntimeClasspath"):
                export_runtime_lock(source, root / "out.lockfile")

    def test_rejects_malformed_entries(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "gradle.lockfile"
            source.write_text("not-a-coordinate=releaseRuntimeClasspath\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Malformed dependency coordinate"):
                export_runtime_lock(source, root / "out.lockfile")


if __name__ == "__main__":
    unittest.main()
