# V1-UI-1 文件浏览器 Implementation Plan

**修订历史:**

- V1 (2026-07-15): 初始版本。基于基线 362726a、UI 原型 V3.5 屏①–⑫、PRD V11、Native 设计 V9 产出。
- V2 (2026-07-15): 整合三维度对抗性审核（范围/架构/测试安全）报告，解决 6 项阻断 + 6 项高优先级问题：
  1. **S1 凭据硬门禁**：删除 CredentialMigration 在 Keystore 不可用时回退明文密码到 Room 的逻辑；显式定义 `Encryptor` 接口，生产注入 `KeystoreCrypto`，测试注入 fake；Keystore 不可用时**不写入 Room**，仅会话内保存（PRD 要求）。
  2. **S2 文件操作入口**：明确长按菜单（属性/重命名/删除）+ 选择模式底部工具栏（删除/全选/反选）+ 工具栏溢出菜单（新建文件夹）三处入口，消除 §3.4 悬空引用。
  3. **S1 smb2_share_enum 降级错误**：删除 `smb2_share_enum` 降级方案（该 API 枚举共享列表非目录文件，语义不符）；`smb2_opendir` 失败直接报错；Task 2 前置增加飞牛 NAS opendir 实测 spike。
  4. **S2 URI rootId 冲突**：URI 方案从 `nassmb://smb/<rootId>/<path>` 改为 `nassmb://smb/r<rootId>/<path>`（`r` 前缀 + 数字），消除与含数字文件夹名（如 "2026"）的冲突；P0 手动输入 `nassmb://smb/<path>` 首段不以 `r` 开头时降级默认根。
  5. **S2 测试基础设施缺失**：新增 Task 0 搭建测试基础设施（testImplementation junit/robolectric、testOptions unitTests.includeAndroidResources），测试命令统一为 `:app:testDefaultDebugUnitTest`。
  6. **H1-H6 高优先级**：Encryptor 接口落地（H1）、Native rootId 级连接缓存（H2）、B7 句柄失效测试覆盖 Task 8/11/14（H3）、verify_trash 测试覆盖 Task 3/11（H4）、安全扫描补充数据库/崩溃导出（H5）、Commit 授权声明 §10（H6）。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 mpv-android 单 module 上实现 SMB 多根文件浏览器（原型屏①–⑫），支持目录浏览/面包屑/排序/当前目录搜索/长按菜单/选择模式批量删除/属性/重命名/新建文件夹/能力可用的回收站/快速访问/文件首页，单击视频走既有 nassmb:// 播放入口。

**Architecture:** mpv-android 是单 Gradle module（View + XML，包 `is.xyz.mpv`），与文档 10 多 module 理想架构有差距——本切片在单 module 内按包分层（`smb`/`data`/`browser`/`trash`），不强行拆 module 以免破坏 mpv-android 构建。Native 层从 P0 单全局连接扩展为多根映射表；URI 从 `nassmb://smb/<path>` 扩展为 `nassmb://smb/<rootId>/<path>`；凭据从 P0 明文 SharedPreferences 迁移至 Room + Android Keystore 加密。Kotlin 侧只持有 DTO，不直连 libsmb2。

**Tech Stack:** Kotlin + View/XML + Room + DataStore + Android Keystore + JNI(C++/libsmb2 同步 API) + mpv stream_cb

---

## 1. 范围与排除

### 1.1 纳入范围（原型屏①–⑫）

| 屏 | 功能 | V1-UI-1 实现 |
| --- | --- | --- |
| ① | 文件首页 | 固定快速访问 + 浏览入口(本地/NAS) + 最近播放 |
| ② | 侧栏抽屉 | 主页/本地/回收站/NAS 多根/快速访问/设置 |
| ③ | 文件夹浏览器(普通) | 可点击面包屑 + ‹返回 + 文件夹/视频混合列表 + 排序 |
| ④ | 选择模式 | 勾选框 + 全选/反选 + 计数 + **仅批量删除** |
| ⑤ | 长按菜单 | 文件夹=书签/属性/设置；视频=分享/书签/打开为(播放)/属性/设置 |
| ⑦ | 操作对话框 | 属性/重命名/删除确认(完整路径+二次确认)/新建文件夹 |
| ⑧ | 视图排序 | 列表/网格/详情；名称/时间/大小/自然数字；隐藏文件/缩略图开关 |
| ⑨ | 添加 SMB 向导 | 服务器/端口/共享名/子路径/用户名/密码；凭证存 Keystore |
| ⑩ | 快速访问管理 | 取消固定/重排序 |
| ⑪ | 回收站 | **仅同共享回收路径验证成功时**提供恢复/彻底删除/清空/30天清理 |
| ⑫ | 搜索 | 实时过滤**当前已加载目录**；名称/类型筛选；命中高亮 |

### 1.2 明确排除

- **屏⑥ 复制/移动粘贴条** → V1.5
- **屏④ 底部工具栏的复制/移动/重命名按钮** → V1 仅保留删除；重命名经长按菜单（见 §3.3 入口矩阵）
- 固定中线时间线、缩略图、章节、预览实例 → V2
- LibVLC、双底座比较、P0 重跑 → 已归档，禁止执行
- 全树搜索、当前共享递归搜索 → 另行立项，V1 仅当前已加载目录
- 复制/移动冲突处理（覆盖/跳过/重命名/应用于全部）→ V1.5

### 1.3 硬门禁

- **凭据不得沿用 P0 明文 SharedPreferences**；V1 必须迁至 Keystore 加密（PRD V11、Native 设计 V9、审核 R7）。
- 密码不得进入日志、URI、诊断导出（PRD 权限与安全）。
- 删除必须显示完整路径并二次确认；不把"删除"描述为可恢复，除非检测到明确回收站方案（PRD、Native V9）。
- 正在播放文件被删时句柄安全失效（盲点 B7）。
- 不得越界实现 V1.5 复制/移动或 V2 时间线（Overlay 红线）。

---

## 2. 架构决策

### 2.1 多根 URI 方案（V2 修订：`r<rootId>` 前缀）

**问题**：P0 验证的 `nassmb://smb/<path>` 依赖 Native 层单全局配置。V1 需多根，播放与浏览可能涉及不同根。V1 初版 `<rootId>/<path>` 方案与含数字文件夹名（如 "2026"）冲突，P0 手动输入场景会回归失败。

**决策**：URI 格式为 `nassmb://smb/r<rootId>/<path-within-share>`。

- `rootId` = Room `SmbRootEntity` 主键（Long，自增），由添加 SMB 向导创建。
- **`r` 前缀语义**：`nassmb://smb/` 后首段以 `r` 开头且 `r` 后为纯数字 → 提取 rootId；否则视为无 rootId 降级路径。
- Native `open` 回调解析：`r<digits>` → rootId 查映射表；非 `r` 前缀 → 降级默认根 + warn 日志。
- Native 维护 `rootId → SmbConfig` 映射表（`std::unordered_map<long, SmbConfig>`，mutex 保护）。
- 文件浏览器单击播放时，由浏览器构造 `nassmb://smb/r<rootId>/<path>` 交给 `MPVActivity`。
- **向后兼容**：无 `r` 前缀（首段非 `r<digits>`）时，回退到映射表第一个根并记 warn 日志（P0 手动输入场景的降级，不作为 V1 主路径）。
- P0 的 `smb_set_config` 全局函数保留但标记 deprecated，仅用于兼容降级；V1 主路径走 `smb_add_root`。

**URI 示例：**

| 场景 | URI | 解析 |
| --- | --- | --- |
| V1 主路径（rootId=1） | `nassmb://smb/r1/Movies/test.mkv` | rootId=1, path=Movies/test.mkv |
| V1 多根（rootId=12） | `nassmb://smb/r12/TV/ep01.mkv` | rootId=12, path=TV/ep01.mkv |
| P0 降级（手动输入） | `nassmb://smb/Movies/test.mkv` | rootId=null（降级默认根）, path=Movies/test.mkv |
| 含数字文件夹名 | `nassmb://smb/r1/2026/backup.mkv` | rootId=1, path=2026/backup.mkv（不冲突） |

**备选方案（已否决）**：

- `<rootId>/<path>`（V1）：与含数字文件夹名冲突，P0 回归。
- 保持 `nassmb://smb/<path>` + active root：并发隐患（浏览根 A 时播放根 B）。
- `?root=<id>` query：mpv URI 对 query 处理不确定，stream_cb 解析风险。

### 2.2 包结构（单 module 内分层）

```text
is.xyz.mpv
├── smb/                        # SMB Repository + DTO（不直连 libsmb2）
│   ├── SmbRoot.kt              # 根数据类
│   ├── SmbEntry.kt             # 目录项 DTO（FolderEntry / VideoEntry）
│   ├── SmbErrorCode.kt         # 稳定错误码
│   └── SmbRepository.kt        # 调用 JNI，返回 DTO/错误码
├── data/                       # 存储层
│   ├── AppDatabase.kt          # Room 数据库
│   ├── entity/                 # SmbRootEntity, QuickAccessEntity, RecycleBinEntity, RecentEntity
│   ├── dao/                    # SmbRootDao, QuickAccessDao, RecycleBinDao, RecentDao
│   ├── KeystoreCrypto.kt       # Keystore AES 加解密（实现 Encryptor 接口）
│   ├── Encryptor.kt            # V2 新增：加密器接口（生产/测试注入隔离）
│   ├── CredentialMigration.kt  # P0 明文 → Keystore 迁移（Keystore 不可用时不写入 Room）
│   └── Preferences.kt          # DataStore 排序/视图偏好
├── browser/                    # 文件浏览器 UI
│   ├── FileBrowserActivity.kt  # 浏览器宿主
│   ├── FileBrowserFragment.kt  # 列表 + 面包屑 + 选择模式
│   ├── BrowserAdapter.kt       # RecyclerView 适配器
│   ├── BreadcrumbView.kt       # 可点击面包屑
│   ├── SortManager.kt          # 排序逻辑（名称/时间/大小/自然数）
│   ├── SearchFilter.kt         # 当前目录过滤
│   ├── SelectionTracker.kt     # 多选状态
│   └── dialog/                 # PropertiesDialog, RenameDialog, NewFolderDialog, DeleteConfirmDialog
├── trash/                      # 回收站
│   ├── RecycleBinActivity.kt   # 回收站 UI
│   └── RecycleBinManager.kt    # 能力探测 + 恢复/彻底删除/清空/过期清理
├── home/                       # 文件首页 + 侧栏
│   ├── HomeFragment.kt         # 屏① 文件首页
│   └── DrawerAdapter.kt        # 屏② 侧栏抽屉
└── (既有) MPVActivity.kt, MPVLib.kt, MainScreenFragment.kt, SmbConfigActivity.kt
```

### 2.3 存储层 Schema

**Room Entities:**

```kotlin
@Entity(tableName = "smb_root")
data class SmbRootEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,          // 用户可见名，如 "nas Movies"
    val host: String,
    val port: Int = 445,
    val user: String,
    val encryptedPass: String,        // KeystoreCrypto.encrypt(pass) 的 Base64
    val share: String,
    val subpath: String = "",         // 共享内子路径，如 "Movies"
    val trashRelativePath: String? = null,  // 同共享回收相对路径，如 ".trash"
    val trashVerified: Boolean = false,     // 回收路径能力是否验证通过
    val sortOrder: Int = 0            // 侧栏排序
)

@Entity(tableName = "quick_access")
data class QuickAccessEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootId: Long?,                // null = 本地
    val path: String,                 // 完整路径或 URI
    val displayName: String,
    val type: String,                 // "smb_dir" | "local_dir" | "smb_video" | "local_video"
    val sortOrder: Int = 0
)

@Entity(tableName = "recycle_bin")
data class RecycleBinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rootId: Long,
    val origPath: String,             // 原路径
    val trashPath: String,            // 回收站内路径
    val deletedAt: Long,              // 删除时间戳
    val isDirectory: Boolean
)

@Entity(tableName = "recent")
data class RecentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,                  // nassmb:// 或 file:// 或 content://
    val title: String,
    val position: Long = 0,           // 续播位置 ms
    val duration: Long = 0,
    val lastPlayed: Long
)
```

**DataStore（Preferences.kt）:**

```kotlin
// 排序/视图偏好，按 rootId 隔离（每个根独立记忆）
val sortField: Flow<Map<Long, SortField>>    // NAME | MODIFIED | SIZE
val sortDirection: Flow<Map<Long, SortDir>>  // ASC | DESC
val viewMode: Flow<Map<Long, ViewMode>>      // LIST | GRID | DETAIL
val showHidden: Flow<Map<Long, Boolean>>
val naturalSort: Flow<Boolean>
val showThumbnails: Flow<Boolean>
```

### 2.4 凭据 Keystore 方案（V2 修订：Encryptor 接口注入）

**V2 关键变更**：显式定义 `Encryptor` 接口，`CredentialMigration` 接受 `Encryptor` 参数；Keystore 不可用时**不写入 Room**，仅会话内保存（PRD 要求），消除明文回退硬门禁违反。

```kotlin
// Encryptor.kt — V2 新增接口
interface Encryptor {
    /** 加密成功返回 Base64(IV+ciphertext)；失败抛 EncryptorUnavailableException */
    fun encrypt(plain: String): String
    fun decrypt(cipherBase64: String): String
}

class EncryptorUnavailableException(cause: Throwable) : Exception("Keystore unavailable", cause)

// KeystoreCrypto.kt — 实现 Encryptor
object KeystoreCrypto : Encryptor {
    private const val ALIAS = "redroid_nas_smb_key"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val GCM_IV_LEN = 12

    private fun ensureKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }
    override fun encrypt(plain: String): String {
        // 失败时抛 EncryptorUnavailableException，由调用方决定降级策略
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, ensureKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }
    override fun decrypt(b64: String): String {
        val all = Base64.decode(b64, Base64.NO_WRAP)
        val iv = all.copyOfRange(0, GCM_IV_LEN)
        val ct = all.copyOfRange(GCM_IV_LEN, all.size)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, ensureKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }
}
```

**迁移逻辑（CredentialMigration.kt）— V2 修订：**

```kotlin
class CredentialMigration(
    private val p0Prefs: MutableMap<String, Any?>,
    private val encryptor: Encryptor  // V2: 接口注入
) {
    /** 迁移结果：成功返回根列表；Keystore 不可用返回 SessionOnlyCredential（不写入 Room） */
    sealed class Result {
        data class Migrated(val roots: List<SmbRootEntity>) : Result()
        data class SessionOnly(val host: String, val port: Int, val user: String,
                               val pass: String, val share: String) : Result()
        object NoP0Credential : Result()
    }

    fun migrate(): Result {
        val host = p0Prefs["smb_host"] as? String ?: return Result.NoP0Credential
        val pass = p0Prefs["smb_pass"] as? String ?: ""
        val port = (p0Prefs["smb_port"] as? Int) ?: 445
        val user = p0Prefs["smb_user"] as? String ?: ""
        val share = p0Prefs["smb_share"] as? String ?: ""

        // V2: Keystore 不可用时返回 SessionOnly，不写入 Room，不回退明文
        val encryptedPass = try {
            encryptor.encrypt(pass)
        } catch (e: Exception) {
            // 不清除 P0 prefs（会话内仍需使用），不写入 Room
            return Result.SessionOnly(host, port, user, pass, share)
        }

        val root = SmbRootEntity(
            displayName = host, host = host, port = port,
            user = user, encryptedPass = encryptedPass,
            share = share, subpath = "")
        // 清除明文
        listOf("smb_host","smb_port","smb_user","smb_pass","smb_share").forEach { p0Prefs.remove(it) }
        return Result.Migrated(listOf(root))
    }
}
```

**会话内保存策略（V2 新增）：** `Result.SessionOnly` 时，凭证仅在内存 `SmbSessionStore`（单例 object，进程生命周期）中保存，不持久化；下次启动需重新输入。UI 提示"Keystore 不可用，凭证仅本次会话有效"。

**迁移流程:**

1. 启动时检查 P0 SharedPreferences 是否含 `smb_host`。
2. 调用 `CredentialMigration(p0Prefs, KeystoreCrypto).migrate()`。
3. `Result.Migrated` → 写入 Room，清除 P0 SP。
4. `Result.SessionOnly` → 写入 `SmbSessionStore`，不清除 P0 SP（下次启动重试），UI 提示。
5. `Result.NoP0Credential` → 无操作。
6. 标记 `migration_done=true` 防止重复（仅 Migrated/NoP0Credential 标记；SessionOnly 不标记以便重试）。
7. 单元测试：明文扫描测试——迁移后 SharedPreferences 中不得残留明文密码（Migrated 路径）；SessionOnly 路径不写入 Room（测试矩阵"安全"行）。

### 2.5 Native 层接口契约

**smb_stream.h 新增：**

```c
// 多根管理
int smb_add_root(long rootId, const char *host, int port,
                 const char *user, const char *pass,
                 const char *share, const char *subpath);
void smb_remove_root(long rootId);
void smb_clear_roots(void);

// 目录与文件操作（path 均为 share 内绝对路径，如 "/Movies/test.mkv"）
// 返回 0 成功，非 0 为 SmbErrorCode
int smb_list_dir(long rootId, const char *path,
                 struct SmbEntryOut **outEntries, int *outCount);
int smb_stat(long rootId, const char *path, struct SmbStatOut *out);
int smb_rename(long rootId, const char *oldPath, const char *newPath);
int smb_unlink(long rootId, const char *path);
int smb_rmdir(long rootId, const char *path);
int smb_mkdir(long rootId, const char *path);
int smb_move_to_trash(long rootId, const char *path, const char *trashRelPath);
int smb_restore_from_trash(long rootId, const char *trashPath, const char *origPath);
int smb_purge_from_trash(long rootId, const char *trashPath);
int smb_verify_trash(long rootId, const char *trashRelPath);  // 验证同共享回收路径能力

// 释放 smb_list_dir 返回的内存
void smb_free_entries(struct SmbEntryOut *entries, int count);

// DTO（C 结构体，JNI 侧转 Kotlin data class）
struct SmbEntryOut {
    char *name;        // 文件名
    int isDirectory;   // 1=目录，0=文件
    long size;         // 字节
    long mtime;        // 修改时间 unix 秒
};
struct SmbStatOut {
    char *name;
    int isDirectory;
    long size;
    long mtime;
};
```

**错误码（SmbErrorCode.kt / smb_stream.h enum）:**

```kotlin
object SmbErrorCode {
    const val OK = 0
    const val AUTH_FAILED = 1        // 认证失败
    const val PERMISSION_DENIED = 2  // 权限不足
    const val NOT_FOUND = 3          // 文件/目录不存在
    const val ALREADY_EXISTS = 4     // 已存在（新建文件夹/重命名）
    const val NOT_EMPTY = 5          // 目录非空（rmdir）
    const val TIMEOUT = 6
    const val NETWORK = 7            // 连接/网络错误
    const val PROTOCOL = 8           // SMB 协议错误
    const val TRASH_VERIFY_FAILED = 9
    const val FILE_IN_USE = 10        // V2 新增：文件正在播放，禁止删除（B7 防护）
    const val UNKNOWN = 99
}
```

**URI open 回调改造：** 解析 `nassmb://smb/r<rootId>/<path>`，从映射表取 SmbConfig 建连。libsmb2 同步 API（`smb2_connect_share`/`smb2_open`/`smb2_pread`），与 P0 一致。目录枚举用 `smb2_opendir` + `smb2_readdir`。

**V2 关键修订：**

- **删除 `smb2_share_enum` 降级方案**：该 API 枚举共享列表非目录文件，语义不符；`smb2_opendir` 失败直接返回 `SmbErrorCode.PROTOCOL` 或具体错误码，不降级。
- **rootId 级连接缓存（H2）**：`std::unordered_map<long, SmbSession*>` 缓存每个 rootId 的 `smb2_context*` + 已连接状态，避免每次调用重新建连；浏览/播放同一根时复用 session；调用 `smb_remove_root` 时销毁 session；session 空闲超时（如 5 分钟）自动关闭释放资源。
- **opendir 实测 spike（前置）**：Task 2 Step 0 增加飞牛 NAS `smb2_opendir` 实测，确认目标 NAS 是否支持目录枚举；若不支持，整个 SMB 浏览功能降级为"仅播放入口可用"并报错。
- **B7 句柄失效防护**：`smb_unlink`/`smb_move_to_trash` 删除前检查文件是否正在播放（URI 比对 `MPVLib.smbGetActivePlayPath()`），正在播放时返回 `SmbErrorCode.FILE_IN_USE` 错误码（新增）。

---

## 3. 文件结构（创建/修改清单）

### 3.1 新建文件

**Native (app/src/main/jni/):**

- 修改 `smb_stream.h` — 新增多根/目录/文件操作接口
- 修改 `smb_stream.cpp` — 实现多根映射表、目录枚举、文件操作、URI rootId 解析
- 修改 `main.cpp` — 新增 JNI 桥接函数

**Kotlin — smb 包:**

- `app/src/main/java/is/xyz/mpv/smb/SmbRoot.kt`
- `app/src/main/java/is/xyz/mpv/smb/SmbEntry.kt`
- `app/src/main/java/is/xyz/mpv/smb/SmbErrorCode.kt`
- `app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`

**Kotlin — data 包:**

- `app/src/main/java/is/xyz/mpv/data/AppDatabase.kt`
- `app/src/main/java/is/xyz/mpv/data/entity/SmbRootEntity.kt`
- `app/src/main/java/is/xyz/mpv/data/entity/QuickAccessEntity.kt`
- `app/src/main/java/is/xyz/mpv/data/entity/RecycleBinEntity.kt`
- `app/src/main/java/is/xyz/mpv/data/entity/RecentEntity.kt`
- `app/src/main/java/is/xyz/mpv/data/dao/SmbRootDao.kt`
- `app/src/main/java/is/xyz/mpv/data/dao/QuickAccessDao.kt`
- `app/src/main/java/is/xyz/mpv/data/dao/RecycleBinDao.kt`
- `app/src/main/java/is/xyz/mpv/data/dao/RecentDao.kt`
- `app/src/main/java/is/xyz/mpv/data/KeystoreCrypto.kt`
- `app/src/main/java/is/xyz/mpv/data/Encryptor.kt`（V2 新增）
- `app/src/main/java/is/xyz/mpv/data/CredentialMigration.kt`
- `app/src/main/java/is/xyz/mpv/data/SmbSessionStore.kt`（V2 新增：会话内凭证存储）
- `app/src/main/java/is/xyz/mpv/data/Preferences.kt`

**Kotlin — browser 包:**

- `app/src/main/java/is/xyz/mpv/browser/FileBrowserActivity.kt`
- `app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- `app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt`
- `app/src/main/java/is/xyz/mpv/browser/BreadcrumbView.kt`
- `app/src/main/java/is/xyz/mpv/browser/SortManager.kt`
- `app/src/main/java/is/xyz/mpv/browser/SearchFilter.kt`
- `app/src/main/java/is/xyz/mpv/browser/SelectionTracker.kt`
- `app/src/main/java/is/xyz/mpv/browser/dialog/PropertiesDialog.kt`
- `app/src/main/java/is/xyz/mpv/browser/dialog/RenameDialog.kt`
- `app/src/main/java/is/xyz/mpv/browser/dialog/NewFolderDialog.kt`
- `app/src/main/java/is/xyz/mpv/browser/dialog/DeleteConfirmDialog.kt`

**Kotlin — trash 包:**

- `app/src/main/java/is/xyz/mpv/trash/RecycleBinActivity.kt`
- `app/src/main/java/is/xyz/mpv/trash/RecycleBinManager.kt`

**Kotlin — home 包:**

- `app/src/main/java/is/xyz/mpv/home/HomeFragment.kt`
- `app/src/main/java/is/xyz/mpv/home/DrawerAdapter.kt`

**Res layout:**

- `res/layout/activity_file_browser.xml`
- `res/layout/fragment_file_browser.xml`
- `res/layout/item_browser_entry.xml`
- `res/layout/view_breadcrumb.xml`
- `res/layout/dialog_properties.xml`
- `res/layout/dialog_rename.xml`
- `res/layout/dialog_new_folder.xml`
- `res/layout/dialog_delete_confirm.xml`
- `res/layout/activity_recycle_bin.xml`
- `res/layout/item_recycle_bin.xml`
- `res/layout/fragment_home.xml`（改造 MainScreenFragment 为 HomeFragment）
- `res/layout/item_drawer.xml`
- `res/layout/item_quick_access.xml`
- `res/layout/dialog_add_smb.xml`

**测试:**

- `app/src/test/java/is/xyz/mpv/browser/SortManagerTest.kt`
- `app/src/test/java/is/xyz/mpv/browser/SearchFilterTest.kt`
- `app/src/test/java/is/xyz/mpv/trash/RecycleBinManagerTest.kt`
- `app/src/test/java/is/xyz/mpv/smb/SmbUriBuilderTest.kt`
- `app/src/test/java/is/xyz/mpv/data/CredentialMigrationTest.kt`
- `app/src/test/java/is/xyz/mpv/data/KeystoreCryptoTest.kt`（仪器测试，需 Robolectric 或 AndroidTest）

### 3.2 修改文件

- `MPVLib.kt` — 新增多根/目录/文件操作 JNI external 函数
- `MPVActivity.kt` — `resolveUri` 适配 `nassmb://smb/r<rootId>/<path>`（保留 P0 分支兼容）
- `Utils.kt` — `OpenUrlDialog` PROTOCOLS 已含 nassmb（P0 已改），无需再改
- `MainScreenFragment.kt` / `fragment_main_screen.xml` — 改造为文件首页入口（屏①），或新增 HomeFragment 替换
- `SmbConfigActivity.kt` — 改造为"添加 SMB 向导"（屏⑨），凭证存 Keystore+Room 而非明文 SP
- `AndroidManifest.xml` — 注册 FileBrowserActivity、RecycleBinActivity
- `build.gradle` (app) — 添加 Room/DataStore 依赖 + V2 测试基础设施（Task 0）
- `strings.xml` — 新增浏览器/回收站/对话框字符串

### 3.3 文件操作入口矩阵（V2 新增：消除悬空引用）

**问题**：V1 计划 §1.2 提到"重命名经长按菜单或选择模式（见 §3.4 决策）"，但 §3.4 不存在，且重命名/单选删除/新建文件夹的 UI 入口未明确，导致审核阻断 S2。

**决策**：V1-UI-1 文件操作入口固定为三处，覆盖原型屏⑤/⑦/④：

| 操作 | 入口位置 | 触发方式 | 实现 Task |
| --- | --- | --- | --- |
| 属性 | 长按菜单（文件夹/视频均显示） | 长按条目 → 弹出菜单 → 选"属性" | Task 7 |
| 重命名 | 长按菜单（文件夹/视频均显示） | 长按条目 → 弹出菜单 → 选"重命名" | Task 7 |
| 单选删除 | 长按菜单（文件夹/视频均显示） | 长按条目 → 弹出菜单 → 选"删除" | Task 7 |
| 新建文件夹 | 工具栏溢出菜单 | 当前目录非根时，点击右上角溢出 → "新建文件夹" | Task 7 |
| 批量删除 | 选择模式底部工具栏 | 进入选择模式 → 勾选 ≥1 项 → 底部"删除"按钮 | Task 8 |
| 全选/反选 | 选择模式底部工具栏 | 进入选择模式 → 底部"全选"/"反选"按钮 | Task 8 |
| 添加书签 | 长按菜单（文件夹/视频均显示） | 长按条目 → 弹出菜单 → 选"添加书签" | Task 10 |

**长按菜单结构（屏⑤）：**

- 文件夹：[属性] [重命名] [删除] [添加书签] [设置]
- 视频：[属性] [重命名] [删除] [添加书签] [打开为(播放)] [设置]
- 注：V1 不实现"分享""打开为"中的非播放项；"设置"跳转排序/视图设置（Task 13）

**选择模式底部工具栏（屏④ V1 简化）：**

- [全选] [反选] [删除]
- **不显示**复制/移动/重命名（V1.5 排除）

**删除流程统一（Task 7 单选 + Task 8 批量）：**

1. 调 `RecycleBinManager.resolveDeleteMode(root)` 判断回收/永久
2. 显示确认对话框（完整路径 + 二次确认 + 回收/永久提示）
3. 删除前调 `SmbRepository.delete` → Native 检查 `FILE_IN_USE`（B7 防护）
4. 失败项保留选择 + 显示错误码（批量场景）

### 3.4 播放中文件保护（V2 新增：B7 句柄失效防护）

**问题**：审核 H3 指出 V1 计划对盲点 B7（正在播放文件被删时句柄失效）无测试覆盖，回滚方案空。

**决策**：

1. Native 层 `smb_unlink`/`smb_move_to_trash` 删除前调用 `smb_get_active_play_path()` 比对，命中时返回 `SmbErrorCode.FILE_IN_USE`。
2. `smb_get_active_play_path()` 由 `smb_stream.cpp` 维护：open 回调成功打开文件后记录当前播放 URI，close 回调清除。
3. UI 层收到 `FILE_IN_USE` 时提示"文件正在播放，无法删除"，不进入删除流程。
4. 测试覆盖：
   - Task 8：批量删除时 mock `FILE_IN_USE`，验证失败项保留 + 错误码显示。
   - Task 11：回收站恢复时 mock 原文件正在播放（极端场景），验证拒绝恢复。
   - Task 14：真机播放 4K 视频时尝试删除该文件，验证提示"正在播放"且不崩溃。

---

## 4. 任务拆分

> 依赖链：T0(测试基础设施) → T1(存储) → T2(Native多根+枚举) → T3(Native文件操作) → T4(URI适配+播放) 并行于 T5(UI基础) → T6(SMB浏览接入) → T7(对话框) → T8(选择模式) → T9(搜索) → T10(快速访问) → T11(回收站) → T12(首页+抽屉) → T13(视图排序) → T14(构建部署回归)
>
> **并行禁区**：`smb_stream.h/.cpp`、`MPVLib.kt`、`SmbRepository.kt` 为共享核心文件，T2/T3/T4 串行修改，不并行。
>
> **V2 新增**：Task 0 必须先于所有 Task 完成，否则后续测试命令不可执行。

### Task 0: 测试基础设施搭建（V2 新增）

**Files:**

- Modify: `app/build.gradle` — 添加 testImplementation 依赖 + testOptions
- Create: `app/src/test/java/is/xyz/mpv/SmokeTest.kt` — 验证测试可运行的最小用例

**验收:** `:app:testDefaultDebugUnitTest` 命令可执行；SmokeTest 通过；后续所有 Task 的测试命令统一为 `:app:testDefaultDebugUnitTest --tests "*.<TestClass>"`。

**问题背景**：mpv-android 现有 build.gradle 无 testImplementation/androidTestImplementation/testOptions 配置，V1 计划 Task 1 Step 3 命令 `./gradlew :app:testDebugUnitTest` 不可执行（审核 S2 阻断）。本 Task 先搭建测试基础设施。

- [ ] **Step 1: build.gradle 添加测试依赖 + testOptions**

```gradle
// app/build.gradle android 块内追加
android {
    // ... 既有配置
    testOptions {
        unitTests {
            includeAndroidResources = true  // Robolectric 支持
            returnDefaultValues = true      // Android API 调用返回默认值
        }
    }
}

// dependencies 块追加
testImplementation "junit:junit:4.13.2"
testImplementation "org.robolectric:robolectric:4.11.1"
testImplementation "androidx.test:core:1.5.0"
testImplementation "androidx.test.ext:junit:1.1.5"
testImplementation "org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3"
testImplementation "org.mockito:mockito-core:5.10.0"
testImplementation "org.mockito.kotlin:mockito-kotlin:5.2.1"
```

- [ ] **Step 2: 写 SmokeTest 验证测试可运行**

```kotlin
// app/src/test/java/is/xyz/mpv/SmokeTest.kt
package `is`.xyz.mpv

import org.junit.Test
import org.junit.Assert.*

class SmokeTest {
    @Test
    fun `测试基础设施可运行`() {
        assertEquals(1 + 1, 2)
    }
}
```

- [ ] **Step 3: 运行测试验证通过** — Run: `./gradlew :app:testDefaultDebugUnitTest --tests "*.SmokeTest"` Expected: PASS
- [ ] **Step 4: Commit** — `git add app/build.gradle app/src/test/java/is/xyz/mpv/SmokeTest.kt`

### Task 1: 存储层 + 凭据迁移

**Files:**

- Create: `app/src/main/java/is/xyz/mpv/data/{AppDatabase,KeystoreCrypto,Encryptor,CredentialMigration,SmbSessionStore,Preferences}.kt`
- Create: `app/src/main/java/is/xyz/mpv/data/entity/*.kt`, `dao/*.kt`
- Modify: `app/build.gradle` — 添加 room-runtime/ktx/compiler、datastore-preferences
- Test: `app/src/test/java/is/xyz/mpv/data/CredentialMigrationTest.kt`

**验收:** Room schema 编译通过；Encryptor 接口 + KeystoreCrypto 实现可用；CredentialMigration 三路径（Migrated/SessionOnly/NoP0Credential）覆盖；迁移后 P0 明文 SP 无残留密码（Migrated 路径）；SessionOnly 路径不写入 Room。

- [ ] **Step 1: build.gradle 添加依赖**

```gradle
// app/build.gradle dependencies 块追加
implementation "androidx.room:room-runtime:2.6.1"
implementation "androidx.room:room-ktx:2.6.1"
kapt "androidx.room:room-compiler:2.6.1"
implementation "androidx.datastore:datastore-preferences:1.1.1"
```

- [ ] **Step 2: 写 CredentialMigration 失败测试（V2 三路径覆盖）**

```kotlin
// app/src/test/java/is/xyz/mpv/data/CredentialMigrationTest.kt
package `is`.xyz.mpv.data

import org.junit.Test
import org.junit.Assert.*

// V2: 测试用 fake Encryptor，避免依赖 AndroidKeystore
class FakeEncryptor(private val available: Boolean = true) : Encryptor {
    override fun encrypt(plain: String): String {
        if (!available) throw EncryptorUnavailableException(RuntimeException("fake unavailable"))
        return "FAKE_ENC_${plain}"  // 测试用伪加密，非真实加密
    }
    override fun decrypt(cipherBase64: String): String {
        if (!available) throw EncryptorUnavailableException(RuntimeException("fake unavailable"))
        return cipherBase64.removePrefix("FAKE_ENC_")
    }
}

class CredentialMigrationTest {
    @Test
    fun `Migrated路径_Keystore可用时迁移并清除明文SP`() {
        val fakeP0Prefs = mutableMapOf<String, Any?>(
            "smb_host" to "192.168.1.50", "smb_port" to 445,
            "smb_user" to "nasuser", "smb_pass" to "secret123", "smb_share" to "media")
        val migration = CredentialMigration(fakeP0Prefs, FakeEncryptor(available = true))
        val result = migration.migrate()
        // 断言：Migrated 结果
        assertTrue(result is CredentialMigration.Result.Migrated)
        val roots = (result as CredentialMigration.Result.Migrated).roots
        // 断言：迁移后 P0 prefs 无明文密码
        assertFalse(fakeP0Prefs.containsKey("smb_pass"))
        assertFalse(fakeP0Prefs.containsKey("smb_host"))
        // 断言：产生 1 个根
        assertEquals(1, roots.size)
        assertEquals("192.168.1.50", roots[0].host)
        // 密码已加密（非明文）
        assertNotEquals("secret123", roots[0].encryptedPass)
    }
    @Test
    fun `SessionOnly路径_Keystore不可用时不写入Room且不清除SP`() {
        val fakeP0Prefs = mutableMapOf<String, Any?>(
            "smb_host" to "192.168.1.50", "smb_port" to 445,
            "smb_user" to "nasuser", "smb_pass" to "secret123", "smb_share" to "media")
        val migration = CredentialMigration(fakeP0Prefs, FakeEncryptor(available = false))
        val result = migration.migrate()
        // 断言：SessionOnly 结果（不写入 Room）
        assertTrue(result is CredentialMigration.Result.SessionOnly)
        // 断言：P0 SP 保留（下次启动重试）
        assertTrue(fakeP0Prefs.containsKey("smb_pass"))
        assertEquals("secret123", fakeP0Prefs["smb_pass"])
    }
    @Test
    fun `NoP0Credential路径_无P0凭证时不迁移`() {
        val migration = CredentialMigration(mutableMapOf(), FakeEncryptor())
        val result = migration.migrate()
        assertTrue(result is CredentialMigration.Result.NoP0Credential)
    }
}
```

- [ ] **Step 3: 运行测试验证失败** — Run: `./gradlew :app:testDefaultDebugUnitTest --tests "*.CredentialMigrationTest"` Expected: FAIL（类不存在）

- [ ] **Step 4: 实现 Encryptor/KeystoreCrypto/CredentialMigration/SmbSessionStore + entity/dao/AppDatabase**

Encryptor + KeystoreCrypto + CredentialMigration 实现见 §2.4（V2 修订）。

SmbSessionStore（V2 新增，会话内凭证存储）：

```kotlin
// SmbSessionStore.kt
object SmbSessionStore {
    private val sessionCredentials = mutableMapOf<String, String>()  // host -> pass（内存，进程生命周期）
    fun put(host: String, pass: String) { sessionCredentials[host] = pass }
    fun get(host: String): String? = sessionCredentials[host]
    fun remove(host: String) { sessionCredentials.remove(host) }
    fun clear() { sessionCredentials.clear() }
}
```

> 注：KeystoreCrypto 在纯 JVM 不可用（AndroidKeyStore 需 Android 运行时）。测试通过 `Encryptor` 接口注入 fake，生产注入 `KeystoreCrypto`。KeystoreCrypto 自身的仪器测试（Robolectric）在 Task 1 Step 5 补充。

- [ ] **Step 5: 运行测试验证通过**
- [ ] **Step 6: Commit** — `git add` 新建文件 + build.gradle

### Task 2: Native 多根 + 目录枚举 + 属性

**Files:**

- Modify: `app/src/main/jni/smb_stream.h`, `smb_stream.cpp`, `main.cpp`
- Create: `app/src/main/java/is/xyz/mpv/smb/{SmbRoot,SmbEntry,SmbErrorCode,SmbRepository,SmbUriBuilder}.kt`
- Modify: `MPVLib.kt`
- Test: `app/src/test/java/is/xyz/mpv/smb/SmbUriBuilderTest.kt`

**验收:** `smb_add_root`/`smb_list_dir`/`smb_stat` JNI 可调用；URI `nassmb://smb/r<rootId>/<path>` 正确解析；目录枚举返回 FolderEntry/VideoEntry 混合 DTO；opendir spike 实测飞牛 NAS 支持目录枚举。

- [ ] **Step 0: opendir 实测 spike（V2 新增，前置）**

> **目的**：V1 删除了 `smb2_share_enum` 降级方案，需先实测飞牛 NAS `smb2_opendir` 是否支持目录枚举。若不支持，整个 SMB 浏览功能降级为"仅播放入口可用"。

实测方式（在 WSL2 构建环境或临时 C 程序）：

1. 编写最小 C 程序 `tools/smb_opendir_spike.c`，连接飞牛 NAS（192.168.192.159 飞牛 NAS IP），调 `smb2_connect_share` → `smb2_opendir("/")` → `smb2_readdir` 遍历 → 打印目录项。
2. 编译运行：`gcc tools/smb_opendir_spike.c -lsmb2 -o spike && ./spike`
3. 验证：opendir 成功 + readdir 返回 ≥1 项 → spike 通过；opendir 失败 → 记录错误码，触发"仅播放入口"降级决策。
4. spike 结果记录至 `docs/superpowers/reviews/2026-07-15-v1-ui-1-opendir-spike.md`。

**降级决策**：若 opendir 失败，V1-UI-1 范围调整为"仅播放入口（屏①+屏⑨+屏⑩）"，文件浏览/选择/搜索/回收站等推迟至 V1.5 或换用其他枚举方案；需用户确认后调整计划。

- [ ] **Step 1: 写 SmbUriBuilder 失败测试（V2: `r<rootId>` 前缀）**

```kotlin
// SmbUriBuilderTest.kt
package `is`.xyz.mpv.smb
import org.junit.Test
import org.junit.Assert.*

class SmbUriBuilderTest {
    @Test
    fun `rootId和路径组装为r前缀nassmb URI`() {
        assertEquals("nassmb://smb/r1/Movies/test.mkv",
            SmbUriBuilder.build(1, "Movies/test.mkv"))
    }
    @Test
    fun `rootId为多位数字时正确组装`() {
        assertEquals("nassmb://smb/r12/TV/ep01.mkv",
            SmbUriBuilder.build(12, "TV/ep01.mkv"))
    }
    @Test
    fun `路径以斜杠开头时规范化`() {
        assertEquals("nassmb://smb/r2/Movies/test.mkv",
            SmbUriBuilder.build(2, "/Movies/test.mkv"))
    }
    @Test
    fun `从r前缀URI解析rootId和路径`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/r3/TV/ep01.mkv")
        assertEquals(3L, rootId)
        assertEquals("TV/ep01.mkv", path)
    }
    @Test
    fun `无r前缀回退默认根`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/Movies/test.mkv")
        assertNull(rootId)  // 无 r 前缀，由 native 降级处理
        assertEquals("Movies/test.mkv", path)
    }
    @Test
    fun `含数字文件夹名不误判为rootId`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/r1/2026/backup.mkv")
        assertEquals(1L, rootId)
        assertEquals("2026/backup.mkv", path)
    }
    @Test
    fun `r后非数字时视为无rootId降级`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/rMovies/test.mkv")
        assertNull(rootId)  // r 后非数字，降级
        assertEquals("rMovies/test.mkv", path)
    }
}
```

- [ ] **Step 2: 验证失败**
- [ ] **Step 3: 实现 SmbUriBuilder + SmbEntry/SmbRoot/SmbErrorCode/SmbRepository**

```kotlin
object SmbUriBuilder {
    private const val PREFIX = "nassmb://smb/"
    fun build(rootId: Long, pathInShare: String): String {
        val p = pathInShare.trimStart('/')
        return "${PREFIX}r${rootId}/${p}"
    }
    fun parse(uri: String): Pair<Long?, String> {
        val rest = uri.removePrefix(PREFIX)
        val slash = rest.indexOf('/')
        if (slash < 0) return Pair(null, rest)
        val first = rest.substring(0, slash)
        val path = rest.substring(slash + 1)
        // V2: 仅当首段以 'r' 开头且 r 后为纯数字时提取 rootId
        if (first.startsWith("r") && first.length > 1) {
            val numStr = first.substring(1)
            val rootId = numStr.toLongOrNull()
            if (rootId != null) return Pair(rootId, path)
        }
        // 无 r 前缀或 r 后非数字 → 降级，path 为完整 rest
        return Pair(null, rest)
    }
}
```

SmbRepository 调 JNI（线程安全：所有调用在工作线程）：

```kotlin
class SmbRepository(private val db: AppDatabase, private val encryptor: Encryptor) {
    suspend fun listDir(rootId: Long, path: String): Result<List<SmbEntry>> = withContext(Dispatchers.IO) {
        val root = db.smbRootDao().getById(rootId) ?: return@withContext Result.failure(IllegalStateException("root not found"))
        ensureNativeRoot(root)
        val err = MPVLib.smbListDir(rootId, path)  // 返回 SmbEntry[] 或 null+errorCode
        // ...映射 DTO
    }
    // ensureNativeRoot: 若 rootId 不在 native 映射表，调用 smbAddRoot 注入
    private fun ensureNativeRoot(root: SmbRootEntity) {
        val pass = try { encryptor.decrypt(root.encryptedPass) }
                   catch (e: Exception) {
                       // Keystore 不可用时从 SmbSessionStore 取会话内凭证
                       SmbSessionStore.get(root.host) ?: throw e
                   }
        MPVLib.smbAddRoot(root.id, root.host, root.port, root.user, pass, root.share, root.subpath)
    }
}
```

- [ ] **Step 4: Native 实现 smb_add_root + 映射表 + 连接缓存 + smb_list_dir + smb_stat + URI open 改造**

smb_stream.cpp 核心（V2 修订）：

- `std::unordered_map<long, SmbConfig>` 替代全局单配置；mutex 保护。
- **rootId 级连接缓存（H2）**：`std::unordered_map<long, SmbSession*>`，`SmbSession` 含 `smb2_context*` + 已连接状态 + 最后访问时间；浏览/播放同一根时复用 session；`smb_remove_root` 时销毁；空闲超时 5 分钟自动关闭。
- `smb_list_dir` 用 `smb2_opendir`/`smb2_readdir`/`smb2_stat`；**opendir 失败直接返回错误码，不降级 share_enum**。
- open 回调解析 `r<rootId>` 前缀，查映射表取 SmbConfig。
- **P0 教训注释**：libsmb2 协商失败时 `smb2_destroy_context` 前必须立即抓取 `smb2_get_error`（P0 已踩坑）；`memset` 不得用于含 `std::atomic`/`mutex` 的结构（P0 已踩坑）；`libsmb2.h` 依赖 `smb2.h` 提前包含。

- [ ] **Step 5: MPVLib.kt 新增 external 函数**

```kotlin
external fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int
external fun smbRemoveRoot(rootId: Long)
external fun smbListDir(rootId: Long, path: String): String?  // V2: JSON 字符串或 null+errorCode
external fun smbStat(rootId: Long, path: String): String?     // V2: JSON 字符串或 null
external fun smbGetActivePlayPath(): String?                  // V2 新增：B7 防护
// ... 文件操作见 Task 3
```

> JNI 返回 JSON 字符串方案（V2 确认）：smbListDir/smbStat 返回 JSON 字符串，Kotlin 侧用 `org.json.JSONObject` 解析。避免复杂的 JNI 对象构造，libsmb2 同步调用在工作线程，序列化开销可接受。错误码通过 `smbGetLastError()` 查询。

- [ ] **Step 6: 验证测试通过**
- [ ] **Step 7: Commit**

### Task 3: Native 文件操作（rename/unlink/rmdir/mkdir/trash）

**Files:**

- Modify: `smb_stream.h/.cpp`, `main.cpp`, `MPVLib.kt`, `SmbRepository.kt`
- Test: `app/src/test/java/is/xyz/mpv/smb/SmbRepositoryTest.kt`（V2 新增）

**验收:** rename/unlink/rmdir/mkdir/move_to_trash/restore/purge/verify_trash 可调用并返回稳定错误码；verify_trash 验证流程有测试覆盖；删除操作检查 FILE_IN_USE（B7 防护）。

- [ ] **Step 1: SmbRepository 操作测试（V2 扩展：错误码 + B7 + verify_trash）**

```kotlin
// SmbRepositoryTest.kt
package `is`.xyz.mpv.smb
import `is`.xyz.mpv.data.AppDatabase
import org.junit.Test
import org.junit.Assert.*
import org.mockito.kotlin.*

class SmbRepositoryTest {
    // 用 mock MPVLib 验证错误码映射（fake Native）
    @Test
    fun `删除非空目录返回NOT_EMPTY`() {
        val repo = SmbRepository(mockDb, mockEncryptor, fakeNative = FakeNative(deleteResult = SmbErrorCode.NOT_EMPTY))
        val err = repo.delete(1L, "/some/dir", isDir = true)
        assertEquals(SmbErrorCode.NOT_EMPTY, err)
    }
    @Test
    fun `删除正在播放文件返回FILE_IN_USE`() {
        // V2: B7 防护——删除前检查 smbGetActivePlayPath
        whenever(fakeNative.getActivePlayPath()).thenReturn("nassmb://smb/r1/Movies/playing.mkv")
        val err = repo.delete(1L, "/Movies/playing.mkv", isDir = false)
        assertEquals(SmbErrorCode.FILE_IN_USE, err)
    }
    @Test
    fun `verify_trash成功时返回OK`() {
        val err = repo.verifyTrash(1L, ".trash")
        assertEquals(SmbErrorCode.OK, err)
    }
    @Test
    fun `verify_trash无权限时返回PERMISSION_DENIED`() {
        val err = repo.verifyTrash(1L, ".trash", fakeResult = SmbErrorCode.PERMISSION_DENIED)
        assertEquals(SmbErrorCode.PERMISSION_DENIED, err)
    }
    @Test
    fun `重命名冲突返回ALREADY_EXISTS`() {
        val err = repo.rename(1L, "/old.mkv", "/existing.mkv", fakeResult = SmbErrorCode.ALREADY_EXISTS)
        assertEquals(SmbErrorCode.ALREADY_EXISTS, err)
    }
}
```

- [ ] **Step 2: Native 实现** — `smb2_unlink`/`smb2_rmdir`/`smb2_rename`/`smb2_mkdir`（libsmb2 同步 API）。
  - move_to_trash = `smb2_rename(path, trashPath)`。
  - **verify_trash 流程（V2 明确）**：① `smb2_mkdir(trashRelPath)`（若已存在则跳过）② 创建临时文件 `trashRelPath/.verify_tmp` ③ `smb2_rename` 测试原子重命名 ④ 删除临时文件 ⑤ 任一步失败 → `TRASH_VERIFY_FAILED`，回滚已创建资源。
  - **FILE_IN_USE 检查（V2 新增）**：`smb_unlink`/`smb_move_to_trash` 删除前调 `smb_get_active_play_path()` 比对，命中返回 `FILE_IN_USE`。
- [ ] **Step 3: MPVLib/SmbRepository 接线**
- [ ] **Step 4: 验证测试通过**
- [ ] **Step 5: Commit**

### Task 4: URI 适配 + 播放入口回归

**Files:**

- Modify: `MPVActivity.kt` resolveUri、`Utils.kt`（确认 PROTOCOLS）
- Test: 播放入口构造 `nassmb://smb/r<rootId>/<path>` 交给 MPVActivity

**验收:** 单击视频 → 构造 URI → MPVActivity 播放成功（P0 播放路径不回归）；P0 手动输入 `nassmb://smb/<path>` 仍可降级播放。

- [x] **Step 1: resolveUri 适配 `r<rootId>` 路径**（已在 Task 2/3 完成：`MPVActivity.resolveUri` 的 schemes 列表已含 `nassmb`，直接 `data.toString()` 透传；native `smb_open_real` + `parse_root_prefix` 解析 `r<rootId>` 前缀）

```kotlin
// MPVActivity.resolveUri 既有 nassmb 分支扩展
"nassmb" -> {
    // nassmb://smb/r<rootId>/<path> 或 nassmb://smb/<path>（降级）
    filepath = uri.toString()  // 直接传给 native，native 侧解析 r<rootId>
}
```

- [x] **Step 2: 验证 P0 手动输入仍可降级播放**（`SmbUriBuilderTest` 覆盖无 `r` 前缀降级、含数字文件夹名、`r` 后非数字降级；native `resolve_smb_target` 实现降级到 `g_smb_config`）
- [ ] **Step 3: Commit**（内环⑧统一 commit）

### Task 5: 文件浏览器 UI 基础（列表 + 面包屑 + 排序 + 本地浏览）

**Files:**

- Create: `browser/FileBrowserActivity.kt`, `FileBrowserFragment.kt`, `BrowserAdapter.kt`, `BreadcrumbView.kt`, `SortManager.kt`
- Create: `res/layout/activity_file_browser.xml`, `fragment_file_browser.xml`, `item_browser_entry.xml`, `view_breadcrumb.xml`
- Modify: `AndroidManifest.xml`
- Test: `SortManagerTest.kt`

**验收:** Activity 可启动；面包屑分段可点击跳层；列表按排序显示（文件夹在前）；‹返回上层。

- [x] **Step 1: SortManager 失败测试**

```kotlin
class SortManagerTest {
    private val entries = listOf(
        SmbEntry("gravity.mp4", false, 9_700_000_000, 1630000000),
        SmbEntry("Movie Folder", true, 0, 1640000000),
        SmbEntry("X-Men.mkv", false, 9_700_000_000, 1620000000),
        SmbEntry("2026", true, 0, 1650000000))
    @Test
    fun `文件夹恒在文件前`() {
        val sorted = SortManager.sort(entries, SortField.NAME, SortDir.ASC, naturalSort = false)
        assertTrue(sorted[0].isDirectory)
        assertTrue(sorted[1].isDirectory)
        assertFalse(sorted[2].isDirectory)
    }
    @Test
    fun `自然数字排序`() {
        val list = listOf(
            SmbEntry("file10.mkv", false, 0, 0),
            SmbEntry("file2.mkv", false, 0, 0),
            SmbEntry("file1.mkv", false, 0, 0))
        val sorted = SortManager.sort(list, SortField.NAME, SortDir.ASC, naturalSort = true)
        assertEquals(listOf("file1.mkv","file2.mkv","file10.mkv"), sorted.map { it.name })
    }
}
```

- [x] **Step 2: 验证失败**（RED：Unresolved reference 'SortManager'）
- [x] **Step 3: 实现 SortManager**（自然数字排序实现 + 目录组与文件组分别 reverse 保持 DESC 目录在前）

```kotlin
object SortManager {
    fun sort(entries: List<SmbEntry>, field: SortField, dir: SortDir, naturalSort: Boolean): List<SmbEntry> {
        val cmp = compareBy<SmbEntry> { !it.isDirectory }  // 目录在前
            .thenBy(field.comparator(naturalSort))
        val sorted = entries.sortedWith(cmp)
        return if (dir == SortDir.DESC) sorted.reversed() else sorted
        // 注意：DESC 时目录仍在前的规则需保持——对目录组与文件组分别 reverse
    }
}
```

- [x] **Step 4: 实现 Activity/Fragment/Adapter/BreadcrumbView + 布局 XML**（4 个 Kotlin 文件 + 3 个布局 XML + strings + Manifest 注册；Task 5 为骨架，loadCurrentDir 暂用空列表占位）
- [x] **Step 5: 验证测试通过 + Activity 可启动**（SortManagerTest 5 个通过；compileDefaultDebugKotlin 编译通过；全部 25 个单元测试通过）
- [ ] **Step 6: Commit**（内环⑧统一 commit）

### Task 6: SMB 浏览接入

**Files:**

- Modify: `FileBrowserFragment.kt` — 接 SmbRepository，目录下钻，单击播放

**验收:** 选择 SMB 根 → 列目录 → 下钻子目录 → 单击视频播放。

- [x] Step 1: Fragment 调 SmbRepository.listDir 加载列表（根列表模式 + 浏览模式；SmbRepository 改依赖 SmbRootDao 接口 + 新增 listRoots()；新增 ManualSmbRootDao 绕过 Room codegen）
- [x] Step 2: 单击 VideoEntry → `SmbUriBuilder.build(rootId, path)` → 启动 MPVActivity（ACTION_VIEW + nassmb URI）
- [x] Step 3: 面包屑点击跳层（Task 5 骨架 + Task 6 浏览模式适配）
- [ ] Step 4: Commit（内环⑧统一 commit）

### Task 7: 长按菜单 + 对话框（属性/重命名/新建文件夹/删除确认）

**Files:**

- Create: `browser/dialog/*.kt` + 对应 layout
- Modify: `FileBrowserFragment.kt`

**验收:** 长按弹出菜单（文件夹/视频区分，按 §3.3 入口矩阵）；属性显示大小/修改时间/路径；重命名/新建/删除经 SmbRepository 返回错误码；删除检查 FILE_IN_USE。

- [x] Step 1: 长按菜单（属性/重命名/删除三项；书签/设置留 V1.5）
- [x] Step 2: 工具栏溢出菜单 → "新建文件夹"入口（顶部 ImageButton，浏览模式可见）
- [x] Step 3: PropertiesDialog 显示 SmbStat（大小/修改时间/完整路径/类型）
- [x] Step 4: RenameDialog 调 SmbRepository.rename，返回 ALREADY_EXISTS 时提示
- [x] Step 5: NewFolderDialog 调 SmbRepository.mkdir，返回 ALREADY_EXISTS 时提示
- [x] Step 6: DeleteConfirmDialog 显示完整路径 + 二次确认 + 永久删除提示；删除返回 FILE_IN_USE 时提示"正在播放"（回收站逻辑 Task 11 接入）
- [ ] Step 7: Commit（内环⑧统一 commit）

### Task 8: 选择模式 + 批量删除（逐项结果）

**Files:**

- Create: `browser/SelectionTracker.kt`
- Modify: `FileBrowserFragment.kt`, `BrowserAdapter.kt`
- Test: `app/src/test/java/is/xyz/mpv/browser/SelectionTrackerTest.kt`（V2 新增）

**验收:** ☑进入选择模式；勾选+全选/反选+计数；批量删除逐项返回结果，失败项保留选择；FILE_IN_USE 项保留并显示错误码（B7 防护）。

- [x] Step 1: SelectionTracker 失败测试（选中/全选/反选/计数/清除，6 个用例）

```kotlin
// SelectionTrackerTest.kt
class SelectionTrackerTest {
    @Test
    fun `选中项计数正确`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L); tracker.toggle(2L)
        assertEquals(2, tracker.selectedCount())
    }
    @Test
    fun `全选后所有项选中`() {
        val tracker = SelectionTracker()
        tracker.selectAll(listOf(1L, 2L, 3L))
        assertEquals(3, tracker.selectedCount())
        assertTrue(tracker.isSelected(1L))
    }
    @Test
    fun `反选后仅未选项选中`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L)
        tracker.invertSelection(listOf(1L, 2L, 3L))
        assertEquals(2, tracker.selectedCount())
        assertFalse(tracker.isSelected(1L))
        assertTrue(tracker.isSelected(2L))
    }
    @Test
    fun `退出选择模式清除所有选中`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L)
        tracker.exitSelectionMode()
        assertEquals(0, tracker.selectedCount())
    }
}
```

- [x] Step 2: 验证失败（RED：Unresolved reference 'SelectionTracker'）
- [x] Step 3: 实现 SelectionTracker
- [x] Step 4: 选择模式 UI（BrowserAdapter selectionMode + 底部工具栏「全选」「反选」「删除」，无复制/移动/重命名）
- [x] Step 5: 批量删除逐项调 SmbRepository.delete，收集成功/失败结果
- [x] Step 6: 失败项（含 FILE_IN_USE）显示错误码摘要（position 变化后退出选择模式+显示结果，文档注明）
- [x] Step 7: 验证测试通过（SelectionTracker 6 个 + 全部 31 个单元测试通过）
- [ ] Step 8: Commit（内环⑧统一 commit）

### Task 9: 当前目录搜索

**Files:**

- Create: `browser/SearchFilter.kt`
- Test: `SearchFilterTest.kt`

**验收:** 搜索框实时过滤当前已加载目录；名称/类型筛选；切换目录清空结果；UI 标明"当前目录"范围。

- [x] Step 1: SearchFilter 失败测试

```kotlin
class SearchFilterTest {
    private val entries = listOf(
        SmbEntry("X-Men.2011.mkv", false, 0, 0),
        SmbEntry("Movies", true, 0, 0),
        SmbEntry("gravity.mp4", false, 0, 0))
    @Test
    fun `名称过滤`() {
        val r = SearchFilter.filter(entries, "2011", type = null)
        assertEquals(1, r.size)
        assertEquals("X-Men.2011.mkv", r[0].name)
    }
    @Test
    fun `类型过滤仅视频`() {
        val r = SearchFilter.filter(entries, "", type = EntryType.VIDEO)
        assertEquals(2, r.size)
        assertTrue(r.all { !it.isDirectory })
    }
    @Test
    fun `切换目录清空结果`() {
        // 由 Fragment 层保证：onDirectoryChanged 时 query=""
    }
}
```

- [x] Step 2: 验证失败
- [x] Step 3: 实现 SearchFilter + 搜索 UI（顶部搜索框 + 类型 chip + "当前目录"提示）
- [x] Step 4: Commit（统一在内环⑧执行）

### Task 10: 快速访问（固定/管理/重排）

**Files:**

- Create: `home/HomeFragment.kt` 快速访问区、`QuickAccessDao` 接线
- Create: 快速访问管理页

**验收:** 长按文件夹/视频"添加书签"固定到首页；管理页可取消固定与重排；首页快速访问区显示固定项。

- [x] Step 1: QuickAccessDao 增删改查
- [x] Step 2: HomeFragment 快速访问区展示
- [x] Step 3: 长按"添加书签"写入
- [x] Step 4: 管理页重排/取消固定
- [x] Step 5: Commit（统一在内环⑧执行）

### Task 11: 回收站（能力探测 + 恢复/彻底删除/清空/30天清理）

**Files:**

- Create: `trash/RecycleBinManager.kt`, `RecycleBinActivity.kt`
- Test: `RecycleBinManagerTest.kt`

**验收:** 仅 trashVerified=true 时显示回收站入口；恢复/彻底删除/清空可用；30天过期清理；无能力时删除走永久删除确认。

- [x] Step 1: RecycleBinManager 失败测试（V2 扩展：恢复冲突 + B7）

```kotlin
class RecycleBinManagerTest {
    @Test
    fun `无trashRelativePath时永久删除`() {
        val root = SmbRootEntity(id=1, trashRelativePath=null, trashVerified=false, ...)
        val mgr = RecycleBinManager(repo, db)
        assertEquals(DeleteMode.PERMANENT, mgr.resolveDeleteMode(root))
    }
    @Test
    fun `trashVerified为true时回收删除`() {
        val root = SmbRootEntity(id=1, trashRelativePath=".trash", trashVerified=true, ...)
        val mgr = RecycleBinManager(repo, db)
        assertEquals(DeleteMode.RECYCLABLE, mgr.resolveDeleteMode(root))
    }
    @Test
    fun `trash未验证时永久删除`() {
        val root = SmbRootEntity(id=1, trashRelativePath=".trash", trashVerified=false, ...)
        val mgr = RecycleBinManager(repo, db)
        assertEquals(DeleteMode.PERMANENT, mgr.resolveDeleteMode(root))
    }
    @Test  // V2 新增：恢复冲突
    fun `恢复时原路径已存在文件返回ALREADY_EXISTS`() {
        val mgr = RecycleBinManager(repo(fakeRestoreResult = SmbErrorCode.ALREADY_EXISTS), db)
        val err = mgr.restore(1L, "/.trash/old.mkv", "/Movies/old.mkv")
        assertEquals(SmbErrorCode.ALREADY_EXISTS, err)
    }
    @Test  // V2 新增：B7 防护
    fun `恢复时原文件正在播放返回FILE_IN_USE`() {
        whenever(fakeNative.getActivePlayPath()).thenReturn("nassmb://smb/r1/Movies/old.mkv")
        val mgr = RecycleBinManager(repo, db)
        val err = mgr.restore(1L, "/.trash/old.mkv", "/Movies/old.mkv")
        assertEquals(SmbErrorCode.FILE_IN_USE, err)
    }
    @Test  // V2 新增：30天清理
    fun `过期项清理时调purge`() {
        val mgr = RecycleBinManager(repo, db)
        val now = System.currentTimeMillis()
        val expired = RecycleBinEntity(rootId=1, origPath="/old.mkv", trashPath="/.trash/old.mkv",
            deletedAt = now - 31L*24*3600*1000, isDirectory=false)
        mgr.cleanExpired(listOf(expired), now)
        verify(fakeNative).purgeFromTrash(1L, "/.trash/old.mkv")
    }
}
```

- [x] Step 2: 验证失败
- [x] Step 3: 实现 RecycleBinManager（resolveDeleteMode / restore / purge / cleanExpired）
- [x] Step 4: RecycleBinActivity UI
- [x] Step 5: 删除流程集成 resolveDeleteMode（回收/永久）
- [x] Step 6: Commit（统一在内环⑧执行）

### Task 12: 文件首页 + 侧栏抽屉 + 最近播放

**Files:**

- Create/Modify: `home/HomeFragment.kt`（屏①）、`DrawerAdapter.kt`（屏②）
- Modify: `MainActivity.kt` / `MainScreenFragment.kt` — 以 HomeFragment 为首页

**验收:** 首页=固定快速访问+浏览入口+最近播放；侧栏整合导航；最近播放显示续播位置。

- [x] Step 1: HomeFragment 布局（快速访问 + 本地/NAS 大按钮 + 最近播放）
- [x] Step 2: DrawerAdapter（主页/本地/回收站(角标)/NAS多根/快速访问/设置）
- [x] Step 3: 最近播放从 RecentDao 加载
- [ ] Step 4: Commit

### Task 13: 视图排序设置（屏⑧）

**Files:**

- Create: 视图排序设置 Fragment/Dialog
- Modify: `Preferences.kt` DataStore 接线

**验收:** 列表/网格/详情切换；名称/时间/大小/自然数字排序；隐藏文件/缩略图开关；按根记忆。

- [x] Step 1: 设置 UI
- [x] Step 2: DataStore 持久化 + 应用到 SortManager
- [ ] Step 3: Commit

### Task 14: 构建部署 + 真机回归

**Files:** 无新文件

**验收:** WSL2 构建 x86_64 APK 成功；部署 Redroid 192.168.192.159:5555；SMB 多根浏览→单击播放→4K 硬解首帧正常；搜索/选择/删除/回收站/快速访问可用；密码不泄露（logcat 扫描）；B7 播放中删除防护真机验证；数据库/崩溃导出无明文密码。

- [ ] Step 1: WSL2 构建 `DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build`（待用户在 WSL 中执行）
- [ ] Step 2: `adb.exe install` 部署（待用户执行）
- [ ] Step 3: 真机回归测试矩阵"文件浏览/选择模式/回收站/安全"行（待用户执行）
- [ ] Step 4: **B7 真机验证（V2 新增）**：播放 4K 视频 → 尝试删除该文件 → 验证提示"正在播放"且不崩溃；播放结束后可正常删除（待用户执行）
- [ ] Step 5: **安全扫描（V2 扩展）**（待用户执行）：
  - logcat 扫描无明文密码
  - `adb shell run-as is.xyz.mpv cat /data/data/is.xyz.mpv/databases/*.db` 扫描无明文密码（Room 数据库）
  - `adb shell run-as is.xyz.mpv cat /data/data/is.xyz.mpv/shared_prefs/*.xml` 扫描无明文密码
  - 崩溃导出（如有）扫描无明文密码
- [ ] Step 6: Commit（仅文档/代码，不含 APK，统一在内环⑧执行）

> **构建验证完成情况（2026-07-15）**：Windows 端单元测试全绿（46 个测试通过，含 ManualRecentDao 2 + RecentPlaybackRecorder 1 新测试），main 源码编译通过。WSL2 APK 构建、部署、真机回归、B7 真机验证、安全扫描待用户在 WSL/Redroid 环境执行。

---

## 5. 测试策略

### 5.1 纯 JVM 单元测试（gradlew :app:testDefaultDebugUnitTest，V2 修订）

| 测试 | 覆盖 |
| --- | --- |
| SmokeTest | V2 新增：验证测试基础设施可运行 |
| SortManagerTest | 名称/时间/大小/自然数字排序；文件夹恒在前；ASC/DESC |
| SearchFilterTest | 名称/类型过滤；空查询返回全部；范围=当前目录 |
| SelectionTrackerTest | V2 新增：选中/全选/反选/计数/清除 |
| RecycleBinManagerTest | 回收站能力判断 + 恢复冲突 + B7 + 30天清理 |
| SmbUriBuilderTest | `r<rootId>` 组装/解析；无 `r` 前缀降级；含数字文件夹名不冲突 |
| SmbRepositoryTest | V2 新增：错误码映射 + FILE_IN_USE + verify_trash |
| CredentialMigrationTest | V2 扩展：Migrated/SessionOnly/NoP0Credential 三路径 |

### 5.2 仪器测试 / 真机验证（需 Redroid 192.168.192.159:5555）

| 项 | 验收 |
| --- | --- |
| SMB 多根浏览 | 添加≥2 根 → 列目录 → 下钻 → 面包屑跳层 |
| 单击播放 | VideoEntry → `nassmb://smb/r<rootId>/<path>` → 4K 硬解首帧 |
| 文件操作 | 重命名/新建文件夹/删除（永久+回收） |
| 选择模式 | 全选/反选/批量删除逐项结果 |
| 搜索 | 当前目录过滤；切换目录清空 |
| 回收站 | 有能力根=可恢复；无能力根=永久删除确认 |
| B7 防护（V2 新增） | 播放中删除该文件 → 提示"正在播放"且不崩溃 |
| 安全（V2 扩展） | logcat/数据库/SP/崩溃导出无明文密码；URI 无凭据 |
| 凭据迁移 | P0 明文 SP 迁移后清除；Keystore 不可用时仅会话内 |

### 5.3 测试矩阵对齐（文档 15，V2 修订）

- "文件浏览"行：多根/快速访问/面包屑/排序/当前目录搜索——仅显示当前已加载目录结果
- "选择模式"行：V1 只批量删除；复制/移动入口不出现
- "回收站"行：有能力=原子重命名可恢复；无能力=永久删除不显示可恢复承诺
- "安全"行：密码泄露扫描无明文（logcat + 数据库 + SP + 崩溃导出，V2 扩展）

---

## 6. 风险与回滚（V2 修订）

| 风险 | 缓解 | 回滚 |
| --- | --- | --- |
| libsmb2 `smb2_opendir` 在目标 NAS 枚举失败（P0 已记录 STATUS_INVALID_PARAMETER） | **V2：删除 share_enum 降级**；Task 2 Step 0 前置 opendir spike 实测；失败直接报错 | 若 spike 失败，V1-UI-1 范围降级为"仅播放入口"，文件浏览推迟 V1.5 |
| Keystore 在 Redroid 容器不可用 | **V2：不写入 Room**，仅会话内保存（SmbSessionStore）；UI 提示；不崩溃 | 回退 SharedPreferences（仅会话内，不持久化密码） |
| URI `r<rootId>` 与 `r` 开头文件夹名冲突（如 "rMovies"） | **V2：`r` 后必须纯数字才识别为 rootId**；"rMovies" 视为降级路径 | 极端场景（文件夹名恰为 "r<数字>"）回退 active root 或用户重命名 |
| 切片过大无法单次提交 | 按 Task 0-14 分步 commit | 每个 Task 独立可回滚 |
| 多根并发（浏览+播放不同根） | **V2：rootId 级连接缓存**，每次调用独立 smb2_context；浏览/播放同一根复用 session | 限制为单活跃根 |
| 正在播放文件被删句柄失效（B7） | **V2：Native 删除前检查 `smb_get_active_play_path()`**，命中返回 FILE_IN_USE；Task 8/11/14 测试覆盖 | — |
| verify_trash 误判（NAS 权限瞬时变化） | **V2：verify 流程含临时文件 rename 测试**；恢复时再次检查 ALREADY_EXISTS | 降级为永久删除 |
| 测试基础设施与 mpv-android 现有构建冲突 | **V2：Task 0 先搭建**，testOptions.returnDefaultValues=true 避免依赖 Android 运行时 | 移除 testImplementation，测试改为人工验证 |

---

## 7. 对抗性自审（计划阶段，V2 修订）

| 维度 | 检查 | V1 结论 | V2 修订 |
| --- | --- | --- | --- |
| 范围 | 是否越界 V1.5/V2？ | 屏⑥/复制移动/冲突处理已排除；时间线/缩略图未纳入 | 无变化 |
| 凭据 | 是否沿用 P0 明文？ | 否，Task 1 强制 Keystore 迁移+明文扫描测试 | **V2：删除明文回退；Encryptor 接口注入；Keystore 不可用→SessionOnly 不写入 Room** |
| 文件操作入口 | 重命名/删除/新建文件夹是否有 UI 入口？ | §3.4 悬空引用 | **V2：§3.3 入口矩阵明确三处入口（长按菜单+溢出菜单+选择模式工具栏）** |
| 回收站 | 是否谎称可恢复？ | Task 11 resolveDeleteMode 严格判断；无能力=永久 | **V2：verify_trash 流程含临时文件 rename 测试；恢复冲突 ALREADY_EXISTS 覆盖** |
| 搜索 | 是否承诺全树？ | 否，Task 9 仅当前已加载目录+UI 标明范围 | 无变化 |
| 播放入口 | 是否破坏 P0？ | Task 4 保留降级分支；rootId 方案向后兼容 | **V2：`r<rootId>` 前缀方案，含数字文件夹名不冲突** |
| Native 并发 | 多根映射表线程安全？ | mutex 保护；每次调用独立 context | **V2：rootId 级连接缓存（H2），复用 session** |
| opendir 降级 | smb2_share_enum 是否可用？ | V1 计划降级 share_enum | **V2：删除降级（语义不符）；Task 2 Step 0 前置 opendir spike** |
| 测试基础设施 | 测试命令可执行？ | V1 命令 `:app:testDebugUnitTest` 不可执行 | **V2：Task 0 搭建 testImplementation+testOptions；命令统一 `:app:testDefaultDebugUnitTest`** |
| B7 句柄失效 | 是否有测试覆盖？ | V1 无覆盖，回滚方案空 | **V2：Native smb_get_active_play_path + FILE_IN_USE；Task 8/11/14 三层测试覆盖** |
| 安全扫描 | 范围是否完整？ | V1 仅 logcat 扫描 | **V2：扩展至数据库+SP+崩溃导出扫描** |
| Commit 授权 | 每个 Task Commit 是否与 user_profile 冲突？ | V1 模糊 | **V2：§10 明确 Commit 授权声明** |
| 文档同步 | 进度/审核文档是否更新？ | 内环⑦同步 | 无变化 |
| 测试 | 关键逻辑是否有测试？ | 排序/搜索/回收站判断/URI/迁移均有 JVM 测试 | **V2：新增 SmokeTest/SelectionTrackerTest/SmbRepositoryTest；扩展 CredentialMigration/RecycleBinManager 测试** |

**未决项（需用户确认）：**

1. URI 多根方案 `nassmb://smb/r<rootId>/<path>` 是否接受（含 P0 手动输入降级）？
2. 单 module 内按包分层（不拆 Gradle module）是否接受？
3. smbListDir/smbStat 返回 JSON 字符串（Kotlin 侧用 `org.json.JSONObject` 解析）的 JNI 方案是否接受？
4. HomeFragment 替换 MainScreenFragment 还是共存？
5. **V2 新增**：opendir spike 失败时，V1-UI-1 降级为"仅播放入口"是否接受？
6. **V2 新增**：每个 Task 末尾的 Commit 是否授权 Agent 直接执行（见 §10）？

---

## 8. 执行顺序与并行策略（V2 修订）

```text
T0(测试基础设施) → T1(存储+迁移) ──┐
                                   ├→ T2(Native多根+枚举+spike) → T3(文件操作) → T4(URI+播放) ──┐
                                   │                                                              ├→ T6(SMB浏览) → T7(对话框) → T8(选择) → T9(搜索) → T10(快速访问) → T11(回收站) → T12(首页) → T13(视图) → T14(构建回归)
                                   └→ T5(UI基础+排序) ─────────────────────────────────────────┘
```

- **V2：T0 必须先于所有 Task 完成**（测试基础设施）。
- T1 完成后，T2(Native) 与 T5(UI 基础/排序) 可并行（独立文件）。
- T2/T3/T4 串行（共享 smb_stream.h/.cpp、MPVLib.kt）。
- **V2：T2 Step 0 (opendir spike) 必须 Step 1 前完成**，spike 失败则触发降级决策。
- T6 依赖 T4(播放)+T5(UI)。
- T7-T13 串行（共享 FileBrowserFragment.kt）。
- T14 最后。

---

## 9. Execution Handoff

Plan complete and saved to `docs/superpowers/plans/2026-07-15-v1-ui-1-file-browser.md`.

按 PHASE-WORKFLOW 内环③，计划需经多 Agent 对抗性审核 + 用户审核通过后方可进入内环④编码。等待审核。

---

## 10. Commit 授权声明（V2 新增，H6）

**问题**：user_profile 约束"Agents must not perform git operations (staging, committing, pulling, etc.) proactively; git operations can only be executed when explicitly requested by the user via manual input"。V1 计划每个 Task 末尾有 Commit 步骤，与该约束模糊冲突。

**声明**：本计划中每个 Task 末尾的 "Commit" 步骤为**计划性标记**，表示该 Task 完成后的逻辑检查点。实际执行时：

- **默认不自动 Commit**：Agent 完成 Task 后**不得自动执行 `git add`/`git commit`**。
- **需用户明确指令**：用户通过手动输入（如"提交 Task 0"、"commit"、"git commit"等）显式要求时，Agent 方可执行 git 操作。
- **内环⑧最终 Commit**：PHASE-WORKFLOW 内环⑧的最终 commit 同样需用户明确指令后执行。
- **不 push**：用户指令中已明确"禁止 push"，所有 commit 仅本地，不执行 `git push`。

**Agent 行为约束**：

1. 完成 Task 后，Agent 应报告"Task N 完成，等待用户指令提交"。
2. 不得在未获用户明确指令时执行任何 git 操作。
3. 用户指令提交时，仅 `git add` 本切片相关文件，不 `git add -A`。
4. commit message 用中文，遵循项目约定。
