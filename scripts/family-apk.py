#!/usr/bin/env python3
"""Prepare and locally sign a family APK for device testing. Never installs or publishes."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

from apk import ROOT, RELEASE_ID, TOOLS, debug_apk, release_manifest, verify_release

REGISTERED_CERT_SHA256 = "1f59737205b83bd7706771260f71474c6d68eb1366afd44750076c768b11e059"


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fingerprint(value):
    value = value.replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", value):
        raise ValueError("Require the registered SHA-256 certificate fingerprint")
    return value


def check_reports(tests, lint):
    suites = [ET.parse(p).getroot() for p in tests.glob("TEST-*.xml")]
    if (not suites or sum(int(s.get("tests", 0)) for s in suites) < 1
            or any(int(s.get(k, 0)) for s in suites for k in ["failures", "errors", "skipped"])):
        raise ValueError("Require completed, passing unit tests without skipped tests")
    if ET.parse(lint).getroot().findall("issue"):
        raise ValueError("Require a clean lint report")


def validate_candidate(directory, record):
    files = record.get("files", {})
    if (record.get("status") != "local-verified-unsigned"
            or record.get("package") != RELEASE_ID
            or not {"family-unsigned.apk", "manifest.json", "build.log"} <= files.keys()
            or not any(n.startswith("tests/debug/") for n in files)
            or not any(n.startswith("tests/release/") for n in files)
            or not {"lint-debug.xml", "lint-release.xml"} <= files.keys()):
        raise ValueError("Require a locally verified family candidate and reports")
    for name, expected in files.items():
        path = (directory / name).resolve()
        if directory.resolve() not in path.parents or digest(path) != expected:
            raise ValueError("Candidate changed: " + name)
    for variant in ["debug", "release"]:
        check_reports(directory / "tests" / variant, directory / f"lint-{variant}.xml")
    manifest = release_manifest(directory / "family-unsigned.apk")
    if manifest != json.loads((directory / "manifest.json").read_text()):
        raise ValueError("Candidate manifest changed")
    if any(record.get(k) != manifest[k] for k in ["package", "version", "versionCode"]):
        raise ValueError("Candidate identity changed")
    return manifest


def payload(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names):
            raise ValueError("Duplicate APK entries")
        return {n: hashlib.sha256(archive.read(n)).hexdigest() for n in names
                if not re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", n, re.I)}


def prepare(directory, offline):
    directory.mkdir(parents=True, exist_ok=False)
    record = {"status": "failed", "purpose": "local-device-test; promotion checks still required",
              "createdAt": datetime.now(timezone.utc).isoformat()}
    try:
        record["commit"] = subprocess.check_output(
            ["git", "rev-parse", "HEAD"], cwd=ROOT, text=True, timeout=10).strip()
        source = subprocess.check_output(
            ["git", "ls-files", "-c", "-o", "--exclude-standard", "-z"], cwd=ROOT, timeout=10)
        record["sourceSha256"] = {n: digest(ROOT / n) for n in source.decode().split("\0") if n}
        record["trackedClean"] = not subprocess.check_output(
            ["git", "status", "--porcelain", "--untracked-files=no"], cwd=ROOT, timeout=10).strip()
        env = {k: v for k, v in os.environ.items() if not k.startswith("SHAKE_SIGN_")}
        tasks = [f":app:{task}{variant}{suffix}" for variant in ["Debug", "Release"]
                 for task, suffix in [("test", "UnitTest"), ("lint", ""), ("assemble", "")]]
        with (directory / "build.log").open("w") as log:
            subprocess.run([ROOT / "gradlew", "--dependency-verification=strict",
                            *(["--offline"] if offline else []), *tasks], cwd=ROOT, env=env,
                           stdout=log, stderr=subprocess.STDOUT, check=True, timeout=900)
        debug_apk(ROOT / "app/build/outputs/apk/debug/app-debug.apk")
        unsigned = ROOT / "app/build/outputs/apk/release/app-release-unsigned.apk"
        manifest = release_manifest(unsigned)
        subprocess.run([TOOLS / "zipalign", "-c", "-P", "16", "4", unsigned], check=True, timeout=30)
        for variant in ["debug", "release"]:
            tests = ROOT / f"app/build/test-results/test{variant.title()}UnitTest"
            lint = ROOT / f"app/build/reports/lint-results-{variant}.xml"
            check_reports(tests, lint)
            shutil.copytree(tests, directory / "tests" / variant)
            shutil.copy2(lint, directory / f"lint-{variant}.xml")
        shutil.copy2(unsigned, directory / "family-unsigned.apk")
        (directory / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
        record.update({k: manifest[k] for k in ["package", "version", "versionCode"]})
        record["files"] = {str(p.relative_to(directory)): digest(p) for p in sorted(directory.rglob("*")) if p.is_file()}
        record["status"] = "local-verified-unsigned"
    finally:
        (directory / "candidate.json").write_text(json.dumps(record, indent=2) + "\n")
    print(directory / "candidate.json")


def sign(directory, keystore, alias, expected, previous):
    expected = fingerprint(expected)
    record = json.loads((directory / "candidate.json").read_text())
    manifest = validate_candidate(directory, record)
    if previous < 0 or manifest["versionCode"] <= previous:
        raise ValueError("Require a code higher than the last family release")
    if not keystore.is_file():
        raise ValueError("Registered keystore is missing; do not generate a replacement")
    signed = directory / "family-signed.apk"
    receipt = directory / "signed.json"
    if signed.exists() or receipt.exists():
        raise ValueError("Refusing to overwrite an existing signed candidate")
    unsigned = directory / "family-unsigned.apk"
    try:
        # Password is requested directly by apksigner in the user's terminal. Never capture it.
        subprocess.run([TOOLS / "apksigner", "sign", "--ks", keystore.resolve(),
                        "--ks-key-alias", alias, "--v4-signing-enabled", "false",
                        "--out", signed, unsigned], check=True, timeout=300)
        verify_release(signed, expected, previous)
        subprocess.run([TOOLS / "zipalign", "-c", "-P", "16", "4", signed], check=True, timeout=30)
        if payload(signed) != payload(unsigned):
            raise ValueError("Signing changed APK payload")
        result = {"status": "signed-for-device-test", "package": manifest["package"],
                  "version": manifest["version"], "versionCode": manifest["versionCode"],
                  "appSigningSha256": expected, "sha256": digest(signed),
                  "candidateRecordSha256": digest(directory / "candidate.json"),
                  "createdAt": datetime.now(timezone.utc).isoformat(),
                  "promotion": "pending reviewed-commit Android 17 / API 37 smoke and no-clear device upgrade"}
        with receipt.open("x") as output:
            output.write(json.dumps(result, indent=2) + "\n")
    except BaseException:
        signed.unlink(missing_ok=True)
        raise
    print(signed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    build = commands.add_parser("prepare", help="Build, test and retain a new unsigned candidate")
    build.add_argument("--output", type=Path, required=True)
    build.add_argument("--offline", action="store_true")
    signing = commands.add_parser("sign", help="Run locally: enter the key password at the terminal prompt")
    signing.add_argument("candidate", type=Path)
    signing.add_argument("--keystore", type=Path, required=True)
    signing.add_argument("--alias", default="shake-family")
    signing.add_argument("--cert-sha256", default=REGISTERED_CERT_SHA256,
                         help="Independent registered certificate fingerprint (defaults to the family certificate)")
    signing.add_argument("--previous-code", type=int, required=True)
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.output.resolve(), args.offline)
    else:
        sign(args.candidate.resolve(), args.keystore, args.alias, args.cert_sha256, args.previous_code)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.SubprocessError, ET.ParseError) as error:
        raise SystemExit(f"Family APK blocked: {error}")
