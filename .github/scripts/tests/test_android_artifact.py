"""Regression coverage for the APK metadata produced by Build Tools 35."""
import os
from pathlib import Path
import runpy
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
            self.identity = runpy.run_path(str(script))['identity']

    def inspect(self, sdk_label='minSdkVersion', minimum=24, boolean='false'):
        badging = (
            "package: name='org.munassiq.app.telegram.demo' versionCode='1' versionName='0.1.0'\n"
            f"{sdk_label}:'{minimum}'\ntargetSdkVersion:'35'\n"
        )
        manifest = '\n'.join(
            f'  A: http://schemas.android.com/apk/res/android:{attribute}(0x01000000)={boolean}'
            for attribute in ('allowBackup', 'usesCleartextTraffic')
        )
        def fake_aapt2(tool, command, report, *args):
            self.assertEqual((tool, command), ('aapt2', 'dump'))
            return badging if report == 'badging' else manifest

        with patch.dict(self.identity.__globals__, {'run': fake_aapt2}):
            return self.identity(self.apk, 'telegramDemo')

    def test_reads_current_and_legacy_aapt2_output(self):
        self.assertEqual(self.inspect()['package'], 'org.munassiq.app.telegram.demo')
        self.assertEqual(self.inspect('sdkVersion', boolean='(type 0x12)0x0')['version_code'], 1)

    def test_still_rejects_an_incorrect_sdk_or_enabled_backup(self):
        with self.assertRaisesRegex(SystemExit, 'minSdk 24'):
            self.inspect(minimum=25)
        with self.assertRaisesRegex(SystemExit, 'disable allowBackup'):
            self.inspect(boolean='true')
