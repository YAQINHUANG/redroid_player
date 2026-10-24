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
    if [[ "$first_status" -ne 0 || "$filter" == "archive_inspect" || "$filter" == "archive_qa_seam" ]]; then
        printf 'HOST_EVIDENCE work=%s exit=%s\n' "$work" "$first_status"
        exit "$first_status"
    fi
    if ! rm -rf -- "$work"; then
        if [[ "$first_status" -eq 0 ]]; then first_status=1; fi
    fi
    exit "$first_status"
}
trap cleanup EXIT
printf 'HOST_WORK %s\n' "$work"

if [[ -n "${NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT+x}" ]]; then
    if [[ "$NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT" != /* || ! -d "$NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT" ]]; then
        printf 'FORMAT_MATRIX status=FAIL reason=INVALID_INPUT_ROOT\n' >&2
        exit 2
    fi
    export NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT
fi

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
    set +e
    ASAN_OPTIONS=detect_leaks=1 UBSAN_OPTIONS=halt_on_error=1 "$work/bin/$name" 2>&1 | tee "$work/$name.log"
    local statuses=("${PIPESTATUS[@]}")
    set -e
    if [[ "${statuses[0]}" -ne 0 || "${statuses[1]}" -ne 0 ]]; then
        if [[ "$name" == "archive_inspect" ]]; then
            for id in A-H01 A-C01 A-C02 A-C04 A-C05 A-V01 A-V02 A-C03 A-C06 A-S01 A-S02; do
                if ! grep -Eq "EXTRACTION_CASE id=$id status=(PASS|FAIL|NOT_RUN)$" "$work/$name.log"; then
                    if grep -Fq "EXTRACTION_CASE id=$id status=START" "$work/$name.log"; then
                        printf 'EXTRACTION_SUPPLEMENT id=%s status=FAIL_UNTERMINATED\n' "$id"
                    else
                        printf 'EXTRACTION_SUPPLEMENT id=%s status=NOT_RUN\n' "$id"
                    fi
                fi
            done
            if [[ -n "${NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT+x}" ]]; then
                for fixture in F-Z01 F-Z02 F-R01 F-R02 rar5-stored-control; do
                    kinds=(positive)
                    if [[ "$fixture" == F-Z0* ]]; then kinds+=(missing-password wrong-password); fi
                    if [[ "$fixture" != F-Z01 ]]; then kinds+=(missing-volume damaged-volume); fi
                    kinds+=(cancel conflict foreign)
                    for kind in "${kinds[@]}"; do
                        id="$fixture/$kind"
                        if ! grep -Eq "FORMAT_CASE id=$id status=(PASS|FAIL|NOT_RUN)$" "$work/$name.log"; then
                            if grep -Fq "FORMAT_CASE id=$id status=START" "$work/$name.log"; then
                                printf 'FORMAT_SUPPLEMENT id=%s status=FAIL_UNTERMINATED\n' "$id"
                            else
                                printf 'FORMAT_SUPPLEMENT id=%s status=NOT_RUN\n' "$id"
                            fi
                        fi
                    done
                done
            fi
        fi
        if [[ "${statuses[0]}" -ne 0 ]]; then return "${statuses[0]}"; fi
        return "${statuses[1]}"
    fi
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
if [[ -z "$filter" || "$filter" == "archive_qa_seam" ]]; then
    mkdir -p "$work/qa"
    cp -a "$app_root/src/qa/jni/." "$work/qa/"
    run_test archive_qa_seam -DNASPLAYER_TEST_SEAMS=1 -I"$work/qa" \
        "$work/tests/archive_qa_seam_host_test.cpp" "$work/qa/qa_seam.cpp" \
        "$work/jni/archive_recovery_marker.cpp" "$work/jni/archive_sha256.cpp" \
        "$work/jni/smb_directory_handle_guard.cpp"
fi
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
        PropVariantConv.cpp PropVariantUtils.cpp Synchronization.cpp System.cpp TimeUtils.cpp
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
            "$sevenzip_root/CPP/7zip/Archive/Rar" \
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
        gcc -std=c99 -Wall -Wextra -Werror -DZ7_ST -D_POSIX_C_SOURCE=200112L -D_FILE_OFFSET_BITS=64 \
            -D_LARGEFILE_SOURCE -I"$sevenzip_root" -pthread -c "$source" -o "$object"
    done < <(find "$sevenzip_root/C" -maxdepth 1 -type f -name '*.c' -print0)
    mapfile -d '' sevenzip_object_files < <(find "$sevenzip_objects" -type f -name '*.o' -print0)
    ar rcs "$work/libsevenzip-host.a" "${sevenzip_object_files[@]}"
    run_test archive_compress \
        "$work/tests/archive_compress_test.cpp" \
        "$work/jni/archive_7zip_create.cpp" "$work/jni/archive_extract.cpp" \
        "$work/jni/archive_7zip_guids.cpp" \
        -Wl,--whole-archive "$work/libsevenzip-host.a" -Wl,--no-whole-archive -ldl
    run_test archive_inspect \
        "$work/tests/archive_inspect_test.cpp" \
        "$work/jni/archive_7zip_bridge.cpp" "$work/jni/archive_7zip_create.cpp" "$work/jni/archive_extract.cpp" \
        "$work/jni/archive_transaction.cpp" "$work/jni/archive_sha256.cpp" \
        "$work/jni/archive_smb_io.cpp" "$work/jni/smb_directory_handle_guard.cpp" \
        "$work/jni/archive_7zip_guids.cpp" \
        -Wl,--whole-archive "$work/libsevenzip-host.a" -Wl,--no-whole-archive -ldl
fi

run_test archive_password_security \
    "$work/tests/archive_password_security_test.cpp" "$work/jni/archive_extract.cpp"
