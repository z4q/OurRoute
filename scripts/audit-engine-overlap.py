#!/usr/bin/env python3
"""Report verbatim source spans shared with a local reference directory.

This is a review aid, not a determination of authorship or license duties.
Binary files, bundled WireGuard archives, and license texts are excluded.
"""

import argparse
import difflib
from pathlib import Path
import re


EXTENSIONS = {".awk", ".c", ".go", ".h", ".patch", ".py", ".sh", ".swift"}
EXCLUDED_PARTS = {".git", "bin", "third-party", "licenses"}
TOKEN = re.compile(r'''(?P<comment>/\*[\s\S]*?\*/|//[^\n]*|\#[^\n]*)|(?P<string>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|(?P<word>[A-Za-z_][A-Za-z_0-9]*|[0-9]+)|(?P<symbol>[^\s])''')
KEYWORDS = set("if else elif then fi for in do done while case esac function return local "
               "func let var guard struct enum switch default break continue import private "
               "throws throw try catch defer func interface type package const range select "
               "static int void char unsigned long sizeof goto def class with as except finally "
               "and or not is None True False".split())


def sources(root):
    paths = []
    for path in root.rglob("*"):
        if not path.is_file() or path.is_symlink() or path.suffix not in EXTENSIONS:
            continue
        if EXCLUDED_PARTS.intersection(path.relative_to(root).parts):
            continue
        paths.append(path)
    return sorted(paths)


def tokens(path):
    text = path.read_text(encoding="utf-8", errors="replace")
    values = []
    line, cursor = 1, 0
    for match in TOKEN.finditer(text):
        line += text.count("\n", cursor, match.start())
        cursor = match.start()
        if match.lastgroup != "comment":
            values.append((match.group(), line))
    return values


def normalize(value):
    if value.startswith(('"', "'")):
        return "<literal>"
    if value[0].isdigit():
        return "<number>"
    if (value[0].isalpha() or value[0] == "_") and value not in KEYWORDS:
        return "<identifier>"
    return value


def token_comparison(project, current_files, reference, reference_files, window, structural=False):
    # Retain file locations but do not reproduce reference source in output.
    index = {}
    for path in reference_files:
        values = tokens(path)
        for i in range(len(values) - window + 1):
            body = (normalize(value) if structural else value for value, _ in values[i:i + window])
            key = (path.suffix if structural else "", *body)
            index.setdefault(key, {}).setdefault(path.relative_to(reference), values[i][1])
    pairs = {}
    for path in current_files:
        values = tokens(path)
        for i in range(len(values) - window + 1):
            body = (normalize(value) if structural else value for value, _ in values[i:i + window])
            key = (path.suffix if structural else "", *body)
            for other, other_line in index.get(key, {}).items():
                pair = (path.relative_to(project), other)
                entry = pairs.setdefault(pair, [0, values[i][1], other_line])
                entry[0] += 1
    label = "Normalized structural" if structural else "Token"
    print(f"{label} windows of length {window}; matching file pairs: {len(pairs)}")
    for (ours, theirs), (count, our_line, their_line) in sorted(pairs.items(), key=lambda item: -item[1][0])[:30]:
        print(f"{ours}:{our_line} <> {theirs}:{their_line} ({count} overlapping windows)")
    if len(pairs) > 30:
        print(f"Additional file pairs omitted: {len(pairs) - 30}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path, help="local reference source directory")
    parser.add_argument("--min-lines", type=int, default=4)
    parser.add_argument("--min-characters", type=int, default=140)
    parser.add_argument("--tokens", action="store_true", help="also compare token windows")
    parser.add_argument("--token-window", type=int, default=30)
    parser.add_argument("--structural", action="store_true", help="also compare normalized token windows")
    parser.add_argument("--structural-window", type=int, default=60)
    args = parser.parse_args()
    reference = args.reference.resolve()
    project = Path(__file__).resolve().parents[1]
    current = project / "scripts" / "engine"
    if not reference.is_dir() or args.min_lines < 1 or args.min_characters < 1 or args.token_window < 1 or args.structural_window < 1:
        parser.error("provide an existing directory and positive minimum sizes")
    current_files = sources(current)
    current_files.extend(path for path in (project / "scripts" / "ourroute-build-engine.sh",
                                           project / "scripts" / "ourroute-build-stamp.sh",
                                           project / "tests" / "test_profile_parser.py",
                                           project / "tests" / "test_policy_renderer.py",
                                           project / "tests" / "test_provider_parser.py",
                                           project / "tests" / "test_source_verify.py",
                                           project / "tests" / "test_process_check.py",
                                           project / "tests" / "test_network_scope.py",
                                           project / "tests" / "test_rule_migration.py") if path.is_file())
    reference_files = sources(reference)
    if not current_files or not reference_files:
        parser.error("both directories must contain source files")

    findings = []
    for ours in current_files:
        ours_lines = ours.read_text(encoding="utf-8", errors="replace").splitlines()
        for theirs in reference_files:
            their_lines = theirs.read_text(encoding="utf-8", errors="replace").splitlines()
            matcher = difflib.SequenceMatcher(None, ours_lines, their_lines, autojunk=False)
            for block in matcher.get_matching_blocks():
                if block.size < args.min_lines:
                    continue
                characters = sum(len(line) for line in ours_lines[block.a:block.a + block.size])
                if characters >= args.min_characters:
                    findings.append((ours.relative_to(project), block.a + 1,
                                     theirs.relative_to(reference), block.b + 1,
                                     block.size, characters))
    print(f"Compared {len(current_files)} engine files with {len(reference_files)} reference files.")
    for ours, our_line, theirs, their_line, lines, characters in findings:
        print(f"{ours}:{our_line} <> {theirs}:{their_line} ({lines} lines, {characters} characters)")
    print(f"Matching spans: {len(findings)}")
    if args.tokens:
        token_comparison(project, current_files, reference, reference_files, args.token_window)
    if args.structural:
        token_comparison(project, current_files, reference, reference_files, args.structural_window, structural=True)
    print("A text comparison cannot establish independent authorship or license obligations.")


if __name__ == "__main__":
    main()
