# 5556 APK 签名

产品仓库的 `ci` 工作流构建并上传未签名 APK。签名由单独的私有仓库执行，写权限只给负责签名的维护者。GitHub 私有 Free 仓库可以用这个方式隔离签名私钥。

## 部署

1. 审核本目录后，将 `prepare-apk.py` 和 `sign-apk.sh` 放入签名仓库的 `scripts/ci-signing/`。将 `sign-redroid.yml` 安装为签名仓库默认分支的 `.github/workflows/sign-redroid.yml`。
2. 在签名仓库的 `REDROID_BUILD_ACTIONS_READ_TOKEN` Secret 中设置一个仅对 `YAQINHUANG/redroid_player` 有 Actions、Contents 和 Pull requests 读取权限的细粒度令牌。
3. 按 [AGENTS.md](../../AGENTS.md#核对-5556-签名) 核对本机原 keystore。通过标准输入将其 Base64 写入签名仓库的 `REDROID_DEBUG_KEYSTORE_B64` Secret，在同一仓库的 `REDROID_5556_CERT_SHA256` Variable 中设置核对后的证书指纹。
4. 确认本机原 keystore 可用且签名仓库已配置后，从产品仓库删除旧的仓库级 `REDROID_DEBUG_KEYSTORE_B64` Secret。
5. 将 `REDROID_SIGNING_PR_NUMBER` Variable 设置为当前交付 PR 编号，阶段 1 为 `42`。该变量控制 PR 的自动签名，`main` 始终独立检查。

## 出包

启用后，`Sign Redroid Player APK` 在签名仓库默认分支上每小时检查一次 `main` 的最新推送和所配置开放 PR 的当前提交。每个来源都以当前提交最新的一次对应 CI 为准。该次运行通过且 APK 工件尚未签名时会出包。等待中或失败的最新运行会暂停该来源的签名。

PR 关闭后继续检查 `main`。签名任务下载前重新核对来源和选中的工件 ID。

签名任务核对 CI 运行、实际产出 APK 的任务尝试次数、工件归属与 SHA-256，然后验证 APK 的包名、架构和版本码。仅重跑测试时仍使用先前成功构建的 APK。`source.json` 记录通过验证的 CI 尝试和实际产出 APK 的尝试。签名工件还包含 APK SHA-256 和证书指纹。

立即出包可手动输入已通过的 CI 运行 ID 和完整提交 SHA。

```bash
gh workflow run sign-redroid.yml --repo "$SIGNING_REPO" \
    -f build_run_id="$CI_RUN_ID" -f head_sha="$APPROVED_COMMIT_SHA"
```
