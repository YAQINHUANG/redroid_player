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
- 节省 CI：Draft 期间攒批推送；APK 打包只在 Ready for review、推送 `main` 或手动触发时运行；产物保留 3 天，不上传拆分传输件。

## 风险分级与修复尺度

每个问题先回答两问：用户日常使用会不会遇到？遇到后会不会丢数据、崩溃、播放卡死或丢配置？

| 等级 | 判定 | 做法 |
| --- | --- | --- |
| 高 | 丢数据、误删或误覆盖；凭证或配置丢失；崩溃；播放停止或卡死；升级后不可用 | 必须修。先写失败测试，覆盖失败、取消、中断路径，需要时真机验证 |
| 中 | 常用操作结果明显不对但不丢数据，如续播位置、删除后续播、跳转落点、错误提示 | 修主路径，1–2 条行为测试，不扩展到罕见变体 |
| 低 | 需要多个罕见条件同时出现，如手指按住时恰好换片、列表重复项、迟到事件的排列组合；只在测试构造中出现；只是瞬间显示异常且自行恢复 | 不修，不加防御代码，不补审核用例。在 STATUS.md「低风险观察」记一行，用户实际遇到再升级 |

- 禁止为低风险情况新增状态机、所有权令牌、代次或影子状态、重试或兜底分支。
- 禁止穷举事件顺序或输入组合的测试。一个场景一条测试。
- 每阶段新增审核用例最多两批，每批不超过 20 条并按风险排序。第二批之后只收高风险问题。
- 一次修复在 `MPVActivity.kt`、`TimelineController.kt`、`smb_stream.cpp`、`main.cpp` 中改动超过约 100 行，须在 PR 写明理由。CI 停摆或 5556 离线时不大改这些文件。
- 修复若让代码明显变复杂、风险只降一点，就不修，记为低风险观察。优先用标准机制、少改代码、删除复杂度。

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
更新底层组件包和重新写入 5556 签名 Secret 的步骤见 [docs/BUILD-RELEASE.md](docs/BUILD-RELEASE.md)。
