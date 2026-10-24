#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
app_root=$(cd "$script_dir/../../.." && pwd)
filter=""
if [[ "${1:-}" == "--filter" ]]; then
    filter="${2:-}"
fi

project_tmp=$(cd "$app_root/../../.." && pwd)/tmp/data
mkdir -p "$project_tmp"
work=$(mktemp -d "$project_tmp/v19-archive-host.XXXXXX")
cleanup() {
    local first_status=$?
    trap - EXIT
    if ! rm -rf -- "$work"; then
        if [[ "$first_status" -eq 0 ]]; then first_status=1; fi
    fi
    exit "$first_status"
}
trap cleanup EXIT

mkdir -p "$work/jni" "$work/tests" "$work/bin" "$work/temp"
export TMPDIR="$work/temp"
export TMP="$TMPDIR"
export TEMP="$TMPDIR"
cp -a "$app_root/src/main/jni/." "$work/jni/"
cp -a "$script_dir/." "$work/tests/"
cp -a "$script_dir/host_include" "$work/host_include"

cxxflags=(
    -std=c++11 -Wall -Wextra -Werror -pthread
    -fsanitize=address,undefined -fno-omit-frame-pointer
    -ffunction-sections -fdata-sections
    -DNASPLAYER_HOST_TEST=1
    -I"$work/host_include" -I"$work/jni" -I"$work/jni/smb2/include"
    -I"$app_root/../../libmpv/include"
)

run_test() {
    local name="$1"
    shift
    if [[ -n "$filter" && "$name" != *"$filter"* ]]; then
        return
    fi
    g++ "${cxxflags[@]}" "$@" -o "$work/bin/$name"
    ASAN_OPTIONS=detect_leaks=1 "$work/bin/$name"
    printf 'HOST_PASS %s\n' "$name"
}

run_test archive_smb_io \
    "$work/tests/archive_smb_io_test.cpp" "$work/jni/archive_smb_io.cpp"
run_test archive_transaction \
    "$work/tests/archive_transaction_test.cpp" \
    "$work/jni/archive_transaction.cpp" "$work/jni/archive_sha256.cpp" \
    "$work/jni/smb_directory_handle_guard.cpp" \
    "$work/jni/archive_smb_io.cpp"
run_test archive_volume_transaction \
    "$work/tests/archive_volume_transaction_test.cpp" \
    "$work/jni/archive_volume_transaction.cpp"
run_test smb_directory_handle_guard \
    "$work/tests/smb_directory_handle_guard_test.cpp" \
    "$work/jni/smb_directory_handle_guard.cpp"
run_test smb_root_path_guard \
    "$work/tests/smb_root_path_guard_test.cpp" "$work/jni/smb_root_path_guard.cpp"
run_test smb_trash_delete \
    "$work/tests/smb_trash_delete_test.cpp" "$work/jni/smb_trash_delete.cpp"
run_test thumbnail_cancel_state \
    "$work/tests/thumbnail_cancel_state_test.cpp"
run_test smb_stream_generation_session \
    "$work/tests/smb_stream_generation_session_test.cpp" \
    "$work/tests/smb2_android_compat_host.cpp" \
    "$work/jni/smb_stream.cpp" "$work/jni/smb_root_path_guard.cpp" \
    "$work/jni/smb_error_mapping.cpp" "$work/jni/smb_text_codec.cpp" \
    "$work/jni/smb_trash_delete.cpp" "$work/jni/archive_smb_io.cpp" \
    "$app_root/src/main/jni/smb2/lib/libsmb2.a" -l:libcrypto.so.3 -l:libssl.so.3 -lz -ldl \
    -Wl,--gc-sections \
    -Wno-error=unused-parameter -Wno-error=type-limits
run_test thumbnail_headless_native_cancel \
    "$work/tests/thumbnail_headless_native_cancel_test.cpp" \
    "$work/tests/smb2_android_compat_host.cpp" \
    "$work/jni/thumbnail_headless.cpp" "$work/jni/smb_stream.cpp" \
    "$work/jni/smb_root_path_guard.cpp" "$work/jni/smb_error_mapping.cpp" \
    "$work/jni/smb_text_codec.cpp" "$work/jni/smb_trash_delete.cpp" \
    "$work/jni/archive_smb_io.cpp" \
    "$app_root/src/main/jni/smb2/lib/libsmb2.a" \
    -l:libcrypto.so.3 -l:libssl.so.3 -lz -ldl \
    -Wl,--gc-sections \
    -Wl,--wrap=smb2_pread -Wl,--wrap=smb2_get_error \
    -Wno-error=unused-parameter -Wno-error=unused-variable \
    -Wno-error=type-limits
run_test archive_recovery_marker \
    "$work/tests/archive_recovery_marker_test.cpp" \
    "$work/jni/archive_recovery_marker.cpp" "$work/jni/archive_sha256.cpp"
run_test smb_error_mapping \
    "$work/tests/smb_error_mapping_test.cpp" "$work/jni/smb_error_mapping.cpp"
run_test smb_text_codec \
    "$work/tests/smb_text_codec_test.cpp" "$work/jni/smb_text_codec.cpp"
run_test smb_text_file \
    "$work/tests/smb_text_file_test.cpp" "$work/jni/smb_text_file.cpp" \
    "$work/jni/archive_transaction.cpp" "$work/jni/archive_sha256.cpp" \
    "$work/jni/smb_directory_handle_guard.cpp" \
    "$work/jni/archive_smb_io.cpp"

if [[ -z "$filter" || "archive_compress" == *"$filter"* || "archive_inspect" == *"$filter"* ]]; then
    sevenzip_root="$work/jni/third_party/7zip"
    sevenzip_objects="$work/sevenzip-objects"
    mkdir -p "$sevenzip_objects"
    common_sources=(
        CRC.cpp CrcReg.cpp DynLimBuf.cpp IntToString.cpp LzFindPrepare.cpp
        Md5Reg.cpp MyMap.cpp MyString.cpp MyVector.cpp MyWindows.cpp MyXml.cpp
        NewHandler.cpp Sha1Prepare.cpp Sha1Reg.cpp Sha256Prepare.cpp Sha256Reg.cpp
        Sha3Reg.cpp Sha512Prepare.cpp Sha512Reg.cpp StringConvert.cpp StringToInt.cpp
        UTFConvert.cpp Wildcard.cpp Xxh64Reg.cpp XzCrc64Init.cpp XzCrc64Reg.cpp
    )
    windows_sources=(
        FileDir.cpp FileFind.cpp FileIO.cpp FileName.cpp PropVariant.cpp
        PropVariantConv.cpp PropVariantUtils.cpp System.cpp TimeUtils.cpp
    )
    for source_name in "${common_sources[@]}"; do
        source="$sevenzip_root/CPP/Common/$source_name"
        relative="${source#$sevenzip_root/}"
        object="$sevenzip_objects/${relative%.*}.o"
        mkdir -p "$(dirname "$object")"
        g++ -std=c++11 -Wall -Wextra -Werror -DZ7_ST -D_FILE_OFFSET_BITS=64 \
            -D_LARGEFILE_SOURCE -I"$sevenzip_root" -pthread -c "$source" -o "$object"
    done
    for source_name in "${windows_sources[@]}"; do
        source="$sevenzip_root/CPP/Windows/$source_name"
        relative="${source#$sevenzip_root/}"
        object="$sevenzip_objects/${relative%.*}.o"
        mkdir -p "$(dirname "$object")"
        g++ -std=c++11 -Wall -Wextra -Werror -DZ7_ST -D_FILE_OFFSET_BITS=64 \
            -D_LARGEFILE_SOURCE -I"$sevenzip_root" -pthread -c "$source" -o "$object"
    done
    while IFS= read -r -d '' source; do
        relative="${source#$sevenzip_root/}"
        object="$sevenzip_objects/${relative%.*}.o"
        mkdir -p "$(dirname "$object")"
        g++ -std=c++11 -Wall -Wextra -Werror -DZ7_ST -D_FILE_OFFSET_BITS=64 \
            -D_LARGEFILE_SOURCE -I"$sevenzip_root" -pthread -c "$source" -o "$object"
    done < <(
        find "$sevenzip_root/CPP/7zip/Common" "$sevenzip_root/CPP/7zip/Compress" \
            "$sevenzip_root/CPP/7zip/Crypto" "$sevenzip_root/CPP/7zip/Archive/Common" \
            "$sevenzip_root/CPP/7zip/Archive/7z" "$sevenzip_root/CPP/7zip/Archive/Zip" \
            -maxdepth 1 -type f -name '*.cpp' \
            ! -name 'DllExports.cpp' ! -name 'DllExportsCompress.cpp' \
            ! -name 'DllExports2Compress.cpp' ! -name 'Out.cpp' ! -name 'Update.cpp' \
            -print0
        printf '%s\0' "$sevenzip_root/CPP/7zip/Archive/ArchiveExports.cpp"
    )
    while IFS= read -r -d '' source; do
        relative="${source#$sevenzip_root/}"
        object="$sevenzip_objects/${relative%.*}.o"
        mkdir -p "$(dirname "$object")"
        gcc -std=c99 -Wall -Wextra -Werror -D_POSIX_C_SOURCE=200112L -D_FILE_OFFSET_BITS=64 \
            -D_LARGEFILE_SOURCE -I"$sevenzip_root" -pthread -c "$source" -o "$object"
    done < <(find "$sevenzip_root/C" -maxdepth 1 -type f -name '*.c' -print0)
    mapfile -d '' sevenzip_object_files < <(find "$sevenzip_objects" -type f -name '*.o' -print0)
    ar rcs "$work/libsevenzip-host.a" "${sevenzip_object_files[@]}"
    archive_exports_object="$sevenzip_objects/CPP/7zip/Archive/ArchiveExports.o"
    sevenzip_register_object="$sevenzip_objects/CPP/7zip/Archive/7z/7zRegister.o"
    zip_register_object="$sevenzip_objects/CPP/7zip/Archive/Zip/ZipRegister.o"
    copy_register_object="$sevenzip_objects/CPP/7zip/Compress/CopyRegister.o"
    lzma_register_object="$sevenzip_objects/CPP/7zip/Compress/LzmaRegister.o"
    lzma2_register_object="$sevenzip_objects/CPP/7zip/Compress/Lzma2Register.o"
    run_test archive_compress \
        "$work/tests/archive_compress_test.cpp" \
        "$work/jni/archive_7zip_create.cpp" "$work/jni/archive_extract.cpp" \
        "$work/jni/archive_7zip_guids.cpp" "$archive_exports_object" \
        "$sevenzip_register_object" "$copy_register_object" "$lzma_register_object" \
        "$lzma2_register_object" \
        "$work/libsevenzip-host.a" -ldl
    run_test archive_inspect \
        "$work/tests/archive_inspect_test.cpp" \
        "$work/jni/archive_7zip_bridge.cpp" "$work/jni/archive_extract.cpp" \
        "$work/jni/archive_transaction.cpp" "$work/jni/archive_sha256.cpp" \
        "$work/jni/archive_smb_io.cpp" "$work/jni/smb_directory_handle_guard.cpp" \
        "$work/jni/archive_7zip_guids.cpp" \
        "$archive_exports_object" "$sevenzip_register_object" \
        "$zip_register_object" \
        "$copy_register_object" "$lzma_register_object" "$lzma2_register_object" \
        "$work/libsevenzip-host.a" -ldl
fi

run_test archive_password_security \
    "$work/tests/archive_password_security_test.cpp" "$work/jni/archive_extract.cpp"
