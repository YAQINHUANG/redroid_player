# TL-PERF-01 外部 HWC 逐帧证据契约

**修订历史:**

- V1 (2026-09-03): 根据 Web A C7 回执，把外部 HWC 观测、逐帧关联和 Trace Processor 健康条件固化为只读验收契约。

## 1. 目的与边界

本文件把 C7 当前缺少的证据链写成可执行的检查表，供外部显示环境恢复后生成下一份新鲜 trace。它不修改播放器、APK、设备、容器、SMB/NAS 或 Git，也不把当前已有 trace 的间接计数升级为通过。

本契约只适用于冻结范围 `X-TL-REALTIME-RENDER-V2-CANVAS-A-20260827-V1` 的 `Stage 1 / TL-PERF-01`。测试、截图、scrcpy、screenrecord、HUD FPS、EOF、VSYNC 心跳、transaction 行或通用 fence 总数都不能单独满足本契约。

## 2. 每次采样的身份锁定

下列字段必须来自同一次采样，缺一项就不能把结果绑定到当前候选：

| 字段 | 要求 | 缺失时的结果 |
| --- | --- | --- |
| `run_id` | 本次采样唯一且不可复用 | `NOT_PROVEN` |
| `evidence_audit_git_head` | 采样前记录当前根仓 HEAD | `NOT_PROVEN` |
| `apk_build_git_head` | 记录 APK 的构建来源；未知必须明确写 `UNKNOWN` | `NOT_PROVEN` |
| `apk_sha256` | 记录实际安装/运行 APK 的 SHA-256 | `NOT_PROVEN` |
| `media_sha256` | 记录实际播放媒体的 SHA-256 | `NOT_PROVEN` |
| `trace_sha256` / `trace_bytes` | 对保存的原始 trace 计算摘要和字节数 | `NOT_PROVEN` |
| `capture_window` | 明确首帧、播放窗口、EOF 和 teardown 边界 | `NOT_PROVEN` |
| `trace_processor_identity` | 记录实际 Trace Processor 版本和查询入口 | `NOT_PROVEN` |

设备地址、用户媒体完整路径、凭证和认证信息不写入本契约；设备只使用脱敏别名。

## 3. 必须闭合的逐帧链

每个输出视频帧都必须使用同一个可追溯的 `frame_key` 或等价原生 token，按下面顺序关联：

```text
mpv actual video frame
  → target SurfaceView layer
  → SurfaceView buffer / frame token
  → latch
  → HWC validate
  → HWC present
  → present fence signal
  → DRM scanout / page-flip / vblank（若该环境使用此边界）
  → actual present
```

| 阶段 | 最低必需字段 | 合格条件 |
| --- | --- | --- |
| 媒体帧 | `frame_key`、媒体时间戳、目标视频帧来源 | 必须是 actual video frame；`TX - ...` transaction 不能代替它 |
| SurfaceView | layer 身份、buffer/frame token | layer 身份在采样窗口内稳定，并能与媒体帧关联 |
| Latch | `frame_key`、buffer/frame token、latch 时间戳 | 不能只用相邻时间戳猜测 |
| HWC validate | display、frame/token、原始返回码、时间戳 | 每个关联帧都有真实调用结果；日志心跳不算返回值 |
| HWC present | display、frame/token、原始返回码、时间戳 | 每个关联帧都有真实调用结果；成功状态不能由 fence 数量推断 |
| Present fence | fence 身份、signal 时间戳、可靠性状态 | 时间基准可靠，并与同一帧绑定 |
| DRM scanout | CRTC/plane/page-flip/vblank 身份和关联 token | 只在实际环境提供该边界时要求；无该边界必须明确说明 |
| Actual present | `frame_key`、实际呈现时间戳、最终结果 | 能回到同一个媒体帧，不能只统计总数 |

`frame_key` 不得使用查询结果的行号临时制造；只按最近时间戳做一对多或多对一猜测的关联，最多为 `NOT_PROVEN`。

## 4. Trace Processor 健康门

逐帧查询开始前先通过健康门。下列任一项不满足，整份逐帧结果为 `TRACE_HEALTH=BLOCKED`，不能进入 `TL-PERF-01` 通过判断：

- 原始 trace 可导入，查询无 schema、解析或运行错误。
- `negative timestamps dropped = 0`。
- `slice max depth exceeded = 0`。
- 没有时间戳回绕、整数下溢、重复 token 无法消歧或窗口外数据混入。
- 查询输出保留原始错误计数、采样窗口、EOF/teardown 边界，不删除失败行再计算通过率。

健康门通过只表示 trace 可用于分析，不表示 HWC 或零卡顿已经通过。

## 5. 固定查询族与输出合同

查询可以因 Trace Processor 版本和实际事件表不同而使用等价实现，但必须逐项输出以下结果；不能用不存在的表名或假字段填充 `0`：

| 查询族 | 作用 | 必须回答的问题 |
| --- | --- | --- |
| `Q0_RUN_IDENTITY` | 绑定本次运行 | APK、媒体、trace、HEAD 和窗口是否同源？ |
| `Q1_SURFACE_LAYER` | 发现目标层 | 哪个 layer 是目标 SurfaceView？身份是否稳定？ |
| `Q2_MEDIA_ACTUAL_FRAME` | 找到媒体帧 | 有多少非 transaction 的 actual video frame？每帧的 `frame_key` 是什么？ |
| `Q3_BUFFER_LATCH` | 关联 Buffer | 每个媒体帧对应哪个 buffer/token，何时 latch？ |
| `Q4_HWC_VALIDATE_PRESENT` | 读取 HWC 调用 | 每帧 validate/present 的原始返回码是什么？ |
| `Q5_FENCE_SCANOUT` | 关联实际显示 | fence signal 和 DRM scanout 事件是否与同一帧绑定？ |
| `Q6_CHAIN_RECONCILIATION` | 合并全链 | 是否存在缺失、重复、冲突或跨窗口关联？ |

`Q6_CHAIN_RECONCILIATION` 的每帧输出至少应能表达以下字段；实际事件缺失时保留 `null` 和缺失原因，不改成零：

```text
run_id
frame_key
media_timestamp_ns
surface_layer_id
buffer_or_frame_token
latch_timestamp_ns
display_id
validate_result
validate_timestamp_ns
present_result
present_timestamp_ns
present_fence_id
fence_signal_timestamp_ns
drm_event_key
actual_present_timestamp_ns
status
unavailable_reason
```

允许的时间转换必须记录原始时间基准、转换规则和误差；未证明同一时间基准时，不能用差值阈值代替 token 关联。

## 6. 结果判定

```text
TRACE_HEALTH: PASS | BLOCKED
SURFACEVIEW_LAYER_IDENTITY: PASS | NOT_PROVEN | BLOCKED
MEDIA_TO_BUFFER_BINDING: PASS | NOT_PROVEN | BLOCKED
BUFFER_TO_LATCH_BINDING: PASS | NOT_PROVEN | BLOCKED
HWC_VALIDATE_RAW_RETURN: PASS | NOT_PROVEN | BLOCKED
HWC_PRESENT_RAW_RETURN: PASS | NOT_PROVEN | BLOCKED
PRESENT_FENCE_BINDING: PASS | NOT_PROVEN | BLOCKED
DRM_SCANOUT_BINDING: PASS | NOT_PROVEN | NOT_APPLICABLE
FRAME_CHAIN_RECONCILIATION: PASS | CHANGES_REQUIRED | BLOCKED
SURFACE_COMPOSITION_EVIDENCE: PASS | CHANGES_REQUIRED | BLOCKED
ZERO_STUTTER: PASS | NOT_PROVEN | BLOCKED
```

只有 Trace 健康门通过、每个采样帧的链路字段齐全、原始 validate/present 返回可读、present fence 可靠且最终结果逐帧一致时，`SURFACE_COMPOSITION_EVIDENCE` 才能为 `PASS`。零卡顿还必须满足产品定义的源帧连续显示条件，不能从合成链局部通过自动推断。

- 观测环境没有响应 Composer、可靠时间基准或原始返回：`BLOCKED`。
- 事件或字段缺失但环境尚未证明不可观测：`NOT_PROVEN`。
- 查询/采集逻辑自身丢失、混淆或错误过滤证据：`CHANGES_REQUIRED`。
- 不能把 `EOF`、FPS、心跳、transaction、通用 fence 数量或截图升级为上述任一 `PASS`。

## 7. 外部环境恢复后的最小执行顺序

1. 先确认可响应的 Composer/HWC 管理面、可靠 HW vsync/present-fence 时间基准和可读取的原始 validate/present 返回。
2. 用同一 APK、同一媒体和同一次完整播放窗口采集原始 trace；记录身份摘要和边界。
3. 先执行第 4 节 Trace Processor 健康门，再执行 `Q1` 至 `Q6`。
4. 保存原始查询输出和缺失字段说明；不得只保存通过率或汇总计数。
5. 由 Local Codex 对当前 SHA 重新生成 C7 裁决；本契约本身不授权目标 SHA、候选、commit 或 push。

在用户解除设备逐帧验证暂缓、外部观测环境恢复前，不执行上述设备采样，也不修改播放器代码绕过该门。
