"""Verify that release reservations require the expected hosted checks."""
import json
import os
from pathlib import Path
import runpy
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlsplit


class ReleaseGateTest(unittest.TestCase):
    source = 'a' * 40

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.summary = Path(directory.name) / 'summary.md'
        env = patch.dict(os.environ, {
            'CI_DEFAULT_BRANCH': 'Final',
            'GITHUB_REF': 'refs/heads/Final',
            'GITHUB_REPOSITORY': 'example/Munassiq',
            'GITHUB_RUN_ATTEMPT': '1',
            'GITHUB_SERVER_URL': 'https://github.com',
            'GITHUB_SHA': self.source,
            'GITHUB_STEP_SUMMARY': str(self.summary),
            'VERSION_FLOOR': '1',
        })
        env.start()
        self.addCleanup(env.stop)
        self.script = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'release-registry.py'))
        self.runs = {
            'android.yml': [self.run_record(1, display_title='Android review')],
            'dependencies.yml': [self.run_record(2)],
            'release-inspection.yml': [self.run_record(3)],
        }
        commands = patch.dict(self.script['reserve'].__globals__, {'gh': self.fake_gh})
        commands.start()
        self.addCleanup(commands.stop)

    def fake_gh(self, command, flag, endpoint, output_option, output, capture):
        self.assertEqual((command, flag, output_option, output, capture),
                         ('api', '--paginate', '--jq', '.workflow_runs[]', True))
        url = urlsplit(endpoint)
        self.assertEqual(parse_qs(url.query), {
            'head_sha': [self.source], 'branch': ['Final'], 'event': ['workflow_dispatch'], 'per_page': ['100'],
        })
        workflow = url.path.split('/')[-2]
        return '\n'.join(json.dumps(run) for run in self.runs[workflow])

    def run_record(self, run_id, **overrides):
        return dict({'id': run_id, 'head_sha': self.source, 'head_branch': 'Final',
                     'event': 'workflow_dispatch', 'display_title': 'Verification',
                     'created_at': f'2026-12-01T00:00:{run_id:02}Z', 'status': 'completed',
                     'conclusion': 'success'}, **overrides)

    def test_all_checks_pass_for_exact_commit(self):
        self.script['require_release_checks']()
        summary = self.summary.read_text()
        self.assertIn(self.source, summary)
        for run_id in (1, 2, 3):
            self.assertIn(f'/actions/runs/{run_id}) reported **success**', summary)

    def test_preview_and_review_on_other_commit_cannot_reserve_version(self):
        self.runs['android.yml'] = [
            self.run_record(4, display_title='Android preview'),
            self.run_record(5, display_title='Android review', head_sha='b' * 40),
        ]
        with self.assertRaisesRegex(SystemExit, 'Successful checks required for this commit: Android review'):
            self.script['reserve']()

    def test_latest_check_must_finish_successfully(self):
        self.runs['dependencies.yml'].append(self.run_record(6, status='in_progress', conclusion=None))
        self.runs['release-inspection.yml'].append(self.run_record(7, conclusion='failure'))
        with self.assertRaisesRegex(SystemExit, 'Dependency scan, Release inspection'):
            self.script['require_release_checks']()
