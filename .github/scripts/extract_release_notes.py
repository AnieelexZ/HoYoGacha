#!/usr/bin/env python3
"""
Extract concise, user-facing release notes for a tag (suitable for both GitHub Release
and the in-app plain-text update dialog — no raw Markdown clutter, no APK boilerplate,
no 'Full Changelog' compare links).

Priority:
1. INPUT_NOTES env var (manual workflow_dispatch input)
2. Annotated git tag message (after fetching the real tag object)
3. Concise bullet summary extracted from CHANGELOG.md for the matching tag
4. Clean generic fallback
"""

from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path


def strip_markdown_noise(text: str) -> str:
    # Convert [label](url) -> label
    text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
    # Remove bold/italic/code markers
    text = text.replace("**", "").replace("__", "").replace("`", "")
    return text.strip()


def clean_notes(raw: str) -> str:
    lines: list[str] = []
    skip_section = False
    for raw_line in raw.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if re.match(r"^#{1,6}\s*(安装包|升级说明)", line):
            skip_section = True
            continue
        if re.match(r"^#{1,6}\s+", line):
            skip_section = False
            continue
        if skip_section:
            continue
        if re.search(r"Full\s+Changelog\s*:", line, flags=re.IGNORECASE):
            continue
        if re.search(r"versionCode\s*=\s*\d+", line) and "正式签名" in line:
            continue
        if re.search(r"app-release-.*\.apk", line):
            continue
        cleaned = strip_markdown_noise(line)
        if cleaned:
            lines.append(cleaned)
    return "\n".join(lines).strip()


def read_annotated_tag(tag: str) -> str:
    subprocess.run(
        ["git", "fetch", "--force", "origin", f"refs/tags/{tag}:refs/tags/{tag}"],
        check=False,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    type_proc = subprocess.run(
        ["git", "cat-file", "-t", f"refs/tags/{tag}"],
        check=False,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
    )
    if type_proc.returncode != 0 or type_proc.stdout.strip() != "tag":
        return ""
    body_proc = subprocess.run(
        ["git", "tag", "-l", "--format=%(contents)", tag],
        check=False,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
    )
    return clean_notes(body_proc.stdout) if body_proc.returncode == 0 else ""


def extract_from_changelog(tag: str, changelog_path: Path = Path("CHANGELOG.md")) -> str:
    if not changelog_path.is_file():
        return ""
    text = changelog_path.read_text(encoding="utf-8", errors="ignore")
    pattern = re.compile(
        rf"^##\s*\[?{re.escape(tag)}\]?.*?\n(.*?)(?=^##\s+|\Z)",
        flags=re.MULTILINE | re.DOTALL,
    )
    match = pattern.search(text)
    if not match:
        return ""
    section = match.group(1)
    bullets: list[str] = []
    skip_section = False
    for raw_line in section.splitlines():
        line = raw_line.strip()
        if re.match(r"^#{1,6}\s*(安装包|升级说明)", line):
            skip_section = True
            continue
        if re.match(r"^#{1,6}\s+", line):
            skip_section = False
            continue
        if skip_section:
            continue
        if line.startswith("- "):
            item = strip_markdown_noise(line[2:])
            # Keep concise lead sentence before '；' or '。' if very long
            if len(item) > 85:
                first_clause = re.split(r"[。；]", item, maxsplit=1)[0].strip()
                if first_clause:
                    item = first_clause
            if item:
                bullets.append(f"- {item}")
    return "\n".join(bullets).strip()


def main() -> int:
    tag = os.environ.get("TAG", "").strip()
    input_notes = os.environ.get("INPUT_NOTES", "").strip()

    notes = clean_notes(input_notes) if input_notes else ""
    if not notes and tag:
        notes = read_annotated_tag(tag)
    if not notes and tag:
        notes = extract_from_changelog(tag)
    if not notes:
        notes = "- 本次更新包含功能优化与稳定性改进。"

    print(notes)
    return 0


if __name__ == "__main__":
    sys.exit(main())
