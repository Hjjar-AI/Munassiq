"""Check executable workflow and composite-action policy from parsed YAML."""
import re
from pathlib import Path
import yaml

GITHUB = Path(__file__).resolve().parents[1]
SHA = re.compile(r'[^@]+@[0-9a-f]{40}')
NON_DEFAULT_BRANCH = "${{ github.ref != format('refs/heads/{0}', github.event.repository.default_branch) }}"
WRITE_JOBS = {
    ('android.yml', 'verify'): {'contents': 'write'},
    ('delivery.yml', 'reserve'): {'contents': 'write'},
    ('delivery.yml', 'draft'): {'contents': 'write'},
    ('maintenance.yml', 'delete'): {'actions': 'write'},
    ('codeql.yml', 'scan'): {'security-events': 'write'},
}


class WorkflowLoader(yaml.SafeLoader):
    pass


# GitHub uses YAML 1.2 boolean rules. PyYAML otherwise parses 'on' as true.
WorkflowLoader.yaml_implicit_resolvers = {
    key: [(tag, pattern) for tag, pattern in values if tag != 'tag:yaml.org,2002:bool']
    for key, values in yaml.SafeLoader.yaml_implicit_resolvers.items()
}
WorkflowLoader.add_implicit_resolver('tag:yaml.org,2002:bool', re.compile(r'^(?:true|false)$'), list('tf'))


def mapping(loader, node):
    result = {}
    for key, value in node.value:
        parsed = loader.construct_object(key)
        if parsed in result:
            raise ValueError('Duplicate YAML key')
        result[parsed] = loader.construct_object(value)
    return result


WorkflowLoader.add_constructor('tag:yaml.org,2002:map', mapping)


def require(condition, path, message):
    if not condition:
        raise SystemExit(f'{path.name}: {message}')


def steps(path, values):
    for step in values:
        action = step.get('uses', '')
        if action:
            require(action.startswith('./.github/actions/') or SHA.fullmatch(action), path, 'unbound action')
        if action.startswith('actions/checkout@'):
            require(step.get('with', {}).get('persist-credentials') is False, path, 'checkout persists credentials')
        if action.startswith('actions/cache/save@') or action.startswith('actions/cache@'):
            require('github.event.repository.default_branch' in step.get('if', ''), path, 'cache save lacks default-branch guard')
        if action.startswith('gradle/actions/setup-gradle@'):
            settings = step.get('with', {})
            require(settings.get('cache-read-only') == NON_DEFAULT_BRANCH and not settings.get('cache-write-only'),
                    path, 'Gradle cache save lacks default-branch guard')
        if action.startswith('actions/upload-artifact@'):
            require(step.get('with', {}).get('retention-days') == 1, path, 'unexpected retention')


def main():
    workflows = sorted((GITHUB / 'workflows').glob('*.yml'))
    require(bool(workflows), GITHUB, 'no workflows')
    for path in workflows:
        workflow = yaml.load(path.read_text(), Loader=WorkflowLoader)
        require(set(workflow['on']) == {'workflow_dispatch'}, path, 'workflow dispatch must be manual')
        require(workflow.get('permissions') == {'contents': 'read'}, path, 'broad default permissions')
        require(workflow.get('concurrency', {}).get('cancel-in-progress') is False, path, 'unbounded concurrency')
        for name, job in workflow['jobs'].items():
            require(job.get('runs-on') == 'ubuntu-24.04' and 0 < job.get('timeout-minutes', 0) <= 60,
                    path, f'unexpected runner or timeout in {name}')
            writes = {key: value for key, value in job.get('permissions', {}).items() if value == 'write'}
            require(writes == WRITE_JOBS.get((path.name, name), {}), path, f'unexpected permissions in {name}')
            configured_steps = job.get('steps', [])
            with_signing_inputs = [step for step in configured_steps if any(
                'secrets.MUNASSIQ_SIGN_' in str(value) for value in step.get('env', {}).values()
            )]
            if path.name == 'delivery.yml' and name == 'sign':
                require(bool(job.get('environment')) and len(with_signing_inputs) == 1, path, 'signing inputs must be isolated')
                require(all('setup-android' not in step.get('uses', '') and
                            not any(command in step.get('run', '') for command in ('gradlew', 'run-android-gradle.sh'))
                            for step in configured_steps), path, 'signing job invokes Gradle')
            else:
                require(not with_signing_inputs, path, 'signing inputs reached an unrelated job')
            if (path.name, name) in {('delivery.yml', 'reserve'), ('maintenance.yml', 'delete')}:
                require('github.event.repository.default_branch' in job.get('if', ''), path, 'privileged default-branch guard missing')
            steps(path, configured_steps)
    for path in (GITHUB / 'actions').glob('*/action.yml'):
        action = yaml.load(path.read_text(), Loader=WorkflowLoader)
        steps(path, action['runs']['steps'])
    print(f'Validated manual CI policy for {len(workflows)} workflows.')


if __name__ == '__main__':
    main()
