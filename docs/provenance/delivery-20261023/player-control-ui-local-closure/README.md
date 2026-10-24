# 播放器控制区 UI 本地证据归档

**修订历史:**

- V1 (2026-10-23): 建立 UI C5 / Issue #25 本地证据薄归档，保留真实 RED 分类并记录本地验证状态。
- V2 (2026-10-23): 补入最终独立证据复核、Root 预接纳核对与 CodeGraph 只读核对；将状态更新为本地门完成、Root 有限接纳待正式文档门。
- V3 (2026-10-23): 补入 Root 有限本地接纳及 APK 身份校正原件，更新 G1/ZIP/RAR 后续门状态与整体交付阻断。

## 当前范围

播放器控制区 UI 属于当前交付主线。Freeze `C5-PLAYER-CONTROL-UI-20261023-32db9a04-V1` 和 Issue #25 已读回，Local C4 已完成。切片包含六项生产文件和三个新增测试文件。历史 UI 原型 `docs/design/ui-prototype-v3.html` 的其余决策继续有效；本切片明确当前播放器控制区的透明、置底、紧凑布局规则。

本地目标为普通控制区不高于 132dp 加实际 seek 高度、按钮触控目标 48dp、Mini/Detail 时间线条高度分别为 68dp/82dp，时间线槽位 48dp。这个结果由 View、Controller、Gate 和 JVM 证据限定；不证明真实 Window 或主 Surface 合成、系统 PiP 或实体多指触控。

## 本地验证

最终输入为 1933 个源文件、166,413,567 字节；source manifest SHA-256 为 `ca5c482c484722d9071c0e16e6461aee0f86250cff5bff135507ff62ea4fa4e0`，source package SHA-256 为 `273d7fc06468384d496aee8c80bb28fcb634bf800ab8f0bb33aa70678b0adc99`。

最终定向回归为 24 项、相关回归为 550 项、完整 QA 为 1244 项，均 0 失败、0 错误、0 跳过；三轮 Gradle、helper 与 launcher 退出码均为 0。method-counter 确认完整 QA XML 多重集由 1223 个既有方法和 21 个新增方法组成。命令、原始摘要与 JUnit XML 见[最终验证摘要](evidence/final-validation/validation-summary-v1.json)、[方法计数](evidence/final-validation/method-counter-v1.json)和归档运行记录。

Debug APK 为 `defaultDebug`、应用 `is.xyz.mpv`、x86_64、versionCode 4046、versionName `2026-04-25-release`、debuggable=true，大小 45,389,151 字节，SHA-256 `f703801d99714c6b39efb71469d85e10a2b9d2f6eb1f37161d022fc89c6de4d1`。签名证书为 Android Debug，SHA-256 `09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347`；包内有 17 个 SO。该 APK 是 Debug，不是 Release。

Native 输入为 1306 项，沿用 S4 已闭合的 carry，本轮未重建 Native。`libplayer.so` 为 2,326,048 字节，SHA-256 `5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2`；未发现 seam 或 hostprobe，新依赖坐标为 0。APK 和大型 source ZIP 不复制进档案，只索引原路径、字节数及既有摘要。

## 历史失败分类

- `red-layout-01`：2 项测试、2 项真实布局失败。
- `red-draw-routing-01`：路由方法是真实 RED；同轮绘制 recorder 因 `getStyle` NPE 准备失败，不计业务 RED。
- `red-draw-02`：真实绘制 RED；不代表像素合成或设备视觉验收。
- `red-r01-01`：真实 hideControls 入口未同步隐藏详情显示与输入，1 项 RED。
- `red-video-cancel-01`：2 项真实失败，覆盖真实 listener 下锁定/PiP 隐藏后的 VIDEO owner 与 pending long-press 清理；正常 CANCEL 和长按为正控制。
- `red-video-coordinate-01`：1 项真实失败；settings、屏幕 metrics 与 MOVE 已产生正向 Seek，固定 0,0 的 CANCEL 多产生 Seek -75。
- `green-target-01`：21 项中 2 项夹具失败，其余 19 项通过；保留原 `TARGETED_FIXTURE_FAILURES_STOPPED` 分类。

## 独立复核与 Root 前置核对

最终独立证据复核为 `PASS_UI_LOCAL_CODE_JVM_AND_DEBUG_ONLY`，0 Critical / 0 Required / 0 Optional；复核限定于最终输入、XML、APK 与来源证据，不代替 Root 接纳。原件见[最终证据复核](evidence/governance/independent-final-evidence-review-v1.json)。Root 的九项源绑定、UTF-8/尾空格和精确差异检查均通过；[Root 预接纳检查](evidence/governance/root-preacceptance-check-v1.json)保留此前文档门待完成的时点状态。其后 Root 已签发 `PASS_LIMITED_PLAYER_CONTROL_UI_LOCAL_SOFTWARE`，正式文档门 PASS、C7 GO 已建立，接纳原件见[Root 有限接纳](evidence/governance/local-acceptance-final-v1.json)。APK SHA 末位补正和身份字段对照记录见[APK 身份校正](evidence/governance/apk-sha-correction-v1.json)。既有 CodeGraph 索引只读查询命中 Activity、Strip 和三项新测试，见[CodeGraph 核对](evidence/governance/codegraph-check-v1.json)。

## 归档范围

四份生产 pre-entry 源文件和三个新增测试文件的唯一内容版本从本轮拥有的 source ZIP 精确提取。测试变体按内容去重；来源轮次、ZIP 内路径和字节数列在[manifest-v2](manifest-v2.json)。本版归档共 434 个载荷文件、6,464,445 字节；大型 source ZIP、APK、SO、SDK、缓存和完整 Gradle 日志不重复复制。归档副本的链接与字节检查见[薄归档自检](archive-selfcheck-v2.json)。

S5 和 S6 的既有证据仍分别归属于[S5 闭环清单](../../delivery-20261021/s5-timeline-window-local-closure/manifest.json)与[S6 闭环档案](../../delivery-20261021/s6-thumbnail-isolation-local-closure/README.md)。本目录不修改临时运行原件。

## 未完成项

Root 有限本地软件接纳已通过，状态为 `PASS_LIMITED_PLAYER_CONTROL_UI_LOCAL_SOFTWARE`，不代表 Release 或整体软件交付通过。Issue #27 G1 已 C7 执行，但真实 Host RED-134 后仅相同 2 例 GREEN 0、新 target21 的 G1_CASE PASS；反例补充、完整 Host、runner、JVM、三工件和独立复核仍待，G1 未闭。ZIP 补充计划作者外审 0R，待 Root 新 Freeze；RAR 仅来源参考准入，不代表产品 PASS，中文 RAR 为 `NOT_READY`。当前没有设备、真实主 Surface 视觉、系统 PiP 或人工触控证据；`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，播放器软件整体仍为 `BLOCKED`。测试与 Debug 成功不等于最终软件交付或 Release 接纳。
