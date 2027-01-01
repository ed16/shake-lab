"""Regression tests for policy and promotion failures, without keys or an SDK."""
import copy
from datetime import datetime, timedelta, timezone
import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest

SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
from apk import ANDROID, check_manifest, xmltree


def load(name):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


candidate = load("release-candidate")
signing = load("sign-candidate")
play = load("verify-play-install")


class ManifestGate(unittest.TestCase):
    def setUp(self):
        self.root = xmltree((SCRIPTS / "tests/fixtures/release-manifest.txt").read_text())

    def test_packaged_manifest(self):
        self.assertEqual(check_manifest(self.root), ["android.permission.VIBRATE"])

    def test_play_sdk_policy(self):
        for field, value in [("targetSdkVersion", "35"), ("targetSdkVersion", "0"),
                             ("minSdkVersion", "27")]:
            with self.subTest(field=field, value=value):
                root = copy.deepcopy(self.root)
                root.find("uses-sdk").set(ANDROID + field, value)
                with self.assertRaises(ValueError):
                    check_manifest(root)

    def test_debug_and_backup_changes(self):
        for name, value in [("debuggable", "true"), ("testOnly", "true"), ("allowBackup", "true"),
                            ("fullBackupContent", "@0x7f040001")]:
            with self.subTest(name=name):
                root = copy.deepcopy(self.root)
                root.find("application").set(ANDROID + name, value)
                with self.assertRaises(ValueError):
                    check_manifest(root)

    def test_additional_permission_requires_review(self):
        for tag in ["uses-permission", "uses-permission-sdk-23"]:
            with self.subTest(tag=tag):
                root = copy.deepcopy(self.root)
                node = copy.deepcopy(root.find("uses-permission"))
                node.tag = tag
                node.set(ANDROID + "name", "android.permission.INTERNET")
                root.append(node)
                with self.assertRaises(ValueError):
                    check_manifest(root)

    def test_exported_service_and_implicit_provider_rejected(self):
        for tag, exported in [("service", "true"), ("provider", None), ("receiver", None)]:
            with self.subTest(tag=tag):
                root = copy.deepcopy(self.root)
                node = copy.deepcopy(root.find("application/activity"))
                node.tag = tag
                if exported is None:
                    del node.attrib[ANDROID + "exported"]
                root.find("application").append(node)
                with self.assertRaises(ValueError):
                    check_manifest(root)

    def test_missing_backup_flag_and_wrong_package_rejected(self):
        del self.root.find("application").attrib[ANDROID + "allowBackup"]
        with self.assertRaises(ValueError):
            check_manifest(self.root)
        self.setUp()
        self.root.set("package", "com.example.other")
        with self.assertRaises(ValueError):
            check_manifest(self.root)


class PlayUpgrade(unittest.TestCase):
    def test_baseline_identity_and_increasing_code(self):
        before = {"serial": "test-device", "package": "com.shakelab.app",
                  "appSigningSha256": "a" * 64, "firstInstallTime": "2026-12-31 12:00:00",
                  "installer": "com.android.vending", "versionCode": 7}
        after = dict(before, versionCode=8)
        play.compare(before, after)
        for field, value in [("serial", "other-device"), ("package", "com.shakelab.app.debug"),
                             ("appSigningSha256", "b" * 64), ("firstInstallTime", "later"),
                             ("installer", "com.android.shell"), ("versionCode", 7), ("versionCode", 6)]:
            with self.subTest(field=field, value=value):
                with self.assertRaises(ValueError):
                    play.compare(before, dict(after, **{field: value}))


class CandidateGate(unittest.TestCase):
    def setUp(self):
        self.smoke = {"status": "passed", "passed": [str(n) for n in range(45)], "commit": "a" * 40,
                      "trackedClean": True, "package": "com.shakelab.app.debug", "version": "1.4.0",
                      "versionCode": 6, "suiteSha256": "b" * 64, "apkSha256": "c" * 64,
                      "startedAt": datetime.now(timezone.utc).isoformat()}

    def check(self, smoke):
        candidate.check_smoke(smoke, "a" * 40, "1.4.0", 6, "b" * 64)

    def test_version_gate(self):
        candidate.check_version("v1.4.0", "1.4.0", 6, 5)
        for tag, code, previous in [("v1.3.0", 6, 5), ("v1.4.0", 6, 6), ("v1.4.0", 5, 6), ("v1.4.0", 6, -1)]:
            with self.subTest(tag=tag, code=code, previous=previous), self.assertRaises(ValueError):
                candidate.check_version(tag, "1.4.0", code, previous)

    def test_fresh_smoke_accepted(self):
        self.check(self.smoke)

    def test_failed_stale_wrong_commit_and_incomplete_smoke_rejected(self):
        changes = {"status": "failed", "commit": "d" * 40, "trackedClean": False,
                   "versionCode": 7, "suiteSha256": "e" * 64, "passed": ["duplicate"] * 45,
                   "startedAt": (datetime.now(timezone.utc) - timedelta(days=8)).isoformat()}
        for key, value in changes.items():
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.check(dict(self.smoke, **{key: value}))

    def test_candidate_tampering_blocks_signing(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            names = ["release-unsigned.apk", "release-unsigned.aab", "manifest.json", "smoke-results.json", "build.log", "unit-results/result.xml"]
            for name in names:
                path = directory / name
                path.parent.mkdir(exist_ok=True)
                path.write_bytes(b"verified bytes")
            record = {"status": "verified-unsigned", "commit": "a" * 40,
                      "files": {name: hashlib.sha256((directory / name).read_bytes()).hexdigest() for name in names}}
            signing.validate_record(directory, record, "a" * 40)
            for name in names:
                with self.subTest(name=name):
                    (directory / name).write_bytes(b"changed")
                    with self.assertRaises(ValueError):
                        signing.validate_record(directory, record, "a" * 40)
                    (directory / name).write_bytes(b"verified bytes")
            with self.assertRaises(ValueError):
                signing.validate_record(directory, dict(record, status="failed"), "a" * 40)
            with self.assertRaises(ValueError):
                signing.validate_record(directory, record, "d" * 40)

    def test_payload_detects_changed_bundle_content(self):
        import zipfile
        with tempfile.TemporaryDirectory() as temporary:
            paths = [Path(temporary) / name for name in ["unsigned.aab", "signed.aab", "changed.aab"]]
            for i, path in enumerate(paths):
                with zipfile.ZipFile(path, "w") as archive:
                    archive.writestr("base/manifest/AndroidManifest.xml", b"changed" if i == 2 else b"verified")
                    if i:
                        archive.writestr("META-INF/UPLOAD.RSA", b"signature")
            self.assertEqual(signing.payload(paths[0]), signing.payload(paths[1]))
            self.assertNotEqual(signing.payload(paths[0]), signing.payload(paths[2]))


if __name__ == "__main__":
    unittest.main()
