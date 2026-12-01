#!/usr/bin/env python3
"""Build and inspect one stage 1 Android role in its own output directory."""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path


INIT_SCRIPT = """gradle.beforeProject { p ->
    def roleWork = new File(System.getenv('STAGE01_ROLE_WORK'))
    def projectPath = p.path == ':' ? 'root' : p.path.substring(1).replace(':', '/')
    p.layout.buildDirectory.set(new File(roleWork, 'gradle-build/' + projectPath))
    def testKeystore = System.getenv('STAGE01_TEST_KEYSTORE')
    if (testKeystore != null) {
        p.plugins.withId('com.android.application') {
            p.android.signingConfigs.debug.storeFile = new File(testKeystore)
        }
    }
}
"""


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def load_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def safe_argv(argv):
    return [
        '<temporary-test-password>' if index and argv[index - 1] in ('-storepass', '-keypass') else value
        for index, value in enumerate(argv)
    ]


class RoleBuild:
    def __init__(self, args):
        self.args = args
        self.work = args.work.resolve()
        self.project = Path.cwd()
        self.contract_path = self.project / 'buildscripts/include/stage01-contract.json'
        self.contract = load_json(self.contract_path)
        self.role = self.contract['roles'][args.role]
        self.abi = self.contract['abi']
        if self.contract['schemaVersion'] != 1 or self.abi != 'x86_64':
            raise ValueError('Unsupported stage 1 contract or native ABI')
        self.work.mkdir(parents=True, exist_ok=False)
        self.native_output = self.work / 'jni-libs'
        self.build_tools = args.sdk / 'build-tools' / args.build_tools_version
        self.readelf = args.ndk / 'toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf'
        self.results = {
            'schemaVersion': 1,
            'role': args.role,
            'abi': self.abi,
            'commands': [],
            'apkResults': [],
            'androidUnitTests': {'status': 'NOT_RUN'},
        }

    def run(self, name, argv, env=None, output_suffix=None):
        argv = list(map(str, argv))
        started = time.monotonic()
        log = self.work / (name + '.log')
        output = self.work / (name + output_suffix) if output_suffix else log
        print(f'[{self.args.role}] {name}', flush=True)
        with log.open('xb') as log_stream:
            if output_suffix:
                with output.open('xb') as output_stream:
                    completed = subprocess.run(argv, env=env, stdout=output_stream, stderr=log_stream)
            else:
                completed = subprocess.run(argv, env=env, stdout=log_stream, stderr=subprocess.STDOUT)
        self.results['commands'].append({
            'argv': safe_argv(argv),
            'exitCode': completed.returncode,
            'seconds': round(time.monotonic() - started, 2),
            'log': log.name,
            'logSha256': sha256(log),
        })
        completed.check_returncode()
        return output

    def native(self):
        prefix = self.project / 'buildscripts/prefix' / self.abi
        if not (prefix / 'lib/libmpv.so').is_file():
            raise ValueError(f'Missing libmpv in {prefix}; fetch the native dependencies first')
        source = self.work / 'jni-source'
        shutil.copytree(self.project / 'app/src/main/jni', source)
        seams = self.role['nativeTestSeams']
        if seams:
            for name in ('qa_seam.cpp', 'qa_seam.h'):
                shutil.copyfile(self.project / 'app/src/qa/jni' / name, source / name)
        env = os.environ.copy()
        for name in ('NDK_CCACHE', 'NDK_PROJECT_PATH', 'NDK_APPLICATION_MK', 'NASPLAYER_TEST_SEAMS'):
            env.pop(name, None)
        self.run('ndk-build', [
            self.args.ndk / 'ndk-build', '-C', source, f'-j{self.args.jobs}',
            f'APP_ABI={self.abi}', f'NDK_PROJECT_PATH={source}',
            f'APP_BUILD_SCRIPT={source / "Android.mk"}', f'NDK_APPLICATION_MK={source / "Application.mk"}',
            f'NDK_OUT={self.work / "jni-obj"}', f'NDK_LIBS_OUT={self.native_output}',
            'PREFIX32=', 'PREFIX64=', 'PREFIX_X86=', f'PREFIX_X64={prefix}',
            f'NASPLAYER_TEST_SEAMS={int(seams)}',
        ], env)
        target = self.native_output / self.abi
        required = self.contract['requiredNativeLibraries']
        if any(not (target / name).is_file() or (target / name).stat().st_size == 0 for name in required):
            raise ValueError(f'Native build did not produce {required} for {self.abi}')
        if (prefix / 'manifest.json').is_file():
            # ndk-build copies linked modules. The bundle also includes runtime libraries such as iHD.
            for item in load_json(prefix / 'manifest.json')['files']:
                library = Path(item['path'])
                if library.parent == Path('lib'):
                    shutil.copyfile(prefix / library, target / library.name)
        else:
            driver = prefix / 'lib/iHD_drv_video.so'
            if driver.is_file():
                shutil.copyfile(driver, target / driver.name)
        self.results['nativeOutputs'] = [
            {'path': str(path.relative_to(self.work)), 'sha256': sha256(path), 'bytes': path.stat().st_size}
            for path in sorted(target.glob('*.so'))
        ]

    def gradle(self):
        env = os.environ.copy()
        for name in ('ANDROID_SDK_HOME', 'ANDROID_PREFS_ROOT', 'STAGE01_TEST_KEYSTORE'):
            env.pop(name, None)
        android_home = self.work / 'android-user'
        java_user = self.work / 'java-user'
        android_home.mkdir()
        java_user.mkdir()
        env.update({
            'ANDROID_HOME': str(self.args.sdk),
            'ANDROID_SDK_ROOT': str(self.args.sdk),
            'ANDROID_USER_HOME': str(android_home),
            'JAVA_HOME': str(self.args.java_home),
            'STAGE01_ROLE_WORK': str(self.work),
            'JAVA_TOOL_OPTIONS': (env.get('JAVA_TOOL_OPTIONS', '') + f' -Duser.home="{java_user}"').strip(),
        })
        env.setdefault('GRADLE_USER_HOME', str(self.work / 'gradle-home'))
        signing = self.role['signing']
        if signing == 'test':
            keystore = self.args.debug_keystore or android_home / 'debug.keystore'
            keytool = self.args.java_home / 'bin/keytool'
            key_options = ['-keystore', keystore, '-storepass', 'android', '-alias', 'androiddebugkey']
            if self.args.debug_keystore is None:
                self.run('generate-test-keystore', [
                    keytool, '-genkeypair', *key_options, '-keypass', 'android', '-storetype', 'JKS',
                    '-dname', 'CN=Android Debug,O=Android,C=US', '-keyalg', 'RSA', '-keysize', '2048',
                    '-validity', '10000',
                ], env)
                keystore.chmod(0o600)
            cert = self.run('test-certificate', [keytool, '-exportcert', *key_options], env, output_suffix='.der')
            fingerprint = sha256(cert)
            if self.args.expected_signer_sha256 and fingerprint != self.args.expected_signer_sha256.lower():
                raise ValueError('Debug keystore certificate does not match the expected 5556 SHA-256')
            self.results['testCertificateSha256'] = fingerprint
            env['STAGE01_TEST_KEYSTORE'] = str(keystore)
        elif signing != 'unsigned':
            raise ValueError(f'Unsupported signing policy: {signing}')
        init = self.work / 'stage01-init.gradle'
        init.write_text(INIT_SCRIPT, encoding='utf-8')
        gradle = [
            self.args.gradle, '--init-script', init, '--no-daemon', '--no-build-cache',
            '--no-configuration-cache', '--console=plain', f'--max-workers={self.args.jobs}',
            '--project-cache-dir', self.work / 'project-cache',
            '-Pandroid.builder.sdkDownload=false', '-Pkotlin.compiler.execution.strategy=in-process',
            '-Porg.gradle.java.installations.auto-download=false', f'-Pstage01JniLibs={self.native_output}',
        ]
        if self.args.role == 'UnsignedCandidate':
            gradle.append('-Pstage01UnsignedDebug=true')
        if self.args.offline:
            gradle.append('--offline')
        self.run('gradle-assemble', gradle + self.role['tasks'], env)
        return gradle, env

    def metadata(self, variant):
        root = self.work / 'gradle-build/app/outputs/apk'
        matches = []
        for candidate in root.rglob('output-metadata.json'):
            document = load_json(candidate)
            if document.get('variantName') == variant:
                matches.append((candidate, document))
        if len(matches) != 1:
            raise ValueError(f'Expected one Gradle APK metadata file for {variant}, got {len(matches)}')
        return matches[0]

    def apk_path(self, metadata, element):
        name = element['outputFile']
        if name != Path(name).name or not name.endswith('.apk'):
            raise ValueError(f'Invalid APK name in metadata: {name}')
        path = metadata.parent / name
        if not path.is_file() or path.is_symlink():
            raise ValueError(f'Missing regular APK: {path}')
        return path

    def inspect(self, env):
        metadata, document = self.metadata(self.role['variant'])
        verifier = self.project / 'buildscripts/include/stage01-apk.py'
        extra = []
        if self.role['signing'] == 'test':
            extra.extend(['--test-signer-sha256', self.results['testCertificateSha256']])
        if self.role['nativeTestSeams']:
            test_metadata, test_document = self.metadata(self.role['androidTestVariant'])
            if len(test_document['elements']) != 1:
                raise ValueError('Expected one AndroidTest APK')
            test_apk = self.apk_path(test_metadata, test_document['elements'][0])
            extra.extend(['--test-apk', test_apk, '--test-metadata', test_metadata])
            self.results['androidTestArtifact'] = {
                'path': str(test_apk.relative_to(self.work)),
                'metadataPath': str(test_metadata.relative_to(self.work)),
            }
        types = sorted(element['type'] for element in document['elements'])
        if types != ['ONE_OF_MANY', 'UNIVERSAL']:
            raise ValueError(f'Expected one ABI split and one universal APK, got {types}')
        for element in document['elements']:
            apk = self.apk_path(metadata, element)
            # Stdout is JSON on success. Keep JVM informational messages out of it.
            output = self.run('inspect-' + element['type'].lower(), [
                sys.executable, '-B', verifier, 'inspect', '--contract', self.contract_path,
                '--role', self.args.role, '--apk', apk, '--metadata', metadata,
                '--native-output', self.native_output, '--build-tools', self.build_tools,
                '--readelf', self.readelf, *extra,
            ], env, output_suffix='.json')
            self.results['apkResults'].append({
                'path': str(apk.relative_to(self.work)),
                'metadataPath': str(metadata.relative_to(self.work)),
                'inspection': load_json(output),
            })

    def unit_tests(self, gradle, env):
        root = self.work / 'gradle-build/app/test-results/testDefaultQaUnitTest'
        try:
            self.run('gradle-unit-tests', gradle + [':app:testDefaultDebugUnitTest'], env)
        finally:
            reports = sorted(root.glob('TEST-*.xml'))
            totals = dict.fromkeys(('tests', 'failures', 'errors', 'skipped'), 0)
            for report in reports:
                document = ET.parse(report).getroot()
                for key in totals:
                    totals[key] += int(document.get(key, '0'))
            self.results['androidUnitTests'] = {'status': 'EXECUTED', 'suites': len(reports), **totals}
        if totals['tests'] == 0 or totals['errors'] or totals['failures']:
            raise ValueError('Android unit test reports did not show a passing test run')
        self.results['androidUnitTests']['status'] = 'PASS'

    def write_results(self):
        path = self.work / 'package-results.json'
        with path.open('x', encoding='utf-8') as output:
            json.dump(self.results, output, ensure_ascii=False, indent=2)
            output.write('\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ('ndk', 'sdk', 'gradle', 'java-home', 'work'):
        parser.add_argument('--' + arg, type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument('--role', choices=('Candidate', 'UnsignedCandidate', 'QaSeam', 'ReleaseCheck'), required=True)
    parser.add_argument('--jobs', type=int, required=True)
    parser.add_argument('--build-tools-version', default='36.0.0')
    parser.add_argument('--debug-keystore', type=lambda value: Path(value).resolve(strict=True))
    parser.add_argument('--expected-signer-sha256')
    parser.add_argument('--offline', action='store_true')
    parser.add_argument('--test-android-unit', action='store_true')
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error('--jobs must be at least 1')
    if args.debug_keystore and args.role in ('UnsignedCandidate', 'ReleaseCheck'):
        parser.error('--debug-keystore requires a signed build role')
    if args.expected_signer_sha256 and not args.debug_keystore:
        parser.error('--expected-signer-sha256 requires --debug-keystore')
    build = None
    try:
        build = RoleBuild(args)
        build.native()
        gradle, env = build.gradle()
        build.inspect(env)
        if args.test_android_unit:
            build.unit_tests(gradle, env)
        build.results['status'] = 'PASS'
        return 0
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        if isinstance(error, subprocess.CalledProcessError):
            # The command record already redacts temporary signing options.
            message = f'{Path(error.cmd[0]).name} exited {error.returncode}. See the command log.'
        else:
            message = str(error)
        if build is not None:
            build.results.update(status='FAILED', error=message)
        print(f'[{args.role}] {message}', file=sys.stderr)
        return error.returncode if isinstance(error, subprocess.CalledProcessError) else 1
    finally:
        if build is not None:
            build.write_results()


if __name__ == '__main__':
    sys.exit(main())
