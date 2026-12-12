"""Install a checksum-pinned Linux x64 CI tool into RUNNER_TEMP."""
import hashlib
import io
import json
import os
from pathlib import Path
import sys
import tarfile
import urllib.request

TOOLS = {
    'actionlint': 'https://github.com/rhysd/actionlint/releases/download/v{0}/actionlint_{0}_linux_amd64.tar.gz',
    'gitleaks': 'https://github.com/gitleaks/gitleaks/releases/download/v{0}/gitleaks_{0}_linux_x64.tar.gz',
}


def main():
    name = sys.argv[1]
    pins = json.loads((Path(__file__).resolve().parents[1] / 'ci-tools.json').read_text())
    pin = pins[name]
    with urllib.request.urlopen(TOOLS[name].format(pin['version']), timeout=45) as response:
        payload = response.read(40 * 1024 * 1024 + 1)
    if hashlib.sha256(payload).hexdigest() != pin['sha256']:
        raise SystemExit(f'{name} archive checksum mismatch')
    directory = Path(os.environ['RUNNER_TEMP']) / 'munassiq-ci-bin'
    directory.mkdir(mode=0o700, exist_ok=True)
    with tarfile.open(fileobj=io.BytesIO(payload), mode='r:gz') as archive:
        item = archive.getmember(name)
        if not item.isfile():
            raise SystemExit(f'Invalid {name} executable')
        binary = archive.extractfile(item)
        path = directory / name
        path.write_bytes(binary.read())
        path.chmod(0o700)
    with open(os.environ['GITHUB_PATH'], 'a', encoding='utf-8') as output:
        print(directory, file=output)


if __name__ == '__main__':
    main()
