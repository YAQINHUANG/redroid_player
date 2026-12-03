#!/usr/bin/env python3
"""Fetch stage 1's locked inputs or export them from a verified download cache."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import zipfile


LOCK = Path(__file__).with_suffix('.json')
GIT_ENV = {
    **{key: value for key, value in os.environ.items() if not key.startswith('GIT_')},
    'GIT_CONFIG_NOSYSTEM': '1',
    'GIT_CONFIG_GLOBAL': os.devnull,
    'GIT_NO_REPLACE_OBJECTS': '1',
    'GIT_OPTIONAL_LOCKS': '0',
    'GIT_TERMINAL_PROMPT': '0',
}


def git(store, *args, output=None):
    command = ['git', '-C', str(store), '-c', 'core.fsmonitor=false',
               '-c', 'protocol.allow=never', '-c', 'protocol.https.allow=always', *args]
    try:
        return subprocess.run(
            command, check=True, stdout=output or subprocess.PIPE,
            stderr=subprocess.PIPE, env=GIT_ENV,
        ).stdout
    except subprocess.CalledProcessError as error:
        detail = error.stderr.decode(errors='replace').strip()
        raise ValueError(f'{store.name}: git {args[0]} failed: {detail}') from error


def source_file(cache, entry):
    path = cache / entry['filename']
    if path.is_symlink() or not path.is_file():
        raise ValueError(f'missing regular source file: {path}')
    payload = path.read_bytes()
    if (len(payload) != entry['bytes'] or
            hashlib.sha256(payload).hexdigest() != entry['sha256']):
        raise ValueError(f'source size or SHA-256 mismatch: {path}')
    return payload


def verify_git(store, entry):
    if store.is_symlink() or not store.is_dir() or not (store / '.git').exists():
        raise ValueError(f'missing Git source checkout: {store}')
    if Path(os.fsdecode(git(store, 'rev-parse', '--show-toplevel').rstrip(b'\n'))) != store:
        raise ValueError(f'Git source root mismatch: {store}')
    url = git(store, 'config', '--local', '--get', 'remote.origin.url').decode().strip()
    if url != entry['url']:
        raise ValueError(f'Git source origin mismatch: {store}')
    if git(store, 'rev-parse', 'HEAD').decode().strip() != entry['commit']:
        raise ValueError(f'Git source commit mismatch: {store}')
    if git(store, 'rev-parse', 'HEAD^{tree}').decode().strip() != entry['tree']:
        raise ValueError(f'Git source tree mismatch: {store}')
    if git(store, 'status', '--porcelain=v1', '--untracked-files=all',
           '--ignored=matching', '--ignore-submodules=all'):
        raise ValueError(f'Git source worktree is not clean: {store}')
    git(store, 'fsck', '--no-dangling')

    children = verify_gitlinks(store, entry)
    for child in children:
        verify_git(store / child['path'], child)


def verify_gitlinks(store, entry):
    children = entry.get('submodules', [])
    links = {}
    for record in git(store, 'ls-tree', '-rz', 'HEAD').split(b'\0'):
        if record.startswith(b'160000 '):
            identity, path = record.split(b'\t', 1)
            links[os.fsdecode(path)] = identity.split()[2].decode()
    if links != {child['path']: child['commit'] for child in children}:
        raise ValueError(f'Git submodule gitlinks mismatch: {store}')
    if children:
        module_options = git(store, 'config', '--null', '--blob', 'HEAD:.gitmodules',
                             '--get-regexp', r'^submodule\..*\.(path|url)$')
        options = dict(record.decode().split('\n', 1)
                       for record in module_options.split(b'\0') if record)
        urls = {value: options.get(key.removesuffix('.path') + '.url')
                for key, value in options.items() if key.endswith('.path')}
        if urls != {child['path']: child['url'] for child in children}:
            raise ValueError(f'Git submodule recorded origins mismatch: {store}')
    return children


def export_git(store, entry, dest):
    dest.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryFile() as output:
        git(store, 'archive', '--format=tar', entry['commit'], output=output)
        output.seek(0)
        with tarfile.open(fileobj=output, mode='r:') as archive:
            archive.extractall(dest, filter='data')
    for child in entry.get('submodules', []):
        export_git(store / child['path'], child, dest / child['path'])


def unpack_release(payload, dest):
    with tempfile.TemporaryDirectory(dir=dest.parent) as temp:
        root = Path(temp)
        with tarfile.open(fileobj=io.BytesIO(payload)) as archive:
            archive.extractall(root, filter='data')
        children = list(root.iterdir())
        if len(children) != 1 or not children[0].is_dir() or children[0].is_symlink():
            raise ValueError(f'archive does not contain one release directory: {dest.name}')
        children[0].rename(dest)


def absolute_path(value):
    path = Path(value)
    if not path.is_absolute():
        raise argparse.ArgumentTypeError('path must be absolute')
    return path


def fetch_file(cache, entry, is_jar=False):
    filename = entry['filename']
    subprocess.run(['curl', '--disable', '--fail', '--location', '--silent', '--show-error',
                    '--proto', '=https', '--proto-redir', '=https', '--retry', '1',
                    '--max-time', '240', '--output', str(cache / filename), entry['url']],
                   check=True)
    payload = source_file(cache, entry)
    if is_jar:
        with zipfile.ZipFile(io.BytesIO(payload)) as jar:
            bad_member = jar.testzip()
            if bad_member:
                raise ValueError(f'JAR contains a corrupt member: {filename}: {bad_member}')


def fetch_submodules(store, entry):
    children = verify_gitlinks(store, entry)
    if children:
        git(store, 'submodule', 'update', '--init', '--depth', '1', '--',
            *(child['path'] for child in children))
    for child in children:
        submodule = store / child['path']
        if git(submodule, 'rev-parse', 'HEAD').decode().strip() != child['commit']:
            raise ValueError(f'fetched wrong submodule commit: {submodule}')
        fetch_submodules(submodule, child)


def fetch_git(store, entry):
    store.mkdir()
    git(store, 'init', '-q')
    git(store, 'remote', 'add', 'origin', entry['url'])
    git(store, 'fetch', '-q', '--depth=1', 'origin', entry['ref'])
    if git(store, 'rev-parse', 'FETCH_HEAD^{}').decode().strip() != entry['commit']:
        raise ValueError(f'fetched Git ref no longer resolves to the locked commit: {store.name}')
    git(store, 'checkout', '-q', '--detach', entry['commit'])
    fetch_submodules(store, entry)
    verify_git(store, entry)


def load_lock():
    lock_bytes = LOCK.read_bytes()
    lock = json.loads(lock_bytes)
    if lock['schema'] != 1:
        raise ValueError('unsupported stage 1 source lock schema')
    receipt = {key: lock[key] for key in ('git', 'archives', 'jars')}
    receipt['sourceLockSha256'] = hashlib.sha256(lock_bytes).hexdigest()
    return receipt


def fetch_cache(cache):
    if cache.exists() or cache.is_symlink():
        raise ValueError(f'download destination must not exist: {cache}')
    receipt = load_lock()
    cache.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=cache.parent) as temp:
        staging = Path(temp) / 'downloads'
        for folder in ('archives', 'jars', 'git'):
            (staging / folder).mkdir(parents=True)
        with ThreadPoolExecutor(max_workers=6) as pool:
            pending = [pool.submit(fetch_file, staging / 'archives', entry)
                       for entry in receipt['archives'].values()]
            pending += [pool.submit(fetch_file, staging / 'jars', entry, True)
                        for entry in receipt['jars']]
            pending += [pool.submit(fetch_git, staging / 'git' / name, entry)
                        for name, entry in receipt['git'].items()]
            for task in pending:
                task.result()
        staging.rename(cache)
    return receipt


def materialize(cache, deps, jars):
    if cache.is_symlink() or not cache.is_dir():
        raise ValueError(f'missing downloads directory: {cache}')
    for dest in (deps, jars):
        if dest.exists() or dest.is_symlink():
            raise ValueError(f'destination must not exist: {dest}')
    cache, deps, jars = (path.resolve() for path in (cache, deps, jars))
    paths = (cache, deps, jars)
    for i, path in enumerate(paths):
        if any(path == other or path in other.parents or other in path.parents
               for other in paths[i + 1:]):
            raise ValueError('downloads, native sources and JARs must not overlap')

    lock = load_lock()
    archive_files = {name: source_file(cache / 'archives', entry)
                     for name, entry in lock['archives'].items()}
    jar_files = {entry['filename']: source_file(cache / 'jars', entry)
                 for entry in lock['jars']}
    for name, entry in lock['git'].items():
        verify_git(cache / 'git' / name, entry)

    deps.parent.mkdir(parents=True, exist_ok=True)
    jars.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=deps.parent) as native_stage, \
            tempfile.TemporaryDirectory(dir=jars.parent) as jar_stage:
        native_output = Path(native_stage) / 'deps'
        jar_output = Path(jar_stage) / 'jars'
        native_output.mkdir()
        jar_output.mkdir()
        for name, payload in archive_files.items():
            unpack_release(payload, native_output / name)
        for name, entry in lock['git'].items():
            export_git(cache / 'git' / name, entry, native_output / name)
        for filename, payload in jar_files.items():
            (jar_output / filename).write_bytes(payload)
        native_output.rename(deps)
        jar_output.rename(jars)
    return lock


def main():
    parser = argparse.ArgumentParser(
        description=__doc__,
        epilog='First run --fetch --downloads <new absolute cache>. '
               'Then omit --fetch and supply the same --downloads plus fresh '
               '--deps and --jars outputs. Keep the cache separate from build outputs.',
    )
    parser.add_argument('--downloads', required=True, type=absolute_path)
    parser.add_argument('--fetch', action='store_true',
                        help='populate a new download cache from the locked public sources')
    parser.add_argument('--deps', type=absolute_path)
    parser.add_argument('--jars', type=absolute_path)
    args = parser.parse_args()
    if args.fetch and (args.deps or args.jars):
        parser.error('--fetch accepts --downloads without --deps or --jars')
    if not args.fetch and (not args.deps or not args.jars):
        parser.error('export requires --deps and --jars')
    try:
        receipt = (fetch_cache(args.downloads) if args.fetch else
                   materialize(args.downloads, args.deps, args.jars))
    except (OSError, ValueError, subprocess.CalledProcessError, tarfile.TarError,
            zipfile.BadZipFile) as error:
        print(f'Source verification failed: {error}', file=sys.stderr)
        return 1
    print(json.dumps(receipt, sort_keys=True))
    return 0


if __name__ == '__main__':
    sys.exit(main())
