#!/usr/bin/env python3
"""Verify a pinned archive or the regular files extracted from it."""

import argparse
import hashlib
import os
from pathlib import Path
import stat
import sys


def digest_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def digest_tree(root):
    entries = []
    for directory, _, names in os.walk(root, followlinks=False):
        for name in names:
            path = Path(directory) / name
            if stat.S_ISREG(path.lstat().st_mode):
                relative = os.fsencode("./" + path.relative_to(root).as_posix())
                entries.append((relative, path))
    if not entries:
        raise ValueError("source tree contains no regular files")
    digest = hashlib.sha256()
    for relative, path in sorted(entries, key=lambda entry: entry[0]):
        # Match the established checksum manifest format for the pinned tree.
        digest.update(digest_file(path).encode("ascii") + b"  " + relative + b"\n")
    return digest.hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("kind", choices=("archive", "tree"))
    parser.add_argument("path", type=Path)
    parser.add_argument("expected")
    args = parser.parse_args()
    if len(args.expected) != 64 or any(c not in "0123456789abcdef" for c in args.expected):
        parser.error("expected checksum must be a lowercase SHA-256 value")
    try:
        if args.kind == "archive":
            if not args.path.is_file() or args.path.is_symlink():
                raise ValueError("archive is not a regular file")
            actual = digest_file(args.path)
        else:
            if not args.path.is_dir() or args.path.is_symlink():
                raise ValueError("source tree is not a directory")
            actual = digest_tree(args.path)
    except (OSError, ValueError) as error:
        print(f"Source verification failed: {error}", file=sys.stderr)
        return 1
    if actual != args.expected:
        print("Source verification failed: checksum mismatch", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
