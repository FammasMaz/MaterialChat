#!/usr/bin/env python3
"""Adds this release's notes to the "What's new" sheet inside the app.

Usage: RELEASE_NOTES="..." scripts/add-whats-new.py 2.48.0 [2026-12-22]

The notes are shown to users as they are, so a release stops here when they do not follow the
format: a heading (New, Improved or Fixed) followed by "- " lines, each one short and simple.
"""
import datetime
import os
import re
import sys
from pathlib import Path

FILE = Path(__file__).resolve().parent.parent / "app/src/main/assets/whats_new.md"
SECTIONS = ("New", "Improved", "Fixed")
MAX_LENGTH = 160
HELP = """Write the release notes like this:

New
- Pin your important chats to the top of the home page.
Fixed
- Tables in long replies scroll again.
"""


def checked(notes: str) -> str:
    lines = [line.strip() for line in notes.splitlines() if line.strip()]
    section, items = None, 0
    for line in lines:
        if line in SECTIONS:
            if section is not None and items == 0:
                raise ValueError(f'"{section}" has no "- " lines')
            section, items = line, 0
        elif line.startswith("- ") and section is not None:
            items += 1
            if len(line) - 2 > MAX_LENGTH:
                raise ValueError(f"longer than {MAX_LENGTH} characters: {line}")
        else:
            raise ValueError(f"not a heading ({', '.join(SECTIONS)}) or a \"- \" line: {line}")
    if section is None or items == 0:
        raise ValueError("no notes")
    return "\n".join(lines)


def main() -> None:
    version = sys.argv[1]
    date = sys.argv[2] if len(sys.argv) > 2 else datetime.date.today().isoformat()
    if not re.fullmatch(r"\d+\.\d+\.\d+", version):
        sys.exit(f"not a version: {version}")
    try:
        notes = checked(os.environ.get("RELEASE_NOTES", ""))
    except ValueError as problem:
        sys.exit(f"Release notes: {problem}\n\n{HELP}")
    history = FILE.read_text(encoding="utf-8")
    if f"## {version} |" in history:
        sys.exit(f"{version} already has notes")
    FILE.write_text(f"## {version} | {date}\n{notes}\n\n{history}", encoding="utf-8")


if __name__ == "__main__":
    main()
