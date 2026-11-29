#!/usr/bin/env python3
"""Build the reviewed x86_64 test roles from a clean committed source export."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import zipfile


REPO = Path(__file__).resolve().parents[3]
APP = Path('github/mpv-android')
NDK_REVISION = '29.0.14206865'
BUILD_TOOLS = '36.0.0'
GRADLE = '9.3.1'
GRADLE_SHA256 = 'b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06'
JAVA = '21.0.13'
MESON = '1.11.2'
MPV_PATCH = Path('docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def checked(argv, cwd=REPO):
    return subprocess.check_output(argv, cwd=cwd, text=True, stderr=subprocess.STDOUT).strip()


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2, sort_keys=True) + '\n', encoding='utf-8')


def run(argv, cwd, env, evidence, step):
    command = [str(arg) for arg in argv]
    print(f'{step}: {command!r}', flush=True)
    log = evidence / f'{step}.log'
    with log.open('wb') as output:
        result = subprocess.run(command, cwd=cwd, env=env, stdout=output, stderr=subprocess.STDOUT)
    write_json(evidence / f'{step}.json', {'argv': command, 'cwd': str(cwd),
                                          'exitCode': result.returncode, 'logSha256': digest(log)})
    print(f'{step} exit {result.returncode}: {log}', flush=True)
    result.check_returncode()


def export_source(source, commit):
    source.mkdir()
    with subprocess.Popen(['git', 'archive', '--format=tar', commit], cwd=REPO,
                          stdout=subprocess.PIPE) as process:
        with tarfile.open(fileobj=process.stdout, mode='r|') as archive:
            archive.extractall(source, filter='data')
        if process.wait():
            raise RuntimeError('git archive failed')


def install_gradle(args):
    if digest(args.gradle_distribution) != GRADLE_SHA256:
        raise RuntimeError(f'Expected SHA-256 of the Gradle {GRADLE} binary distribution')
    destination = args.work / 'gradle'
    with zipfile.ZipFile(args.gradle_distribution) as archive:
        archive.extractall(destination)
    launcher = destination / f'gradle-{GRADLE}/bin/gradle'
    launcher.chmod(0o755)
    return launcher


def tool_versions(args, ndk, launcher):
    java = checked([str(args.java_home / 'bin/javac'), '-version']).splitlines()[-1]
    env = os.environ | {'JAVA_HOME': str(args.java_home),
                        'GRADLE_USER_HOME': str(args.work / 'gradle-home')}
    gradle = subprocess.check_output([str(launcher), '--version'], env=env, text=True)
    if java != f'javac {JAVA}' or f'Gradle {GRADLE}\n' not in gradle:
        raise RuntimeError(f'Expected javac {JAVA} and Gradle {GRADLE}')
    props = (ndk / 'source.properties').read_text(encoding='utf-8').splitlines()
    if f'Pkg.Revision = {NDK_REVISION}' not in props:
        raise RuntimeError(f'Expected Android NDK {NDK_REVISION}')
    for path in ('platforms/android-35/android.jar', f'build-tools/{BUILD_TOOLS}/aapt',
                 f'build-tools/{BUILD_TOOLS}/apksigner'):
        if not (args.sdk / path).is_file():
            raise RuntimeError(f'Missing required SDK input {path}')
    versions = {'javac': java, 'gradle': GRADLE, 'ndk': NDK_REVISION, 'sdkPlatform': 35,
                'buildTools': BUILD_TOOLS, 'gradleDistributionSha256': GRADLE_SHA256,
                'javaReleaseSha256': digest(args.java_home / 'release'),
                'androidJarSha256': digest(args.sdk / 'platforms/android-35/android.jar'),
                'ndkSourcePropertiesSha256': digest(ndk / 'source.properties')}
    for name in ('meson', 'ninja', 'make', 'nasm', 'gperf', 'pkg-config', 'python3', 'git'):
        versions[name] = checked([name, '--version']).splitlines()[0]
    if versions['meson'] != MESON:
        raise RuntimeError(f'Expected Meson {MESON} for the locked Fontconfig source')
    return versions


def build(args):
    commit = checked(['git', 'rev-parse', 'HEAD'])
    tree = checked(['git', 'rev-parse', 'HEAD^{tree}'])
    if args.commit != commit or checked(['git', 'status', '--porcelain=v1', '--untracked-files=all']):
        raise RuntimeError('Pass the full HEAD SHA of a clean checkout')
    if args.work.exists() or args.work.is_relative_to(REPO):
        raise RuntimeError('Build directory must be new and outside the checkout')
    ndk = args.sdk / 'ndk' / NDK_REVISION
    args.work.mkdir(mode=0o700)
    gradle = install_gradle(args)
    evidence = args.work / 'evidence'
    evidence.mkdir()
    scratch = args.work / 'tmp'
    scratch.mkdir()
    env = os.environ | {'LC_ALL': 'C.UTF-8', 'TZ': 'UTC', 'TMPDIR': str(scratch),
                        'cores': str(args.jobs), 'STAGE01_JOBS': str(args.jobs),
                        'STAGE01_NATIVE': '1', 'JAVA_HOME': str(args.java_home),
                        'GRADLE_USER_HOME': str(args.work / 'gradle-home'),
                        'SOURCE_DATE_EPOCH': checked(['git', 'show', '-s', '--format=%ct', commit])}
    for key in ('ANDROID_SIGNING_KEY', 'ANDROID_SIGNING_ALIAS', 'PREFIX32', 'PREFIX64',
                'PREFIX_X8', 'PREFIX_X86', 'PREFIX_X64', 'NASPLAYER_TEST_SEAMS', 'GRADLE_OPTS'):
        env.pop(key, None)
    source = args.work / 'source'
    export_source(source, commit)
    app = source / APP
    scripts = app / 'buildscripts'
    include = scripts / 'include'
    config = json.loads((include / 'stage01-contract.json').read_text())
    roles = args.roles or list(config['roles'])
    if len(set(roles)) != len(roles) or any(role not in config['roles'] for role in roles):
        raise RuntimeError('Provide unique roles from the build contract')
    if config['abi'] != 'x86_64':
        raise RuntimeError('This build entry supports only the x86_64 Redroid pilot')
    identity = {'commit': commit, 'tree': tree, 'contractSha256': digest(include / 'stage01-contract.json')}
    write_json(evidence / 'build-inputs.json', {
        'source': identity, 'roles': roles, 'toolchain': tool_versions(args, ndk, gradle),
        'nativeSourceLockSha256': digest(include / 'stage01-sources.json'),
        'vaapiSourceLockSha256': digest(include / 'stage01-vaapi-inputs.json'),
        'mpvPatchSha256': digest(source / MPV_PATCH),
        'libsmb2ArchiveSha256': digest(app / 'app/src/main/jni/smb2/lib/libsmb2.a'),
    })
    sdk_dir = scripts / 'sdk'
    sdk_dir.mkdir()
    (sdk_dir / 'android-sdk-linux').symlink_to(args.sdk, target_is_directory=True)
    (sdk_dir / 'android-ndk-r29').symlink_to(ndk, target_is_directory=True)
    for script in (scripts / 'scripts').glob('*.sh'):
        script.chmod(0o755)
    run([sys.executable, include / 'stage01-sources.py', '--downloads', args.downloads,
         '--deps', scripts / 'deps', '--jars', app / 'app/libs'], app, env, evidence, 'sources')
    mpv = scripts / 'deps/mpv'
    run(['git', 'apply', '--check', source / MPV_PATCH], mpv, env, evidence, 'mpv-patch-check')
    run(['git', 'apply', source / MPV_PATCH], mpv, env, evidence, 'mpv-patch')
    prefix = scripts / 'prefix/x86_64'
    run(['bash', include / 'stage01-vaapi.sh', ndk, prefix, args.work / 'vaapi'],
        app, env, evidence, 'vaapi')
    run(['bash', '-e', scripts / 'buildall.sh', '--arch', 'x86_64', 'mpv'],
        scripts, env, evidence, 'native-mpv')
    failures = []
    for role in roles:
        output = args.work / role
        cmd = [sys.executable, include / 'stage01-package.py', '--sdk', args.sdk, '--ndk', ndk,
               '--gradle', gradle, '--java-home', args.java_home, '--work', output,
               '--role', role, '--jobs', str(args.jobs)]
        if args.test_android_unit and role == 'QaSeam':
            cmd.append('--test-android-unit')
        try:
            run(cmd, app, env, evidence, f'package-{role}')
            verify_package(app, output, role, identity, args.sdk, ndk, evidence, env)
        except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
            print(f'{role}: {error}', file=sys.stderr)
            failures.append(role)
    if checked(['git', 'rev-parse', 'HEAD']) != commit or checked(['git', 'status', '--porcelain=v1']):
        raise RuntimeError('Checkout identity changed during the build')
    if failures:
        raise RuntimeError(f'Failed build or provenance verification for {", ".join(failures)}')


def verify_package(app, output, role, identity, sdk, ndk, evidence, env):
    package_results = output / 'package-results.json'
    package = json.loads(package_results.read_text(encoding='utf-8'))
    rows = package['apkResults']
    if package['status'] != 'PASS' or len(rows) != 2:
        raise ValueError(f'Missing passing package results for {role}')
    verifier = app / 'buildscripts/include/stage01-apk.py'
    readelf = ndk / 'toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf'
    record = {'schemaVersion': 1, 'source': identity,
              'inputsSha256': digest(evidence / 'build-inputs.json'),
              'packageResultsSha256': digest(package_results), 'releaseEligible': False}
    pending = []
    with tempfile.TemporaryDirectory(prefix='.receipts-', dir=output) as staging:
        for row in rows:
            apk = output / row['path']
            receipt = output / f'{apk.stem}.receipt.json'
            staged_receipt = Path(staging) / f'{apk.stem}.json'
            write_json(staged_receipt, record | {'artifact': row['inspection']})
            verifier_command = [sys.executable, '-B', verifier, 'verify']
            options = ['--receipt-sha256', digest(staged_receipt), '--source-commit', identity['commit'],
                       '--source-tree', identity['tree'], '--contract', verifier.with_name('stage01-contract.json'),
                       '--role', role, '--apk', apk, '--metadata', output / row['metadataPath'],
                       '--native-output', output / 'jni-libs', '--build-tools', sdk / 'build-tools' / BUILD_TOOLS,
                       '--readelf', readelf]
            if signer := package.get('testCertificateSha256'):
                options.extend(['--test-signer-sha256', signer])
            if test_apk := package.get('androidTestArtifact'):
                options.extend(['--test-apk', output / test_apk['path'],
                                '--test-metadata', output / test_apk['metadataPath']])
            step = f'{role}-{apk.stem}'
            run([*verifier_command, '--receipt', staged_receipt, *options], app, env, evidence, f'check-{step}')
            recheck = [*verifier_command, '--receipt', receipt, *options]
            pending.append((staged_receipt, receipt, step, recheck))

        for staged_receipt, receipt, step, recheck in pending:
            staged_receipt.replace(receipt)
            write_json(evidence / f'verify-{step}.json', {
                'argv': list(map(str, recheck)), 'cwd': str(app), 'executedCheck': f'check-{step}.json',
            })


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('work', 'sdk', 'java-home', 'gradle-distribution', 'downloads'):
        parser.add_argument(f'--{name}', type=lambda value: Path(value).expanduser().resolve(), required=True)
    parser.add_argument('--commit', required=True)
    parser.add_argument('--role', dest='roles', action='append')
    parser.add_argument('--jobs', type=int, default=4)
    parser.add_argument('--test-android-unit', action='store_true')
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error('--jobs must be positive')
    try:
        build(args)
    except (OSError, RuntimeError, subprocess.CalledProcessError, ValueError, KeyError) as error:
        parser.exit(1, f'Stage 1 build failed: {error}\n')


if __name__ == '__main__':
    main()
