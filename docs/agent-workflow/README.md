# Agent 工作流包（可复用）

> 【历史资料】本目录在 redroid_player 中仅用于历史追溯，不再是当前工程执行入口。
> 当前规则以 `/AGENTS.md`、`/docs/AI-ENGINEERING-WORKFLOW.md`、
> `/docs/PROJECT-PROGRESS.md` 和 `/docs/PROJECT-AGENT-OVERLAY.md` 为准。
> 下列流程、模板和提示词中的自动下一切片、自动下一阶段、固定 commit 或旧 Git 规则均已废弃。
> “外环 1→5 / 内环①→⑧”的工程编排思想已迁移到现行 Workflow 的连续工作模式。

跨项目的「持续阶段开发」编排：**外环 1→5 + 内环 ①→⑧**，并强制挂接：

- **codex-engineering-workflows**（主工作流路由）
- **Superpowers**（计划 / TDD / 并行 Subagent / 审查 / 验证）
- **Agent Skills**（专项覆盖层）

## 文件

| 文件 | 用途 |
| --- | --- |
| [PHASE-WORKFLOW.md](./PHASE-WORKFLOW.md) | 通用流程宪法 |
| [AGENT-PROMPT-CONTINUOUS.md](./AGENT-PROMPT-CONTINUOUS.md) | 「做到做完」提示词模板（含占位符） |
| [AGENT-PROMPT-PHASE.md](./AGENT-PROMPT-PHASE.md) | 单切片内环提示词模板 |
| [PROJECT-OVERLAY.template.md](./PROJECT-OVERLAY.template.md) | 新项目覆盖层空白模板 |
| **[PROMPT-READY-ANY-PROJECT.md](./PROMPT-READY-ANY-PROJECT.md)** | **拷到任意项目后直接粘贴给 Agent** |

## 接到新项目

1. 复制整个 `docs/agent-workflow/` 到目标仓库  
2. （推荐）复制模板为 `docs/PROJECT-AGENT-OVERLAY.md` 并填真源；也可留给 Agent 在引导步生成  
3. 打开 [`PROMPT-READY-ANY-PROJECT.md`](./PROMPT-READY-ANY-PROJECT.md)，复制「发给 Agent」整段到新对话  
4. 确保本机可访问 codex-engineering-workflows、Superpowers、相关 Agent Skills  

不必改提示词里的项目名；Agent 从覆盖层与仓库自行识别。

## 本仓库

PM-Pass 覆盖层：[`../PROJECT-AGENT-OVERLAY.md`](../PROJECT-AGENT-OVERLAY.md)  
根目录入口（兼容旧链接）：[`../PHASE-WORKFLOW.md`](../PHASE-WORKFLOW.md)
