# 2026-10-18 旧压缩任务正常恢复：产品意图与设计入口

**修订历史:**

- V1 (2026-10-18): 记录用户恢复授权、一次正常启动后可信旧记录仍保留的事实，以及独立恢复设计入口；不授权实现，不变更原 C5。

```text
TASK_INTENT: PRODUCT_DELIVERY
P_ID: P-RECOVERY-STARTUP-20261018-V1
BASELINE_BRANCH: codex/tl-perf-01-stage1-20260903
BASELINE_SHA: 32db9a0440f7a5ba237477dafdacb7399239a961
TARGET_SHA: NOT_CREATED
IMPLEMENTATION_SCOPE_X: NOT_CREATED
FREEZE_REFERENCE: pending
IMPLEMENTATION_AUTHORIZED: NO_PENDING_DESIGN_AND_FREEZE
GATED_CANDIDATE_SHA: NOT_CREATED
```

## 产品目标与当前证据

用户已明确授权通过正常机制恢复 5556 上特定的 8 笔旧压缩任务，保留 SMB 配置；之后继续测试，通过后向可连通的 5551、5555、5556 安装同一份新包。

本轮核实同一 Redroid 实例及旧安装包后，通过正常 Launcher 冷启动一次，命令退出 0。约 56 秒后，Registry 的签名验证有效，仍为 8 条 WRITING/COMPRESSION 记录，1123 字节，文件哈希与启动前相同。两份配置的大小、修改时间和哈希未变。该观察说明本次尚未清退记录，不证明 8 笔业务失败，也不证明恢复已进入终态；实际旧包根因仍待定位。

运行证据位于项目 `tmp/data/delivery-20261018/device-recovery/`；基线及原有 527 文件保护检查位于同批次 `startup/`。不得把当前源码推论直接作为旧安装包运行结论。

## 范围与设计问题

原范围 `X-DELIVERY-REMEDIATION-20261011-32db9a04-V1` 保持不变，S2 设备维护门仍未通过。独立 Astra 审核确认现有 S7 不包含恢复启动链实现，不能借已有 Native 路径变相扩大修改。

本 P 只允许只读定位、方案设计、独立审核和 C4 可实施性检查。设计应确定旧安装包真实恢复入口、配置和 Native 根注册时机、记录保留原因、现有恢复 API 能力与安全部署方法。若需要实现，另行冻结精确路径、行为测试及设备部署边界，并将新切片列为 S2 设备测试前置；不得直接放宽原维护门。

风险按方案实际影响判定。若涉及 SMB 会话、锁、generation 所有权或恢复安全语义，按新三级风险审核；仅补既有调用也必须完成精确扩围冻结，不能冒用原 S7。

## 不变量与验收要求

- 不清除或修改 SMB 配置，不手工删除 Registry、密钥或远端 marker，不操作未知用户媒体。
- 恢复只处理本次明确授权的既有记录，保持签名、目录身份、对象身份、锁、session 和 generation 保护；有残留或不可信条件必须保留事实。
- 不把记录减少当作压缩成功；逐笔业务完成情况缺证据时写未知。
- 新测试仍只在 `/codex-delivery-20261013` 下新建唯一隔离目录，不借旧任务授权扩大测试写入。
- 明确区分旧包恢复、测试包部署、真实 JNI 验证、正式候选及交付；所需门未过不提交推送、不分发新包。
- 若新增修复，执行真实 RED、最小实现、定向与相关测试、Astra 独立复审，再按冻结部署合同验证。正式网页设计依浏览器中继合同，不能用本地意见冒充网页结论。

## 当前裁决

`DEVICE_MAINTENANCE_GATE = BLOCKED_RECOVERY_PENDING`，`S2_DEVICE_TEST = NOT_RUN`。本 P 尚未完成网页设计或冻结，不代表恢复修复已实现。
