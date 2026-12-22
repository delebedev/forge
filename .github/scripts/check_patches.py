#!/usr/bin/env python3
"""Checks PATCHES.md against what this fork really changes.

Every file that differs from the upstream base must be named on a `Files:` line, and every
file named there must still differ, so a patch can't be added or retired without its entry.
Each entry must also say why the patch exists and when it can go.

Usage: check_patches.py [head-ref]   (default: the working tree)
The base is the `Upstream base:` commit in PATCHES.md; the clone must contain it.
"""

import re
import subprocess
import sys
from collections import defaultdict

# Tests travel with their patch, and documents don't conflict with the engine.
IGNORED = re.compile(r"(/src/test/|\.md$|^\.github/|^\.gitignore$)")
REQUIRED = ("Files", "Why", "Remove when")


def changed_files(base, head):
    command = ["git", "-c", "core.quotePath=false", "diff", "--name-only", "--no-renames", base]
    if head:
        command.append(head)
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode:
        sys.exit(f"git diff against the upstream base failed: {result.stderr.strip()}")
    return [f for f in result.stdout.splitlines() if not IGNORED.search(f)]


def entries(text):
    """Yields (title, {field: value}) for each `### ` entry."""
    for block in re.split(r"^### ", text, flags=re.M)[1:]:
        title, _, body = block.partition("\n")
        body = re.split(r"^## ", body, flags=re.M)[0]
        fields = dict(re.findall(r"^- ([A-Z][A-Za-z ]+): (.+)$", body, flags=re.M))
        yield title.strip(), fields


def main():
    text = open("PATCHES.md", encoding="utf-8").read()
    base = re.search(r"^Upstream base: `([0-9a-f]{40})`", text, flags=re.M)
    if not base:
        sys.exit("PATCHES.md needs a line: Upstream base: `<full commit>`")

    changed = changed_files(base.group(1), sys.argv[1] if len(sys.argv) > 1 else None)
    by_name = defaultdict(list)
    for path in changed:
        by_name[path.rsplit("/", 1)[-1]].append(path)

    problems, covered = [], set()
    for title, fields in entries(text):
        problems += [f'"{title}" has no "{field}:" line' for field in REQUIRED if field not in fields]
        for name in re.findall(r"`([^`]+)`", fields.get("Files", "")):
            matches = [p for p in by_name.get(name.rsplit("/", 1)[-1], []) if p == name or p.endswith("/" + name)]
            matches = [p for p in matches if p == name] or matches  # `pom.xml` is the root one only
            if matches:
                covered.update(matches)
            else:
                problems.append(f'"{title}" names {name}, which is the same as upstream or does not exist')
    problems += [f"{path} differs from upstream, but no entry names it" for path in changed if path not in covered]

    for problem in problems:
        print(f"PATCHES.md: {problem}")
    print(f"{len(changed)} changed files, {len(problems)} problems")
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
