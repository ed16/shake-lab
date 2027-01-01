#!/usr/bin/env python3
"""Record a Play-installed release without installing, launching or clearing app data."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile

from apk import PLAY_ID as RELEASE_ID, SDK, TOOLS, inspect, verify_release


def compare(baseline, current):
    for field in ["serial", "package", "appSigningSha256", "firstInstallTime"]:
        if not current.get(field) or current[field] != baseline.get(field):
            raise ValueError(f"Baseline mismatch: {field}")
    if (baseline.get("installer") != "com.android.vending"
            or current.get("installer") != "com.android.vending"
            or current["versionCode"] <= baseline["versionCode"]):
        raise ValueError("Require a Play baseline and a strictly higher installed version code")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Explicit enrolled device serial")
    parser.add_argument("--app-sha256", required=True, help="Trusted Play app-signing certificate SHA-256")
    parser.add_argument("--expected-code", type=int, required=True)
    parser.add_argument("--baseline", type=Path, help="Earlier record from this same device")
    parser.add_argument("--output", type=Path, required=True, help="New JSON record; never overwritten")
    args = parser.parse_args()
    fingerprint = args.app_sha256.replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", fingerprint) or args.expected_code <= 0:
        parser.error("Require a SHA-256 certificate fingerprint and positive version code")
    if args.output.exists():
        parser.error("Output already exists; choose a new record")
    baseline = json.loads(args.baseline.read_text()) if args.baseline else None

    def adb(*command):
        return subprocess.check_output([SDK / "platform-tools/adb", "-s", args.serial, *command],
                                       text=True, timeout=60).strip()

    # Installer metadata alone is not proof of automatic delivery. Verify certificates too.
    source = adb("shell", "pm", "list", "packages", "-i", RELEASE_ID)
    if not re.fullmatch(rf"package:{re.escape(RELEASE_ID)}\s+installer=com.android.vending", source):
        raise ValueError("Expected an installation from Google Play (com.android.vending)")
    details = adb("shell", "dumpsys", "package", RELEASE_ID)
    installed = re.search(r"^\s*firstInstallTime=(.+)$", details, re.M)
    if not installed:
        raise ValueError("Cannot determine first install time")
    paths = adb("shell", "pm", "path", RELEASE_ID).splitlines()
    if not paths or any(not p.startswith("package:/") or not p.endswith(".apk") for p in paths):
        raise ValueError("Expected installed base and split APK paths")
    hashes = {}
    with tempfile.TemporaryDirectory(prefix="shake-play-") as temporary:
        base = None
        for index, line in enumerate(paths):
            remote = line[len("package:"):]
            local = Path(temporary) / f"{index}.apk"
            adb("pull", remote, str(local))
            output = subprocess.check_output([TOOLS / "apksigner", "verify", "--print-certs", local],
                                             text=True, timeout=60)
            signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", output, re.M)
            if signers != [fingerprint]:
                raise ValueError("Delivered APK has an unexpected app-signing certificate")
            name = Path(remote).name
            if name in hashes:
                raise ValueError("Duplicate installed APK name")
            hashes[name] = hashlib.sha256(local.read_bytes()).hexdigest()
            if name == "base.apk":
                base = local
        if base is None:
            raise ValueError("No installed base.apk")
        verify_release(base, fingerprint, baseline["versionCode"] if baseline else 0,
                       expected_package=RELEASE_ID)
        apk = inspect(base)
        if apk.code != args.expected_code:
            raise ValueError("Installed version does not match the intended track release")
    record = {"recordedAt": datetime.now(timezone.utc).isoformat(), "serial": args.serial,
              "package": apk.package, "version": apk.version, "versionCode": apk.code,
              "installer": "com.android.vending", "appSigningSha256": fingerprint,
              "firstInstallTime": installed.group(1).strip(), "apkSha256": hashes,
              "automaticUpdate": "unconfirmed; adult observation required"}
    if baseline:
        compare(baseline, record)
        record["baselineSha256"] = hashlib.sha256(args.baseline.read_bytes()).hexdigest()
        record["previousCode"] = baseline["versionCode"]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("x") as output:
        output.write(json.dumps(record, indent=2) + "\n")
    print(args.output)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, TypeError, OSError, subprocess.SubprocessError) as error:
        raise SystemExit(f"Play installation rejected: {error}")
