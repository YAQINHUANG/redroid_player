# 底层组件更新与 5556 签名

从 `AGENTS.md` 移出的操作说明，内容未改动。日常开发只需看 `AGENTS.md`。

## 更新底层组件

在原可出包主机的 WSL 中，根据本机实际构建记录找到 `PREFIX_X64`。在阶段分支的仓库根目录运行以下命令。
参考 `github/mpv-android/buildscripts/include/` 下的 `depinfo.sh`、`stage01-sources.json` 和 `stage01-vaapi-inputs.json` 核对来源。
来源 JSON 的 `prefix` 对象使用 `mpv`、`ffmpeg`、`libass`、`libplacebo`、`libva`、`libdrm`、`redroid-vaapi` 与 `build` 作为键，值填实际版本或提交。
`libsmb2` 对象填生成仓库现有 `libsmb2.a` 的 40 位 `commit` 和 `patches` 列表，使用补丁文件名或提交 ID。打包脚本记录该静态库的校验和。

```bash
tag=native-deps-x86_64-20261201
release_dir=$(mktemp -d)
archive="$release_dir/$tag.tar.gz"
python3 scripts/native-deps.py pack --prefix "$PREFIX_X64" --sources "$NATIVE_SOURCE_JSON" --output "$archive"
sha256sum "$archive"
gh release create "$tag" "$archive" --repo YAQINHUANG/redroid_player \
  --target stage/1-trunk --prerelease --title "x86_64 底层组件（仅供构建使用）"
```

现有标签或附件先核对内容，禁止覆盖。发布后，将标签和整个附件的 SHA-256 登记到 `scripts/native-deps.lock`。
在空的阶段分支检出中运行 `scripts/fetch-native-deps.sh "$tag"`，验证归档摘要和包内清单后解包。

## 5556 签名

同仓 PR 及推送到 `main` 的 CI 用仓库 Secret `REDROID_DEBUG_KEYSTORE_B64` 签名并校验证书指纹。
keystore 不得入库。Secret 缺失时，由持有原 keystore 的本机核验后重新写入。

将 `REDROID_INSTALLED_APK` 指向从 5556 只读拉取的 `is.xyz.mpv` 的 `base.apk`，或有记录确认已安装于 5556 的同一 APK。
只读获取路径使用 `adb -s "$REDROID_5556_SERIAL" shell pm path is.xyz.mpv`，并用同一序列号 `adb pull`。设备端口为 5556。
将 `REDROID_DEBUG_KEYSTORE` 指向本机原构建签名使用的 Debug keystore。

```bash
set -euo pipefail
installed_cert_sha256=$("$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs "$REDROID_INSTALLED_APK" \
  | awk -F ': ' '/^Signer #1 certificate SHA-256 digest: / { print $2 }')
keystore_cert_sha256=$(keytool -exportcert -keystore "$REDROID_DEBUG_KEYSTORE" \
  -storepass android -alias androiddebugkey | sha256sum | awk '{ print $1 }')
if [[ ! $installed_cert_sha256 =~ ^[0-9a-fA-F]{64}$ || \
    ${installed_cert_sha256,,} != "$keystore_cert_sha256" ]]; then
  echo '原 Debug keystore 与 5556 安装包的签名不匹配' >&2
  exit 1
fi
test "$keystore_cert_sha256" = 09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347
base64 -w0 "$REDROID_DEBUG_KEYSTORE" | gh secret set REDROID_DEBUG_KEYSTORE_B64 --repo YAQINHUANG/redroid_player
```
