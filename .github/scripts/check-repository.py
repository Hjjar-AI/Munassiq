"""Source-only checks for Git paths, syntax, credentials and the Android wrapper."""
import ast
import hashlib
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import unquote
import xml.etree.ElementTree as ET
import json

ROOT = Path(__file__).resolve().parents[2]
WRAPPER = 'ad16bca46cb71bb5887c546860d93992aeee35c1fdaf4a242b0a612375d937e0'
DISTRIBUTION = 'a74b0d619ee5e00f660528209c00d653b176ff2bdd98f449573c5817c74cb8ff'
SECRET = {
    'private key': re.compile(r'-----BEGIN (?:[A-Z]+ )*PRIVATE KEY-----'),
    'Telegram token': re.compile(r'(?<![0-9])[0-9]{6,16}:[a-zA-Z0-9_-]{34,45}(?![a-zA-Z0-9_-])'),
    'GitHub token': re.compile(r'\b(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{40,})\b'),
    'AWS key ID': re.compile(r'\b(?:AKIA|ASIA)[A-Z0-9]{16}\b'),
}
TEXT = {'.kt', '.kts', '.py', '.sh', '.ini', '.md', '.xml', '.yml', '.yaml', '.toml', '.json', '.properties', '.txt', '.html', '.css', '.js'}


def check_wrapper():
    directory = ROOT / 'android/gradle/wrapper'
    props = (directory / 'gradle-wrapper.properties').read_text().splitlines()
    expected = {
        r'distributionUrl=https\://services.gradle.org/distributions/gradle-8.14.9-bin.zip',
        f'distributionSha256Sum={DISTRIBUTION}',
    }
    relevant = [line for line in props if line.startswith(('distributionUrl=', 'distributionSha256Sum='))]
    if len(relevant) != 2 or set(relevant) != expected:
        raise ValueError('Gradle distribution pin differs from the verified release')
    if hashlib.sha256((directory / 'gradle-wrapper.jar').read_bytes()).hexdigest() != WRAPPER:
        raise ValueError('Gradle wrapper JAR checksum mismatch')


def check_files():
    files = subprocess.check_output(
        ['git', 'ls-files', '-z', '--cached', '--others', '--exclude-standard'], cwd=ROOT
    ).decode().split('\0')
    issues = []
    for name in sorted(set(files) - {''}):
        path = ROOT / name
        if not path.is_file() or path.is_symlink():
            continue
        if path.suffix in {'.jks', '.keystore', '.p12', '.pfx'} or path.name in {
            '.env', 'google-services.json', 'deployment.properties'
        }:
            issues.append(f'{name}: private configuration or signing file')
            continue
        if path.suffix not in TEXT and path.name not in {'.env.example', 'AGENTS.md'}:
            continue
        value = path.read_text(encoding='utf-8')
        for category, pattern in SECRET.items():
            for match in pattern.finditer(value):
                # The backend preparer explicitly rejects PEM private key markers.
                if category == 'private key' and path.suffix == '.py' and match.group() in {"-----BEGIN PRIVATE KEY-----"}:
                    line = value.splitlines()[value.count('\n', 0, match.start())]
                    if 'in ' in line and ('raise ' in line or 'PRIVATE KEY' in line):
                        continue
                issues.append(f'{name}:{value.count(chr(10), 0, match.start()) + 1}: {category}')
        try:
            if path.suffix == '.py':
                ast.parse(value)
            elif path.suffix == '.xml':
                ET.fromstring(value)
            elif path.suffix == '.json':
                json.loads(value)
            elif path.suffix == '.md' and name in {'README.md', 'docs/git.md', 'docs/release.md', 'SECURITY.md'}:
                prose = re.sub(r'```.*?```', '', value, flags=re.DOTALL)
                for target in re.findall(r'\]\(([^ )]+)\)', prose):
                    location = unquote(target.split('#', 1)[0])
                    if location and not location.startswith(('/', 'https:', 'http:', 'mailto:')):
                        if not (path.parent / location).exists():
                            issues.append(f'{name}: broken relative link to {location}')
        except (ValueError, SyntaxError, ET.ParseError):
            issues.append(f'{name}: source syntax error')
    return issues


def backend_error_sentences():
    """The English sentences in backend/core/messages.py that carry an Arabic wording."""
    lines = (ROOT / 'backend/core/messages.py').read_text(encoding='utf-8').splitlines()
    sentences, pending, inside = set(), None, False
    for line in lines:
        if line.startswith('ARABIC = {'):
            inside = True
            continue
        if inside and line.startswith('}'):
            break
        if not inside:
            continue
        match = re.match(r"^\s+'(.+?)':(?: '(.*)')?,?$", line)
        if match:
            if match.group(2) is not None:
                sentences.add(match.group(1))
            else:
                pending = match.group(1)
        elif pending and line.strip().startswith("'"):
            sentences.add(pending)
            pending = None
    return sentences


def android_error_sentences():
    """The English sentences the Android app maps to its own strings."""
    source = (ROOT / 'android/app/src/backend/java/org/munassiq/app/ui/InputSupport.kt').read_text(encoding='utf-8')
    start = source.index('val known = mapOf(')
    end = source.index('\n    )', start)
    return set(re.findall(r'"([^"]+)" to R\.string\.', source[start:end]))


# Built-in Django/REST framework sentences: the server translates them itself
# through its own catalogues, so they need no entry in the project's table.
CLIENT_ONLY_ERRORS = {
    'This field is required.', 'This field may not be blank.',
    'This field may not be null.', 'Enter a valid email address.',
}


def check_error_messages():
    """The two error tables share one protocol: the English sentence. This keeps both places in step."""
    drift = sorted(android_error_sentences() - backend_error_sentences() - CLIENT_ONLY_ERRORS)
    if drift:
        raise ValueError(
            'Android error wording missing from backend/core/messages.py (change both places together): '
            + '; '.join(drift))


def main():
    check_wrapper()
    if sys.argv[1:] != ['--wrapper-only']:
        issues = check_files()
        if issues:
            print('\n'.join(issues), file=sys.stderr)
            raise SystemExit(1)
        try:
            check_error_messages()
        except ValueError as error:
            print(error, file=sys.stderr)
            raise SystemExit(1)
        subprocess.run(['git', 'diff', '--check'], cwd=ROOT, check=True)
        subprocess.run(['git', 'diff', '--cached', '--check'], cwd=ROOT, check=True)
    print('Repository source checks passed.')


if __name__ == '__main__':
    main()
