# libmpv 阶段 0B 来源链证据

**修订历史:**

- V1 (2026-08-24): 固化 clean source、补丁、工具链、链接输入、目标二进制和既有 Candidate APK 的可复算绑定。
- V2 (2026-08-24): 根据独立只读复核将 source→binary 降级为 INCONCLUSIVE，并列明缺失的原子构建工件。
- V3 (2026-08-25): 增加历史证据标记；Stage 0B 只说明候选来源链缺口，不能覆盖 Stage 0C 的当前分层结论或当前 HEAD→APK 身份。

## 1. 结论

本目录是 Stage 0C 之前的历史候选证据，恢复了实际打包 x86_64 `libmpv.so` 的候选来源链；独立只读审核发现对象 digest 和最终重放映射工件
仍不完整，因此当前状态是 `SOURCE_TO_BINARY_BINDING: INCONCLUSIVE`，不能作为 Architecture Freeze 证据：

```text
mpv-player/mpv@e5486b96d7d06dd148337899bfdc46bf25101663
  + mpv-vaapi-android.patch
  + NDK 29.0.14206865 / Android Clang 21.0.0 / API 23
  + 18 个外部链接输入和 14 个 NDK CRT/sysroot 输入
  → 当时观察到 225 个对象比较通过（未保留逐对象摘要）
  → 当时观察到历史链接命令重放通过（未保留映射、trace 和 log）
  → libmpv.so D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
  → APK entry lib/x86_64/libmpv.so，同一 SHA-256
  → Candidate APK 2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533
```

本轮观察到 clean build、对象对比和历史链接命令重放退出码 0，重放产物为 8,224,912 bytes、D06；但未保留
225 项逐对象 digest、operand→artifact 替换映射、resolved linker trace 和重放 log，独立审核无法从落盘工件
复算该段。APK entry 解压后的 8,224,912 bytes 与外部 D06 逐字节一致，这一段仍为 `PROVEN`。

该结论是历史 Stage 0B 状态，不能覆盖 Stage 0C final run 的分层结果，也不证明目标设备运行时、SMB、人工 Pinch、真正 quiescence
或 Final Release 性能。所选 APK 是本轮之前已存在的 V1.9 Candidate，本轮没有重建、安装或运行它。

## 2. 证据根

所有 JSON 均为 RFC 8785 在本数据域中的规范 UTF-8 字节序列，不带 BOM 或末尾换行；hash 均为大写
SHA-256。

| 工件 | SHA-256 | 职责 |
| --- | --- | --- |
| `mpv-vaapi-android.patch` | `5395CB982C8F9941F74CD701BB0C849B59141AEA560E1DEB2FF4B5B5719D6480` | 4 文件、57 insertions、9 deletions 的原始 patch。 |
| `mpv-patch-set.json` | `660A4B14D413B3090D54876BA5BD0882A67A6BBD2ACD63D7906DC7FA2FE777FF` | patch 路径、长度和原始字节 hash。 |
| `mpv-link-inputs.json` | `BD77BBEC0DF166CCACB99ED594CA5F9E89E1D5FD172BED731A451C0DA9DCF1AA` | 18 个外部库及 14 个实际打开的唯一 NDK 输入。 |
| `libmpv-historical-link-command.txt` | `01BF25CD8712F8D556126F529B93CD2492F0F59D025FCCB3B7F7C8E39C68CA7C` | 带单个 LF 的审计工件；去掉末尾 LF 后的命令 hash 为 `745757429CB24E0B968E2A8DADF7A688C5953674B8E4D2EF376A1A838CFF7951`。 |
| `mpv-build-manifest.json` | `A00C27B703DDA4E0ECBCFA483856203DAE01C8D9B046646BDA4CF9D07B77ADE1` | clean source、配置、工具链和当前缺失工件声明。 |
| `mpv-provenance-machine-verification.json` | `C28462AE8FB3F773ABA31B8F4DB0142F1967C402C08965C20CE94E58741E8CBA` | 保留 `INCONCLUSIVE` 的机器核验结果和独立 Required。 |
| `mpv-provenance-manifest.json` | `921E734398881759A59D7D2B1A6892A5ABB4DBB71299300CC0749B32D37CE534` | V2 固定 schema；引用的机器报告当前非 PASS。 |
| `run-context-identity.json` | `A1EBC02111BEABDCF2D391AA1B5ABDC604DDB7B483D3240AECEB0B54BB15EF29` | Git、build variant、device、sample 和 requested mode。 |
| `provenance-evidence-envelope.json` | `312EE94AD305DD11F363127F55B7F1691AF39BAD5DB6433F298D6B0EE8DE76F2` | 无自引用的 WIP evidence root；不表示 PASS。 |

结果根为：

```text
runContextIdentitySha256=A1EBC02111BEABDCF2D391AA1B5ABDC604DDB7B483D3240AECEB0B54BB15EF29
provenanceEvidenceEnvelopeSha256=312EE94AD305DD11F363127F55B7F1691AF39BAD5DB6433F298D6B0EE8DE76F2
```

## 3. Clean source 与 patch

来源仓为 `https://github.com/mpv-player/mpv.git`，commit 为
`e5486b96d7d06dd148337899bfdc46bf25101663`，tree 为
`0fc89b7685fea3e7cf492824c34fa707a045991c`。在该 clean checkout 上运行：

```powershell
git -C github/libmpv apply --check `
  ../../docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch
```

结果退出码为 0。保存的历史 source snapshot 中有 920 个 build-relevant tracked files；按 manifest
记录的 `core.autocrlf=true`、12 个 base LF allowlist 和 3 个 patched C LF allowlist 重新 materialize 后，
920/920 原始字节匹配。缺少的 21 个文件均为 `.github`、editor/lint 配置和 `.gitignore` 等非构建元数据。
构建前排除 `.git`，使 `MPV_VERSION=0.41.0-UNKNOWN` 与历史产物一致。

## 4. 工具链、构建和链接

`mpv-build-manifest.json` 中的 `$PREFIX` 指
`/home/huang/build/mpv-android/buildscripts/prefix/x86_64`，`$SOURCE_ROOT` 指上述 clean materialization。
关键环境为：

```text
CC=x86_64-linux-android23-clang
CXX=x86_64-linux-android23-clang++
LDFLAGS=-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384
SOURCE_DATE_EPOCH=1784042205
TZ=Asia/Shanghai
```

Meson setup 和 Ninja clean build 均观察到退出 0；但没有保留可独立复算的 225 项对象 digest。随后观察到使用
历史链接命令得到目标 `D06B50B...`，但当前绝对 prefix 已漂移，证据目录没有保存当时的 operand 替换映射、
resolved trace 和 replay log。因此机器报告必须保持 `INCONCLUSIVE`。

审计期间有两个不相等的中间尝试，均在最终结论前被拒绝：第一次遗漏历史 `LDFLAGS`；第二次保留了
NDK symlink 路径而没有按历史命令使用解析后的工具路径。最终结果只采用完整历史命令、原环境和全部
hash 校验通过的输入，没有把失败尝试标记为 PASS。

## 5. APK 绑定

绑定的既有 APK 为：

```text
github/mpv-android/app/build/delivery/
redroid-player-v1.9-candidate-universal-debug-2FCA6ADF.apk
```

APK 为 45,219,890 bytes。`lib/x86_64/libmpv.so` 使用 deflate，压缩长度 3,573,833 bytes，CRC32 为
`BD34FB4F`；解压后的 entry 与外部 `app/src/main/jniLibs/x86_64/libmpv.so` 逐字节一致。这里的 packaging
transform 仅改变 ZIP 存储表示，不改变提取后的库字节。

## 6. 可移植性边界

patch、manifest、机器报告和 evidence root 位于本目录。大体积历史构建目录、链接库、NDK、目标
`libmpv.so` 与 Candidate APK 仍位于本地既有路径，并由路径、长度和 SHA-256 绑定，没有复制进文档目录。
独立审核当前只能复算 source/patch、声明的输入 hash 和 D06→APK，不能复算 clean objects→D06。缺失
`mpv-object-digests.json`、`mpv-link-operand-map.json`、`mpv-resolved-link-trace.json` 和
`mpv-link-replay-log.json` 前，`SOURCE_TO_BINARY_BINDING` 与 `REMOTE_ARTIFACT_PORTABILITY` 均保持
`INCONCLUSIVE`。这一限制不得被写成设备、SMB、运行时或 Release PASS。
