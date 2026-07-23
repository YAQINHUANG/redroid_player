# V2-PERF-ACCEPT-2 计划对抗审查报告

**修订历史:**

- V1 (2026-07-23): 初始版本。第一轮 2 维度并行审查（Dim A 代码/证据链 + Dim B 回归/交叉风险），发现 1 Critical + 3 High 阻断；V2 修订后第二轮审查通过。

## 1 审查范围

- 计划文档：`docs/superpowers/plans/2026-07-23-v2-perf-accept-2.md` V1 → V2
- 审查依据：任务定义 + AGENTS.md V3 + PHASE-WORKFLOW.md + PRD §性能目标 + §验收原则 + R0-8 M-1 审查报告
- 审查维度：
  - Dim A（代码/证据链）：R0-8 M-1 三证据补齐覆盖度 + 采集方案技术可行性
  - Dim B（回归/交叉风险）：V54 遗留偏差是否被误标 PASS + 用户配合依赖明确性

## 2 第一轮审查发现（V1）

### 2.1 Dim A（代码/证据链）

| ID | 级别 | 问题 | 修复方案 |
| --- | --- | --- | --- |
| C-1 | Critical | container-fps 替代逻辑自指：V1 用 `estimated-vf-fps` 同时作为目标值和参考值（container-fps），门禁 `avg X ≥ X × 0.95` 近恒等式，门禁失效 | V2：container-fps 改用媒体规格已知值 23.976 fps（独立参考源），`estimated-vf-fps` 仅作交叉验证 |
| H-1 | High | frame-drop-count 替代 drop-frame-count 假设错误：V1 假设「解码器层丢帧 ≥ VO 层丢帧」不成立——硬解下 vsync 错过导致 VO 层丢帧可能 > 解码器层 | V2：双证据——frame-drop-count（HUD 周期，下界）+ vo-drop-frame-count（MediaInfoPanel 快照差值，上界），标注无固定大小关系 |
| H-2 | High | uiautomator dump 1s 间隔不可行：实际耗时 2-5s，60s 仅 12-20 样本（< 30 要求） | V2：3s 间隔 × 90s 采样 = 30 样本（满足 ≥30 要求，间隔偏离 1s→3s 显式标注） |

### 2.2 Dim B（回归/交叉风险）

| ID | 级别 | 问题 | 修复方案 |
| --- | --- | --- | --- |
| H-1 | High | 主线 4 服务端模拟仅覆盖 stream 路径，browse session 路径未覆盖，错误码 PARTIAL 升 PASS 条件不明确 | V2：§4.4 明确错误码升 PASS 需 stream + browse session 双路径覆盖；仅 stream 路径保持 PARTIAL |
| H-2 | High | uiautomator dump 可能干扰 SurfaceView 渲染，污染稳定帧采集准确性 | V2：§2.2 渲染干扰缓解措施——GPU 与稳定帧分时段采集、uiautomator 优先解析 TextView（不截屏）、logcat 全程并行（零干扰） |

### 2.3 第一轮总评

**FAIL**：1 Critical + 3 High 阻断。C-1 门禁失效为最严重问题；H-1/H-2 影响证据可靠性；Dim B H-1/H-2 影响判定准确性。V1 不可进内环④。

## 3 V2 修订内容

| 修复项 | V1 问题 | V2 修复 | 验证 |
| --- | --- | --- | --- |
| C-1 | container-fps 自指 | 媒体规格已知值 23.976 fps + estimated-vf-fps 交叉验证 | §2.2 方案 B 表 + §4.1.2 验收标准 |
| H-1 (Dim A) | frame-drop-count 单一替代 | 双证据：frame-drop-count（下界）+ vo-drop-frame-count（上界） | §4.1.2 验收标准 + 替代说明 |
| H-2 (Dim A) | 1s 间隔不可行 | 3s 间隔 × 90s = 30 样本 | §2.2 采样间隔决策 + §4.1.2 目标 |
| H-1 (Dim B) | 错误码 PARTIAL 升级条件模糊 | stream + browse session 双路径覆盖 | §4.4 采集步骤 + 验收标准 + 判定 |
| H-2 (Dim B) | 渲染干扰未说明 | 分时段采集 + logcat 零干扰 + TextView 优先解析 | §2.2 渲染干扰缓解 |
| 判定调整 | 主线 1 必做 PASS | 主线 1 标 PASS-WEAK（方案 B 替代限制） | §4.1.3 + §8.1 + §8.2 |

## 4 第二轮审查结论（V2）

### 4.1 C-1 修复验证

- container-fps = 23.976 fps（媒体规格已知值，非 estimated-vf-fps 自指）
- 来源：`X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC` → US BluRay 标准 23.976 fps
- REMUX = 直接拷贝 BluRay 流不转码，帧率由 BluRay 标准决定
- Windows ffprobe 不可用已说明（NAS 需密码不可猜测，5556 无 ffprobe 二进制）
- 交叉验证：estimated-vf-fps 稳定值应 ≈ 23.976
- **C-1 修复验证通过**：门禁 `avg estimated-vf-fps ≥ 23.976 × 0.95 = 22.78` 非自指

### 4.2 H-1 (Dim A) 修复验证

- 双证据策略：frame-drop-count（HUD 周期，下界）+ vo-drop-frame-count（MediaInfoPanel 快照差值，上界）
- 显式标注「解码器层 vs VO 层丢帧无固定大小关系」
- 门禁：两者增量均 ≤ 5（保守双门禁）
- **H-1 修复验证通过**：双证据 + 保守门禁 + 局限标注

### 4.3 H-2 (Dim A) 修复验证

- 3s 间隔 × 90s = 30 样本（满足 ≥30 样本要求）
- 间隔偏离 1s→3s 显式标注（§4.1.2 替代说明第 4 点）
- **H-2 修复验证通过**：样本数达标，间隔偏离已标注

### 4.4 H-1 (Dim B) 修复验证

- §4.4 明确错误码双路径覆盖要求
- stream 路径（播放中断线）+ browse session 路径（文件浏览器列表操作）
- 错误码升 PASS 需双路径都正确映射
- **H-1 修复验证通过**：双路径条件明确

### 4.5 H-2 (Dim B) 修复验证

- §2.2 渲染干扰缓解措施明确
- GPU 与稳定帧分时段采集
- uiautomator 优先解析 TextView（不截屏）
- logcat 全程并行（零渲染干扰）
- **H-2 修复验证通过**：干扰缓解措施到位

### 4.6 主线 1 PASS-WEAK 判定验证

- 任务硬约束矛盾已识别：要求 1s 间隔采集 estimated-vps-fps/container-fps/drop-frame-count（VO 层），但禁止改业务源码且代码不暴露这些属性
- 开发 agent 已通过 AskUserQuestion 两次上报用户，用户均跳过
- 按硬约束「立即中断并上报用户」执行后，用户未回复，按最佳判断推进
- 主线 1 标 PASS-WEAK 而非 PASS，显式说明替代与限制
- **判定验证通过**：PASS-WEAK 标注合理，限制原因明确

## 5 第二轮总评

**PASS**：0 Critical / 0 High 阻断。V2 修订已解决 V1 全部 1C + 3H 阻断。主线 1 PASS-WEAK 判定合理（任务硬约束矛盾，方案 B 替代限制）。可进内环④。

## 6 遗留风险（不阻断，记录在案）

| ID | 级别 | 说明 | 处置 |
| --- | --- | --- | --- |
| R-1 | Medium | container-fps = 23.976 fps 基于媒体规格推断，非独立 mpv 属性读取 | 后续切片若改代码采集原始属性可消除 |
| R-2 | Medium | 采样间隔 3s（非任务要求 1s），可能遗漏短周期帧率波动 | 后续切片改代码可 1s 间隔采集 |
| R-3 | Low | uiautomator dump 对渲染的微弱干扰无法完全消除 | 分时段采集 + logcat 并行缓解 |
