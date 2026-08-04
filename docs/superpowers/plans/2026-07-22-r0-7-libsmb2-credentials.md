# R0-7 libsmb2 明文凭证处置 Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 消除 `github/libsmb2` 工作区未跟踪文件中的明文 SMB 凭证泄漏风险，并完成安全复审与进度关闭条件记录；**禁止**将含密文件提交到任一 Git 仓。

**Architecture:** 根仓 `E:\Qin\ai\redroid_player` 已通过 `.gitignore` 忽略整个 `github/libsmb2/`，根仓从不跟踪该目录。风险集中在**独立第三方仓** `github/libsmb2`：若有人误 `git add`/`commit`/`push` 未跟踪的 `test_smb2*.c`，凭证会进入该仓历史。本切片只做**删除本地含密文件 + 防再提交 ignore + 文档/审查**；不改 libsmb2 业务源码、不 push 第三方仓、不把凭证写入任何文档。

**Tech Stack:** Git、PowerShell、Python（本地扫描，输出不得含明文）、Markdown 文档。

**主工作流：** `code-review-bugfix` + 覆盖层 `security-and-hardening`。

**修订历史:**

- V1 (2026-07-22): 初版。锁定删除策略、禁止入库、轮换须用户执行、根仓仅文档关闭。

---

## 事实基线（内环①，2026-07-22）

| 项 | 值 |
| --- | --- |
| 审计真源 | `docs/superpowers/reviews/2026-07-18-project-status-audit.md` Critical #1 |
| 根仓 HEAD（计划起草时） | `bb4ba94`（V57；功能 `9da0be1`；**未 push**） |
| libsmb2 HEAD | `9c652b8` on `master`；工作区仅 `?? test_smb2.c` `?? test_smb2_b.c` |
| 根仓跟踪 libsmb2 | **0**（`.gitignore` 已有 `github/libsmb2/`） |
| 副本扫描 | 仅上述两文件；根仓无 tracked 副本 |
| 敏感字面量 | 两文件均含硬编码用户/密码/测试地址（密码字面量长度 11；**文档禁止复述明文**） |
| libsmb2 `.gitignore` | **未**忽略 `test_smb2*.c` |

### 退出条件（对齐审计）

1. **轮换凭证**：须用户在 NAS/飞牛侧执行；本切片输出操作清单，**不代改 NAS 密码**。
2. **删除或改为运行时注入**：本切片选 **删除**（文件从未入库，无历史清 scrub 需求）。
3. **安全复审后才可单独提交**：本切片结论为 **永不提交这两文件**；仅允许提交无密的 `.gitignore` 变更（若用户后续授权推第三方仓）。

### 非目标

- 不修改 `libsmb2` 库实现 / Android 桥接 / `mpv-android` 业务代码。
- 不 push `github/libsmb2`、不 push 根仓（除非用户另授权）。
- 不把明文密码写入计划、审查、进度、commit message、聊天回复。
- 不标 V2 完整交付 Closed / Task E Closed。
- 不触碰 5555；本切片无 APK/真机门禁。

---

## 文件结构（本切片）

| 路径 | 动作 | 职责 |
| --- | --- | --- |
| `github/libsmb2/test_smb2.c` | **删除** | 含密临时测试 |
| `github/libsmb2/test_smb2_b.c` | **删除** | 含密临时测试 |
| `github/libsmb2/.gitignore` | **追加**忽略规则 | 防止再次误加 |
| `docs/superpowers/plans/2026-07-22-r0-7-libsmb2-credentials.md` | 本文件 | 计划 |
| `docs/superpowers/reviews/2026-07-22-r0-7-plan-adversarial-review.md` | 新建 | 内环③ |
| `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md` | 新建 | 安全复审 + 轮换清单 |
| `docs/superpowers/reviews/2026-07-22-r0-7-adversarial-review.md` | 新建 | 内环⑥ |
| `docs/PROJECT-PROGRESS.md` | V58 | 关闭条件与剩余风险 |

根仓 **不得** `git add` 任何 `test_smb2*` 或含密内容。libsmb2 仓若提交，**仅**允许 `.gitignore`（无密）。

---

### Task A: 再确认扫描与删除前快照

**Steps:**

1. 在根仓运行非打印明文的扫描：确认副本仍仅两文件；确认根仓 `git ls-files github/libsmb2` 为空。
2. `git -C github/libsmb2 status --short` 确认仍为 `??`（从未 staged）。
3. **不要** `git add` 这两文件。

**验收:** 快照记录到安全审查「取证」节；无明文。

---

### Task B: 删除含密文件

**Steps:**

1. `Remove-Item` 删除 `github/libsmb2/test_smb2.c` 与 `test_smb2_b.c`。
2. 确认文件不存在；`git -C github/libsmb2 status` 干净或仅剩将改的 `.gitignore`。

**验收:** 两文件 absent；全仓再扫 `password\s*=` 于 `github/libsmb2/*.c` 无匹配（或仅官方示例用占位符且无本机密码长度特征——以扫描脚本「无 has_literal_ge4 的未跟踪 test」为准）。

---

### Task C: libsmb2 `.gitignore` 防护

**Steps:**

1. 在 `github/libsmb2/.gitignore` 末尾追加：

```gitignore
# Local credential-bearing SMB smoke tests — never commit
/test_smb2.c
/test_smb2_b.c
/test_smb2*.c
```

<!-- markdownlint-disable MD029 -->

2. `git -C github/libsmb2 status`：应显示 `.gitignore` modified；若误创建新 test 文件应显示 ignored。

<!-- markdownlint-enable MD029 -->

**验收:** 新建空 `test_smb2_tmp.c` 后 status 不显示该文件；再删掉临时文件。

**Commit（libsmb2 仓，仅当用户要求时）:** 本计划默认 **不** 在第三方仓 commit/push；根仓文档说明「libsmb2 工作区已改 ignore，第三方仓提交待授权」。若用户当场授权，message 示例：`gitignore: ignore local test_smb2 credential files`（英文，因上游仓习惯；或按用户要求中文）。

---

### Task D: 安全审查报告 + 用户轮换清单

**文件:** `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md`

**必须包含:**

- 威胁模型：本地磁盘明文 → 误 commit/push → 远程泄漏
- 处置：已删除；从未进入 libsmb2 或根仓对象库
- **用户操作清单（阻塞项）:**
  1. 在飞牛 NAS / SMB 账号管理中 **轮换** 曾用于本地测试的该账号密码（或禁用测试账号）
  2. 更新本机/设备上所有仍使用旧密码的连接配置（播放器收藏、系统凭据、脚本）
  3. 确认旧密码不再出现在聊天记录、截图、邮件附件中；聊天侧已避免复述
  4. 回复本切片「已完成密码轮换」后，进度可将「凭证轮换」从待确认改为已确认
- 残留风险：轮换完成前，知悉旧密码的本地/网络攻击面仍在
- 明确：**不得**把含密文件提交到任一仓

**验收:** 报告无明文密码/完整连接串。

---

### Task E: 根仓进度 V58 + 内环⑥对抗审查

**Steps:**

1. 写 `docs/superpowers/reviews/2026-07-22-r0-7-adversarial-review.md`（独立视角：文件是否真删、ignore 是否生效、文档是否泄漏、是否误标 Closed）。
2. 更新 `docs/PROJECT-PROGRESS.md` 至 V58：
   - R0-7：文件侧 Closed；凭证轮换 **待用户确认**；在确认前不得写「凭证风险已完全关闭」
   - 下一动作：用户轮换确认；或下一产品切片
3. 根仓 commit（仅文档 + 若有根仓 ignore 微调；**当前根仓已 ignore 整个 libsmb2，通常无需改根 ignore**）

**验收:** `git status` 无含密路径；审查 PASS 或 PASS-WARN。

---

## 验证命令

```powershell
# 文件已删
Test-Path E:\Qin\ai\redroid_player\github\libsmb2\test_smb2.c   # False
Test-Path E:\Qin\ai\redroid_player\github\libsmb2\test_smb2_b.c # False

# libsmb2 状态无含密 untracked
git -C E:\Qin\ai\redroid_player\github\libsmb2 status --short

# 根仓不跟踪
git -C E:\Qin\ai\redroid_player ls-files github/libsmb2

# 无明文扫描（脚本只输出计数）
python -c "from pathlib import Path; p=Path(r'E:\Qin\ai\redroid_player\github\libsmb2'); print([x.name for x in p.glob('test_smb2*.c')])"
```

本切片 **不要求** Gradle/APK/5556（无应用行为变更）。

---

## 风险与门禁

| 风险 | 缓解 |
| --- | --- |
| Agent 把密码写进文档/回复 | 审查清单禁止；只用长度/存在性 |
| 误 `git add -f` 含密文件 | 删除后无文件；ignore 双保险；commit 前 `git status`/`git diff --cached` |
| 未轮换就标「风险关闭」 | V58 分拆：文件 Closed / 轮换 Pending |
| 擅自 push libsmb2 | 默认禁止 |

---

## 完成定义

- [ ] 两含密文件已删除
- [ ] libsmb2 `.gitignore` 已防护
- [ ] 安全审查 + 轮换清单已落盘且无明文
- [ ] 内环⑥对抗审查完成
- [ ] `PROJECT-PROGRESS` V58 已更新
- [ ] 根仓文档已 commit（用户要求时）；libsmb2 默认不 commit/push
- [ ] 用户轮换确认前，进度保留 Pending 标记
