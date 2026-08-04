# 实现对抗审核：胶片槽随片源宽高比

**修订历史:**

- V1 (2026-07-20): 内环⑥审核（计划已通过）。

## 范围

`FilmstripSlotGeometry` 动态 aspect、`TimelineController.onVideoAspect`、`MPVActivity` 接线、单测、5556 横屏片证据。

## 需求符合

| 验收项 | 结论 |
| --- | --- |
| aspect=w/h，未知回退 16:9 | 通过：`normalizeAspect`；单测覆盖 null/0/NaN |
| clamp 9:21…21:9 | 通过：常量 + 单测 |
| 槽高/条高同源 | 通过：`slotHeightPx`/`miniStripHeightDp`/`detailStripHeightDp` + runtime layoutParams |
| 迷你条几何跟 aspect | 通过：Controller 同时改 mini+detail 高度 |
| fitCenter / JNI 不裁方 | 通过：未改绘制/JNI |
| Idle/SEEK/缩放红线 | 通过：`onVideoAspect` 不 seek、不完整槽扫描 |
| RED→GREEN | 通过：几何+Controller 单测；全量单测绿 |
| 5556 | 横屏片 logcat `raw=1.777… miniH=47dp`；设备无竖屏样片，竖屏靠单测 |

## 问题分级

| 级别 | 项 | 说明 |
| --- | --- | --- |
| 中（已修） | onCreate 读 `getVideoAspect` | 曾致 libmpv abort；已改为仅 duration/aspect 回调 |
| 低 | 竖屏真机未测 | 设备仅 `v2close_90s.mp4`；单测覆盖 9:16 |
| 低 | OUT_W×OUT_H 仍 160×90 | 已知限制；绘制 fitCenter |
| 低 | aspect≈默认时无 TimelineAspect 变更日志 | 故意节流；横屏证据靠首轮全量日志已落盘 |

## 结论

内环⑥通过（契约/单测/构建/5556 横屏）。竖屏目视待补样片；**未 commit**。
