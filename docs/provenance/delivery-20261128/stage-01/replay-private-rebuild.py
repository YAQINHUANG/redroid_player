#!/usr/bin/env python3
"""Replay the Stage 1 private rebuild against a manifest from the reviewed Git commit."""

import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import subprocess
import sys
import tarfile
import tempfile


ROLES = ('Candidate', 'QaSeam', 'ReleaseCheck')
INCLUDE = 'github/mpv-android/buildscripts/include'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def verify_file(path, expected):
    require(path.is_file() and path.stat().st_size == expected['bytes']
            and digest(path) == expected['sha256'], f'File identity mismatch: {path.name}')


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def safe_name(name):
    path = PurePosixPath(name)
    require(path.parts and not path.is_absolute() and '..' not in path.parts
            and path.as_posix() == name, f'Invalid archive path: {name}')
    return path


def unpack(archives, parts, root):
    extracted = set()
    for part in parts:
        filename = safe_name(part['filename'])
        require(len(filename.parts) == 1, f'Invalid archive filename: {filename}')
        archive_path = archives / filename
        verify_file(archive_path, part)
        present = set()
        with tarfile.open(archive_path, 'r:gz') as archive:
            for member in archive:
                path = safe_name(member.name)
                require(member.isfile() and member.name in part['files'] and member.name not in extracted,
                        f'Unexpected archive member: {member.name}')
                expected = part['files'][member.name]
                require(member.size == expected['bytes'], f'Archive member size mismatch: {member.name}')
                archive.extract(member, root, filter='data')
                verify_file(root / path, expected)
                present.add(member.name)
                extracted.add(member.name)
        require(present == part['files'].keys(), f'Missing archive members: {filename}')
        print(f'Archive verified: {filename} ({len(present)} files)', flush=True)
    return extracted


def run(argv, rejection=None):
    result = subprocess.run(argv, capture_output=True, text=True)
    if rejection is not None:
        require(result.returncode == 1 and rejection in result.stderr,
                f'Expected {rejection!r}, got exit {result.returncode}: {result.stderr.strip()}')
        print(f'Rejected: {rejection}', flush=True)
        return
    require(result.returncode == 0, f'APK verification failed: {result.stderr.strip()}')
    return json.loads(result.stdout)


def override(command, flag, value):
    updated = command.copy()
    updated[updated.index(flag) + 1] = value
    return updated


def controls(root, commands, manifest):
    candidate = commands['Candidate']['UNIVERSAL']
    split = commands['Candidate']['ONE_OF_MANY']
    qa = commands['QaSeam']['UNIVERSAL']
    variants = [
        (override(candidate, '--source-commit', manifest['previousBuildCommit']), 'Receipt source commit mismatch'),
        (override(candidate, '--source-tree', '0' * 40), 'Receipt source tree mismatch'),
        (override(candidate, '--receipt-sha256', '0' * 64), 'Receipt SHA-256 does not match'),
        (override(candidate, '--apk', split[split.index('--apk') + 1]),
         'Receipt APK, native, role, ABI or metadata identity mismatch'),
        (override(candidate, '--metadata', qa[qa.index('--metadata') + 1]), 'Gradle metadata role mismatch'),
        (override(candidate, '--test-signer-sha256', manifest['roles']['QaSeam']['signerSha256']),
         'Test signing certificate mismatch'),
        (override(candidate, '--native-output', root / manifest['roles']['QaSeam']['nativeOutput']),
         'APK library does not match the current native build output: libplayer.so'),
    ]
    metadata = Path(split[split.index('--metadata') + 1])
    name = Path(split[split.index('--apk') + 1]).name
    for label, changed, rejection in (
        ('version', {'versionCode': 4051}, 'APK version code mismatch'),
        ('abi', {'filters': [{'filterType': 'ABI', 'value': 'arm64-v8a'}]},
         'Gradle APK output type or ABI filter mismatch'),
    ):
        modified = load(metadata)
        next(row for row in modified['elements'] if row['outputFile'] == name).update(changed)
        path = root / f'control-{label}.json'
        path.write_text(json.dumps(modified), encoding='utf-8')
        variants.append((override(split, '--metadata', path), rejection))
    for command, rejection in variants:
        run(command, rejection)


def replay(args, root):
    manifest = load(args.manifest)
    require(manifest['schemaVersion'] == 1 and set(manifest['roles']) == set(ROLES), 'Unexpected manifest')
    files = unpack(args.archives, manifest['archives'], root)

    def archived(name):
        require(name in files, f'Unlisted input: {name}')
        return root / name

    source = manifest['source']
    git = ['git', '-C', str(args.repo)]
    tree = subprocess.check_output([*git, 'rev-parse', f"{source['commit']}^{{tree}}"], text=True).strip()
    require(tree == source['tree'], 'Source commit/tree mismatch in Git checkout')
    for filename, key in (('stage01-apk.py', 'verifierSha256'), ('stage01-contract.json', 'contractSha256')):
        data = subprocess.check_output([*git, 'show', f"{source['commit']}:{INCLUDE}/{filename}"])
        require(hashlib.sha256(data).hexdigest() == source[key], f'Git source digest mismatch: {filename}')
        (root / filename).write_bytes(data)
    inputs = archived(manifest['buildInputs'])
    require(load(inputs)['source'] == {key: source[key] for key in ('commit', 'tree', 'contractSha256')},
            'Original build inputs do not bind to the reviewed source')
    commands = {}
    for role in ROLES:
        entry = manifest['roles'][role]
        package_path = archived(entry['packageResults'])
        package = load(package_path)
        require(package['role'] == role and package['status'] == 'PASS'
                and package.get('testCertificateSha256') == entry['signerSha256'],
                f'Original package results do not bind to {role}')
        for step in package['commands']:
            log = archived(f"{role}/{step['log']}")
            require(digest(log) == step['logSha256'], f'Build command log digest mismatch: {log.name}')
        native = root / safe_name(entry['nativeOutput'])
        for record in package['nativeOutputs']:
            verify_file(archived(f"{role}/{record['path']}"), record)
        outputs = entry['outputs']
        require(sorted(row['outputType'] for row in outputs) == ['ONE_OF_MANY', 'UNIVERSAL'],
                f'Expected split and universal for {role}')
        common = ['--source-commit', source['commit'], '--source-tree', source['tree'],
                  '--contract', root / 'stage01-contract.json', '--role', role, '--native-output', native,
                  '--build-tools', args.build_tools, '--readelf', args.readelf]
        if entry['signerSha256'] is not None:
            common.extend(['--test-signer-sha256', entry['signerSha256']])
        if role == 'QaSeam':
            test = entry['androidTest']
            test_apk = archived(test['apk'])
            verify_file(test_apk, test)
            common.extend(['--test-apk', test_apk, '--test-metadata', archived(test['metadata'])])
        commands[role] = {}
        for row in outputs:
            receipt = archived(row['receipt'])
            original = load(receipt)
            require(original['inputsSha256'] == digest(inputs)
                    and original['packageResultsSha256'] == digest(package_path)
                    and original['releaseEligible'] is False, f'Broken build receipt chain: {receipt.name}')
            apk = archived(row['apk'])
            verify_file(apk, row)
            command = [sys.executable, '-B', root / 'stage01-apk.py', 'verify', *common,
                       '--receipt', receipt, '--receipt-sha256', row['receiptSha256'],
                       '--apk', apk, '--metadata', archived(row['metadata'])]
            result = run(command)['artifact']
            require(result['application']['outputType'] == row['outputType'], f'Unexpected APK output type: {apk.name}')
            commands[role][row['outputType']] = command
            print(f"Verified {role} {apk.name} {result['application']['sha256']}", flush=True)
    if args.negative_controls:
        controls(root, commands, manifest)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ('manifest', 'archives', 'repo', 'build-tools', 'readelf'):
        parser.add_argument(f'--{option}', type=Path, required=True)
    parser.add_argument('--negative-controls', action='store_true')
    args = parser.parse_args()
    try:
        with tempfile.TemporaryDirectory(prefix='stage01-replay-') as scratch:
            replay(args, Path(scratch))
    except (OSError, ValueError, KeyError, tarfile.TarError, subprocess.CalledProcessError) as error:
        parser.exit(1, f'Stage 1 replay failed: {error}\n')


if __name__ == '__main__':
    main()
