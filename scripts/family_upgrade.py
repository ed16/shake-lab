"""Verify replacement of the previous family APK on a disposable rooted emulator."""
from contextlib import contextmanager
import os
from pathlib import Path
import platform
import re
import subprocess
import tempfile
import time
import uuid

from apk import RELEASE_ID, SDK, verify_release

ADB = SDK / 'platform-tools/adb'
SERIAL = 'emulator-5582'


def adb(*args, timeout=30):
    return subprocess.check_output([ADB, '-s', SERIAL, *args], text=True, timeout=timeout).strip()


@contextmanager
def disposable_emulator(log_path, clone_avd=None):
    devices = subprocess.check_output([ADB, 'devices'], text=True, timeout=15)
    if any(line.split()[:1] == [SERIAL] for line in devices.splitlines()):
        raise ValueError(f'{SERIAL} is already in use')
    with tempfile.TemporaryDirectory(prefix='shake-family-upgrade-') as name, log_path.open('xb') as log:
        temporary = Path(name)
        env = dict(os.environ, ANDROID_AVD_HOME=name)
        path = temporary / 'device.avd'
        avd_name = f'FamilyUpgrade_{uuid.uuid4().hex}'
        if clone_avd:
            if not (clone_avd / 'config.ini').is_file():
                raise ValueError('Pass the directory of a stopped API 35 AVD with --clone-avd')
            flags = ['-cR'] if platform.system() == 'Darwin' else ['--reflink=always', '-R']
            subprocess.run(['cp', *flags, clone_avd, path], check=True, timeout=60)
            if any(item.is_symlink() for item in path.rglob('*')):
                raise ValueError('The copied AVD must contain only local files')
            lock = path / 'multiinstance.lock'
            if lock.is_file():
                lock.unlink()
            if any(path.glob('*.lock')):
                raise ValueError('The copied AVD has active locks; pass a stopped AVD')
            (temporary / f'{avd_name}.ini').write_text(f'avd.ini.encoding=UTF-8\npath={path}\ntarget=android-35\n')
        else:
            arch = {'arm64': 'arm64-v8a', 'aarch64': 'arm64-v8a', 'x86_64': 'x86_64'}[platform.machine()]
            subprocess.run([SDK / 'cmdline-tools/latest/bin/avdmanager', 'create', 'avd',
                            '--name', avd_name, '--package', f'system-images;android-35;default;{arch}',
                            '--path', path], input='no\n', text=True, env=env, check=True, timeout=60)
        emulator = subprocess.Popen([SDK / 'emulator/emulator', '-avd', avd_name,
                                     '-port', SERIAL.split('-')[1], '-no-window', '-no-audio', '-no-snapshot',
                                     '-no-boot-anim', '-gpu', 'swiftshader_indirect'],
                                    env=env, stdout=log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 240
            while True:
                if emulator.poll() is not None:
                    raise RuntimeError(f'Emulator exited; see {log_path}')
                boot = subprocess.run([ADB, '-s', SERIAL, 'shell', 'getprop', 'sys.boot_completed'],
                                      capture_output=True, text=True, timeout=10)
                if boot.returncode == 0 and boot.stdout.strip() == '1':
                    break
                if time.monotonic() >= deadline:
                    raise TimeoutError(f'Emulator did not boot; see {log_path}')
                time.sleep(2)
            if adb('shell', 'getprop', 'ro.kernel.qemu') != '1' or adb('shell', 'getprop', 'ro.build.version.sdk') != '35':
                raise ValueError('Expected the disposable API 35 emulator')
            if adb('emu', 'avd', 'name').splitlines() != [avd_name, 'OK']:
                raise ValueError('The emulator serial does not belong to this rehearsal')
            yield temporary
        finally:
            if emulator.poll() is None:
                emulator.terminate()
                try:
                    emulator.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    emulator.kill()
                    emulator.wait(timeout=10)


def installed_identity():
    details = adb('shell', 'dumpsys', 'package', RELEASE_ID)
    uid = adb('shell', 'pm', 'list', 'packages', '-U', RELEASE_ID)
    code_match = re.search(r'\bversionCode=(\d+)', details)
    time_match = re.search(r'\bfirstInstallTime=(.+)', details)
    uid_match = re.search(rf'^package:{re.escape(RELEASE_ID)} uid:(\d+)$', uid, re.M)
    if not (code_match and time_match and uid_match):
        raise ValueError('Could not read the installed family APK identity')
    return {'code': int(code_match[1]), 'firstInstallTime': time_match[1].strip(), 'uid': uid_match[1]}


def rehearse(baseline, update, certificate, previous_code, new_code, digest, log_path, clone_avd):
    verify_release(baseline, certificate, 0)
    verify_release(update, certificate, previous_code)
    with disposable_emulator(log_path, clone_avd) as temporary:
        adb('root')
        adb('wait-for-device')
        if 'uid=0' not in adb('shell', 'id'):
            raise ValueError('The upgrade check requires a rootable default emulator image')
        adb('install', baseline, timeout=90)
        before = installed_identity()
        if before['code'] != previous_code:
            raise ValueError('The installed baseline code differs from the published baseline')
        data = f'/data/user/0/{RELEASE_ID}/files'
        marker = f'{data}/release-upgrade-{uuid.uuid4().hex}'
        content = 'preserved-through-family-upgrade'
        local = temporary / 'marker.txt'
        local.write_text(content + '\n')
        adb('shell', 'mkdir', '-p', data)
        adb('push', local, marker)
        adb('shell', 'chown', f"{before['uid']}:{before['uid']}", data, marker)
        adb('install', '-r', update, timeout=90)
        after = installed_identity()
        if after != dict(before, code=new_code) or adb('shell', 'cat', marker) != content:
            raise ValueError('The upgrade did not retain the app identity and data marker')
        component = f'{RELEASE_ID}/com.shakelab.app.MainActivity'
        if 'Status: ok' not in adb('shell', 'am', 'start', '-W', '-n', component):
            raise ValueError('The updated app did not launch')
        if not adb('shell', 'pidof', RELEASE_ID):
            raise ValueError('The updated app process is not running')
        remote = adb('shell', 'pm', 'path', RELEASE_ID)
        if not remote.startswith('package:') or '\n' in remote:
            raise ValueError('Expected one installed family APK')
        installed = temporary / 'installed.apk'
        adb('pull', remote.removeprefix('package:'), installed)
        if digest(installed) != digest(update):
            raise ValueError('The installed APK differs from the signed candidate')
    return {'status': 'passed', 'api': 35, 'before': before, 'after': after,
            'appStorageMarkerPreserved': True, 'installedApkSha256': digest(update)}
