# 归档证据与主报告本地独立复核

## 复核身份

- 类型：LOCAL_SUPPLEMENTAL_EVIDENCE_REVIEW。
- 代码基线：`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`。
- 被复核文档：`docs/superpowers/reviews/2026-11-23-full-chain-audit-chatgpt.md`。
- 本次读取版本 SHA-256：`e20b0a3d870d5d7e5130837beb182afa153b2dc327c2ee8fdac2f39b4fafda22`。
- 范围：A01、A05、归档/TXT 故障覆盖统计及相关风险分级/证据边界；未将本次局部复核扩大为整个主报告或软件发布签字。
- 不属于正式 Web B，不生成 Freeze、实施授权、GATED_CANDIDATE_SHA 或软件 PASS。
- 主报告由根审核维护，本子任务没有修改主报告或生产/既有测试源码。

## 结论

本次范围内未发现阻断文档提交的事实错误。A01 的 P1 数据保护优先级和 A05 的 P2 功能缺陷优先级与证据吻合；报告已区分 Host 确证、源码确认、验证候选，未将 Host 扩大为真机/Release 通过。建议合入以下非阻断的精度改进。

## A01

两条反例已用便携入口重新编译运行；11 个仓库输入在执行前后均与固定基线的 Git blob 和 SHA-256 一致：

```text
existing_volume_suite: HOST_ONLY_PASS
unowned_planned_temp: EXPECTED_DEFECT_OBSERVED
prepared=0 exclusive_create=7 before=1 after=0 aborted=7 residuals=0
replacement_after_close: EXPECTED_DEFECT_OBSERVED
prepared=0 replacement_injected=1 foreign_after=0 owned_after=1 aborted=12 residuals=0
```

真实多卷 begin→Creator 排他创建→abort 与真实单文件 close→path unlink，均有当前源码接入；probe 只提供可控外部对象变化，未替换生产事务算法。现有父目录 guard、目标预期身份及 no-replace 不能证明 close 后旧临时名称仍指向本任务对象。没有扩大成“任意用户媒体无条件删除”或“真实 NAS 已观察数据损失”。

建议：

1. 将“现有套件通过而新增反例失败”改为“现有套件通过，而两条新增探针观察到错误行为”。检测器实际退出 0；主报告第4节已有正确解释，但此处统一措辞更清晰。
2. 单文件引用可收紧为 `archive_transaction.cpp:207–225`；现有 `201–230` 包含该范围，不是错误行号。
3. 明确实际触发前提为同目录存在能占用/替换相应临时路径的并发写入者。风险是所有权验证缺失，随机名称不是所有权证明；不需要暗示任意文件均可无条件删除。

“失败、取消、恢复”作为整改审查范围合理，但本次两个 Host 探针直接证明的是 abort 清理，不应据此宣布整个崩溃恢复矩阵都已失败或都已通过。

## A05

主报告触发顺序与当前源码一致：

- TextEditorActivity:69–74 复用 session/saveOperation。
- :178–190 新 EditText 不按 saving 禁用，:210 保存按钮未恢复 busy 状态。
- TextEditorSession:69–85 在 saving 时拒绝 edit/markDirty。
- TextEditorActivity:243–249 旧保存成功即 finish。
- Manifest:268–272 没有自处理配置变化。

因此“保存进行中配置变化重建→允许新输入→旧保存完成退出”的静态判断成立。报告明确 Android 重建行为复现未运行，正确。该结论不自动外推到进程死亡恢复；报告推荐后台状态一致性属于下一步验收范围，不能误当本轮已复现的额外故障。

## 覆盖数字

下表为固定源码中的注解计数，不是本轮执行结果：

| 文件 | @Test | @Ignore |
| --- | ---: | ---: |
| archive/ArchiveFaultInjectionInstrumentedTest.kt | 20 | 18 |
| archive/ArchiveRecoveryVerifierInstrumentedTest.kt | 8 | 8 |
| text/TextSaveFaultInjectionInstrumentedTest.kt | 20 | 20 |
| text/TextRecoveryVerifierInstrumentedTest.kt | 8 | 8 |
| archive/CandidateSeamIsolationInstrumentedTest.kt | 1 | 1 |
| 以上五个文件合计 | 57 | 55 |

归档故障本体 18 和 TXT 保存故障 20 的正文数字正确；markerTamperIsRejected 当前已经实现、不再 Ignore，正文正确。建议把“另有恢复验证占位”明确为归档恢复 8、TXT 恢复 8，另有 Candidate 隔离 1，避免这 17 项在排程中被遗漏。这不是 55 个生产 Bug，两个未 Ignore 方法也不因此自动计为运行 PASS。

全树核对结果：

- `src/main/java/` 的 .java/.kt：210 个。
- `src/main/jni/` 顶层文件：48 个。
- `src/test/`：217 个，全部已取得。它们包含 183 个 .kt、21 个 .cpp、1 个 .c、3 个 .h、7 个 .ps1、2 个 .sh。

建议 §3 用“217 份测试相关文件（含脚本、头文件）”，避免将该文件数误读为 217 个独立可运行测试套件。当前总数没有错误。

## 范围与优先级

A01 应优先于性能微优化；A05 进入功能闭合阶段合理。A06 根身份与 A07 MOVE 按路径删除保留为需要受控行为验证的候选，不能借用本目录两条 C++ 反例升级为各自已复现。归档/TXT RecoveryRegistry 的独立身份/授权保护也不能从普通 rootId 问题直接抹去。

正式 Web A → Web B → Local → Freeze → Issue/整改门保持，本复核没有创建正式新 Issue，也没有批准下一阶段实施。其他播放、构建、Release 或全项目工程量结论由对应独立审核及根审核负责，本材料不作额外认证。

