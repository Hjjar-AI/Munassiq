"""Reserve a numeric APK version or create a draft from verified signed assets."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys

PACKAGE_LIMIT = 2_100_000_000
VARIANTS = {'telegramLive': 'telegram', 'telegramDemo': 'telegram-demo'}


def gh(*arguments, capture=False):
    return subprocess.run(['gh', *map(str, arguments)], check=True, text=True,
        stdout=subprocess.PIPE if capture else None).stdout


def guard():
    if os.environ['GITHUB_REF'] != f"refs/heads/{os.environ['CI_DEFAULT_BRANCH']}":
        raise SystemExit('Select the default branch for delivery')
    if not re.fullmatch(r'[0-9a-f]{40}', os.environ['GITHUB_SHA']):
        raise SystemExit('Missing exact checkout source')


def reserve():
    guard()
    if os.environ['GITHUB_RUN_ATTEMPT'] != '1':
        raise SystemExit('Start a new dispatch to reserve a new version code')
    floor = int(os.environ['VERSION_FLOOR'])
    if not 1 <= floor < PACKAGE_LIMIT:
        raise SystemExit('Invalid distributed APK version floor')
    repo = os.environ['GITHUB_REPOSITORY']
    lines = gh('api', '--paginate', f'repos/{repo}/tags?per_page=100', '--jq', '.[].name', capture=True)
    tag_pattern = re.compile(r'android-(?:build-|(?:telegram|telegram-demo)-code-)([0-9]+)')
    codes = [int(match[1]) for line in lines.splitlines() if (match := tag_pattern.fullmatch(line))]
    code = max([floor, *codes]) + 1
    if code > PACKAGE_LIMIT:
        raise SystemExit('Android version code space exhausted')
    ref = f'refs/tags/android-build-{code}'
    # Ref creation is the uniqueness check even if two independent dispatches race.
    gh('api', '--method', 'POST', f'repos/{repo}/git/refs',
        '-f', f'ref={ref}', '-f', f"sha={os.environ['GITHUB_SHA']}", '--silent')
    bound = gh('api', f'repos/{repo}/git/ref/tags/android-build-{code}', '--jq', '.object.sha', capture=True).strip()
    if bound != os.environ['GITHUB_SHA']:
        raise SystemExit('Reservation source read-back failed')
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as output:
        print(f'code={code}', file=output)


def draft(variant, code, directory):
    guard()
    folder = Path(directory)
    source = os.environ['GITHUB_SHA']
    repo = os.environ['GITHUB_REPOSITORY']
    tag = f'android-{VARIANTS[variant]}-code-{code}'
    if gh('api', f'repos/{repo}/git/ref/tags/android-build-{code}',
          '--jq', '.object.sha', capture=True).strip() != source:
        raise SystemExit('Version reservation differs from this source')
    subprocess.run([sys.executable, '.github/scripts/android-artifact.py', 'verified', variant, folder, code], check=True)
    gh('release', 'create', tag, folder / 'munassiq.apk', folder / 'receipt.json', folder / 'SHA256SUMS',
        '--draft', '--target', source, '--repo', repo, '--title', f'Munassiq {VARIANTS[variant]} · Android {code}',
        '--notes', f'Source {source}. Review device and installed-update evidence before publication.')
    result = json.loads(gh('release', 'view', tag, '--repo', repo,
        '--json', 'isDraft,tagName,targetCommitish,assets', capture=True))
    names = {item['name'] for item in result['assets']}
    if (not result['isDraft'] or result['tagName'] != tag or result['targetCommitish'] != source or
            names != {'munassiq.apk', 'receipt.json', 'SHA256SUMS'}):
        raise SystemExit('Draft read-back differs from intended delivery; review the existing draft')
    # Verify the downloadable bytes, not just asset names returned by GitHub.
    import hashlib
    import tempfile
    with tempfile.TemporaryDirectory(prefix='munassiq-draft-') as tmp:
        gh('release', 'download', tag, '--repo', repo, '--dir', tmp)
        for name in sorted(names):
            local = hashlib.sha256((folder / name).read_bytes()).digest()
            hosted = hashlib.sha256((Path(tmp) / name).read_bytes()).digest()
            if local != hosted:
                raise SystemExit('Draft asset checksum mismatch')


if __name__ == '__main__':
    if sys.argv[1:] == ['reserve']:
        reserve()
    elif len(sys.argv) == 5 and sys.argv[1] == 'draft':
        draft(*sys.argv[2:])
    else:
        raise SystemExit('Invalid delivery command')
