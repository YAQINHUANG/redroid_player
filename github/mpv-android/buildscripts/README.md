# Building

Compiling the native parts is a process separate from Gradle and the app won't work if you skip this.

This process is supported on Linux and macOS. Windows (or WSL) will **not** work.

## Download dependencies

`download.sh` will take care of installing the Android SDK, NDK and downloading the sources.

If you're running on Debian/Ubuntu or RHEL/Fedora it will also install the necessary dependencies for you.

```sh
./download.sh
```

If you already have the Android SDK installed you can symlink `android-sdk-linux` to your SDK root
before running the script and the necessary SDK packages will still be installed.

A matching NDK version (inside the SDK) will be picked up automatically or downloaded and installed otherwise.

## Build

```sh
./buildall.sh
```

Run `buildall.sh` with `--clean` to clean the build directories before building.
For a guaranteed clean build also run `rm -rf prefix` beforehand.

By default this will build only for 32-bit ARM (`armv7l`).
You probably want to build for AArch64 too, and perhaps Intel x86.

To do this run one (or more) of these commands **before** ./buildall.sh:
```sh
./buildall.sh --arch arm64 mpv
./buildall.sh --arch x86 mpv
./buildall.sh --arch x86_64 mpv
```

# Developing

## Getting logs

```sh
adb logcat # get all logs, useful when drivers/vendor libs output to logcat
adb logcat -s mpv # get only mpv logs
```

## Rebuilding a single component

If you've made changes to a single component (e.g. ffmpeg or mpv) and want a new build you can of course just run ./buildall.sh but it's also possible to just build a single component like this:

```sh
./buildall.sh -n ffmpeg
# optional: add --clean to build from a clean state
```

Note that you might need to rebuild for other architectures (`--arch`) too depending on your device.

Afterwards, build mpv-android and install the apk:

```sh
./buildall.sh -n
adb install -r ../app/build/outputs/apk/default/debug/app-default-universal-debug.apk
```

## Using Android Studio

You can use Android Studio to develop the Java part of the codebase. Before using it, make sure to build the project at least once by following the steps in the **Build** section.

You should point Android Studio to existing SDK installation at `mpv-android/buildscripts/sdk/android-sdk-linux`.
Then click "Open an existing Android Studio project" and select `mpv-android`.

Note that if you build from Android Studio only the Java/Kotlin part will be built.
If you make any changes to libraries (ffmpeg, mpv, ...) or mpv-android native code (`app/src/main/jni/*`), first rebuild native code with:

```sh
./buildall.sh -n
```

then build the project from Android Studio.

## Stage 1 Linux test build (Redroid x86_64)

Use this entry for a clean committed source, the current Redroid x86_64 pilot,
and the three roles in `include/stage01-contract.json`. `Candidate` produces a
normal test-signed Debug APK. `QaSeam` produces a test-signed app and its matching
instrumentation APK. `ReleaseCheck` produces an unsigned APK for static checks.
The ABI split and universal APK use the same x86_64 player libraries. This
contract does not cover arm64-v8a or validate 16 KiB devices.

Required tools are Linux x86_64, Python 3.12+, JDK 21.0.13, Gradle 9.3.1 binary
ZIP, Android SDK Platform 35 and Build-Tools 36.0.0, and NDK 29.0.14206865.
Native tools include Meson 1.11.2, Ninja, Make, NASM, gperf, pkg-config, a host C
compiler, Python Jinja2 and PyYAML. Put tools on `PATH` and Python modules on
its import path. The receipt records the actual versions. The build checks the
Gradle distribution SHA-256 before extracting it. Resolve standard Android
Gradle dependencies through the configured repositories. Provide writable
task storage for the SDK-independent Gradle cache and outputs. When the
environment requires a proxy, pass the existing Java proxy settings.

From the repository root, with a clean checkout and paths outside the checkout:

```sh
python3 github/mpv-android/buildscripts/include/stage01-sources.py \
  --fetch --downloads "$stage01_downloads"
python3 github/mpv-android/buildscripts/stage01-build.py \
  --commit "$(git rev-parse HEAD)" --downloads "$stage01_downloads" \
  --work "$stage01_work" --sdk "$stage01_sdk" --java-home "$stage01_jdk" \
  --gradle-distribution "$stage01_gradle_zip" --jobs 4 --test-android-unit
```

The work and fetch destinations must be new. A previously prepared download
cache can be reused by starting at the second command. Every cached Git
commit, tree, submodule origin/gitlink, archive and JAR is checked before export.
The builder then compiles the locked VA-API inputs and mpv dependency graph,
reuses the reviewed historical VA-API patch against its exact base, builds JNI
per role, and packages the selected role from that run's output. Pass `--role`
to build only the named role. Do not point the build at a previous native prefix
or APK. The signing key, if used, is generated under the role's work directory.

The build writes logs and input identities in `evidence/`, per-role result
files beside the role outputs, and a receipt for each APK output. Each receipt
binds the source commit/tree and contract to the observed APK, signer policy,
native files, ABI and version. For an independent recheck, take the expected
commit/tree and receipt SHA-256 from the reviewed evidence, then repeat the
`verify` command recorded in `evidence/verify-*.json`. `inspect` alone reports
only the bytes it reads. A repeat build creates a new test certificate and a
new receipt. The workflow establishes repeatable build inputs and independently
checkable outputs, and does not promise bit-identical signed APKs.

The pinned public Redroid iHD and igdgmm payloads match their historical input
digests. They still need Android runtime validation, including playback and VA-API.
The historical Windows build scripts and frozen receipts remain available for
replaying their own older inputs. This Linux entry does not assert that those
Windows input packages or the historical offline Android closure were recovered.
