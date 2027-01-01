#!/usr/bin/env python3
"""Prepare, stage and publish the reviewed Shake Lab family APK from a maintainer checkout."""
import argparse
from contextlib import contextmanager
from datetime import datetime, timezone
import fcntl
import hashlib
from importlib import import_module
import json
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import time

from apk import ROOT, TOOLS, inspect, verify_release
from family_upgrade import rehearse

family = import_module('family-apk')
gate = import_module('release-candidate')
REPO = 'ed16/shake-lab'
BRANCH = f'repos/{REPO}/git/ref/heads/main'
APK_CI = 'Android APK'
SMOKE_CI = 'Android emulator smoke'
RUN_FIELDS = 'status,conclusion,headSha,headBranch,createdAt,startedAt,updatedAt,url,workflowName,event,attempt,jobs'


def now():
    return datetime.now(timezone.utc).isoformat()


def read(path):
    return json.loads(path.read_text())


def write(path, data):
    temp = path.with_suffix('.tmp')
    temp.write_text(json.dumps(data, indent=2) + '\n')
    temp.replace(path)


def capture(*args, timeout=30):
    return subprocess.check_output(args, cwd=ROOT, text=True, timeout=timeout).strip()


def gh(*args, timeout=30):
    return capture('gh', *args, '--repo', REPO, timeout=timeout)


def api(path, *args):
    return capture('gh', 'api', path, *args)


def require(condition, message):
    if not condition:
        raise ValueError(message)


class Release:
    def __init__(self, directory):
        self.directory = directory
        self.candidate = directory / 'candidate'
        self.signed = self.candidate / 'family-signed.apk'
        self.evidence = directory / 'evidence'
        self.public = directory / 'public'
        self.state_file = directory / 'state.json'
        self.timeline = directory / 'timing.json'

    @contextmanager
    def timed(self, name):
        print(name, flush=True)
        started = now()
        tick = time.monotonic()
        status = 'failed'
        try:
            yield
            status = 'passed'
        finally:
            step = dict(name=name, status=status, startedAt=started, endedAt=now(),
                        seconds=round(time.monotonic() - tick, 2))
            record = read(self.timeline) if self.timeline.exists() else {'startedAt': started, 'steps': []}
            record['steps'].append(step)
            write(self.timeline, record)

    def check_head(self, commit):
        require(re.fullmatch(r'[0-9a-f]{40}', commit) and gate.git('rev-parse', 'HEAD') == commit
                and not gate.git('status', '--porcelain', '--untracked-files=normal'),
                'Use a clean checkout of the exact reviewed commit and store results outside tracked files')
        require(api(BRANCH, '--jq', '.object.sha') == commit, 'The reviewed commit must be the current GitHub main')

    def latest_tag(self):
        return gh('release', 'list', '--limit', '30', '--json', 'tagName,isDraft',
                  '--jq', 'map(select(.isDraft == false)) | .[0].tagName // ""')

    def start(self, commit):
        self.check_head(commit)
        config = (ROOT / 'app/build.gradle').read_text()
        version = re.search(r"versionName\s+'(\d+\.\d+\.\d+)'", config)
        code = re.search(r'versionCode\s+(\d+)', config)
        require(version and code, 'Could not determine the family release version and code')
        tag = 'v' + version[1]
        baseline = self.latest_tag()
        require(re.fullmatch(r'v\d+\.\d+\.\d+', baseline) and tag != baseline,
                'Bump the version and start from the latest published family release')
        write(self.state_file, dict(commit=commit, tag=tag, code=int(code[1]), baseline=baseline))

    def trigger_ci(self, commit):
        state = read(self.state_file)
        for key, workflow in (('mainRun', 'android.yml'), ('smokeRun', 'emulator.yml')):
            if key in state:
                continue
            with self.timed(f'dispatch_{workflow}'):
                after = time.time() - 1
                output = gh('workflow', 'run', workflow, '--ref', 'main', '--raw-field', f'reviewed_commit={commit}')
                url = re.search(rf'https://github\.com/{REPO}/actions/runs/(\d+)', output)
                # Older gh versions may leave stdout empty.
                state[key] = url[1] if url else self.find_run(workflow, commit, after)
                write(self.state_file, state)

    @staticmethod
    def find_run(workflow, commit, after):
        for attempt in range(10):
            runs = json.loads(gh('run', 'list', '--workflow', workflow, '--branch', 'main', '--commit', commit,
                                 '--event', 'workflow_dispatch', '--limit', '5', '--json', 'databaseId,createdAt'))
            for run in runs:
                if datetime.fromisoformat(run['createdAt'].replace('Z', '+00:00')).timestamp() >= after:
                    return str(run['databaseId'])
            if attempt < 9:
                time.sleep(2)
        raise ValueError(f'No {workflow} run found for {commit}')

    def baseline(self, state):
        tag = state['baseline']
        filename = f'shake-lab-{tag[1:]}-family.apk'
        directory = self.directory / 'baseline'
        directory.mkdir(exist_ok=True)
        apk = directory / filename
        if not apk.is_file():
            with self.timed('download_baseline'):
                temporary = apk.with_suffix('.download')
                gh('release', 'download', tag, '--pattern', filename, '--output', temporary, '--clobber', timeout=60)
                verify_release(temporary, family.REGISTERED_CERT_SHA256, 0)
                temporary.replace(apk)
        verify_release(apk, family.REGISTERED_CERT_SHA256, 0)
        installed = inspect(apk)
        require('v' + installed.version == tag and installed.code < state['code'],
                'The candidate must increment the published family version code')
        return apk, installed.code

    def verified_candidate(self, state, previous):
        path = self.candidate / 'candidate.json'
        record = read(path)
        manifest = family.validate_candidate(self.candidate, record)
        commit = state['commit']
        require(record['commit'] == commit and record['trackedClean'] is True
                and manifest['versionCode'] == state['code'] and 'v' + manifest['version'] == state['tag'],
                'The APK candidate must come from the clean reviewed commit')
        paths = gate.git('ls-tree', '-r', '--name-only', commit).splitlines()
        require(set(paths) == set(record['sourceSha256']), 'Candidate source file list differs from the reviewed commit')
        for name in paths:
            contents = subprocess.check_output(['git', 'show', f'{commit}:{name}'], cwd=ROOT, timeout=15)
            require(hashlib.sha256(contents).hexdigest() == record['sourceSha256'][name], f'Candidate source changed: {name}')
        receipt = read(self.candidate / 'signed.json')
        sha = family.digest(self.signed)
        require(receipt['status'] == 'signed-for-device-test' and receipt['sha256'] == sha
                and receipt['candidateRecordSha256'] == family.digest(path)
                and receipt['appSigningSha256'] == family.REGISTERED_CERT_SHA256
                and all(receipt[key] == manifest[key] for key in ('package', 'version', 'versionCode')),
                'The signed APK and signing receipt do not match the candidate')
        verify_release(self.signed, family.REGISTERED_CERT_SHA256, previous)
        subprocess.run([TOOLS / 'zipalign', '-c', '-P', '16', '4', self.signed], check=True, timeout=30)
        require(family.payload(self.signed) == family.payload(self.candidate / 'family-unsigned.apk'),
                'The signed APK payload differs from the verified unsigned APK')
        return manifest, sha

    def check_ci(self, state, manifest, *, wait):
        names = ((APK_CI, state['mainRun'], 'main'), (SMOKE_CI, state['smokeRun'], 'smoke'))
        runs = {}
        for workflow, run_id, key in names:
            run_path = self.evidence / f'{key}.json'
            if wait:
                gh('run', 'watch', run_id, '--exit-status', '--interval', '15', timeout=1800)
            run = json.loads(gh('run', 'view', run_id, '--json', RUN_FIELDS))
            require(run['headSha'] == state['commit'] and run['headBranch'] == 'main'
                    and run['workflowName'] == workflow and run['event'] == 'workflow_dispatch'
                    and run['status'] == 'completed'
                    and run['conclusion'] == 'success' and run['url'] == f'https://github.com/{REPO}/actions/runs/{run_id}',
                    f'{workflow} must pass for the exact reviewed commit')
            runs[key] = run
            write(run_path, run)
        artifact = self.evidence / f"emulator-{state['smokeRun']}-{runs['smoke']['attempt']}"
        if wait and not artifact.exists():
            with self.timed('download_android_17_evidence'):
                scratch = artifact.with_suffix('.download')
                scratch.mkdir(exist_ok=True)
                gh('run', 'download', state['smokeRun'], '--name', 'emulator-smoke-evidence-api-37',
                   '--dir', scratch, timeout=90)
                scratch.replace(artifact)
        emulator = artifact / 'artifacts/emulator-smoke'
        smoke = read(emulator / 'ui/smoke-results.json')
        runner = read(emulator / 'runner-results.json')
        require(runner['status'] == 'passed' and runner['api'] == 37, 'Android 17 emulator runner did not pass')
        suite = hashlib.sha256(subprocess.check_output(['git', 'show',
                              f"{state['commit']}:scripts/smoke-emulator.py"], cwd=ROOT, timeout=15)).hexdigest()
        gate.check_smoke(smoke, state['commit'], manifest['version'], manifest['versionCode'], suite)
        return runs, smoke

    def prepare(self, sign, offline, clone_avd):
        state = read(self.state_file)
        self.check_head(state['commit'])
        baseline, previous = self.baseline(state)
        self.trigger_ci(state['commit'])
        state = read(self.state_file)
        if not (self.candidate / 'candidate.json').is_file():
            with self.timed('prepare_unsigned_apk'):
                attempt = self.directory / f'candidate-attempt-{time.time_ns()}'
                family.prepare(attempt, offline)
                attempt.replace(self.candidate)
        candidate = read(self.candidate / 'candidate.json')
        require(candidate['status'] == 'local-verified-unsigned' and candidate['versionCode'] == state['code']
                and 'v' + candidate['version'] == state['tag'] and candidate['commit'] == state['commit']
                and candidate['trackedClean'] is True, 'APK preparation failed or used different sources')
        if not (self.candidate / 'signed.json').is_file():
            command = ['bash', 'scripts/sign-family-apk.sh', str(self.candidate), '--previous-code', str(previous)]
            if not sign:
                if 'signRequestedAt' not in state:
                    state['signRequestedAt'] = now()
                    write(self.state_file, state)
                print(f'Sign in the maintainer terminal, then use resume:\n{shlex.join(command)}', flush=True)
                return
            if 'signRequestedAt' not in state:
                state['signRequestedAt'] = now()
                write(self.state_file, state)
            with self.timed('local_signing'):
                subprocess.run(command, cwd=ROOT, check=True, timeout=360)
        with self.timed('verify_signed_apk'):
            manifest, sha = self.verified_candidate(state, previous)
        upgrade_path = self.directory / 'upgrade.json'
        if not upgrade_path.is_file():
            with self.timed('no_clear_upgrade'):
                log = self.directory / f'upgrade-{time.time_ns()}.log'
                upgrade = rehearse(baseline, self.signed, family.REGISTERED_CERT_SHA256, previous, state['code'],
                                   family.digest, log, clone_avd)
                write(upgrade_path, upgrade)
        self.evidence.mkdir(exist_ok=True)
        with self.timed('wait_for_ci_and_validate_evidence'):
            runs, smoke = self.check_ci(state, manifest, wait=True)
        self.stage(state, manifest, sha, previous, runs, smoke)
        record = read(self.timeline)
        signed_at = read(self.candidate / 'signed.json')['createdAt']
        sign_start = state.get('signRequestedAt')
        record['signature'] = {'requestedAt': sign_start, 'signedAt': signed_at,
                               'elapsedSeconds': elapsed(sign_start, signed_at) if sign_start else None}
        record['ci'] = {name: {**{k: run[k] for k in ('url', 'createdAt', 'startedAt', 'updatedAt')},
                               'elapsedSeconds': elapsed(run['createdAt'], run['updatedAt'])}
                        for name, run in runs.items()}
        record['gameplay'] = dict(smoke['timing'], durationSeconds=smoke['durationSeconds'], checks=len(smoke['passed']))
        write(self.timeline, record)
        print(f'Staged {state["tag"]}. Use publish with reviewed release notes to upload and verify it.')

    def stage(self, state, manifest, sha, previous, runs, smoke):
        with self.timed('stage_public_assets'):
            self.public.mkdir(exist_ok=True)
            upgrade = read(self.directory / 'upgrade.json')
            require(upgrade['status'] == 'passed' and upgrade['installedApkSha256'] == sha
                    and upgrade['appStorageMarkerPreserved'] is True and upgrade['before']['code'] == previous
                    and upgrade['after']['code'] == state['code'], 'Upgrade evidence does not match the signed candidate')
            name = f'shake-lab-{manifest["version"]}-family.apk'
            shutil.copyfile(self.signed, self.public / name)
            require(family.digest(self.public / name) == sha, 'The signed APK changed while staging it')
            (self.public / 'SHA256SUMS').write_text(f'{sha}  {name}\n')
            metadata = {k: manifest[k] for k in ('package', 'version', 'versionCode', 'minSdk', 'targetSdk')}
            metadata.update(channel='family-pilot', apk=name, sha256=sha, appSigningSha256=family.REGISTERED_CERT_SHA256,
                            sourceCommit=state['commit'], verification={
                                'mainCi': runs['main']['url'], 'emulatorCi': runs['smoke']['url'],
                                'gameplayChecks': len(smoke['passed']), 'api': smoke['api'],
                                'noClearUpgrade': {'api': upgrade['api'], 'fromCode': previous,
                                                   'toCode': state['code'], 'appDataMarkerPreserved': True}})
            write(self.public / 'release.json', metadata)

    def publish(self, notes):
        state = read(self.state_file)
        self.check_head(state['commit'])
        _, previous = self.baseline(state)
        with self.timed('recheck_promotion_evidence'):
            manifest, sha = self.verified_candidate(state, previous)
            runs, smoke = self.check_ci(state, manifest, wait=False)
        self.stage(state, manifest, sha, previous, runs, smoke)
        tag = state['tag']
        apk = read(self.public / 'release.json')['apk']
        files = [self.public / name for name in (apk, 'SHA256SUMS', 'release.json')]
        latest = self.latest_tag()
        if latest == state['baseline']:
            with self.timed('publish_family_prerelease'):
                # Validate any existing tag before gh release create can pick it up.
                existing = capture('git', 'ls-remote', '--tags', f'https://github.com/{REPO}.git', f'refs/tags/{tag}')
                require(not existing or existing.split()[0] == state['commit'], 'The existing tag points to another commit')
                print(gh('release', 'create', tag, *files, '--target', state['commit'], '--prerelease',
                         '--title', f'Shake Lab {manifest["version"]}', '--notes-file', notes, timeout=120), flush=True)
        else:
            require(latest == tag, 'A different release was published after the baseline; recheck the release')
        with self.timed('verify_public_release'):
            details = json.loads(gh('release', 'view', tag,
                                    '--json', 'tagName,publishedAt,isDraft,isPrerelease,assets,url'))
            ref = json.loads(api(f'repos/{REPO}/git/ref/tags/{tag}'))
            assets = details['assets']
            require(details['tagName'] == tag and details['publishedAt'] and details['isPrerelease'] and not details['isDraft']
                    and ref['object']['type'] == 'commit' and ref['object']['sha'] == state['commit']
                    and {asset['name'] for asset in assets} == {path.name for path in files}
                    and all(asset['state'] == 'uploaded' for asset in assets), 'Published release metadata differs')
            downloads = self.directory / 'anonymous-download'
            downloads.mkdir(exist_ok=True)
            for path in files:
                url = f'https://github.com/{REPO}/releases/download/{tag}/{path.name}'
                downloaded = downloads / path.name
                subprocess.run(['curl', '--disable', '-fsSL', '--retry', '2', '--max-time', '30',
                                url, '-o', downloaded], check=True, timeout=100)
                require(family.digest(downloaded) == family.digest(path), f'Public download differs: {path.name}')
        record = read(self.timeline)
        verified = now()
        record['publication'] = {'url': details['url'], 'publishedAt': details['publishedAt'], 'verifiedAt': verified,
                                 'secondsToPublish': elapsed(record['startedAt'], details['publishedAt']),
                                 'secondsToVerifiedDownload': elapsed(record['startedAt'], verified)}
        write(self.timeline, record)
        print(details['url'], flush=True)


def elapsed(started, ended):
    start, end = [datetime.fromisoformat(value.replace('Z', '+00:00')) for value in (started, ended)]
    return round((end - start).total_seconds(), 2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    start = commands.add_parser('start', help='Start release smoke and prepare the local candidate')
    start.add_argument('--reviewed-commit', required=True)
    resume = commands.add_parser('resume', help='Continue from the retained release directory')
    publish = commands.add_parser('publish', help='Approve publication of the staged prerelease and verify public downloads')
    publish.add_argument('--notes-file', type=Path, required=True)
    for subcommand in (start, resume, publish):
        subcommand.add_argument('--output', type=Path, required=True)
    for subcommand in (start, resume):
        subcommand.add_argument('--sign', action='store_true', help='Let the existing signing wrapper prompt in this terminal')
        subcommand.add_argument('--offline', action='store_true', help='Resolve local Gradle dependencies from its cache')
        subcommand.add_argument('--clone-avd', type=Path, help='Use a copy-on-write clone of this stopped API 35 AVD')
    args = parser.parse_args()
    directory = args.output.resolve()
    release = Release(directory)
    if args.command == 'start':
        directory.mkdir(parents=True, exist_ok=False)
    else:
        require(release.state_file.is_file(), 'Use the output directory from start')
    with (directory / '.lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if args.command == 'start':
            with release.timed('release_preflight'):
                release.start(args.reviewed_commit)
        if args.command == 'publish':
            require(args.notes_file.is_file() and args.notes_file.stat().st_size, 'Release notes must be a nonempty file')
            release.publish(args.notes_file.resolve())
        else:
            release.prepare(args.sign, args.offline, args.clone_avd.resolve() if args.clone_avd else None)


if __name__ == '__main__':
    try:
        main()
    except (ValueError, KeyError, OSError, RuntimeError, subprocess.SubprocessError) as error:
        raise SystemExit(f'Family release stopped: {error}')
