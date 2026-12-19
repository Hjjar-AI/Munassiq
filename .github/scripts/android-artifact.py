"""Inspect a Munassiq APK and verify run-local artifacts for signing or delivery."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
import base64

PACKAGES = {
    'backendLive': 'org.munassiq.app',
    'telegramLive': 'org.munassiq.app.telegram',
    'telegramDemo': 'org.munassiq.app.telegram.demo',
}
SDK = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
TOOLS = SDK / 'build-tools' / '35.0.0'
SHA = re.compile(r'[0-9a-f]{64}')


def run(tool, *args):
    return subprocess.check_output([str(TOOLS / tool), *map(str, args)], text=True)


def digest(path):
    with path.open('rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def identity(path, variant, release=False, expected_code=None, *, preview=False):
    text = run('aapt2', 'dump', 'badging', path)
    match = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", text, re.M)
    if not match:
        raise SystemExit('APK package metadata missing')
    package, code, name = match.groups()
    permissions = set(re.findall(r"^uses-permission\S*: name='([^']+)'", text, re.M))
    min_sdk = re.search(r"^(?:minSdkVersion|sdkVersion):'([0-9]+)'$", text, re.M)
    target_sdk = re.search(r"^targetSdkVersion:'([0-9]+)'$", text, re.M)
    expected_package = PACKAGES[variant] + ('.preview' if preview and variant == 'telegramLive' else '')
    if package != expected_package:
        raise SystemExit(f'Expected package {expected_package}, found {package}')
    if not min_sdk or min_sdk[1] != '24' or not target_sdk or target_sdk[1] != '35':
        raise SystemExit('APK must have minSdk 24 and targetSdk 35')
    if ('android.permission.INTERNET' in permissions) != (variant != 'telegramDemo'):
        raise SystemExit(f'Unexpected INTERNET permission for {variant}')
    if ('android.permission.POST_NOTIFICATIONS' in permissions) != (variant != 'telegramDemo'):
        raise SystemExit(f'Unexpected POST_NOTIFICATIONS permission for {variant}')
    if release and re.search(r'^application-debuggable$', text, re.M):
        raise SystemExit('Release APK is debuggable')
    if expected_code is not None and int(code) != expected_code:
        raise SystemExit(f'Expected APK version code {expected_code}, found {code}')
    manifest = run('aapt2', 'dump', 'xmltree', path, '--file', 'AndroidManifest.xml')
    for attribute in ('allowBackup', 'usesCleartextTraffic'):
        if not re.search(rf'android:{attribute}\(0x[0-9a-f]+\)=(?:false|(?:\(type 0x12\))?0x0+)(?=\s|$)', manifest):
            raise SystemExit(f'APK must disable {attribute}')
    with zipfile.ZipFile(path) as archive:
        if not archive.infolist() or 'AndroidManifest.xml' not in archive.namelist():
            raise SystemExit('APK archive is incomplete')
    return {'package': package, 'version_code': int(code), 'version_name': name, 'permissions': sorted(permissions)}


def provenance():
    return {'commit': os.environ['GITHUB_SHA'], 'run': os.environ['GITHUB_RUN_ID'], 'attempt': os.environ['GITHUB_RUN_ATTEMPT']}


def load_bundle(folder, variant, code, signed):
    manifest = json.loads((folder / 'receipt.json').read_text())
    apk = folder / ('munassiq.apk' if signed else 'munassiq-unsigned.apk')
    if any(manifest.get(key) != value for key, value in provenance().items()) or (
        manifest['sha256'] != digest(apk) or manifest['variant'] != variant or manifest['signed'] is not signed
    ):
        raise SystemExit('APK provenance, variant or checksum mismatch')
    values = identity(apk, variant, True, code)
    if any(manifest.get(key) != value for key, value in values.items()):
        raise SystemExit('APK metadata differs from receipt')
    return apk, manifest


def unsigned(path, folder, variant, code):
    values = identity(path, variant, True, code)
    verified = subprocess.run([str(TOOLS / 'apksigner'), 'verify', str(path)],
                              stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if verified.returncode == 0:
        raise SystemExit('Build unexpectedly produced a signed APK')
    folder.mkdir(parents=True, exist_ok=False)
    apk = folder / 'munassiq-unsigned.apk'
    shutil.copyfile(path, apk)
    write_receipt(apk, dict(values, **provenance(), variant=variant, signed=False, sha256=digest(apk)))


def write_receipt(apk, receipt):
    (apk.parent / 'receipt.json').write_text(json.dumps(receipt, indent=2) + '\n')
    (apk.parent / 'SHA256SUMS').write_text(f"{receipt['sha256']}  {apk.name}\n")


def preview(path, output, variant):
    values = identity(path, variant, preview=True)
    certificates = signer_fingerprints(path)
    if len(certificates) != 1:
        raise SystemExit('Preview APK must have one verified signer')
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(path, output)
    receipt = dict(values, **provenance(), variant=variant, signed=True, sha256=digest(output),
                   certificate_sha256=certificates[0])
    output.with_suffix('.json').write_text(json.dumps(receipt, indent=2) + '\n')


def sign(source, destination, variant, code):
    candidate, receipt = load_bundle(source, variant, code, signed=False)
    expected = os.environ.get('MUNASSIQ_SIGN_CERT_SHA256', '').replace(':', '').lower()
    if not SHA.fullmatch(expected):
        raise SystemExit('Configure the expected public signing certificate')
    if not all(os.environ.get(key) for key in ('MUNASSIQ_SIGN_KEYSTORE_BASE64', 'MUNASSIQ_SIGN_KEY_ALIAS',
                                               'MUNASSIQ_SIGN_STORE_PASSWORD', 'MUNASSIQ_SIGN_KEY_PASSWORD')):
        raise SystemExit('Signing inputs are incomplete')
    destination.mkdir(parents=True, exist_ok=False)
    output = destination / 'munassiq.apk'
    with tempfile.TemporaryDirectory(prefix='munassiq-sign-') as tmp:
        keystore = Path(tmp) / 'private.jks'
        with os.fdopen(os.open(keystore, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), 'wb') as file:
            file.write(base64.b64decode(os.environ['MUNASSIQ_SIGN_KEYSTORE_BASE64'], validate=True))
        run('apksigner', 'sign', '--ks', keystore, '--ks-key-alias', os.environ['MUNASSIQ_SIGN_KEY_ALIAS'],
            '--ks-pass', 'env:MUNASSIQ_SIGN_STORE_PASSWORD', '--key-pass', 'env:MUNASSIQ_SIGN_KEY_PASSWORD',
            '--out', output, candidate)
    check_signature(output, expected)
    identity(output, variant, True, code)
    write_receipt(output, dict(receipt, sha256=digest(output), signed=True, certificate_sha256=expected))


def signer_fingerprints(path):
    return re.findall(r'^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]{64})$',
        run('apksigner', 'verify', '--print-certs', '--min-sdk-version', '24', path), re.M)


def check_signature(output, expected):
    run('zipalign', '-c', '-P', '16', '4', output)
    if signer_fingerprints(output) != [expected]:
        raise SystemExit('APK signer does not match the configured public fingerprint')


def main():
    if len(sys.argv) < 3:
        raise SystemExit('Usage: android-artifact.py <command> <variant> <arguments>')
    command, variant, *args = sys.argv[1:]
    if variant not in PACKAGES:
        raise SystemExit('Variant must be backendLive, telegramLive or telegramDemo')
    if command == 'inspect':
        mode = args[1] if len(args) == 2 else None
        if mode not in (None, 'release', 'preview'):
            raise SystemExit('Inspect mode must be release or preview')
        print(json.dumps(identity(Path(args[0]), variant, mode == 'release', preview=mode == 'preview')))
    elif command == 'preview':
        preview(Path(args[0]), Path(args[1]), variant)
    elif command == 'unsigned':
        unsigned(Path(args[0]), Path(args[1]), variant, int(args[2]))
    elif command == 'sign':
        sign(Path(args[0]), Path(args[1]), variant, int(args[2]))
    elif command == 'verified':
        apk, receipt = load_bundle(Path(args[0]), variant, int(args[1]), signed=True)
        check_signature(apk, receipt['certificate_sha256'])
    else:
        raise SystemExit('Unknown Android artifact command')


if __name__ == '__main__':
    main()
