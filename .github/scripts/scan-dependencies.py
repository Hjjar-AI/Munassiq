"""Scan the resolved public Android coordinates and fail if coverage is incomplete."""
import json
from pathlib import Path
import urllib.request

ROOT = Path('ci-output/dependencies')


def query(batch):
    request = urllib.request.Request('https://api.osv.dev/v1/querybatch',
        data=json.dumps({'queries': batch}).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=30) as response:
        results = json.load(response)['results']
    if len(results) != len(batch):
        raise SystemExit('OSV returned an incomplete batch')
    return results


def main():
    packages = json.loads((ROOT / 'inventory.json').read_text())['packages']
    if not packages:
        raise SystemExit('Missing Android dependencies')
    findings = {}
    pending = [{'package': {'ecosystem': 'Maven', 'name': item['name']}, 'version': item['version']}
        for item in packages]
    pages = 0
    while pending:
        batch, pending = pending[:100], pending[100:]
        for item, result in zip(batch, query(batch), strict=True):
            for vulnerability in result.get('vulns', []):
                key = f"{item['package']['name']}:{item['version']}"
                findings.setdefault(key, set()).add(vulnerability['id'])
            if token := result.get('next_page_token'):
                if item.get('page_token') == token:
                    raise SystemExit('OSV pagination did not advance')
                pending.append(dict(item, page_token=token))
        pages += 1
        if pages > 100:
            raise SystemExit('OSV inventory exceeded the scan page budget')
    (ROOT / 'findings.json').write_text(json.dumps({key: sorted(value) for key, value in findings.items()},
        indent=2, sort_keys=True) + '\n')
    print(f'Scanned {len(packages)} resolved coordinates. Findings on {len(findings)} coordinates.')
    if findings:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
