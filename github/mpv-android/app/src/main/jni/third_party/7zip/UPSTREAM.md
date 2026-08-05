# 7-Zip 上游追溯

**修订历史:**

- V1 (2026-08-05): 冻结 7-Zip 26.02 解压源码的来源、导入范围和本地构建边界。

## 固定来源

- 上游仓库：<https://github.com/ip7z/7zip>
- 版本标签：`26.02`
- 完整提交：`f9d78aff31a5f2521ae7ddbdc97c4a8855808959`
- 校验命令：`git ls-remote https://github.com/ip7z/7zip f9d78aff31a5f2521ae7ddbdc97c4a8855808959`
- 本地只读缓存：`D:\Dev\7zip-26.02`；该目录不是仓库交付物。

## 导入方法

从上述固定提交通过 `git archive --format=tar` 导入。导入范围仅含 ZIP、7z、RAR 解包所需的
Archive、Common、Crypto、Compress 和 C 基础代码；排除了 GUI、Shell、命令行入口、无关归档格式、
压缩更新路径、Windows 工程文件和全部预编译产物。

本目录不含下载压缩包、Windows 可执行文件、`.a`、`.so`、目标文件或构建缓存。

## 构建范围

`Android.sources.mk` 先以 `sevenzip_extract` 静态模块编译 ZIP/7z 注册单元和 RAR/RAR5 解包单元，
用于验证 Android NDK 能解析上游头文件与翻译单元。该最小 smoke 不代表 SMB 流、密码回调、分卷
回调或完整归档解压功能已实现；后续 Native 桥接任务必须补齐实际调用到的源码闭包并再次验证。

## 本地补丁

无。未修改导入的上游源文件。

## 许可证

许可证全文见同目录 `LICENSE.txt`。主要为 LGPL-2.1-or-later；导入范围仍保留适用的 BSD-2-Clause
和 BSD-3-Clause 声明。RAR 解压代码还受 unRAR 限制：不得用其重新创建 RAR 压缩算法。
