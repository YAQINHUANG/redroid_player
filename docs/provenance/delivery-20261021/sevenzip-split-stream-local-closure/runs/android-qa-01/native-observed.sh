set -euo pipefail
source_dir=$1
destination=$2
qa_seam=$3
include_seam=$4
project_tmp=$5
workdir=$(mktemp -d "$project_tmp/v19-archive-native.XXXXXX")
cleanup() {
  local first_status=$?
  trap - EXIT
  set +e
  if [[ "$first_status" -eq 0 ]] && ! rm -rf -- "$workdir"; then first_status=1; fi
  if [[ -e "$workdir" ]]; then printf 'V19_NATIVE_RESIDUAL=%s\n' "$workdir" >&2; fi
  exit "$first_status"
}
trap cleanup EXIT
printf 'V19_NATIVE_WORKDIR=%s\n' "$workdir"
mkdir -p "$workdir/temp" "$workdir/jni"
export TMPDIR="$workdir/temp"
export TMP="$TMPDIR"
export TEMP="$TMPDIR"
native_work="$workdir/jni"
cp -a "$source_dir/." "$native_work/"
if [[ "$include_seam" == "1" ]]; then
  cp "$qa_seam" "$native_work/qa_seam.cpp"
fi
export PREFIX_X64=/home/huang/build/prefix-x86_64
if [[ "$include_seam" == "1" ]]; then
  /home/huang/build/android-ndk-r29/ndk-build -C "$native_work" -B \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$native_work" \
    NDK_OUT="$workdir/obj" \
    NDK_LIBS_OUT="$workdir/libs" \
    APP_BUILD_SCRIPT="$native_work/Android.mk" \
    NDK_APPLICATION_MK="$native_work/Application.mk" \
    PREFIX_X64="$PREFIX_X64" \
    NASPLAYER_TEST_SEAMS=1
else
  /home/huang/build/android-ndk-r29/ndk-build -C "$native_work" -B \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$native_work" \
    NDK_OUT="$workdir/obj" \
    NDK_LIBS_OUT="$workdir/libs" \
    APP_BUILD_SCRIPT="$native_work/Android.mk" \
    NDK_APPLICATION_MK="$native_work/Application.mk" \
    PREFIX_X64="$PREFIX_X64"
fi
native="$workdir/libs/x86_64/libplayer.so"
test -s "$native"
if [[ "$include_seam" == "1" ]]; then
  grep -aFq 'NASPLAYER_TEST_SEAMS' "$native"
else
  if grep -aFq 'NASPLAYER_TEST_SEAMS' "$native"; then
    echo 'Candidate/Release Native contains seam text' >&2
    exit 21
  fi
  if nm -D "$native" | grep -F 'nasplayer_test_seam_sentinel' >/dev/null; then
    echo 'Candidate/Release Native contains seam symbol' >&2
    exit 22
  fi
fi
native_hash=$(sha256sum "$native" | awk '{print toupper($1)}')
unstripped="$workdir/obj/local/x86_64/libplayer.so"
test -s "$unstripped"
test -n "$NATIVE_EVIDENCE_DIR"
test ! -e "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so"
cp -- "$unstripped" "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so"
test "$(sha256sum "$unstripped" | awk '{print $1}')" = "$(sha256sum "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so" | awk '{print $1}')"
printf 'NATIVE_UNSTRIPPED path=%s bytes=%s sha256=%s\n' "$unstripped" "$(stat -c '%s' "$unstripped")" "$(sha256sum "$unstripped" | awk '{print $1}')"
printf 'NATIVE_PACKAGED path=%s bytes=%s sha256=%s\n' "$native" "$(stat -c '%s' "$native")" "$(sha256sum "$native" | awk '{print $1}')"

destination_parent=$(dirname "$destination")
mkdir -p "$destination_parent"
# 同一项目文件系统内原子发布，失败不拿旧 native 继续构建 APK。
if [[ $(stat -c '%d' "$native") != $(stat -c '%d' "$destination_parent") ]]; then
  echo 'Native destination must be on the project filesystem' >&2
  exit 23
fi
mv -T -- "$native" "$destination"
test "$(sha256sum "$destination" | awk '{print toupper($1)}')" = "$native_hash"
printf 'V19_NDK_NATIVE_SHA256=%s\n' "$native_hash"
