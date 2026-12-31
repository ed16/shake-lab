#!/usr/bin/env python3
"""Sign the same verified AAB on a trusted maintainer machine. Does not publish."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile

from apk import ROOT, release_manifest


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def payload(path):
    with zipfile.ZipFile(path) as archive:
        return {name: hashlib.sha256(archive.read(name)).hexdigest() for name in archive.namelist()
                if not re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", name, re.I)}


def validate_record(directory, record, reviewed):
    if record.get("status") != "verified-unsigned" or record.get("commit") != reviewed:
        raise ValueError("Require a verified candidate of the independently reviewed commit")
    files = record.get("files", {})
    required = {"release-unsigned.apk", "release-unsigned.aab", "manifest.json", "smoke-results.json", "build.log"}
    if not required <= files.keys() or not any(name.startswith("unit-results/") for name in files):
        raise ValueError("Candidate is missing verification evidence")
    for name, expected in files.items():
        path = (directory / name).resolve()
        if directory.resolve() not in path.parents or digest(path) != expected:
            raise ValueError("Candidate evidence changed: " + name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--reviewed-commit", required=True)
    parser.add_argument("--keystore", type=Path, required=True)
    parser.add_argument("--alias", required=True)
    parser.add_argument("--upload-cert", type=Path, required=True)
    args = parser.parse_args()
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True, timeout=10).strip()
    dirty = subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=no"], cwd=ROOT, timeout=10).strip()
    if head != args.reviewed_commit or dirty:
        raise ValueError("Sign from a clean checkout of the reviewed commit")
    if not args.keystore.is_file() or not args.upload_cert.is_file():
        raise ValueError("Missing upload key or trusted public upload certificate")
    if not all(os.environ.get(k) for k in ["SHAKE_SIGN_STORE_PASSWORD", "SHAKE_SIGN_KEY_PASSWORD"]):
        raise ValueError("Set SHAKE_SIGN_STORE_PASSWORD and SHAKE_SIGN_KEY_PASSWORD in the signing process only")
    record = json.loads((args.candidate / "candidate.json").read_text())
    validate_record(args.candidate, record, args.reviewed_commit)
    smoke = json.loads((args.candidate / "smoke-results.json").read_text())
    age = (datetime.now(timezone.utc) - datetime.fromisoformat(smoke["startedAt"])).total_seconds()
    if not 0 <= age <= 7 * 86400:
        raise ValueError("Smoke evidence expired; prepare a new candidate")
    release_manifest(args.candidate / "release-unsigned.apk")
    signed = args.candidate / "release-signed.aab"
    if signed.exists() or (args.candidate / "signed.json").exists():
        raise ValueError("Refusing to overwrite an existing signed candidate")
    try:
        subprocess.run(["jarsigner", "-keystore", args.keystore.resolve(),
                        "-storepass:env", "SHAKE_SIGN_STORE_PASSWORD", "-keypass:env", "SHAKE_SIGN_KEY_PASSWORD",
                        "-signedjar", signed, args.candidate / "release-unsigned.aab", args.alias], check=True, timeout=90)
        subprocess.run(["bash", ROOT / "scripts/verify-upload.sh", signed, args.upload_cert.resolve()], check=True, timeout=90)
        if payload(signed) != payload(args.candidate / "release-unsigned.aab"):
            raise ValueError("Signing changed the verified bundle payload")
        cert = subprocess.check_output(["keytool", "-J-Duser.language=en", "-printcert", "-file", args.upload_cert.resolve()],
                                       text=True, timeout=30)
        signer = re.search(r"SHA256: ([0-9A-F:]+)", cert).group(1)
        result = {"status": "signed-verified", "commit": record["commit"], "version": record["version"],
                  "versionCode": record["versionCode"], "tag": record["tag"], "uploadSignerSha256": signer,
                  "sha256": digest(signed), "candidateRecordSha256": digest(args.candidate / "candidate.json")}
        (args.candidate / "signed.json").write_text(json.dumps(result, indent=2) + "\n")
    except BaseException:
        signed.unlink(missing_ok=True)
        raise
    print(args.candidate / "signed.json")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.SubprocessError) as error:
        raise SystemExit(f"Signing blocked: {error}")
