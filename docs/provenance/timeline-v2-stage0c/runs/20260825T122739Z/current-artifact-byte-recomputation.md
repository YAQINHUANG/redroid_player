# 当前工作区 Stage 0 原始工件字节复算

**修订历史:**

- V1 (2026-08-25): 独立重算 V35 审核报告、Host Debug manifest、packaged libmpv static contract、D06、D35 APK、2FCA APK、APK 条目和 API headers；记录历史 Stage 0C 验证器与 D06 ELF 符号复核结果。
- V2 (2026-08-25): 补记发送给 Web B 的 V36 报告快照、写回后的 V37 报告身份，并明确 V35 行仅为历史复算输入；不改变任何工件或构建身份结论。
- V3 (2026-08-25): 重新核验 Stage 0C manifest 引用的 15 个证据节点和 toolchain-lock 的 9 个记录；补记 225 个 object、269 个 link operand、287 个 driver-plan token 与历史 replay 边界。

## 1. 复算范围

本记录只覆盖本地原始字节和只读工具输出，不覆盖设备、Redroid、SMB/NAS、人工 Pinch、Benchmark 或 Final Release。
它也不把构建日志中的声明值自动升级为可复现构建事实。

复算时间：`2026-08-25T12:27:39+08:00`；当前身份补记：`2026-08-25T12:50:59+08:00`

## 2. Git 身份

| 项目 | 值 |
| --- | --- |
| root HEAD | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| root HEAD tree | `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| tracked `github/mpv-android` tree | `eab90ca5c3f017a992ab92dc83f348e7521da913` |
| `github/libmpv` commit | `e5486b96d7d06dd148337899bfdc46bf25101663` |
| `github/libmpv` worktree | clean；`## master...origin/master` |
| `origin/main` | `0793302383d20662f8d735e88f34edaff173692f` |
| current HEAD vs origin | local behind 1；治理-only drift |

`github/mpv-android` 没有独立 `.git`，因此其身份使用 root tree entry，而不是把
`git -C github/mpv-android rev-parse HEAD` 的 root fallback 当成 nested commit。

## 3. 原始文件 SHA-256

以下值由当前工作区文件字节直接使用 PowerShell `Get-FileHash -Algorithm SHA256` 计算：

| 工件 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `docs/timeline-realtime-rendering-local-feasibility-review.md`（V35 历史输入） | `88574` | `E246ADF71CFBE9727070BA7B6DBEF09BCAA4203EE244A4B2D590417CC6B65CAD` |
| `docs/timeline-realtime-rendering-local-feasibility-review.md`（V36，发送给 Web B 的快照） | `91130` | `1832951306BF265A74BB61A2F463AC382B3D96EF5A43C03C5C6631D75529D033` |
| `docs/timeline-realtime-rendering-local-feasibility-review.md`（V37，当前写回报告） | `95079` | `03B30EDAD6C19271A6E4B50B515BD66C538102A97331121DA3745AF49EA5476E` |
| `current-head-host-debug-apk-provenance.md` | `2432` | `F33552E7912901E72DCE01685172A16FCD2593E19612C54C55FF3F13EF067EA1` |
| `packaged-libmpv-static-contract.md` | `2807` | `91738B76EAC0C6BCA519871FE3F547ECC1F8C8931FDE33E4067F03DE30EAF674` |
| 外部 `x86_64/libmpv.so`（D06） | `8224912` | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| 当前 Host Debug APK（D35） | `45267665` | `D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E` |
| 历史 Candidate APK（2FCA） | `45219890` | `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533` |
| `github/libmpv/include/mpv/client.h` | `88169` | `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` |
| `github/libmpv/include/mpv/stream_cb.h` | `9836` | `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1` |

## 4. APK 条目复算

使用 `System.IO.Compression.ZipFile` 读取两个 APK 的 `lib/x86_64/libmpv.so` 条目并对解压字节计算 SHA-256：

| APK | 条目字节数 | 条目 SHA-256 | 与外部 D06 |
| --- | ---: | --- | --- |
| D35 Host Debug | `8224912` | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` | 逐字节一致 |
| 2FCA Candidate | `8224912` | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` | 逐字节一致 |

## 5. Stage 0C 验证器复跑

命令：

```powershell
wsl.exe -d Ubuntu -- bash -lc 'PYTHONDONTWRITEBYTECODE=1 python3 /mnt/e/Qin/ai/redroid_player/docs/provenance/timeline-v2-stage0c/stage0c_verify_apk.py --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260824T124100Z'
```

结果：exit code `0`。

```text
RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
external libmpv SHA = D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
Candidate APK SHA = 2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533
APK entry SHA = D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
```

该验证器的 `rootGitHead` 是历史 run 的证据审计 HEAD
`ac2a299b99b9cd9a655844f47c451003cac1fa1a`，不是当前 root HEAD；因此该结论严格限定为恢复历史重放。

随后执行：

```powershell
wsl.exe -d Ubuntu -- bash -lc 'PYTHONDONTWRITEBYTECODE=1 python3 /mnt/e/Qin/ai/redroid_player/docs/provenance/timeline-v2-stage0c/stage0c_finalize_evidence.py --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260824T124100Z'
```

结果：exit code `0`，当前输出摘要：

```text
sourceToBinaryBinding = RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
provenance-evidence-envelope.json = F51103FA2E402B38691B1B3745205E42C2D7A89B12C86EF2C648313B14DD416F
mpv-provenance-machine-verification.json = 9A3BA8BBDC37B6AC6CA8F9354CD43DD243EA840B9DA4C5525C08125707FEB658
mpv-provenance-manifest.json = 91E92CD4BEA20490C51B4B976C5877956B2B0EAF4287A430BAB7CDC6850A76F9
run-context-identity.json = BED13104A41F21B6216A25C603AC6BDDB2D0C28DEBE7BD32B27EAE44792C3E12
```

## 5.1 Manifest 引用和工具链再核验

对 `mpv-provenance-machine-verification.json` 的 `evidenceArtifacts` 逐项按路径读取，并重新计算字节数和 SHA-256：

```text
evidenceArtifacts: 15/15 exists
evidenceArtifacts: 15/15 byteLength match
evidenceArtifacts: 15/15 SHA-256 match
```

对 `toolchain-lock.json` 的 9 个记录通过 WSL 直接读取路径并重新计算：

```text
toolchain records: 9/9 exists
toolchain records: 9/9 byteLength match
toolchain records: 9/9 SHA-256 match
```

链接输入数量按不同 manifest 语义分别记录，避免把命令 token 与最终 link operand 混同：

```text
mpv-object-digests.json: 225 objects
mpv-link-operand-map.json: 269 link operands, unresolvedLibraryOperands = 0
mpv-driver-plan-operand-map.json: 287 argv tokens, 261 resolved input records
```

历史构建身份仍为：

```text
rootGitHead = ac2a299b99b9cd9a655844f47c451003cac1fa1a
sourceCommit = e5486b96d7d06dd148337899bfdc46bf25101663
sourceTree = 0fc89b7685fea3e7cf492824c34fa707a045991c
normalCurrentPrefixRebuild = NON_IDENTICAL
recoveredHistoricalBuildReplay = PROVEN
builtOutputMatchesExpected = false
```

因此本节只能把“历史输入和证据节点完整、当前可读取且哈希一致”标为 Local evidence；不能把历史 APK、D06 或 replay
提升为当前 root HEAD、当前 `origin/main` 或 Candidate/Release 的 clean build provenance。

## 6. D06 ELF 和第一方调用点

在当前外部 D06 上用 `readelf -Ws` 与 `nm -D --defined-only` 复核：

| 符号 | 地址 | 大小 |
| --- | --- | ---: |
| `mpv_terminate_destroy` | `0x2be750` | `10` |
| `mpv_initialize` | `0x2bf380` | `79` |
| `mpv_stream_cb_add_ro` | `0x2c22c0` | `333` |

第一方调用点：

- `thumbnail_headless.cpp:189,190,191,206`：`mpv_initialize()`、失败路径和 `mpv_terminate_destroy()`。
- `smb_stream.cpp:1313`：`mpv_stream_cb_add_ro()`。

## 7. 证据等级和未关闭项

```text
CURRENT_V35_REPORT_RAW_SHA: HISTORICAL INPUT
CURRENT_V36_REPORT_RAW_SHA: LOCALLY PROVEN（发送给 Web B 的快照）
CURRENT_V37_REPORT_RAW_SHA: LOCALLY PROVEN（写回后新哈希，未被 Web B 重新读取）
HOST_DEBUG_D35_RAW_SHA: LOCALLY PROVEN
D35_ZIP_ENTRY_TO_D06: LOCALLY PROVEN
2FCA_ZIP_ENTRY_TO_D06: PROVEN
RECOVERED_HISTORICAL_SOURCE_TO_D06: PROVEN（限定历史重放）
PACKAGED_API_HEADER_AND_SYMBOL_SURFACE: LOCALLY PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: CONDITIONALLY SUPPORTED BY LOCAL STATIC EVIDENCE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
CURRENT_HEAD_TO_CANDIDATE_OR_RELEASE_APK: NOT_ESTABLISHED
```

本记录关闭了 Local 可执行的原始字节复算缺口，但没有把历史重放变成当前普通 clean build，也没有证明
Native/SMB settled seam、Pinch/Play quiescence、设备、SMB、Benchmark 或 Release。由于本记录写入后会改变
报告/来源集合，必须用新的精确来源集合重新进行 Web B 复审；在此之前不升级 `ADVERSARIAL V2 REVIEW`、Local
PASS、Architecture Freeze、Issue Freeze 或实施授权。
