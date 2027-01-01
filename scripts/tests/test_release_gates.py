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
import xml.etree.ElementTree as ET
from unittest.mock import patch

SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
from apk import ANDROID, PLAY_ID, RELEASE_ID, check_manifest, xmltree
from smoke_evidence import REQUIRED_SCENARIOS


def load(name):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / (name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


candidate = load("release-candidate")
signing = load("sign-candidate")
play = load("verify-play-install")
family = load("family-apk")


class ManifestGate(unittest.TestCase):
    def setUp(self):
        self.root = xmltree((SCRIPTS / "tests/fixtures/release-manifest.txt").read_text())

    def test_packaged_manifest(self):
        self.assertEqual(check_manifest(self.root), ["android.permission.VIBRATE"])

    def test_release_identity_is_separate_from_launcher(self):
        self.assertEqual(self.root.get("package"), RELEASE_ID)
        self.root.set("package", PLAY_ID)
        with self.assertRaises(ValueError):
            check_manifest(self.root)
        check_manifest(self.root, expected_package=PLAY_ID)
        self.root.set("package", RELEASE_ID)
        self.root.find("application/activity").set(ANDROID + "name", RELEASE_ID + ".MainActivity")
        with self.assertRaises(ValueError):
            check_manifest(self.root)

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

    def test_family_updater_overlay_requires_complete_private_components(self):
        manifest_path = SCRIPTS.parent / "app/src/release/AndroidManifest.xml"
        overlay = ET.parse(manifest_path).getroot()
        for node in overlay.iter():
            node.attrib = {key.replace("{http://schemas.android.com/apk/res/android}", ANDROID): value
                           for key, value in node.attrib.items()}
        for permission in overlay.findall("uses-permission"):
            self.root.append(copy.deepcopy(permission))
        for component in overlay.find("application"):
            node = copy.deepcopy(component)
            node.set(ANDROID + "name", "com.shakelab.app" + node.get(ANDROID + "name"))
            self.root.find("application").append(node)

        self.assertIn("android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
                      check_manifest(self.root))
        play_root = copy.deepcopy(self.root)
        play_root.set("package", PLAY_ID)
        with self.assertRaises(ValueError):
            check_manifest(play_root, expected_package=PLAY_ID)

        service = self.root.find("application/service")
        service.set(ANDROID + "exported", "true")
        with self.assertRaises(ValueError):
            check_manifest(self.root)
        service.set(ANDROID + "exported", "false")
        del service.attrib[ANDROID + "permission"]
        with self.assertRaises(ValueError):
            check_manifest(self.root)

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


class FamilyCandidate(unittest.TestCase):
    def test_candidate_tampering_and_missing_evidence(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            manifest = {"package": RELEASE_ID, "version": "1.4.1", "versionCode": 7}
            (directory / "family-unsigned.apk").write_bytes(b"unsigned")
            (directory / "manifest.json").write_text(json.dumps(manifest))
            (directory / "build.log").write_text("passed")
            for variant in ["debug", "release"]:
                tests = directory / "tests" / variant
                tests.mkdir(parents=True)
                (tests / "TEST-model.xml").write_text('<testsuite tests="40" failures="0" errors="0" skipped="0"/>')
                (directory / f"lint-{variant}.xml").write_text('<issues/>')
            record = dict(manifest, status="local-verified-unsigned",
                          files={str(p.relative_to(directory)): family.digest(p)
                                 for p in directory.rglob("*") if p.is_file()})
            with patch.object(family, "release_manifest", return_value=manifest):
                family.validate_candidate(directory, record)
                for name in record["files"]:
                    with self.subTest(name=name):
                        original = (directory / name).read_bytes()
                        (directory / name).write_bytes(b"tampered")
                        with self.assertRaises(ValueError):
                            family.validate_candidate(directory, record)
                        (directory / name).write_bytes(original)
                for change in [{"status": "failed"}, {"package": PLAY_ID}, {"files": {}}]:
                    with self.assertRaises(ValueError):
                        family.validate_candidate(directory, dict(record, **change))

    def test_failed_or_skipped_tests_and_lint_block_signing(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            report = directory / "TEST-model.xml"
            lint = directory / "lint.xml"
            lint.write_text('<issues/>')
            for result in ['tests="0"', 'tests="40" failures="1"',
                           'tests="40" errors="1"', 'tests="40" skipped="1"']:
                report.write_text(f'<testsuite {result}/>')
                with self.assertRaises(ValueError):
                    family.check_reports(directory, lint)
            report.write_text('<testsuite tests="40"/>')
            lint.write_text('<issues><issue severity="Warning"/></issues>')
            with self.assertRaises(ValueError):
                family.check_reports(directory, lint)

    def test_registered_fingerprint_validation(self):
        self.assertEqual(family.fingerprint("AA:" * 31 + "AA"), "a" * 64)
        for value in ["", "debug", "g" * 64, "a" * 63]:
            with self.assertRaises(ValueError):
                family.fingerprint(value)


class CandidateGate(unittest.TestCase):
    def setUp(self):
        self.smoke = {"api": 37, "status": "passed", "passed": sorted(REQUIRED_SCENARIOS), "commit": "a" * 40,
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

    def test_wrong_or_missing_android_api_rejected(self):
        for api in [35, 36, 38, "37", None]:
            with self.subTest(api=api), self.assertRaises(ValueError):
                self.check(dict(self.smoke, api=api))
        without_api = dict(self.smoke)
        del without_api["api"]
        with self.assertRaises(ValueError):
            self.check(without_api)

    def test_failed_stale_wrong_commit_and_incomplete_smoke_rejected(self):
        changes = {"status": "failed", "commit": "d" * 40, "trackedClean": False,
                   "versionCode": 7, "suiteSha256": "e" * 64,
                   "startedAt": (datetime.now(timezone.utc) - timedelta(days=8)).isoformat()}
        for key, value in changes.items():
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.check(dict(self.smoke, **{key: value}))

    def test_missing_duplicate_and_substituted_scenarios_are_rejected(self):
        complete = self.smoke["passed"]
        for passed in [complete[:-1], [*complete, complete[0]], [*complete[:-1], "unexpected"]]:
            with self.subTest(passed=passed), self.assertRaises(ValueError):
                self.check(dict(self.smoke, passed=passed))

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
