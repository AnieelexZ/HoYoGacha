#!/usr/bin/env python3
"""
Generate latest.json for the latest formal GitHub Release and publish it to:
1. This repository's `gh-pages` branch (served via GitHub Pages + jsDelivr CDN)
2. The domestic mirror repo `AnieelexZ/hoyogacha-update` on Gitee (non-fatal)

Zero external dependencies: uses only Python 3 stdlib + git + gh + curl.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any


REPO_SLUG = os.environ.get("GITHUB_REPOSITORY", "AnieelexZ/HoYoGacha").strip()
REPO_URL = f"https://github.com/{REPO_SLUG}"
GITEE_OWNER = os.environ.get("GITEE_OWNER", "AnieelexZ").strip()
GITEE_REPO = os.environ.get("GITEE_REPO", "hoyogacha-update").strip()
GITEE_BRANCH = os.environ.get("GITEE_BRANCH", "main").strip() or "main"
GH_PAGES_BRANCH = os.environ.get("GH_PAGES_BRANCH", "gh-pages").strip() or "gh-pages"


def run(
    cmd: list[str],
    *,
    cwd: Path | None = None,
    env: dict[str, str] | None = None,
    check: bool = True,
    capture: bool = False,
) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        cmd,
        cwd=str(cwd) if cwd else None,
        env=env,
        check=check,
        text=True,
        stdout=subprocess.PIPE if capture else None,
        stderr=subprocess.PIPE if capture else None,
    )


def is_prerelease_tag(tag: str) -> bool:
    cleaned = tag.strip().lstrip("vV")
    return "-" in cleaned or any(ch.isalpha() for ch in cleaned)


def parse_version_code_from_gradle(gradle_path: Path) -> int:
    if not gradle_path.is_file():
        return 0
    text = gradle_path.read_text(encoding="utf-8", errors="ignore")
    match = re.search(r"^\s*versionCode\s*=\s*(\d+)", text, flags=re.MULTILINE)
    return int(match.group(1)) if match else 0


def parse_version_name_from_gradle(gradle_path: Path) -> str:
    if not gradle_path.is_file():
        return ""
    text = gradle_path.read_text(encoding="utf-8", errors="ignore")
    match = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', text, flags=re.MULTILINE)
    return match.group(1).strip() if match else ""


def parse_version_code_from_notes(notes: str) -> int:
    match = re.search(r"versionCode\s*=\s*(\d+)", notes)
    return int(match.group(1)) if match else 0


def parse_version_code_from_changelog(tag: str, changelog_path: Path = Path("CHANGELOG.md")) -> int:
    if not changelog_path.is_file():
        return 0
    text = changelog_path.read_text(encoding="utf-8", errors="ignore")
    pattern = re.compile(
        rf"^##\s*\[?{re.escape(tag)}\]?.*?\n(.*?)(?=^##\s+|\Z)",
        flags=re.MULTILINE | re.DOTALL,
    )
    match = pattern.search(text)
    if not match:
        return 0
    return parse_version_code_from_notes(match.group(1))


def fetch_release_json(target_tag: str) -> dict[str, Any]:
    if target_tag:
        endpoint = f"repos/{REPO_SLUG}/releases/tags/{target_tag}"
    else:
        endpoint = f"repos/{REPO_SLUG}/releases/latest"
    proc = run(["gh", "api", endpoint], capture=True)
    return json.loads(proc.stdout)


def select_apk_asset(assets: list[dict[str, Any]]) -> dict[str, Any] | None:
    for item in assets:
        name = str(item.get("name") or "")
        if name.lower().startswith("app-release-") and name.lower().endswith(".apk"):
            return item
    for item in assets:
        name = str(item.get("name") or "")
        if name.lower().endswith(".apk"):
            return item
    return None


def compute_sha256(path: Path) -> str:
    import hashlib

    digest = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_apk_mirror_urls(apk_name: str) -> list[str]:
    safe_name = Path(apk_name).name.strip()
    if not safe_name or safe_name in (".", ".."):
        return []
    owner, _, repo = REPO_SLUG.partition("/")
    urls = [
        f"https://fastly.jsdelivr.net/gh/{REPO_SLUG}@{GH_PAGES_BRANCH}/apk/{safe_name}",
        f"https://cdn.jsdelivr.net/gh/{REPO_SLUG}@{GH_PAGES_BRANCH}/apk/{safe_name}",
    ]
    if owner and repo:
        urls.append(f"https://{owner.lower()}.github.io/{repo}/apk/{safe_name}")
    return urls


def resolve_release_apk(tag_name: str, apk_name: str, download_dir: Path) -> Path | None:
    local_apk_env = os.environ.get("APK_PATH", "").strip()
    if local_apk_env:
        local_apk = Path(local_apk_env)
        if local_apk.is_file():
            print(f"Using local APK from APK_PATH: {local_apk}")
            return local_apk
        print(f"::warning::APK_PATH '{local_apk_env}' does not exist; falling back to gh release download.")

    safe_name = Path(apk_name).name.strip()
    if not safe_name or safe_name in (".", ".."):
        return None

    download_dir.mkdir(parents=True, exist_ok=True)
    cmd = [
        "gh",
        "release",
        "download",
        tag_name,
        "--repo",
        REPO_SLUG,
        "--pattern",
        safe_name,
        "--dir",
        str(download_dir),
    ]
    try:
        run(cmd)
    except subprocess.CalledProcessError as exc:
        print(f"::warning::Failed to download release APK '{safe_name}' via gh: {exc}")
        return None

    downloaded = download_dir / safe_name
    if downloaded.is_file():
        print(f"Downloaded release APK via gh: {downloaded}")
        return downloaded
    return None


def build_manifest(
    release: dict[str, Any],
    apk_file: Path | None = None,
    include_mirror_urls: bool = False,
) -> dict[str, Any]:
    tag_name = str(release.get("tag_name") or "").strip()
    if not tag_name:
        raise ValueError("Release tag_name is empty")
    if release.get("draft") is True or release.get("prerelease") is True or is_prerelease_tag(tag_name):
        raise ValueError(f"Refusing to publish non-formal release '{tag_name}' to formal update channel")

    version_name = os.environ.get("VERSION_NAME", "").strip() or tag_name.lstrip("vV")
    release_name = str(release.get("name") or "").strip() or f"HoYo Wish {tag_name}"
    published_at = str(release.get("published_at") or "").strip()
    release_url = str(release.get("html_url") or "").strip()
    if not release_url.startswith(f"{REPO_URL}/"):
        release_url = f"{REPO_URL}/releases/tag/{tag_name}"
    release_notes = str(release.get("body") or "").strip()

    version_code_env = os.environ.get("VERSION_CODE", "").strip()
    version_code = int(version_code_env) if version_code_env.isdigit() else 0
    if version_code <= 0:
        version_code = parse_version_code_from_notes(release_notes)
    if version_code <= 0:
        version_code = parse_version_code_from_changelog(tag_name)
    if version_code <= 0:
        gradle_path = Path("app/build.gradle.kts")
        if parse_version_name_from_gradle(gradle_path) == version_name:
            version_code = parse_version_code_from_gradle(gradle_path)

    assets = release.get("assets") or []
    apk_asset = select_apk_asset([a for a in assets if isinstance(a, dict)])

    apk_name = Path(str((apk_asset or {}).get("name") or "").strip()).name
    apk_size = int((apk_asset or {}).get("size") or 0)
    apk_download_url = str((apk_asset or {}).get("browser_download_url") or "").strip()
    if not apk_download_url.startswith(f"{REPO_URL}/"):
        apk_download_url = release_url

    raw_digest = str((apk_asset or {}).get("digest") or "").strip()
    apk_sha256 = re.sub(r"^sha256:", "", raw_digest, flags=re.IGNORECASE).strip()

    resolved_apk = apk_file
    if resolved_apk is None:
        local_apk_env = os.environ.get("APK_PATH", "").strip()
        if local_apk_env and Path(local_apk_env).is_file():
            resolved_apk = Path(local_apk_env)

    if resolved_apk is not None and resolved_apk.is_file():
        if not apk_name:
            apk_name = resolved_apk.name
        if apk_size <= 0:
            apk_size = resolved_apk.stat().st_size
        if not apk_sha256:
            apk_sha256 = compute_sha256(resolved_apk)

    apk_mirror_urls = (
        build_apk_mirror_urls(apk_name)
        if include_mirror_urls and resolved_apk is not None and resolved_apk.is_file() and apk_name
        else []
    )

    return {
        "schemaVersion": 1,
        "tagName": tag_name,
        "versionName": version_name,
        "versionCode": version_code,
        "releaseName": release_name,
        "publishedAt": published_at,
        "releaseUrl": release_url,
        "releaseNotes": release_notes,
        "apkName": apk_name,
        "apkSizeBytes": apk_size,
        "apkDownloadUrl": apk_download_url,
        "apkMirrorUrls": apk_mirror_urls,
        "apkSha256": apk_sha256,
    }


def init_commit_repo(work_dir: Path, branch: str, message: str) -> None:
    run(["git", "init", "-b", branch], cwd=work_dir)
    run(["git", "config", "user.name", "github-actions[bot]"], cwd=work_dir)
    run(["git", "config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com"], cwd=work_dir)
    run(["git", "add", "-A"], cwd=work_dir)
    run(["git", "commit", "-m", message], cwd=work_dir)


def create_askpass_script(tmp_dir: Path, username: str, token_env_name: str) -> Path:
    script = tmp_dir / "git-askpass.sh"
    script.write_text(
        "#!/bin/sh\n"
        'case "$1" in\n'
        f'  *Username*|*username*) printf "%s\\n" "{username}" ;;\n'
        f'  *) printf "%s\\n" "${{{token_env_name}}}" ;;\n'
        "esac\n",
        encoding="utf-8",
    )
    script.chmod(stat.S_IRUSR | stat.S_IXUSR)
    return script


def push_to_gh_pages(
    manifest_json: str,
    tag_name: str,
    apk_file: Path | None = None,
    apk_name: str = "",
) -> None:
    gh_token = os.environ.get("GH_TOKEN", "").strip()
    if not gh_token:
        raise RuntimeError("GH_TOKEN is required to push gh-pages branch")

    with tempfile.TemporaryDirectory(prefix="gh-pages-meta-") as tmp:
        tmp_path = Path(tmp)
        repo_dir = tmp_path / "repo"
        repo_dir.mkdir()
        (repo_dir / "latest.json").write_text(manifest_json, encoding="utf-8")
        (repo_dir / ".nojekyll").write_text("", encoding="utf-8")
        (repo_dir / "README.md").write_text(
            "# HoYo Wish Release Metadata\n\n"
            f"Auto-generated formal release metadata for [{REPO_SLUG}]({REPO_URL}).\n",
            encoding="utf-8",
        )
        safe_apk_name = Path(apk_name).name.strip()
        if apk_file is not None and apk_file.is_file() and safe_apk_name and safe_apk_name not in (".", ".."):
            apk_dir = repo_dir / "apk"
            apk_dir.mkdir(parents=True, exist_ok=True)
            shutil.copy2(apk_file, apk_dir / safe_apk_name)
            print(f"Staged release APK at apk/{safe_apk_name} ({apk_file.stat().st_size} bytes)")

        init_commit_repo(repo_dir, GH_PAGES_BRANCH, f"chore(update-meta): publish {tag_name}")

        askpass = create_askpass_script(tmp_path, "x-access-token", "GH_TOKEN")
        env = dict(os.environ)
        env["GIT_ASKPASS"] = str(askpass)
        env["GIT_TERMINAL_PROMPT"] = "0"
        remote_url = f"https://x-access-token@github.com/{REPO_SLUG}.git"
        run(["git", "push", "--force", remote_url, f"HEAD:{GH_PAGES_BRANCH}"], cwd=repo_dir, env=env)
        print(f"Published latest.json ({tag_name}) to {REPO_SLUG}@{GH_PAGES_BRANCH}")


def purge_jsdelivr_cache(apk_name: str = "") -> None:
    paths = ["latest.json"]
    safe_apk_name = Path(apk_name).name.strip()
    if safe_apk_name and safe_apk_name not in (".", ".."):
        paths.append(f"apk/{safe_apk_name}")

    for rel_path in paths:
        purge_url = f"https://purge.jsdelivr.net/gh/{REPO_SLUG}@{GH_PAGES_BRANCH}/{rel_path}"
        req = urllib.request.Request(purge_url, headers={"User-Agent": "HoYoWish-ReleaseBot/1.0"})
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                body = resp.read().decode("utf-8", errors="ignore").strip()
                print(f"jsDelivr purge response for {rel_path} ({resp.status}): {body[:300]}")
        except Exception as exc:
            print(f"::warning::jsDelivr cache purge failed for {rel_path} (non-fatal): {exc}")


def push_to_gitee_mirror(manifest_json: str, tag_name: str) -> None:
    gitee_token = os.environ.get("GITEE_TOKEN", "").strip()
    if not gitee_token:
        print("GITEE_TOKEN is not configured; skipping Gitee metadata sync.")
        return

    with tempfile.TemporaryDirectory(prefix="gitee-meta-") as tmp:
        tmp_path = Path(tmp)
        repo_dir = tmp_path / "repo"
        repo_dir.mkdir()
        (repo_dir / "latest.json").write_text(manifest_json, encoding="utf-8")
        (repo_dir / "README.md").write_text(
            "# HoYo Wish 正式版更新元数据\n\n"
            f"本仓库仅用于托管开源 Android 应用 **HoYo Wish**（[GitHub 主仓库]({REPO_URL})）的正式版检查更新元数据文件 `latest.json`。\n\n"
            "- 源代码与安装包发布页：" + f"{REPO_URL}/releases\n"
            "- 开源协议：GNU GPL v3.0\n",
            encoding="utf-8",
        )
        license_src = Path("LICENSE")
        if license_src.is_file():
            shutil.copy2(license_src, repo_dir / "LICENSE")

        init_commit_repo(repo_dir, GITEE_BRANCH, f"chore(update-meta): publish {tag_name}")

        askpass = create_askpass_script(tmp_path, GITEE_OWNER, "GITEE_TOKEN")
        env = dict(os.environ)
        env["GIT_ASKPASS"] = str(askpass)
        env["GIT_TERMINAL_PROMPT"] = "0"
        remote_url = f"https://{GITEE_OWNER}@gitee.com/{GITEE_OWNER}/{GITEE_REPO}.git"
        try:
            run(["git", "push", "--force", remote_url, f"HEAD:{GITEE_BRANCH}"], cwd=repo_dir, env=env)
            print(f"Published latest.json ({tag_name}) to Gitee {GITEE_OWNER}/{GITEE_REPO}@{GITEE_BRANCH}")
        except subprocess.CalledProcessError as exc:
            print(f"::warning::Gitee metadata sync failed (non-fatal): {exc}")


def main() -> int:
    target_tag = os.environ.get("TARGET_TAG", "").strip()
    if target_tag and is_prerelease_tag(target_tag):
        print(f"Skipping formal update metadata publish for prerelease tag '{target_tag}'.")
        return 0

    release = fetch_release_json(target_tag)
    if release.get("draft") is True or release.get("prerelease") is True:
        print(f"Skipping formal update metadata publish for draft/prerelease '{release.get('tag_name')}'.")
        return 0

    tag_name = str(release.get("tag_name") or "").strip()
    assets = release.get("assets") or []
    apk_asset = select_apk_asset([a for a in assets if isinstance(a, dict)])
    asset_apk_name = Path(str((apk_asset or {}).get("name") or "").strip()).name

    with tempfile.TemporaryDirectory(prefix="release-apk-") as apk_tmp:
        apk_file = resolve_release_apk(tag_name, asset_apk_name, Path(apk_tmp))
        has_apk = apk_file is not None and apk_file.is_file()
        manifest = build_manifest(
            release,
            apk_file=apk_file if has_apk else None,
            include_mirror_urls=has_apk,
        )
        manifest_json = json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
        print("Generated latest.json:")
        print(manifest_json)

        push_to_gh_pages(
            manifest_json,
            manifest["tagName"],
            apk_file=apk_file if has_apk else None,
            apk_name=manifest["apkName"],
        )
        purge_jsdelivr_cache(manifest["apkName"] if has_apk else "")
        push_to_gitee_mirror(manifest_json, manifest["tagName"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
