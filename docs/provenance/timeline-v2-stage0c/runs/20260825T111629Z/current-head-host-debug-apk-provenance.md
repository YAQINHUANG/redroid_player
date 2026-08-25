# 当前 HEAD Host Debug APK Provenance

**修订历史:**

- V1 (2026-08-25): 固化当前 root HEAD 的 Host Debug APK、嵌入 libmpv 条目和构建角色身份；明确不覆盖 Candidate、Benchmark、Final Release 或设备证据。

## 结论

```text
CURRENT_HEAD_TO_HOST_DEBUG_APK_BINDING: LOCALLY PROVEN
APK_ROLE: HOST_DEBUG
TARGET_DEVICE: NOT_RUN
CANDIDATE_RELEASE_BINDING: NOT_ESTABLISHED
BENCHMARK_BINDING: NOT_IMPLEMENTED / NOT_RUN
FINAL_RELEASE_BINDING: NOT_RUN
```

该文件只记录本地构建产物身份。它不能替代目标设备、Redroid、SMB、Benchmark、Candidate 或 Final Release 证据。

## 源码与工具链身份

| 字段 | 值 |
| --- | --- |
| repository | `YAQINHUANG/redroid_player` |
| root Git HEAD | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| root HEAD tree | `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| `github/mpv-android` tracked tree | `eab90ca5c3f017a992ab92dc83f348e7521da913` |
| `github/libmpv` commit | `e5486b96d7d06dd148337899bfdc46bf25101663` |
| `github/libmpv` worktree | clean；只读检查，未修改第三方仓 |
| Java | `D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10` |
| Android SDK | `D:\Dev\Android\sdk` |
| Gradle task | `github/mpv-android/gradlew.bat :app:assembleDefaultDebug --rerun-tasks --no-daemon --console=plain` |
| build result | exit code 0；39 actionable tasks |
| build time | `2026-08-25T11:16:29+08:00` |

## APK 与嵌入条目

| 字段 | 值 |
| --- | --- |
| APK path | `github/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk` |
| APK bytes | `45267665` |
| APK SHA-256 | `D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E` |
| embedded entry | `lib/x86_64/libmpv.so` |
| embedded bytes | `8224912` |
| embedded SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |

## 复核命令

```powershell
git rev-parse HEAD
git rev-parse 'HEAD^{tree}'
git -C github/mpv-android rev-parse HEAD
git -C github/libmpv rev-parse HEAD
git -C github/libmpv status --short --branch

$apk = 'github/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk'
Get-FileHash $apk -Algorithm SHA256

# 只读打开 APK ZIP，计算 lib/x86_64/libmpv.so 条目 SHA-256
[IO.Compression.ZipFile]::OpenRead($apk).GetEntry('lib/x86_64/libmpv.so')
```

上述结果与本文件表格一致。未执行 ADB、设备安装、SMB/NAS 访问或用户媒体操作。
