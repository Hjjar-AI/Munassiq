"""Regression coverage for the APK metadata produced by Build Tools 35."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile


class AndroidArtifactTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.apk = Path(directory.name) / 'demo.apk'
        with zipfile.ZipFile(self.apk, 'w') as archive:
            archive.writestr('AndroidManifest.xml', '')
        with patch.dict(os.environ, {'ANDROID_HOME': directory.name}):
            script = Path(__file__).resolve().parents[1] / 'android-artifact.py'
            self.script = runpy.run_path(str(script))
            self.identity = self.script['identity']

    def inspect(self, sdk_label='minSdkVersion', minimum=24, boolean='false',
                *, package='org.munassiq.app.telegram.demo', variant='telegramDemo', preview=False,
                notifications=True, internet=None):
        badging = (
            f"package: name='{package}' versionCode='1' versionName='0.1.0'\n"
            f"{sdk_label}:'{minimum}'\ntargetSdkVersion:'35'\n"
        )
        if internet is None:
            internet = variant != 'telegramDemo'
        if internet:
            badging += "uses-permission: name='android.permission.INTERNET'\n"
        if notifications:
            badging += "uses-permission: name='android.permission.POST_NOTIFICATIONS'\n"
        manifest = '\n'.join(
            f'  A: http://schemas.android.com/apk/res/android:{attribute}(0x01000000)={boolean}'
            for attribute in ('allowBackup', 'usesCleartextTraffic')
        )
        def fake_aapt2(tool, command, report, *args):
            self.assertEqual((tool, command), ('aapt2', 'dump'))
            return badging if report == 'badging' else manifest

        with patch.dict(self.identity.__globals__, {'run': fake_aapt2}):
            return self.identity(self.apk, variant, preview=preview)

    def test_reads_current_and_legacy_aapt2_output(self):
        self.assertEqual(self.inspect()['package'], 'org.munassiq.app.telegram.demo')
        self.assertEqual(self.inspect('sdkVersion', boolean='(type 0x12)0x0')['version_code'], 1)

    def test_still_rejects_an_incorrect_sdk_or_enabled_backup(self):
        with self.assertRaisesRegex(SystemExit, 'minSdk 24'):
            self.inspect(minimum=25)
        with self.assertRaisesRegex(SystemExit, 'disable allowBackup'):
            self.inspect(boolean='true')

    def test_preview_only_copies_apk_with_verified_signer(self):
        preview = self.script['preview']
        output = self.apk.parent / 'preview' / 'app-telegram-demo-debug.apk'
        values = {'package': 'org.munassiq.app.telegram.demo'}
        source = {'commit': 'a' * 40, 'run': '30', 'attempt': '1'}
        fingerprint = 'b' * 64
        overrides = {'identity': lambda *args, **kwargs: values, 'provenance': lambda: source}

        with patch.dict(preview.__globals__, overrides), patch.dict(preview.__globals__, {
            'run': lambda *args: ''
        }):
            with self.assertRaisesRegex(SystemExit, 'one verified signer'):
                preview(self.apk, output, 'telegramDemo')
            self.assertFalse(output.exists())

        def verify(tool, command, *args):
            self.assertEqual((tool, command), ('apksigner', 'verify'))
            self.assertIn('24', args)
            return f'Signer #1 certificate SHA-256 digest: {fingerprint}\n'

        with patch.dict(preview.__globals__, dict(overrides, run=verify)):
            preview(self.apk, output, 'telegramDemo')
        self.assertEqual(output.read_bytes(), self.apk.read_bytes())
        receipt = json.loads(output.with_suffix('.json').read_text())
        self.assertEqual(receipt['certificate_sha256'], fingerprint)
        self.assertEqual(receipt['commit'], source['commit'])
        self.assertEqual(receipt['sha256'], self.script['digest'](output))

    def test_preview_identity_and_notification_and_internet_permissions(self):
        self.assertEqual(self.inspect(package='org.munassiq.app.telegram.preview', variant='telegramLive',
                                      preview=True, notifications=True)['package'], 'org.munassiq.app.telegram.preview')
        with self.assertRaisesRegex(SystemExit, 'Expected package'):
            self.inspect(package='org.munassiq.app.telegram.preview', variant='telegramLive', notifications=True)
        with self.assertRaisesRegex(SystemExit, 'POST_NOTIFICATIONS'):
            self.inspect(package='org.munassiq.app.telegram', variant='telegramLive', notifications=False)
        with self.assertRaisesRegex(SystemExit, 'POST_NOTIFICATIONS'):
            self.inspect(notifications=False)
        with self.assertRaisesRegex(SystemExit, 'INTERNET'):
            self.inspect(internet=True)

    def test_unsigned_bundle_has_distinct_filename_and_stays_readable(self):
        folder = self.apk.parent / 'unsigned'
        code = 12
        overrides = {
            'identity': lambda *args: {'version_code': code},
            'provenance': lambda: {'commit': 'a' * 40, 'run': '30', 'attempt': '1'},
        }
        unsigned = self.script['unsigned']
        with patch.dict(unsigned.__globals__, overrides), patch.object(
            subprocess, 'run', return_value=subprocess.CompletedProcess([], 1)
        ):
            unsigned(self.apk, folder, 'telegramDemo', code)
            apk, receipt = self.script['load_bundle'](folder, 'telegramDemo', code, signed=False)
        self.assertEqual(apk.name, 'munassiq-unsigned.apk')
        self.assertEqual(apk.read_bytes(), self.apk.read_bytes())
        self.assertEqual((folder / 'SHA256SUMS').read_text(), f"{receipt['sha256']}  {apk.name}\n")
