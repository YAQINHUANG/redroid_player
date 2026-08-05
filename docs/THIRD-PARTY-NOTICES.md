# 第三方软件声明

**修订历史:**

- V1 (2026-08-05): 增加 7-Zip 26.02 解压源码的可追溯来源和许可证义务。

## 7-Zip 26.02

- 上游：<https://github.com/ip7z/7zip>
- 固定提交：`f9d78aff31a5f2521ae7ddbdc97c4a8855808959`
- 用途：SMB ZIP、7z、RAR 单卷和分卷解压的 Native 解压引擎。
- 许可证：主要为 LGPL-2.1-or-later；部分文件为 BSD-2-Clause 或 BSD-3-Clause；RAR 解压代码
  还受 unRAR 限制。

随 APK 分发时必须提供 `assets/licenses/7zip-license.txt` 的许可证文本、上游源码取得方式和本地
修改说明。unRAR 限制禁止将相关源码用于重新创建 RAR 压缩算法。

本声明仅补齐材料追溯，`RELEASE-PACKAGE-COMPLIANCE-1` 仍需独立完成发布义务、分发方式和最终
产物审查；不得据此宣称发布合规已关闭。
