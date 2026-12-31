"""Inspect a built Shake Lab APK using SDK build tools, before installing or testing."""
import argparse
from dataclasses import dataclass
import os
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(os.environ.get("ANDROID_HOME", ROOT / ".tooling/android-sdk"))
TOOLS = SDK / "build-tools/35.0.0"
DEFAULT_APK = ROOT / "artifacts/shake-lab-debug.apk"
RELEASE_ID = "com.shakelab.app"
DEBUG_ID = RELEASE_ID + ".debug"


@dataclass(frozen=True)
class Apk:
    package: str
    activity: str
    version: str
    code: int
    debug: bool

    @property
    def component(self):
        return f"{self.package}/{self.activity}"


def inspect(path):
    output = subprocess.check_output(
        [TOOLS / "aapt2", "dump", "badging", path], text=True, timeout=30)
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", output, re.M)
    activities = re.findall(r"^launchable-activity: name='([^']+)'", output, re.M)
    if not package or activities != [RELEASE_ID + ".MainActivity"]:
        raise ValueError("Expected the Shake Lab launcher")
    name, code, version = package.groups()
    return Apk(name, activities[0], version, int(code), "application-debuggable" in output.splitlines())


def debug_apk(path):
    apk = inspect(path)
    if apk.package != DEBUG_ID or not apk.debug:
        raise ValueError("Expected Shake Lab Debug. Rebuild with bash scripts/build-apk.sh")
    return apk


def verify_release(path, expected, previous):
    apk = inspect(path)
    if apk.package != RELEASE_ID or apk.debug or apk.code <= previous:
        raise ValueError("Expected a non-debuggable Shake Lab release with a higher version code")
    output = subprocess.check_output(
        [TOOLS / "apksigner", "verify", "--print-certs", path], text=True, timeout=60)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", output, re.M)
    if signers != [expected.replace(":", "").lower()]:
        raise ValueError("Unexpected release signing certificate")
    print(apk.component, apk.version, apk.code, signers[0])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--release-sha256", help="Trusted app signing certificate SHA-256")
    parser.add_argument("--previous-code", type=int)
    args = parser.parse_args()
    try:
        if args.release_sha256 is None and args.previous_code is None:
            print(debug_apk(args.apk).component)
        elif not args.release_sha256 or args.previous_code is None or args.previous_code < 0:
            parser.error("Supply both --release-sha256 and a nonnegative --previous-code")
        else:
            verify_release(args.apk, args.release_sha256, args.previous_code)
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        parser.exit(1, f"APK verification failed: {error}\n")
