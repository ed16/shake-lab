"""Exercise promotion gates without publishing or dispatching real GitHub workflows."""
from importlib import import_module
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
pipeline = import_module('family-release')
COMMIT = 'a' * 40


class FamilyRelease(unittest.TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        self.release = pipeline.Release(Path(workspace.name))
        self.state = {'commit': COMMIT, 'tag': 'v1.4.6', 'baseline': 'v1.4.5', 'code': 12}
        pipeline.write(self.release.state_file, self.state)

    def test_resume_keeps_started_ci_when_second_dispatch_fails(self):
        main = f'https://github.com/{pipeline.REPO}/actions/runs/10'
        smoke = f'https://github.com/{pipeline.REPO}/actions/runs/20'
        with patch.object(pipeline, 'gh', side_effect=[main, subprocess.CalledProcessError(1, 'gh'), smoke]) as gh:
            with self.assertRaises(subprocess.CalledProcessError):
                self.release.trigger_ci(COMMIT)
            self.release.trigger_ci(COMMIT)
        self.assertEqual([call.args[2] for call in gh.call_args_list], ['android.yml', 'emulator.yml', 'emulator.yml'])
        saved = pipeline.read(self.release.state_file)
        self.assertEqual((saved['mainRun'], saved['smokeRun']), ('10', '20'))
        self.assertEqual([step['status'] for step in pipeline.read(self.release.timeline)['steps']],
                         ['passed', 'failed', 'passed'])

    def test_ordinary_push_ci_cannot_qualify_for_release(self):
        self.release.evidence.mkdir()
        state = dict(self.state, mainRun='10', smokeRun='20')
        run = dict(headSha=COMMIT, headBranch='main', workflowName=pipeline.APK_CI, event='push',
                   status='completed', conclusion='success', url=f'https://github.com/{pipeline.REPO}/actions/runs/10')
        with patch.object(pipeline, 'gh', return_value=json.dumps(run)):
            with self.assertRaisesRegex(ValueError, 'exact reviewed commit'):
                self.release.check_ci(state, {}, wait=False)

    def test_publish_stops_before_upload_if_ci_does_not_pass_for_commit(self):
        with patch.object(self.release, 'check_head'), patch.object(self.release, 'baseline', return_value=(None, 11)), \
             patch.object(self.release, 'verified_candidate', return_value=({}, 'a' * 64)), \
             patch.object(self.release, 'check_ci', side_effect=ValueError('bad CI')), patch.object(pipeline, 'gh') as gh:
            with self.assertRaisesRegex(ValueError, 'bad CI'):
                self.release.publish(Path('notes.md'))
        gh.assert_not_called()

    def test_cannot_stage_a_different_signed_apk_than_the_upgrade_checked(self):
        pipeline.write(self.release.directory / 'upgrade.json', {
            'status': 'passed', 'installedApkSha256': 'a' * 64, 'appStorageMarkerPreserved': True,
            'before': {'code': 11}, 'after': {'code': 12},
        })
        with self.assertRaisesRegex(ValueError, 'Upgrade evidence does not match'):
            self.release.stage(self.state, {}, 'b' * 64, 11, {}, {})
        self.assertFalse((self.release.public / 'release.json').exists())


if __name__ == '__main__':
    unittest.main()
