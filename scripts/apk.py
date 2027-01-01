"""Inspect a built Shake Lab APK using SDK build tools, before installing or testing."""
import argparse
from dataclasses import dataclass
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(os.environ.get("ANDROID_HOME", ROOT / ".tooling/android-sdk"))
TOOLS = SDK / "build-tools/36.0.0"
DEFAULT_APK = ROOT / "artifacts/shake-lab-debug.apk"
NAMESPACE = "com.shakelab.app"
PLAY_ID = NAMESPACE
RELEASE_ID = "com.shakelab.family.ed16"
DEBUG_ID = NAMESPACE + ".debug"
ANDROID = "http://schemas.android.com/apk/res/android:"


def xmltree(output):
    """Read aapt2's packaged XML dump, retaining element nesting and namespaces."""
    stack = []
    root = None
    for line in output.splitlines():
        element = re.match(r"(\s*)E: (\S+)", line)
        if element:
            indent, name = element.groups()
            while stack and stack[-1][0] >= len(indent):
                stack.pop()
            node = ET.Element(name)
            if stack:
                stack[-1][1].append(node)
            elif root is None:
                root = node
            else:
                raise ValueError("Multiple packaged XML roots")
            stack.append((len(indent), node))
        attribute = re.match(r'\s*A: (.*?)(?:\(0x[0-9a-f]+\))?=(.*)', line)
        if attribute and stack:
            name, value = attribute.groups()
            if value.startswith('"'):
                value = value.split('"', 2)[1]
            stack[-1][1].set(name, value)
    if root is None:
        raise ValueError("No packaged XML found")
    return root


def packaged_xml(path, name):
    return xmltree(subprocess.check_output(
        [TOOLS / "aapt2", "dump", "xmltree", path, "--file", name], text=True, timeout=30))


def check_manifest(root, expected_package=RELEASE_ID):
    applications = root.findall("application")
    if expected_package not in {RELEASE_ID, PLAY_ID}:
        raise ValueError("Unknown release channel")
    if root.tag != "manifest" or root.get("package") != expected_package or len(applications) != 1:
        raise ValueError("Expected one release application")
    sdk = root.find("uses-sdk")
    if (sdk is None or sdk.get(ANDROID + "minSdkVersion") != "26"
            or int(sdk.get(ANDROID + "targetSdkVersion", "0")) < 36):
        raise ValueError("Release requires min SDK 26 and target SDK at least 36")
    app = applications[0]
    if (app.get(ANDROID + "debuggable", "false") != "false"
            or app.get(ANDROID + "testOnly", "false") != "false"
            or app.get(ANDROID + "allowBackup") != "false"
            or app.get(ANDROID + "fullBackupContent") != "false"):
        raise ValueError("Release debugging, test-only mode or backup policy changed")
    permissions = {n.get(ANDROID + "name") for n in root if n.tag.startswith("uses-permission")}
    base_permissions = {"android.permission.VIBRATE"}
    update_permissions = base_permissions | {
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
    }
    updater = expected_package == RELEASE_ID and permissions == update_permissions
    if permissions != base_permissions and not updater:
        raise ValueError(f"Permissions require review: {sorted(permissions, key=str)}")
    expected_update_components = {
        ("service", NAMESPACE + ".FamilyUpdateJob"): "android.permission.BIND_JOB_SERVICE",
        ("receiver", NAMESPACE + ".FamilyUpdateResult"): None,
    }
    actual_update_components = {}
    exported = []
    for node in app:
        if node.tag not in {"activity", "activity-alias", "service", "receiver", "provider"}:
            continue
        # Fail closed for implicit exports, including legacy provider defaults.
        value = node.get(ANDROID + "exported")
        if value not in {"true", "false"}:
            raise ValueError("Every component must explicitly declare exported")
        component = (node.tag, node.get(ANDROID + "name"))
        if value == "true":
            exported.append(component)
        if component in expected_update_components:
            actual_update_components[component] = node.get(ANDROID + "permission")
    if actual_update_components != (expected_update_components if updater else {}):
        raise ValueError("Family updater components do not match the permission policy")
    if exported != [("activity", NAMESPACE + ".MainActivity")]:
        raise ValueError(f"Unexpected exported components: {exported}")
    return sorted(permissions)


def release_manifest(path, expected_package=RELEASE_ID):
    apk = inspect(path)
    if apk.debug or apk.package != expected_package:
        raise ValueError("Expected a release APK")
    manifest = packaged_xml(path, "AndroidManifest.xml")
    permissions = check_manifest(manifest, expected_package)
    return {"package": apk.package, "version": apk.version, "versionCode": apk.code,
            "minSdk": 26, "targetSdk": int(manifest.find("uses-sdk").get(ANDROID + "targetSdkVersion")),
            "permissions": permissions, "debuggable": False, "allowBackup": False,
            "exported": [apk.activity]}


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
    if not package or activities != [NAMESPACE + ".MainActivity"]:
        raise ValueError("Expected the Shake Lab launcher")
    name, code, version = package.groups()
    return Apk(name, activities[0], version, int(code), "application-debuggable" in output.splitlines())


def debug_apk(path):
    apk = inspect(path)
    if apk.package != DEBUG_ID or not apk.debug:
        raise ValueError("Expected Shake Lab Debug. Rebuild with bash scripts/build-apk.sh")
    return apk


def verify_release(path, expected, previous, expected_package=RELEASE_ID):
    release_manifest(path, expected_package)
    apk = inspect(path)
    if previous < 0 or apk.package != expected_package or apk.debug or apk.code <= previous:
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
    parser.add_argument("--channel", choices=["family", "play"], default="family")
    args = parser.parse_args()
    try:
        if args.release_sha256 is None and args.previous_code is None:
            print(debug_apk(args.apk).component)
        elif not args.release_sha256 or args.previous_code is None or args.previous_code < 0:
            parser.error("Supply both --release-sha256 and a nonnegative --previous-code")
        else:
            verify_release(args.apk, args.release_sha256, args.previous_code,
                           expected_package=RELEASE_ID if args.channel == "family" else PLAY_ID)
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        parser.exit(1, f"APK verification failed: {error}\n")
