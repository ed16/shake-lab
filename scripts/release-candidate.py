#!/usr/bin/env python3
"""Prepare a secret-free, isolated release dry run from a reviewed tag on main."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

from apk import ROOT, SDK, release_manifest
from smoke_evidence import REQUIRED_SCENARIOS


def digest(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True, timeout=30).strip()


def check_version(tag, version, code, previous):
    if tag != "v" + version:
        raise ValueError(f"Tag {tag!r} must match v{version}")
    if previous < 0 or code <= previous:
        raise ValueError("Version code must exceed the last published code")


def check_smoke(smoke, commit, version, code, suite):
    age = (datetime.now(timezone.utc) - datetime.fromisoformat(smoke["startedAt"])).total_seconds()
    passed = smoke.get("passed", [])
    if (smoke.get("api") != 37 or smoke.get("status") != "passed" or not isinstance(passed, list)
            or sorted(passed, key=str) != sorted(REQUIRED_SCENARIOS) or smoke.get("commit") != commit
            or smoke.get("trackedClean") is not True or smoke.get("package") != "com.shakelab.app.debug"
            or smoke.get("version") != version or smoke.get("versionCode") != code
            or smoke.get("suiteSha256") != suite or not 0 <= age <= 7 * 86400
            or not re.fullmatch(r"[0-9a-f]{64}", smoke.get("apkSha256", ""))):
        raise ValueError("Require all gameplay scenarios from a clean API 37 run of this commit in the last seven days")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check-tag", help="CI: compare tag to packaged version only")
    parser.add_argument("--tag")
    parser.add_argument("--reviewed-commit", help="Full SHA independently reviewed on main")
    parser.add_argument("--previous-code", type=int)
    parser.add_argument("--smoke-results", type=Path)
    parser.add_argument("--output", type=Path, help="New candidate directory")
    args = parser.parse_args()
    if args.check_tag:
        apk = release_manifest(ROOT / "app/build/outputs/apk/release/app-release-unsigned.apk")
        check_version(args.check_tag, apk["version"], apk["versionCode"], 0)
        return
    if any(v is None for v in [args.tag, args.reviewed_commit, args.previous_code, args.smoke_results, args.output]):
        parser.error("Supply --tag, --reviewed-commit, --previous-code, --smoke-results and --output")
    commit = git("rev-parse", "HEAD")
    if commit != args.reviewed_commit or git("status", "--porcelain", "--untracked-files=no"):
        raise ValueError("Use a clean checkout of the exact reviewed commit")
    if git("rev-parse", "--verify", f"refs/tags/{args.tag}^{{commit}}") != commit:
        raise ValueError("Tag must point at the reviewed commit")
    # Fetch main and tags before running; do not silently trust a stale local main.
    subprocess.run(["git", "merge-base", "--is-ancestor", commit, "refs/remotes/origin/main"],
                   cwd=ROOT, check=True, timeout=30)
    config = (ROOT / "app/build.gradle").read_text()
    version = re.search(r"versionName\s+'([^']+)'", config).group(1)
    code = int(re.search(r"versionCode\s+(\d+)", config).group(1))
    check_version(args.tag, version, code, args.previous_code)
    smoke = json.loads(args.smoke_results.read_text())
    check_smoke(smoke, commit, version, code, digest(ROOT / "scripts/smoke-emulator.py"))
    args.output = args.output.resolve()
    args.output.mkdir(parents=True, exist_ok=False)
    record = {"status": "failed", "commit": commit, "tag": args.tag, "version": version,
              "versionCode": code, "previousCode": args.previous_code, "signer": None,
              "createdAt": datetime.now(timezone.utc).isoformat()}
    try:
        with tempfile.TemporaryDirectory(prefix="shake-candidate-") as temporary:
            source = Path(temporary) / "source"
            source.mkdir()
            archive = Path(temporary) / "source.tar"
            subprocess.run(["git", "archive", "--format=tar", "-o", archive, commit], cwd=ROOT, check=True, timeout=30)
            subprocess.run(["tar", "-xf", archive, "-C", source], check=True, timeout=30)
            # Empty Gradle home: no restored PR outputs or caches. No signing credentials in this process.
            env = dict(os.environ, GRADLE_USER_HOME=str(Path(temporary) / "gradle"), ANDROID_HOME=str(SDK))
            env = {k: v for k, v in env.items() if not k.startswith("SHAKE_SIGN_")}
            with (args.output / "build.log").open("w") as log:
                subprocess.run([source / "gradlew", "--no-daemon", "--no-build-cache", "--no-configuration-cache",
                                "--dependency-verification=strict", ":app:testReleaseUnitTest", ":app:lintRelease",
                                ":app:assembleRelease", ":app:bundleRelease"], cwd=source, env=env,
                               stdout=log, stderr=subprocess.STDOUT, check=True, timeout=900)
            apk = source / "app/build/outputs/apk/release/app-release-unsigned.apk"
            manifest = release_manifest(apk)
            check_version(args.tag, manifest["version"], manifest["versionCode"], args.previous_code)
            shutil.copy2(apk, args.output / "release-unsigned.apk")
            shutil.copy2(source / "app/build/outputs/bundle/release/app-release.aab", args.output / "release-unsigned.aab")
            shutil.copytree(source / "app/build/reports", args.output / "reports")
            shutil.copytree(source / "app/build/test-results/testReleaseUnitTest", args.output / "unit-results")
            (args.output / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
            (args.output / "smoke-results.json").write_text(json.dumps(smoke, indent=2) + "\n")
        record["files"] = {str(p.relative_to(args.output)): digest(p) for p in sorted(args.output.rglob("*")) if p.is_file()}
        record["status"] = "verified-unsigned"
    finally:
        (args.output / "candidate.json").write_text(json.dumps(record, indent=2) + "\n")
    print(args.output / "candidate.json")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.SubprocessError) as error:
        raise SystemExit(f"Candidate rejected: {error}")
