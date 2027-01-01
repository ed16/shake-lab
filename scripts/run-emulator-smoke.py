#!/usr/bin/env python3
"""Create and dispose of an isolated emulator; never reuse an existing AVD."""
import argparse
import json
import os
from pathlib import Path
import platform
import subprocess
import sys
import tempfile
import time
from apk import ROOT, SDK, debug_apk

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--apk", type=Path, required=True)
parser.add_argument("--api", type=int, choices=[37], default=37)
parser.add_argument("--output", type=Path, required=True, help="New evidence directory")
parser.add_argument("--ui-dump", choices=("single", "legacy"), default="single")
args = parser.parse_args()
debug_apk(args.apk)
args.output.mkdir(parents=True, exist_ok=False)
if platform.system() == "Darwin" and platform.machine() == "arm64":
    arch = "arm64-v8a"
elif platform.machine() == "x86_64":
    arch = "x86_64"
else:
    parser.error("Use macOS ARM64 or an x86_64 emulator host")
image = f"system-images;android-37.0;default;{arch}"
if not (SDK / f"system-images/android-37.0/default/{arch}/system.img").is_file():
    parser.error(f"Install emulator and {image} with sdkmanager first")
adb = SDK / "platform-tools/adb"
serial = "emulator-5580"
if serial in subprocess.check_output([adb, "devices"], text=True, timeout=15):
    parser.error(f"{serial} is already in use; it will not be touched")
with tempfile.TemporaryDirectory(prefix="shake-smoke-avd-") as temporary:
    env = dict(os.environ, ANDROID_AVD_HOME=temporary)
    subprocess.run([SDK / "cmdline-tools/latest/bin/avdmanager", "create", "avd",
                    "--name", "ShakeSmoke", "--package", image, "--device", "pixel_9",
                    "--path", str(Path(temporary) / "device")], input="no\n", text=True,
                   env=env, check=True, timeout=60)
    result = {"status": "failed", "serial": serial, "api": args.api, "image": image,
              "immersiveTip": "acknowledged on disposable emulator before gameplay checks"}
    with (args.output / "emulator.log").open("w") as log:
        emulator = subprocess.Popen([SDK / "emulator/emulator", "-avd", "ShakeSmoke",
                                     "-port", "5580", "-no-window", "-no-audio", "-no-snapshot",
                                     "-gpu", "swiftshader_indirect", "-memory", "4096", "-no-boot-anim"],
                                    env=env, stdout=log, stderr=subprocess.STDOUT)
        try:
            end = time.monotonic() + 240
            while True:
                if emulator.poll() is not None:
                    raise RuntimeError("Emulator exited; see emulator.log")
                boot = subprocess.run([adb, "-s", serial, "shell", "getprop", "sys.boot_completed"],
                                      capture_output=True, text=True, timeout=10)
                if boot.returncode == 0 and boot.stdout.strip() == "1":
                    break
                if time.monotonic() >= end:
                    raise TimeoutError("Emulator did not boot in 240 seconds")
                time.sleep(2)
            actual_api = subprocess.check_output(
                [adb, "-s", serial, "shell", "getprop", "ro.build.version.sdk"],
                text=True, timeout=15).strip()
            if actual_api != "37":
                raise RuntimeError(f"Expected Android 17 / API 37, got API {actual_api}")
            # Match the CTS fixture: the OS's first-use tip is not a game control.
            for command in [["input", "keyevent", "KEYCODE_WAKEUP"], ["wm", "dismiss-keyguard"],
                            ["settings", "put", "secure", "immersive_mode_confirmations", "confirmed"]]:
                subprocess.run([adb, "-s", serial, "shell", *command], check=True, timeout=15)
            subprocess.run(["bash", ROOT / "scripts/install.sh", "--apk", args.apk.resolve(),
                            "-s", serial], check=True, timeout=90)
            subprocess.run([sys.executable, ROOT / "scripts/smoke-emulator.py", serial,
                            "--apk", args.apk.resolve(), "--clear-debug-data", "--ui-dump", args.ui_dump, "--output",
                            args.output / "ui"], check=True, timeout=660)
            result["status"] = "passed"
        except BaseException as error:
            result["error"] = str(error)
            raise
        finally:
            (args.output / "runner-results.json").write_text(json.dumps(result, indent=2) + "\n")
            emulator.terminate()
            try:
                emulator.wait(timeout=15)
            except subprocess.TimeoutExpired:
                emulator.kill()
                emulator.wait(timeout=10)
