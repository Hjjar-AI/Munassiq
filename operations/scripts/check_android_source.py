"""Check Android manifests, localized strings, and literal resource references."""
import ast
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
SOURCES = ROOT / 'android/app/src'
ANDROID = '{http://schemas.android.com/apk/res/android}'
VARIANTS = {
    'backendLive': ('main', 'backend', 'backendLive'),
    'telegramLive': ('main', 'telegram', 'telegramLive'),
    'telegramDemo': ('main', 'telegram', 'telegramDemo'),
}


def strings(root, language):
    return {entry.attrib['name']: entry.get('translatable') != 'false'
            for path in (root / 'res' / language).glob('*.xml')
            for entry in ET.parse(path).getroot().findall('string')}


def main():
    for path in SOURCES.rglob('*.xml'):
        if 'deployment' not in path.relative_to(SOURCES).parts:
            ET.parse(path)
    for variant, sets in VARIANTS.items():
        arabic, english, permissions = set(), set(), set()
        for source in sets:
            path = SOURCES / source
            ar, en = strings(path, 'values'), strings(path, 'values-en')
            fixed = {name for name, translatable in ar.items() if not translatable}
            if ar.keys() - fixed != en.keys():
                raise SystemExit(f'{source}: translatable Arabic and English string keys differ')
            arabic.update(ar)
            english.update(en.keys() | fixed)
            manifest = path / 'AndroidManifest.xml'
            if manifest.exists():
                element = ET.parse(manifest).getroot()
                permissions.update(item.get(ANDROID+'name') for item in element.findall('uses-permission'))
                app = element.find('application')
                for attribute in ('allowBackup', 'usesCleartextTraffic'):
                    if (source == 'main' and app.get(ANDROID+attribute) != 'false' or
                            app.get(ANDROID+attribute) not in (None, 'false')):
                        raise SystemExit(f'{source}: application must disable {attribute}')
        for source in sets:
            for path in (SOURCES / source / 'java').rglob('*.kt'):
                references = re.findall(r'R\.string\.(\w+)|label\("(\w+)"\)', path.read_text())
                for pair in references:
                    key = next(value for value in pair if value)
                    if key not in arabic or key not in english:
                        raise SystemExit(f'{variant}: missing string {key} in {path.name}')
        if ('android.permission.INTERNET' in permissions) != (variant != 'telegramDemo'):
            raise SystemExit(f'{variant}: incorrect Internet permission')
        if 'android.permission.POST_NOTIFICATIONS' not in permissions:
            raise SystemExit(f'{variant}: missing notification permission')
        if any('LOCATION' in name for name in permissions):
            raise SystemExit(f'{variant}: unexpected location permission')
    ast.parse((ROOT / 'operations/scripts/prepare_android.py').read_text())
    print('Android source XML, per-variant permissions and bilingual resources passed.')


if __name__ == '__main__':
    main()
