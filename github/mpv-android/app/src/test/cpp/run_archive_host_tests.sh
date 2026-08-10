#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
app_root=$(cd "$script_dir/../../.." && pwd)
filter=""
if [[ "${1:-}" == "--filter" ]]; then
    filter="${2:-}"
fi

work=$(mktemp -d /tmp/v19-archive-host.XXXXXX)
cleanup() {
    rm -rf -- "$work"
}
trap cleanup EXIT

mkdir -p "$work/jni" "$work/tests" "$work/bin"
cp -a "$app_root/src/main/jni/." "$work/jni/"
cp -a "$script_dir/." "$work/tests/"

cxxflags=(
    -std=c++11 -Wall -Wextra -Werror -pthread
    -fsanitize=address,undefined -fno-omit-frame-pointer
    -I"$work/jni" -I"$work/jni/smb2/include"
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
    "$work/jni/archive_smb_io.cpp"
run_test archive_volume_transaction \
    "$work/tests/archive_volume_transaction_test.cpp" \
    "$work/jni/archive_volume_transaction.cpp"
run_test smb_directory_handle_guard \
    "$work/tests/smb_directory_handle_guard_test.cpp" \
    "$work/jni/smb_directory_handle_guard.cpp"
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
        "$work/jni/archive_smb_io.cpp" "$work/jni/archive_7zip_guids.cpp" \
        "$archive_exports_object" "$sevenzip_register_object" \
        "$zip_register_object" \
        "$copy_register_object" "$lzma_register_object" "$lzma2_register_object" \
        "$work/libsevenzip-host.a" -ldl
fi

run_test archive_password_security \
    "$work/tests/archive_password_security_test.cpp" "$work/jni/archive_extract.cpp"
