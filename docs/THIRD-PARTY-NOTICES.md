# 第三方软件声明

**修订历史:**

- V1 (2026-08-05): 增加 7-Zip 26.02 解压源码的可追溯来源和许可证义务。
- V2 (2026-10-25): 补充现有 Guava ListenableFuture 1.0 依赖及许可证元数据边界。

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

## Guava ListenableFuture 1.0

- 坐标：`com.google.guava:listenablefuture:1.0`。
- 用途：项目现有传递依赖，提供 `com.google.common.util.concurrent.ListenableFuture` 接口；本轮未新增或升级该依赖。
- 许可证声明：本地 `listenablefuture:1.0` POM 的父项为 `com.google.guava:guava-parent:26.0-android`；父 POM 声明 `The Apache Software License, Version 2.0`，并列出 `http://www.apache.org/licenses/LICENSE-2.0.txt`。这是当前缓存 Maven 元数据中的声明，不是对上游发布来源或随包许可证材料的独立验证。
- 缓存观察：隔离 QA 缓存缺少 `listenablefuture-1.0.jar`，导致 `:app:mergeDefaultQaJavaResource` 失败。已观察到的全局 Linux/Windows 缓存副本均为 3,149 字节，SHA-256 为 `e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069`。该指纹只识别已观察的本地缓存字节，不证明其官方原始下载来源；本轮没有新增、下载或升级依赖。
- `listenablefuture:1.0` 提供实际接口，不能以 `listenablefuture:9999.0-empty` 替代。
- 本条不证明后续 APK 实际包含该依赖，也不关闭最终 Source、随包许可证材料或发布合规审查；这些仍须由对应门禁确认。
