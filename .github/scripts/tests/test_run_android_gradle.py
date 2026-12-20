"""Exercise the hosted Gradle runner without starting Gradle."""

import os
from pathlib import Path
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / 'run-android-gradle.sh'


class RunAndroidGradleTest(unittest.TestCase):
    def run_wrapper(self, first_output, retry_status=0):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'android').mkdir()
            (root / 'bin').mkdir()
            sleep = root / 'bin/sleep'
            sleep.write_text('#!/usr/bin/env bash\nexit 0\n')
            sleep.chmod(0o755)
            gradle = root / 'android/gradlew'
            gradle.write_text(
                '#!/usr/bin/env bash\n'
                'echo "$*" >> invocations\n'
                'if [[ "$*" == *--refresh-dependencies* ]]; then\n'
                '  echo "second attempt"\n'
                '  exit "$RETRY_STATUS"\n'
                'fi\n'
                'printf "%s\n" "$FIRST_OUTPUT"\n'
                'exit 1\n'
            )
            gradle.chmod(0o755)
            env = dict(os.environ, GITHUB_STEP_SUMMARY=str(root / 'summary'), GITHUB_SHA='fixture',
                       FIRST_OUTPUT=first_output, RETRY_STATUS=str(retry_status),
                       PATH=f'{root / "bin"}{os.pathsep}{os.environ["PATH"]}')
            result = subprocess.run(['bash', str(SCRIPT), 'testTelegramDemoDebugUnitTest'], cwd=root,
                                    env=env, text=True, capture_output=True, timeout=10)
            return result, (root / 'invocations').read_text().splitlines(), (root / 'summary').read_text()

    def test_retries_plugin_resolution_once(self):
        result, invocations, summary = self.run_wrapper('could not resolve plugin artifact')
        self.assertEqual(0, result.returncode)
        self.assertEqual(2, len(invocations))
        self.assertNotIn('--refresh-dependencies', invocations[0])
        self.assertIn('--refresh-dependencies', invocations[1])
        self.assertIn('exited with status 0', summary)

    def test_does_not_retry_errors_after_tasks_start(self):
        result, invocations, summary = self.run_wrapper('> Task :app:test FAILED\nReceived status code 503')
        self.assertEqual(1, result.returncode)
        self.assertEqual(1, len(invocations))
        self.assertIn('exited with status 1', summary)

    def test_reports_unsuccessful_retry(self):
        result, invocations, summary = self.run_wrapper('Received status code 429', retry_status=2)
        self.assertEqual(2, result.returncode)
        self.assertEqual(2, len(invocations))
        self.assertIn('exited with status 2', summary)
