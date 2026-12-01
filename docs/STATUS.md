# redroid_player 当前状态

- **阶段**　阶段 1「主线收敛与自动出包」正在收尾。交付分支为 `stage/1-trunk`，目标为 `main`。[Draft PR #42](https://github.com/YAQINHUANG/redroid_player/pull/42)
- **主线 SHA**　`def94cbe363c06415ce07a0daa7307db8ea257d3`。[main](https://github.com/YAQINHUANG/redroid_player/tree/main)
- **最新 APK**　阶段 1 尚无可覆盖升级的 CI 包。出包需要原构建环境导出的组件归档，以及与 5556 安装证书一致的 Debug keystore。
- **CI**　最近一次已核对的运行中，Native Host 和 JVM 通过。APK 下载 `native-deps-x86_64-20261201` 时返回 `release not found`。[CI 运行](https://github.com/YAQINHUANG/redroid_player/actions/runs/46469238969)
- **开放问题**　时间线已接入 mpv 命令回复和 restart，Issue #28 等阶段合并后关闭。5556 本次尚未连通，设备冒烟未运行。[Issue #28](https://github.com/YAQINHUANG/redroid_player/issues/28)
- **下一步**　从原 Windows/WSL 构建环境上传组件，设置 `REDROID_DEBUG_KEYSTORE_B64` 和 `REDROID_5556_CERT_SHA256`。云端复跑 CI 并核验 APK 校验和、版本和证书，再交 Claude 审核。[原机交接步骤](../AGENTS.md#更新底层组件)
