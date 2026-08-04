# R0-5-A：文件浏览 UI Token 设计冻结

**修订历史:**

- V1 (2026-07-19): 从 `ui-prototype-v3.html` 冻结浅暖蓝 Token；锁定浏览类 Activity 主题隔离与截图验收清单。

## 目标

将屏①–⑫对应的文件浏览相关界面，从现网黑底紫强调对齐到 V3.5 原型浅暖蓝视觉系统。本切片只改样式资源与浏览路径 tint，不改 SMB/播放/时间线行为。

## 冻结 Token（唯一色板）

来源：`docs/design/ui-prototype-v3.html` `:root`，落地为 `colors.xml` 的 `ui_*`：

| Token | Hex | 用途 |
| --- | --- | --- |
| `ui_bg` | `#F6F6F4` | 窗体/页面背景 |
| `ui_card` | `#FFFFFF` | 卡片/内容面 |
| `ui_ink` | `#2C2C2A` | 主文字 |
| `ui_mut` | `#888780` | 次要文字 |
| `ui_mut2` | `#B4B2A9` | 更弱文字/分隔符 |
| `ui_line` | `#E5E3DD` | 细分隔线 |
| `ui_line2` | `#D3D1C7` | 强调分隔/控件描边 |
| `ui_acc` | `#185FA5` | 主强调（链接、选中、按钮） |
| `ui_acc2` | `#85B7EB` | 浅强调/图标底 |
| `ui_ok` | `#3B6D11` | 成功 |
| `ui_warn` | `#BA7517` | 警告 |
| `ui_bad` | `#A32D2D` | 危险/角标 |
| `ui_soft` | `#EAF3DE` | 轻量高亮底（如抽屉选中） |
| `ui_bar_dark` | `#2C2C2A` | 原型深色顶栏 |
| `ui_bar_on_dark` | `#FFFFFF` | 深色顶栏上的文字/图标 |

禁止在本切片新增第三套色，或在浏览主题路径继续使用 `#722b72` / 纯黑窗体背景。

## 主题隔离

| 主题 | 用途 |
| --- | --- |
| `AppTheme.Browser` | 浅暖底 + 蓝强调 + 深色顶栏；仅浏览类 Activity |
| `AppTheme` / `AppTheme.Player` | 保持现有深色；`MPVActivity` 不变 |

Manifest 切换到 `AppTheme.Browser`：

- `HomeActivity`
- `FileBrowserActivity`
- `QuickAccessManageActivity`
- `RecycleBinActivity`
- `SmbConfigActivity`
- `SmbRootManageActivity`

`OpenActivity`、设置/偏好、`MPVActivity` 不在本切片。

## 包含 / 不包含

**包含（视觉对齐，屏①–⑫）：**

| 原型屏 | 现网入口 |
| --- | --- |
| ① 文件首页 · ② 抽屉 | `HomeActivity` + `HomeFragment` + drawer |
| ③④ 文件夹浏览器 · ⑤ 长按菜单 · ⑥ 粘贴条外观 | `FileBrowserActivity` + fragment + adapter |
| ⑦ 对话框外观 | 浏览器内 AlertDialog / 主题 dialog |
| ⑧ 视图排序面板（若已有） | 只改色与分隔 |
| ⑨ SMB 向导 | `SmbConfigActivity` |
| ⑩ 快速访问管理 | `QuickAccessManageActivity` |
| ⑪ 回收站 | `RecycleBinActivity` |
| ⑫ 搜索（若已有） | 现有搜索 UI 只改视觉 |

**不包含：**

- 播放器壳 / 时间线胶片 / 详情面板（⑬–㉑）
- 设置·诊断·传输·打开方式等（㉒–㉛）
- 交互状态机重做（多选/复制后端/冲突）
- `github/libsmb2`、R0-7
- 像素级一致宣称（验收为方向一致 + 截图对照）

## 验收截图清单（5556，存 `build_output/`，不入库）

1. ① 文件首页（含快速访问/入口）
2. ③ 文件夹列表（浅底 + 面包屑）
3. ⑨ 添加 SMB / SMB 配置页
4. 抽屉打开态（推荐）

对照：背景非黑、主色非紫、文字为深墨色系。`192.168.192.159:5555` 只读，禁止安装。

## 进度语义

本切片完成后，R0-5 记为 **Partial（浏览 A 完成；播放器/时间线 UI 仍 Required）**。R0-1/R0-2 真机深挖暂缓，不阻断本切片（用户授权），待时间线渲染后深挖。

## 回滚

Manifest 浏览 Activity 改回 `AppTheme`；或 `git revert` 本切片提交。`ui_*` Token 可保留无害。
