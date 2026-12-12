"""Preview or remove explicitly chosen, old completed workflow runs."""
from datetime import datetime, timedelta, timezone
import json
import os
import re
import subprocess

REPO = os.environ['GITHUB_REPOSITORY']
CURRENT = int(os.environ['GITHUB_RUN_ID'])


def api(path, *args):
    return subprocess.check_output(['gh', 'api', *args, f'repos/{REPO}/{path}'], text=True)


def inspect(run_id):
    run = json.loads(api(f'actions/runs/{run_id}'))
    if (run['id'] != run_id or run['repository']['full_name'].lower() != REPO.lower() or CURRENT == run_id or
            run['status'] != 'completed' or datetime.fromisoformat(run['updated_at'].replace('Z', '+00:00')) >=
            datetime.now(timezone.utc) - timedelta(days=7)):
        raise SystemExit(f'Run {run_id} is ineligible for cleanup')
    return {key: run[key] for key in ('id', 'run_attempt', 'status', 'updated_at', 'workflow_id', 'head_sha')}


def main():
    if os.environ['GITHUB_REF'] != f"refs/heads/{os.environ['CI_DEFAULT_BRANCH']}":
        raise SystemExit('Select the default branch for maintenance')
    values = re.split(r'[ ,]+', os.environ['RUN_IDS'].strip())
    if not 1 <= len(values) <= 20 or any(not re.fullmatch(r'[1-9][0-9]{0,18}', item) for item in values):
        raise SystemExit('Enter one to twenty numeric run IDs')
    ids = list(dict.fromkeys(map(int, values)))
    selected = [inspect(run_id) for run_id in ids]
    for item in selected:
        print(json.dumps(item))
    if os.environ['DELETE'] != 'true':
        return
    for item in selected:
        run_id = item['id']
        if inspect(run_id) != item:
            raise SystemExit(f'Run {run_id} changed since inspection')
        api(f'actions/runs/{run_id}', '-X', 'DELETE', '--silent')
        completed = subprocess.run(['gh', 'api', '--include', f'repos/{REPO}/actions/runs/{run_id}'],
                                   capture_output=True, text=True)
        if completed.returncode == 0 or not re.search(r'^HTTP/\S+ 404\b', completed.stdout, re.M):
            raise SystemExit(f'Deletion of run {run_id} could not be verified')
        print(f'Confirmed removal of run {run_id}')


if __name__ == '__main__':
    main()
