#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
app_root=$(cd "$script_dir/../../.." && pwd)
work=$(mktemp -d /tmp/v19-smb-real-host.XXXXXX)
smb_root="$work/share"
smb_conf="$work/smb.conf"
smb_log="$work/smbd.log"
smb_pid=""

cleanup() {
    if [[ -n "$smb_pid" ]] && kill -0 "$smb_pid" 2>/dev/null; then
        kill "$smb_pid" 2>/dev/null || true
        for _ in $(seq 1 20); do
            kill -0 "$smb_pid" 2>/dev/null || break
            sleep 0.05
        done
    fi
    rm -rf -- "$work"
}
trap cleanup EXIT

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
setsid --wait smbd -F --no-process-group --debug-stdout -s "$smb_conf" >"$smb_log" 2>&1 &
smb_pid=$!

ready=0
for _ in $(seq 1 50); do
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

# Android 版 libsmb2 使用 bionic 的 addrinfo ABI，不能直接链接到 glibc Host
# 测试进程；使用仓库源码在临时目录构建 Host 版，保持被测 Native 代码不变。
libsmb2_source="$app_root/../../libsmb2"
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
    -I"$work/host_include" -I"$work/jni" -I"$work/jni/smb2/include"
    -I"$app_root/../../libmpv/include"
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
