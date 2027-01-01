#!/usr/bin/env python3
"""Create and dispose of an isolated emulator; never reuse an existing AVD."""
import argparse
from contextlib import ExitStack
import json
import os
from pathlib import Path
import platform
import subprocess
import sys
import tempfile
import time

from apk import ROOT, SDK, debug_apk

DEBUG_APK = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
TEST_APK = ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"


def stop(process):
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=10)


def run(args, arch):
    image = f"system-images;android-37.0;default;{arch}"
    serial = "emulator-5580"
    adb = SDK / "platform-tools/adb"
    device = [adb, "-s", serial]
    apk = DEBUG_APK if args.build else args.apk.resolve()
    test_apk = TEST_APK if args.build else args.instrumentation_apk
    result = {"status": "failed", "serial": serial, "api": args.api, "image": image,
              "immersiveTip": "acknowledged on disposable emulator before gameplay checks",
              "timing": {}}
    started = time.monotonic()
    timing = result["timing"]
    try:
        if not (SDK / f"system-images/android-37.0/default/{arch}/system.img").is_file():
            raise ValueError(f"Install emulator and {image} with sdkmanager first")
        if not args.build:
            debug_apk(apk)
        if serial in subprocess.check_output([adb, "devices"], text=True, timeout=15):
            raise ValueError(f"{serial} is already in use; it will not be touched")

        with ExitStack() as resources:
            build = None
            if args.build:
                tasks = [":app:assembleDebug"]
                if args.ui_dump == "instrumented":
                    tasks.append(":app:assembleDebugAndroidTest")
                build = subprocess.Popen([ROOT / "gradlew", *tasks, "--build-cache"], cwd=ROOT)
                resources.callback(stop, build)

            avd_started = time.monotonic()
            temporary = resources.enter_context(tempfile.TemporaryDirectory(prefix="shake-smoke-avd-"))
            env = dict(os.environ, ANDROID_AVD_HOME=temporary)
            subprocess.run([SDK / "cmdline-tools/latest/bin/avdmanager", "create", "avd",
                            "--name", "ShakeSmoke", "--package", image, "--device", "pixel_9",
                            "--path", str(Path(temporary) / "device")], input="no\n", text=True,
                           env=env, check=True, timeout=60)
            log = resources.enter_context((args.output / "emulator.log").open("w"))
            emulator = subprocess.Popen([SDK / "emulator/emulator", "-avd", "ShakeSmoke",
                                         "-port", "5580", "-no-window", "-no-audio", "-no-snapshot",
                                         "-gpu", "swiftshader_indirect", "-memory", "4096", "-no-boot-anim"],
                                        env=env, stdout=log, stderr=subprocess.STDOUT)
            resources.callback(stop, emulator)
            end = time.monotonic() + 240
            while True:
                if build is not None and build.poll() not in (0, None):
                    raise subprocess.CalledProcessError(build.returncode, build.args)
                if emulator.poll() is not None:
                    raise RuntimeError("Emulator exited; see emulator.log")
                boot = subprocess.run([*device, "shell", "getprop", "sys.boot_completed"],
                                      capture_output=True, text=True, timeout=10)
                if boot.returncode == 0 and boot.stdout.strip() == "1":
                    break
                if time.monotonic() >= end:
                    raise TimeoutError("Emulator did not boot in 240 seconds")
                time.sleep(2)
            timing["avdReadySeconds"] = round(time.monotonic() - avd_started, 2)
            actual_api = subprocess.check_output(
                [*device, "shell", "getprop", "ro.build.version.sdk"], text=True, timeout=15).strip()
            if actual_api != str(args.api):
                raise RuntimeError(f"Expected Android 17 / API {args.api}, got API {actual_api}")
            for command in [["input", "keyevent", "KEYCODE_WAKEUP"], ["wm", "dismiss-keyguard"],
                            ["settings", "put", "secure", "immersive_mode_confirmations", "confirmed"]]:
                subprocess.run([*device, "shell", *command], check=True, timeout=15)
            if build is not None:
                wait_started = time.monotonic()
                returncode = build.wait(timeout=180)
                timing["buildWaitSeconds"] = round(time.monotonic() - wait_started, 2)
                if returncode:
                    raise subprocess.CalledProcessError(returncode, build.args)
                debug_apk(apk)

            install_started = time.monotonic()
            subprocess.run([*device, "install", "-r", apk], check=True, timeout=90)
            if args.ui_dump == "instrumented":
                subprocess.run([*device, "install", "-t", "-r", test_apk], check=True, timeout=90)
            timing["installSeconds"] = round(time.monotonic() - install_started, 2)
            subprocess.run([sys.executable, ROOT / "scripts/smoke-emulator.py", serial,
                            "--apk", apk, "--clear-debug-data", "--ui-dump", args.ui_dump,
                            "--output", args.output / "ui"], check=True, timeout=660)
        result["status"] = "passed"
    except BaseException as error:
        result["error"] = str(error)
        raise
    finally:
        timing["durationSeconds"] = round(time.monotonic() - started, 2)
        (args.output / "runner-results.json").write_text(json.dumps(result, indent=2) + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--apk", type=Path)
    source.add_argument("--build", action="store_true", help="Build the debug APK while the emulator boots")
    parser.add_argument("--api", type=int, choices=[37], default=37)
    parser.add_argument("--output", type=Path, required=True, help="New evidence directory")
    parser.add_argument("--ui-dump", choices=("single", "legacy", "instrumented"), default="single")
    parser.add_argument("--instrumentation-apk", type=Path, help="Test APK for an existing debug APK")
    args = parser.parse_args()
    needs_test_apk = args.ui_dump == "instrumented" and not args.build
    if needs_test_apk != bool(args.instrumentation_apk):
        parser.error("--instrumentation-apk is required only with --apk and --ui-dump instrumented")
    if args.instrumentation_apk and not args.instrumentation_apk.is_file():
        parser.error("Instrumentation APK does not exist")

    if platform.system() == "Darwin" and platform.machine() == "arm64":
        arch = "arm64-v8a"
    elif platform.machine() == "x86_64":
        arch = "x86_64"
    else:
        parser.error("Use macOS ARM64 or an x86_64 emulator host")
    args.output.mkdir(parents=True, exist_ok=False)
    run(args, arch)


if __name__ == "__main__":
    main()
