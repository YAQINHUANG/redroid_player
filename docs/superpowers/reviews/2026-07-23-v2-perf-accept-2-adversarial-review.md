# V2-PERF-ACCEPT-2 实现对抗审查报告

**修订历史:**

- V1 (2026-07-23): 内环⑥ 三维并行审查（Dim A 代码/证据链 + Dim B 文档 + Dim C 回归/UI/PRD）。第一轮 0 Critical + 3 High（跨维汇合为 2 类 High）；计划 V5 + meminfo 解析修复 + 摘要补全后第二轮通过。

## 1 审查范围

- 计划：`docs/superpowers/plans/2026-07-23-v2-perf-accept-2.md` V4→V5
- 脚本：`build_assets/v2_perf_accept_2_qa/`
- 证据：`build_output/v2_perf_accept_2_qa/`（不入库）
- 基线 HEAD 开工：`0482d7e`；功能/APK：R0-8 `c3eff32` / versionCode=8046
- 基线构建：`:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（GRADLE_EXIT=0）
- 脚本 TDD：16/16 PASS

## 2 第一轮发现

### 2.1 Dim A（代码/证据链）— [Dim A](1d870243-680e-493f-9250-9ec7fabd7666)

| ID | 级别 | 问题 | 处置 |
| --- | --- | --- | --- |
| A-H1 | High | vo-drop UNAVAILABLE 仍标主线1 PASS-WEAK，与 §4.1.3「6 项全达标」冲突 | V5：vo-drop 空/`—` → UNVERIFIABLE，不单独 FAIL；必达 4 项+hwdec 达标可 PASS-WEAK |
| A-H2 | High | monitor meminfo `Select-String TOTAL` 命中表头，摘要无 PSS | 修复 `monitor_30min_v2.ps1` 解析 `TOTAL PSS`；重写 `main2_15min/summary.txt`（end +4.1%） |
| A-M1..M4 / L | Med/Low | GPU avg vs max、mediainfo 通道未入计划§6、摘要缺判定、计划旧文案 | V5 吸收；摘要补 PASS-WEAK；通道写入 §4.1.3 |

脚本安全：默认 5556、无 5555 写、无 password= 明文、无 screenshot-raw/grabThumbnail、无业务源码改动 ✓

### 2.2 Dim B（文档）— [Dim B](666b2181-cccf-4d02-8c00-2f611e47a581)

| ID | 级别 | 问题 | 处置 |
| --- | --- | --- | --- |
| H-B1 | High | 同 A-H1（vo-drop 门禁） | 计划 V5 + V63 显写 UNVERIFIABLE |
| H-B2 | High | 复用 V54 时可能隐瞒场景 B PARTIAL / 8 Medium | V63 + 本报告点名保留 |
| M-B1..B4 | Medium | 计划旧文案 / 计划对抗未覆盖 V4 / PROGRESS 五阻断表述 / HEAD | V5 scrub 关键句；V63 统一 |

### 2.3 Dim C（回归/UI/PRD）— [Dim C](44a97f46-befb-44ae-bc68-2209c9091c10)

| ID | 级别 | 问题 | 处置 |
| --- | --- | --- | --- |
| H-C1 | High | 同 A-H1 | 计划 V5 |
| M-C1/C2 | Medium | 30min 文案；V54 场景 B 被抹平 | V5 + 本报告保留 B=PARTIAL |
| L-C1/C2 | Low | MediaInfo swipe 干扰；§5 旧「必做 PASS」 | 记录 |

时间线 H1–H4（脚本侧）：未违反 ✓  
V2 Closed：同意仍不可 Closed ✓

## 3 第二轮验证（V5 吸收后）

| 修复 | 验证 |
| --- | --- |
| A-H1/H-B1/H-C1 | §4.1.3 V5 门禁表：vo-drop UNVERIFIABLE 口径明确；主线1 PASS-WEAK 合法 |
| A-H2 | `monitor_30min_v2.ps1` 用 `TOTAL PSS`；`main2_15min/summary.txt` 含 baseline→final +4.1% 与显式 PASS-WEAK |
| H-B2/M-C2 | 下文 §5 点名 V54 场景 B PARTIAL、错误码 PARTIAL、客户端模拟 |
| 基线绿 | GRADLE_EXIT=0；TDD 16/16；pwd_scan bad_count=0 |

## 4 主线判定（同意）

| 主线 | 判定 | 说明 |
| --- | --- | --- |
| 1 GPU/稳定帧 | **PASS-WEAK** | VAAPI CPU 85.91 / SW 163.26 / drop 47.4% / GPU max 700 / FPS 23.98×30 / HUD drop +0 / hwdec=vaapi-copy；vo-drop **UNVERIFIABLE**；方案 B 替代 |
| 2 稳定性 | **PASS-WEAK** | 15min 补强 5 项达标 + 引 V55 30min PASS；媒体 42GB 偏差 47.5% 保持 |
| 3 A/D | **PASS-WEAK** | 用户未真机目视；ADB 不可替代双指 |
| 4 SMB | **PASS-WEAK** + 错误码 **PARTIAL** | 复用 V54；不重跑；无服务端真实断线 |

## 5 V54 遗留偏差（禁止隐瞒）

复用主线 4 时必须保留：

1. 全部客户端侧模拟，非服务端真实断电/断网/smb 重启  
2. 场景 B = **PARTIAL**（browse session idle timeout 核心目标 UNVERIFIABLE）  
3. 场景 D 证据复用 A  
4. 场景 E/F seek 位置偏差（UNVERIFIABLE / PARTIAL）  
5. 错误码：**PARTIAL**（stream 路径无 CODE 前缀符合代码事实；browse session 路径未覆盖）  
6. V54 对抗审查 8 Medium 仍为已知偏差  

## 6 V2 完整交付判定

**仍不可标 Closed。** 五阻断更新：

| 阻断 | V62 | 本切片后 |
| --- | --- | --- |
| 100GB 媒体偏差 47.5% | 阻断 | **保持**（用户接受 42GB；显式 PASS-WEAK） |
| SMB 断线 PASS-WEAK | 阻断 | **保持**（复用 V54 客户端模拟） |
| 错误码 PARTIAL | 阻断 | **保持** |
| A/D 弱旁证 | 阻断 | **保持** |
| R0-8 M-1 GPU/稳定帧未采集 | 阻断 | **部分消除**：已采集（方案 B）；vo-drop UNVERIFIABLE；原始三属性仍未暴露 → **未完全消除** |

## 7 总评

**PASS**（第二轮）：0 新增 Critical / 0 新增未修复 High。  
可进内环⑦（PROJECT-PROGRESS V63）与⑧ commit（不 push）。
