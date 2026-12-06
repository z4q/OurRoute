#!/usr/bin/env python3
"""Export only OurRoute's shipped release runtime dependencies for OSV scans."""

from __future__ import annotations

import argparse
from pathlib import Path


RUNTIME_CONFIGURATION = "releaseRuntimeClasspath"


def export_runtime_lock(
    source: Path,
    destination: Path,
    components_output: Path | None = None,
) -> int:
    selected: list[str] = []
    for line_number, raw_line in enumerate(source.read_text(encoding="utf-8").splitlines(), 1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            raise ValueError(f"Malformed Gradle lock entry at line {line_number}")
        coordinate, configurations = line.split("=", 1)
        if coordinate == "empty":
            continue
        parts = coordinate.split(":")
        if len(parts) != 3 or not all(parts):
            raise ValueError(f"Malformed dependency coordinate at line {line_number}")
        if RUNTIME_CONFIGURATION in configurations.split(","):
            selected.append(f"{coordinate}={RUNTIME_CONFIGURATION}")

    if not selected:
        raise ValueError(f"No {RUNTIME_CONFIGURATION} entries found in {source}")

    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(
        "# Generated from app/gradle.lockfile; do not edit.\n"
        + "\n".join(selected)
        + "\n",
        encoding="utf-8",
    )
    if components_output is not None:
        components_output.parent.mkdir(parents=True, exist_ok=True)
        components_output.write_text(
            "\n".join(sorted(line.split("=", 1)[0] for line in selected)) + "\n",
            encoding="utf-8",
        )
    return len(selected)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("lockfile", type=Path, help="Gradle dependency lockfile")
    parser.add_argument("output", type=Path, help="path for the filtered runtime lockfile")
    parser.add_argument(
        "--components-output",
        type=Path,
        help="optional path for the sorted runtime component inventory",
    )
    args = parser.parse_args()
    count = export_runtime_lock(args.lockfile, args.output, args.components_output)
    print(f"Exported {count} {RUNTIME_CONFIGURATION} dependency versions to {args.output}")
    if args.components_output is not None:
        print(f"Updated runtime component inventory at {args.components_output}")


if __name__ == "__main__":
    main()
