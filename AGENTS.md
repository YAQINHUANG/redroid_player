# redroid_player 交付指南

先执行 `git fetch origin`，核对当前分支、上游和提交 SHA。
当前阶段及已验证产物见 [STATUS.md](docs/STATUS.md)，范围见[交付计划](docs/superpowers/plans/2026-11-30-delivery-plan-claude.md)。

## 阶段交付

- 每个阶段只用一个 PR。修复先添加在旧实现上失败的行为测试，再改实现。新增测试禁止用源码文本做字符串断言。
- 阶段范围由已批准的计划和用户指示确定。阶段末以 CI 日志、PR 描述和自动构建的 APK 交付，由 Claude 审核。
- 停用 Web A/B/C、浏览器中继、P/X 信封、Freeze、暂存树绑定和候选测试同一性证明。
- PR 描述记录任务、提交、证据、CI 运行、APK 下载、校验和与证书指纹，并明确未完成项和延期问题。
- 三个 CI 任务通过后更新 [STATUS.md](docs/STATUS.md)，将阶段 PR 标为 Ready for review。
- Claude 审核通过后，只有用户明确说“阶段 N 通过”才允许合并。禁止自动合并、force push、改写历史或绕过保护。
- 历史流程文档在 [docs/archive](docs/archive)。过程证据使用 CI，不向 `docs/provenance`、`tmp/data` 或旧进度文档追加。

## 设备、数据和第三方仓

- `192.168.192.159:5555` 只读。设备验证只在 5556 进行。得到用户同意后，安装只用 `adb install -r`，禁止卸载、清数据或改既有 SMB 配置。
- 禁止删除或改写用户媒体。需要写入的测试使用专用隔离目录。手势体验由用户实际操作确认。
- 禁止修改 libmpv、libsmb2 和 mpvKt 的第三方源码仓。日常出包以预编译组件构建应用和 `libplayer.so`。
- 凭证、keystore、用户媒体和 SMB 配置禁止进入 Git 或组件归档。

## 测试和出包

在 Linux 或 WSL 上使用 JDK 21、Python 3.11+、GitHub CLI 和 Android SDK。
私有 Release 的下载需要仓库读取权限。Android 工具版本与 CI 一致。

```bash
source github/mpv-android/buildscripts/include/depinfo.sh
sdkmanager --install "ndk;$v_ndk_n" "platforms;android-$v_sdk_platform" "build-tools;36.0.0"
scripts/fetch-native-deps.sh
bash github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh
cd github/mpv-android
./gradlew --no-daemon :app:testDefaultQaUnitTest
python3 buildscripts/include/stage01-package.py --role Candidate --jobs 4 \
  --ndk "$ANDROID_HOME/ndk/$v_ndk_n" --sdk "$ANDROID_HOME" \
  --java-home "$JAVA_HOME" --gradle "$PWD/gradlew" --work "$(mktemp -d)/candidate"
```

打包脚本生成 x86_64 split 和 universal APK。`Candidate` 使用本机临时签名。
CI 构建 Debug 变体并签名 x86_64 split，上传以提交 SHA 命名的签名 APK 工件。
额外的本机 Samba 夹具在下载组件后运行 `bash github/mpv-android/app/src/test/cpp/run_smb_real_host_fixture.sh`。需要 Git、CMake、`smbd`、`smbclient` 和 `testparm`。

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

### 5556 签名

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
