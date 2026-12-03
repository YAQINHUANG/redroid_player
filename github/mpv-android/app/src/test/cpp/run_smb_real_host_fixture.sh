#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
app_root=$(cd "$script_dir/../../.." && pwd)
native_prefix="$app_root/../buildscripts/prefix/x86_64"
if [[ ! -f "$native_prefix/manifest.json" ]]; then
    echo 'Run scripts/fetch-native-deps.sh before running the Samba fixture.' >&2
    exit 2
fi
libsmb2_commit=$(python3 - "$native_prefix/manifest.json" <<'PY'
import json
import re
import sys

with open(sys.argv[1], encoding="utf-8") as file:
    commit = json.load(file)["sources"]["libsmb2"]["commit"]
if not re.fullmatch(r"[a-fA-F0-9]{40}", commit):
    sys.exit("The native dependency manifest must pin the libsmb2 commit.")
print(commit.lower())
PY
)
evidence=$(mktemp -d "${TMPDIR:-/tmp}/redroid-smb-fixture-log.XXXXXX")
work=$(mktemp -d "${TMPDIR:-/tmp}/redroid-smb-fixture.XXXXXX")
smb_root="$work/share"
smb_conf="$work/smb.conf"
smb_log="$evidence/smbd.log"
smb_pid=""
smb_start=""
logger_pid=""
exec {runner_stdout}>&1 {runner_stderr}>&2

owned_smbd_alive() {
    [[ -n "$smb_pid" && -n "$smb_start" && -r "/proc/$smb_pid/stat" ]] || return 1
    [[ $(awk '{print $22}' "/proc/$smb_pid/stat") == "$smb_start" ]] || return 1
    [[ $(awk '{print $3}' "/proc/$smb_pid/stat") != "Z" ]]
}

cleanup() {
    local first_status=$?
    trap - EXIT
    set +e
    if owned_smbd_alive; then
        kill "$smb_pid" 2>/dev/null || true
        for _ in {1..20}; do
            owned_smbd_alive || break
            sleep 0.05
        done
    fi
    if owned_smbd_alive; then
        printf 'SMB_FIXTURE_OWNED_PROCESS_RESIDUAL=%s\n' "$smb_pid" >&2
        if [[ "$first_status" -eq 0 ]]; then first_status=1; fi
    else
        if [[ -n "$smb_pid" ]]; then wait "$smb_pid" 2>/dev/null || true; fi
    fi
    # 先关闭日志管道的全部写端，再等待本次日志进程，避免等待自身持有的管道。
    exec 1>&"$runner_stdout" 2>&"$runner_stderr"
    exec {runner_stdout}>&- {runner_stderr}>&-
    local logger_status=0
    if [[ -n "$logger_pid" ]]; then
        wait "$logger_pid"
        logger_status=$?
    fi
    if [[ "$logger_status" -ne 0 ]]; then
        printf 'SMB_FIXTURE_LOGGER_FAILED=%s\n' "$logger_status" >&2
        if [[ "$first_status" -eq 0 ]]; then first_status=$logger_status; fi
    fi
    if [[ "$first_status" -eq 0 ]] && ! rm -rf -- "$work"; then first_status=1; fi
    if [[ -e "$work" ]]; then printf 'SMB_FIXTURE_RESIDUAL=%s\n' "$work" >&2; fi
    if ! printf 'status=%s\nlogger_status=%s\nwork=%s\nevidence=%s\n' "$first_status" "$logger_status" "$work" "$evidence" > "$evidence/result.txt"; then
        if [[ "$first_status" -eq 0 ]]; then first_status=1; fi
    fi
    exit "$first_status"
}
trap cleanup EXIT

exec > >(tee "$evidence/runner.log") 2>&1
logger_pid=$!
printf 'SMB_FIXTURE_EVIDENCE=%s\n' "$evidence"

# The Android archive uses bionic's addrinfo ABI. Build the pinned source in the
# fixture directory for glibc without relying on a sibling checkout.
libsmb2_source="$work/libsmb2-source"
git init --quiet "$libsmb2_source"
git -C "$libsmb2_source" fetch --quiet --depth=1 https://github.com/sahlberg/libsmb2.git "$libsmb2_commit"
test "$(git -C "$libsmb2_source" rev-parse FETCH_HEAD)" = "$libsmb2_commit"
git -C "$libsmb2_source" checkout --quiet --detach FETCH_HEAD
printf 'SMB_FIXTURE_LIBSMB2_COMMIT=%s\n' "$libsmb2_commit"

mkdir -p "$work/temp"
export TMPDIR="$work/temp"
export TMP="$TMPDIR"
export TEMP="$TMPDIR"
mkdir -p "$smb_root/media/empty-dir" "$smb_root/media/nonempty-dir"
printf 'fixture-content\n' > "$smb_root/media/file.txt"
printf 'child-content\n' > "$smb_root/media/nonempty-dir/child.txt"
chmod -R a+rwx "$smb_root"

cat > "$smb_conf" <<EOF
[global]
    server role = standalone server
    security = user
    map to guest = Bad User
    guest account = $(id -un)
    smb ports = 1445
    interfaces = 127.0.0.1
    bind interfaces only = yes
    disable netbios = yes
    server min protocol = SMB2
    log level = 0
    log file = $smb_log
    pid directory = $work/pid
    private dir = $work/private
    state directory = $work/state
    cache directory = $work/cache
    lock directory = $work/lock
    ncalrpc dir = $work/ncalrpc

[fixture]
    path = $smb_root
    read only = no
    guest ok = yes
    force user = $(id -un)
    nt acl support = no
    force create mode = 0666
    force directory mode = 0777
    create mask = 0666
    directory mask = 0777
EOF

mkdir -p "$work/pid" "$work/private" "$work/state" "$work/cache" "$work/lock" "$work/ncalrpc"
testparm -s "$smb_conf" >/dev/null
command -v ss >/dev/null
if ss -H -ltn 'sport = :1445' | grep -q .; then
    echo 'SMB_FIXTURE_FAIL port 1445 already has a listener' >&2
    exit 1
fi
setsid --wait smbd -F --no-process-group --debug-stdout -s "$smb_conf" >"$smb_log" 2>&1 &
smb_pid=$!
smb_start=$(awk '{print $22}' "/proc/$smb_pid/stat")

ready=0
for _ in $(seq 1 50); do
    if ! owned_smbd_alive; then break; fi
    if smbclient "//127.0.0.1/fixture" -p 1445 -N -c 'ls' >/dev/null 2>&1; then
        ready=1
        break
    fi
    sleep 0.1
done
if [[ "$ready" != "1" ]]; then
    sed -n '1,160p' "$smb_log" >&2 || true
    echo 'SMB_FIXTURE_FAIL smbd did not become ready' >&2
    exit 1
fi

mkdir -p "$work/jni" "$work/host_include" "$work/bin"
cp -a "$app_root/src/main/jni/." "$work/jni/"
cp -a "$script_dir/host_include/." "$work/host_include/"

libsmb2_build="$work/libsmb2-build"
cmake -S "$libsmb2_source" -B "$libsmb2_build" \
    -DBUILD_SHARED_LIBS=OFF \
    -DENABLE_LIBKRB5=OFF \
    -DENABLE_GSSAPI=OFF \
    -DENABLE_EXAMPLES=OFF \
    -DCMAKE_BUILD_TYPE=RelWithDebInfo >/dev/null
cmake --build "$libsmb2_build" --parallel 2 >/dev/null
libsmb2_archive="$libsmb2_build/lib/libsmb2.a"
test -f "$libsmb2_archive"

cxxflags=(
    -std=c++11 -Wall -Wextra -Werror -pthread
    -fsanitize=address,undefined -fno-omit-frame-pointer
    -ffunction-sections -fdata-sections
    -DNASPLAYER_HOST_TEST=1
    -I"$native_prefix/include" -I"$work/host_include" -I"$work/jni" -I"$work/jni/smb2/include"
)

g++ "${cxxflags[@]}" \
    "$script_dir/smb_stream_real_samba_test.cpp" \
    "$script_dir/smb2_android_compat_host.cpp" \
    "$work/jni/smb_stream.cpp" "$work/jni/smb_root_path_guard.cpp" \
    "$work/jni/smb_error_mapping.cpp" "$work/jni/smb_text_codec.cpp" \
    "$work/jni/smb_trash_delete.cpp" "$work/jni/archive_smb_io.cpp" \
    "$libsmb2_archive" \
    -l:libcrypto.so.3 -l:libssl.so.3 -lz -ldl \
    -Wl,--gc-sections \
    -Wno-error=unused-parameter -Wno-error=type-limits \
    -o "$work/bin/smb_real_samba"

ASAN_OPTIONS="${ASAN_OPTIONS:-detect_leaks=1}" \
    "$work/bin/smb_real_samba" 127.0.0.1 1445 fixture
