"""Exercise the hosted emulator script against a fake ADB device."""

import os
from pathlib import Path
import re
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / 'emulator-evidence.sh'
ADB = """#!/usr/bin/env python3
import os
from pathlib import Path
import sys

args = sys.argv[1:]
if args == ['devices']:
    print('List of devices attached\\nemulator-5554 device')
    sys.exit(0)
assert args[:2] == ['-s', 'emulator-5554'], args
args = args[2:]
if args == ['shell', 'getprop', 'ro.build.version.sdk']:
    print('24')
elif args in (['root'], ['unroot']):
    Path('uid').write_text('0' if args[0] == 'root' else '2000')
elif args == ['shell', 'id', '-u']:
    print(Path('uid').read_text())
elif args[:4] == ['shell', 'settings', 'get', 'global']:
    print('0')
elif args[0] == 'install':
    apk = Path(args[-1])
    assert '--no-streaming' in args and '-r' in args and apk.is_file(), args
    assert ('-t' in args) == apk.name.endswith('-androidTest.apk'), args
    with Path('installs').open('a') as installs:
        print(apk.name, file=installs)
    if apk.name == 'app-backend-live-debug.apk':
        attempts = Path('installs').read_text().splitlines().count(apk.name)
        if os.environ['INSTALL_TIMEOUT'] == 'always' or (
            os.environ['INSTALL_TIMEOUT'] == 'once' and attempts == 1
        ):
            sys.exit(124)
elif args == ['shell', 'pm', 'list', 'instrumentation']:
    for package in ('org.munassiq.app.telegram.preview', 'org.munassiq.app', 'org.munassiq.app.telegram.demo'):
        print(f'instrumentation:{package}.test/androidx.test.runner.AndroidJUnitRunner (target={package})')
elif args[:3] == ['shell', 'am', 'instrument']:
    selectors = args[args.index('-e') + 2].split(',')
    if args[-1].startswith('org.munassiq.app.test/') and os.environ['SUITE_TIMEOUT'] == 'yes':
        print(f'INSTRUMENTATION_STATUS: test={selectors[0].split("#")[1]}')
        sys.exit(124)
    for selector in selectors:
        print(f'INSTRUMENTATION_STATUS: test={selector.split("#")[1]}')
        print('INSTRUMENTATION_STATUS_CODE: 0')
    print(f'OK ({len(selectors)} tests)')
    print('INSTRUMENTATION_CODE: -1')
elif args == ['shell', 'ps']:
    print('123 org.munassiq.app.telegram.demo')
elif args == ['exec-out', 'screencap', '-p']:
    sys.stdout.buffer.write(bytes.fromhex('89504e470d0a1a0a') + bytes(1024))
elif args == ['wait-for-device'] or args[:3] in (
    ['shell', 'svc', 'wifi'], ['shell', 'svc', 'data'], ['shell', 'pm', 'path'], ['shell', 'am', 'start'],
) or args[0] == 'logcat':
    pass
else:
    raise AssertionError(args)
"""


class EmulatorEvidenceTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.write('bin/adb', ADB, executable=True)
        self.write('bin/sleep', '#!/bin/sh\nexit 0\n', executable=True)
        self.write('sdk/build-tools/35.0.0/apksigner', '#!/bin/sh\nexit 0\n', executable=True)
        self.write('.github/scripts/android-artifact.py', 'print("{}")\n')
        for path in re.findall(r'^[a-z_]*apk=(android/.*\.apk)$', SCRIPT.read_text(), re.MULTILINE):
            self.write(path, 'Fake APK\n')
        self.evidence = self.root / 'ci-output/emulator/api-24'
        script = SCRIPT.read_text()
        self.counts = {
            suite: len(re.search(rf'^{suite}=\(\n(.+?)^\)', script, re.MULTILINE | re.DOTALL).group(1).split())
            for suite in ('cases', 'live_cases', 'backend_cases')
        }

    def write(self, name, content, *, executable=False):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        if executable:
            path.chmod(0o755)

    def run_evidence(self, *, install_timeout='never', suite_timeout='no'):
        env = dict(os.environ, PATH=f'{self.root / "bin"}{os.pathsep}{os.environ["PATH"]}',
                   ANDROID_HOME=str(self.root / 'sdk'), EXPECTED_API='24', GITHUB_SHA='fixture',
                   GITHUB_RUN_ID='1', GITHUB_RUN_ATTEMPT='1',
                   INSTALL_TIMEOUT=install_timeout, SUITE_TIMEOUT=suite_timeout)
        return subprocess.run(['bash', str(SCRIPT)], cwd=self.root, env=env,
                              capture_output=True, text=True, timeout=30)

    def test_timed_out_install_retries_then_runs_all_suites(self):
        result = self.run_evidence(install_timeout='once')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('app-backend-live-debug.apk (attempt 2)', result.stdout)
        for log, count in (('live-instrumentation.txt', self.counts['live_cases']),
                           ('backend-instrumentation.txt', self.counts['backend_cases']),
                           ('instrumentation.txt', self.counts['cases'])):
            self.assertIn(f'OK ({count} tests)', (self.evidence / log).read_text())
        self.assertEqual(f"{sum(self.counts.values())}\n", (self.evidence / 'expected-tests.txt').read_text())

    def test_failed_install_keeps_demo_evidence_and_fails_the_job(self):
        result = self.run_evidence(install_timeout='always')
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn('backend validation checks failed', result.stderr)
        installs = (self.root / 'installs').read_text().splitlines()
        self.assertEqual(installs.count('app-backend-live-debug.apk'), 2)
        self.assertNotIn('app-backend-live-debug-androidTest.apk', installs)
        self.assertFalse((self.evidence / 'backend-instrumentation.txt').exists())
        self.assertIn(f'OK ({self.counts["cases"]} tests)', (self.evidence / 'instrumentation.txt').read_text())

    def test_timed_out_suite_preserves_its_partial_log_and_runs_demo(self):
        result = self.run_evidence(suite_timeout='yes')
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn('instrumentation for org.munassiq.app exited 124', result.stderr)
        backend_log = (self.evidence / 'backend-instrumentation.txt').read_text()
        self.assertIn('validationSettingsShowsCreditsAndReturnsToBrowse', backend_log)
        self.assertNotIn('OK (', backend_log)
        self.assertIn(f'OK ({self.counts["cases"]} tests)', (self.evidence / 'instrumentation.txt').read_text())

    def test_device_cases_include_every_test_in_the_correct_suite(self):
        test_sources = SCRIPT.parents[2] / 'android/app/src'
        script = SCRIPT.read_text()
        for suite, source_set in (('cases', 'androidTestTelegramDemo'),
                                  ('live_cases', 'androidTestTelegramLive'),
                                  ('backend_cases', 'androidTestBackendLive')):
            with self.subTest(suite=suite):
                selected = re.search(rf'^{suite}=\(\n(.+?)^\)', script, re.MULTILINE | re.DOTALL)
                self.assertIsNotNone(selected)
                selectors = selected.group(1).split()
                tests = []
                for source in (test_sources / source_set / 'java').rglob('*.kt'):
                    contents = source.read_text()
                    names = re.findall(r'^[ \t]*@Test\s+fun (\w+)\(', contents, re.MULTILINE)
                    if names:
                        package = re.search(r'^package (\S+)', contents, re.MULTILINE).group(1)
                        tests.extend(f'{package}.{source.stem}#{name}' for name in names)
                self.assertTrue(tests)
                self.assertCountEqual(tests, selectors)
