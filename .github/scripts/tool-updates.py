"""Read upstream releases and propose manual review without modifying pins."""
import json
from pathlib import Path
import re
import subprocess
import urllib.request

ROOT = Path('.github')
TOOLS = {
    'actionlint': 'rhysd/actionlint',
    'gitleaks': 'gitleaks/gitleaks',
    'actions/checkout': 'actions/checkout',
    'actions/setup-java': 'actions/setup-java',
    'actions/cache': 'actions/cache',
    'actions/upload-artifact': 'actions/upload-artifact',
    'gradle/actions': 'gradle/actions',
    'github/codeql-action': 'github/codeql-action',
    'reactivecircus/android-emulator-runner': 'ReactiveCircus/android-emulator-runner',
}


def main():
    pins = json.loads((ROOT / 'ci-tools.json').read_text())
    source = '\n'.join(path.read_text() for path in (*ROOT.glob('workflows/*.yml'), *ROOT.glob('actions/*/action.yml')))
    print('# Review upstream tool versions\n')
    for tool, repo in TOOLS.items():
        current = pins.get(tool, {}).get('version')
        if current is None:
            current = ', '.join(sorted(set(re.findall(rf'{re.escape(tool)}(?:/[\w-]+)?@([a-f0-9]{{40}})', source))))
        tag = subprocess.check_output(['gh', 'api', f'repos/{repo}/releases/latest', '--jq', '.tag_name'], text=True).strip()
        print(f'- {tool} · current `{current}` · [latest stable {tag}](https://github.com/{repo}/releases/latest)')
    with urllib.request.urlopen('https://services.gradle.org/versions/all', timeout=30) as reply:
        releases = json.load(reply)
    stable = [row['version'] for row in releases if re.fullmatch(r'8\.\d+(?:\.\d+)?', row['version']) and
        row.get('final') and not row.get('broken')]
    latest = max(stable, key=lambda version: tuple(map(int, version.split('.'))))
    print(f'- Gradle 8 · [latest stable {latest}](https://gradle.org/releases/)')


if __name__ == '__main__':
    main()
