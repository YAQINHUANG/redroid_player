# P0 切片计划：mpv VA-API 硬解证据闭环 + libsmb2 SMB 流注入

**修订历史:**

- V1 (2026-07-15): 初始版本。覆盖 P0-A-2 硬解证据闭环与 P0-A-3 libsmb2 SMB 流注入两个子切片。

**切片ID：** P0-A-2 + P0-A-3（合并执行，共享 Redroid 设备与 WSL2 构建环境，串行设备操作）

**主工作流：** code-review-bugfix.md（P0-A-2 证据采集/系统化调试）+ feature-addition.md（P0-A-3 libsmb2 stream_cb 新增）

**底座状态：** mpv-android 单底座已冻结（Overlay §4 红线），LibVLC 路线已放弃，poc-libvlc 冻结为只读历史

---

## 一、文档漂移记录（只读审核发现）

| 文档 | 漂移内容 | 处置 |
|------|----------|------|
| 文档 11 §0 | 仍标注"底座未冻结"，与 Overlay §4"底座已冻结为 mpv 单底座"矛盾 | 内环⑦在文档11追加V7修订，移除"底座未冻结"说明，确认为mpv单底座正式设计 |
| 文档 24 §5 | 部署命令路径写 `D:\Dev\Android\sdk\platform-tools\adb.exe`，但当前会话直接用 `adb` 命令可用 | 保留原路径，实际执行用 `adb` 简化 |

---

## 二、子切片 A：P0-A-2 mpv VA-API 硬解证据闭环

### 目标

完成硬解证据 3 的采集或显式豁免，形成最终证据链。

### 当前证据状态

| 证据 | 状态 | 数据来源 |
| ------ | ------ | ---------- |
| 证据1（解码器名） | ✅ | `build_output/mpv_hwdec_vaapi_log.txt`：`Using hardware decoding (vaapi-copy)` |
| 证据2（稳定帧） | ✅ | `build_output/mpv_hwdec_vaapi.png`（139KB，≥30秒播放） |
| 证据3（intel_gpu_top） | 🔴 待采集 | fnOS SSH 不可连，需尝试无SSH方案 |
| 替代证据B1（CPU对比） | ✅ | mpv硬解~96% vs LibVLC软解~180% |
| 替代证据B3（GPU频率） | 🟡 单点700MHz | 需补采集空闲 vs 播放对比 |

### 证据3采集方案（按优先级顺序尝试）

### 方案1：adb shell 尝试 intel_gpu_top

```text
adb -s 192.168.192.159:5555 shell which intel_gpu_top
adb -s 192.168.192.159:5555 shell intel_gpu_top -s 1 -l 3
```

- 预期：大概率不可用（容器内通常未安装intel_gpu_top）
- 成功判据：输出Video/VEBox引擎占用百分比

### 方案2：adb shell 尝试 i915 debugfs

```text
adb -s 192.168.192.159:5555 shell ls /sys/kernel/debug/dri/0/
adb -s 192.168.192.159:5555 shell cat /sys/kernel/debug/dri/0/i915_frequency_info
adb -s 192.168.192.159:5555 shell cat /sys/kernel/debug/dri/0/i915_gpu_load 2>/dev/null
```

- 需要debugfs挂载，容器内大概率未挂载
- 需root权限（Redroid默认root）

### 方案3：GPU频率空闲 vs 播放对比（补采B3）

```text
# 空闲时（无播放）
adb -s 192.168.192.159:5555 shell cat /sys/class/drm/card0/gt_cur_freq_mhz
# 启动mpv播放4K后5秒
adb -s 192.168.192.159:5555 shell am start -a android.intent.action.VIEW -d "content://media/external_primary/video/media/1000001093" -t "video/*" -n is.xyz.mpv/.MPVActivity
sleep 8
adb -s 192.168.192.159:5555 shell cat /sys/class/drm/card0/gt_cur_freq_mhz
```

- 空闲时GPU通常在最低频（如300MHz），播放硬解时升高（如700MHz+）
- 频率提升是GPU活跃的间接证据

### 方案4：CPU占用精确采集（强化B1）

```text
# 清空logcat，启动播放，采集10轮top数据
adb -s 192.168.192.159:5555 logcat -c
adb -s 192.168.192.159:5555 shell am start -a android.intent.action.VIEW -d "content://media/external_primary/video/media/1000001093" -t "video/*" -n is.xyz.mpv/.MPVActivity
sleep 10
adb -s 192.168.192.159:5555 shell top -d 2 -n 10 | grep mpv
# 同时采集logcat确认vaapi
adb -s 192.168.192.159:5555 logcat -d -v threadtime | grep -E "vaapi|hardware decoding"
```

- 记录mpv进程CPU%稳定区间
- vaapi-copy目标CPU < 50%为合格（根据Overlay性能要求）

### 显式豁免条件

如果方案1-2均失败（直接证据不可采集），则：

1. 在本计划和文档23/28中显式记录"fnOS SSH不可连，intel_gpu_top直接证据不可采集"
2. 用以下组合作为"部分闭环判据"：
   - 证据1（vaapi-copy日志）✅
   - 证据2（稳定帧≥30秒）✅
   - B1（CPU对比：mpv硬解 vs LibVLC软解差异显著）✅
   - B3强化（GPU频率：空闲 vs 播放显著提升）🟡→需补采
3. 更新P0-A-2状态为✅（部分证据闭环），在文档中标注已知例外
4. 风险记录：dmabuf_interop_gl零拷贝路径未验证，vaapi-copy为copy路径（GPU解码→拷回内存→GPU渲染）

### vaapi-copy性能可接受性验证

- 播放真实4K HDR片源≥30秒
- 记录CPU占用（目标<50%）
- 记录帧率稳定性（无明显掉帧）
- 音画同步正常（观察≥30秒无漂移）
- 截图确认画面正常（无绿屏/花屏）

---

## 三、子切片 B：P0-A-3 mpv libsmb2 SMB 流注入

### 目标（SMB 流注入）

验证mpv通过libsmb2 + stream_cb读取SMB流的可行性。

### API确认（source-driven-development结果）

**mpv stream_cb API（github/libmpv/include/mpv/stream_cb.h）：**

- API版本标记："Warning: this API is not stable yet"
- 注册函数：`int mpv_stream_cb_add_ro(mpv_handle *ctx, const char *protocol, void *user_data, mpv_stream_cb_open_ro_fn open_fn)`
- open回调签名：`typedef int (*mpv_stream_cb_open_ro_fn)(void *user_data, char *uri, mpv_stream_cb_info *info)`
- info结构需填充：cookie, read_fn, seek_fn, size_fn, close_fn, cancel_fn
- 回调约束：不得在回调中调用同一mpv实例API；read为阻塞模式；cancel从独立线程调用不阻塞
- 注册时机：mpv_create()之后、mpv_initialize()之前（当前main.cpp的结构正好匹配）

**libsmb2同步API（github/libsmb2/include/smb2/libsmb2.h）：**

- URL解析：`smb2_parse_url()` / `smb2_destroy_url()`（URL格式：`smb://[domain;][user@]server[:port]/share/path`）
- 上下文：`smb2_init_context()` / `smb2_destroy_context()`
- 认证：`smb2_set_password()` / `smb2_set_security_mode()`
- 连接：`smb2_connect_share(server, share, user)` / `smb2_disconnect_share()`
- 文件操作：`smb2_open(path, flags)` / `smb2_pread(smb2, fh, buf, count, offset)` / `smb2_lseek()` / `smb2_fstat()` / `smb2_close()`
- 关键发现：使用`smb2_pread()`（带偏移的pread）而非`smb2_read()`+`smb2_lseek()`，更适合mpv多线程read场景
- 注意：smb2-cat-sync.c中用poll+service循环来处理异步事件，同步API内部也需要事件循环驱动

### libsmb2交叉编译步骤

**构建环境：** WSL2 Ubuntu（与mpv-android构建链共用，已有NDK r29）

### 步骤1：编写libsmb2交叉编译脚本

- 复用现有vaapi_cross.sh的crossfile机制
- 使用Android NDK x86_64 standalone toolchain
- libsmb2使用autotools（configure.ac + Makefile.am）或CMake（CMakeLists.txt存在）
- 优先用CMake（更现代，与mpv-android的meson体系更兼容）
- 关键编译选项：
  - 目标：x86_64-linux-android
  - 禁用examples/tests/docs
  - 启用static library（.a），可选shared library（.so）
  - 无krb5/gssapi依赖（Android上不需要Kerberos）
- 产物：`buildscripts/prefix/x86_64/lib/libsmb2.a` + 头文件到`include/smb2/`

### 步骤2：集成到mpv-android构建体系

- 在buildscripts/scripts/下新增`libsmb2.sh`（参考现有ffmpeg.sh/mpv.sh模式）
- 修改mpv-android.sh在ndk-build阶段链接libsmb2
- 修改Android.mk添加libsmb2 PREBUILT_STATIC_LIBRARY
- 修改main.cpp的jni/Android.mk链接libsmb2

### stream_cb包装层设计

**协议名：** `nassmb`（URI格式：`nassmb://<encoded-smb2-url>`）

- 简化方案：`nassmb://<base64encoded-smb2-url>` 或直接传递smb2 URL参数
- 第一版简化：URI直接传path部分，连接参数（server/share/user/pass）通过独立JNI接口预设

**文件结构：**

```text
app/src/main/jni/
├── smb_stream.cpp          # 新增：libsmb2 stream_cb实现
├── smb_stream.h            # 新增：头文件
├── main.cpp                # 修改：注册stream_cb
└── Android.mk              # 修改：链接libsmb2
```

**核心数据结构：**

```cpp
struct SmbStreamCookie {
    struct smb2_context *smb2;
    struct smb2fh *fh;
    int64_t file_size;
    std::atomic<bool> cancelled;
    pthread_mutex_t read_mutex;
};
```

**回调映射：**

| mpv回调 | libsmb2操作 | 备注 |
| --------- | ------------ | ------ |
| open_fn | smb2_parse_url → smb2_init_context → smb2_set_password → smb2_connect_share → smb2_open → smb2_fstat | 返回SmbStreamCookie |
| read_fn | smb2_pread(fh, buf, nbytes, current_offset) | 阻塞读；处理-EAGAIN重试；cancel检查 |
| seek_fn | 更新cookie内当前偏移（实际seek由pread的offset参数完成） | smb2_pread自带offset，无需显式lseek |
| size_fn | 返回fstat获取的file_size | |
| close_fn | smb2_close → smb2_disconnect_share → smb2_destroy_context → free cookie | |
| cancel_fn | 设置cancelled原子标记 | 从独立线程调用，不阻塞 |

**关键设计决策：**

1. **每个stream实例独立smb2_context**：避免多线程共享libsmb2上下文的线程安全问题；代价是每个播放连接独立认证，可通过连接池优化（P1阶段）
2. **使用smb2_pread带offset读取**：不需要维护文件指针状态，seek只需记录偏移，pread原子完成定位+读取
3. **事件循环处理**：libsmb2同步API内部需要poll/service循环驱动。检查smb2_pread是否在内部处理了事件循环；如果没有，需要在read中调用smb2_run_events()或使用同步模式
4. **线程安全**：mpv read回调在demux线程调用，cancel从独立线程调用；使用`atomic<bool>` for cancelled标志，pthread_mutex保护smb2_context访问（如需要）

### SMB凭证依赖与阻塞处理

**凭证来源：**

- 需要用户提供：飞牛NAS SMB账号、密码、至少一个真实4K文件的SMB路径
- **凭证安全红线**：账号/密码不得写入代码、日志、Git提交
- 凭证传递方式：JNI接口在运行时传入（Java侧从Keystore/SharedPreferences获取），Native侧存储在内存中，close时清零
- POC阶段简化：通过mpv命令选项或环境变量临时传入，不持久化

**阻塞处理：**

- 如果用户**未提供**SMB凭证：
  1. 先用本地文件验证stream_cb注入机制（自定义protocol读本地文件）
  2. SMB真实长片测试标记为阻塞，留给P0-C-1
  3. 记录stream_cb机制本身是否可用（open/read/seek/close/callback链路是否正确）
- 如果用户**提供**SMB凭证：
  1. 直接进行真实SMB流测试
  2. 验证项：首帧、≥60秒稳定播放、Seek、断线处理

**本地验证方案（无SMB凭证时）：**

- 注册`nassmb`协议，但内部用fopen/fread实现一个本地文件stream_cb
- 验证mpv是否正确调用open/read/seek/size/close回调
- 验证能正常播放通过`nassmb://local/path`传入的文件
- 这证明stream_cb注入机制本身正确，libsmb2集成仅需替换read实现

### 风险与Plan B

| 风险 | 影响 | Plan B |
| ------ | ------ | -------- |
| stream_cb API不稳定/签名变化 | stream_cb注册失败 | 查libmpv源码中stream_cb.c确认当前版本实际实现；如有变化按实际签名适配 |
| libsmb2同步API内部事件循环问题 | smb2_pread阻塞不返回或数据错误 | 改用async API + 自定义事件循环（参考smb2-cat-async.c的poll+service模式） |
| libsmb2交叉编译失败（依赖问题） | 无法产出Android可用库 | 评估SMBJ Java方案或HTTP Range代理（文档14§6） |
| libsmb2线程安全问题 | 多线程回调崩溃 | 加mutex串行化所有smb2操作；或每个操作独立context |
| SMB读取吞吐不足（<100Mbps） | 4K码率播放卡顿 | 调大read buffer（从默认64KB到1MB+）；预读缓冲；评估HTTP代理方案 |
| SMB凭证未到位 | 无法进行真实SMB测试 | 本地文件stream_cb验证机制，标记阻塞 |
| vaapi-copy CPU过高（>50%） | 4K软拷贝开销大 | 评估零拷贝vaapi路径或降级1080p |

---

## 四、执行顺序

**串行约束：** Redroid设备操作必须串行（adb命令不可并行）；WSL2构建可与设备测试交替进行。

1. **P0-A-2（轻量，预计30分钟）**
   - 清空logcat，启动mpv播放4K
   - 等待10秒，采集CPU数据（top -d 2 -n 10）
   - 采集空闲/播放GPU频率对比
   - 尝试intel_gpu_top和debugfs（快速失败即可）
   - 播放≥30秒，截图
   - 停止播放，记录结果
   - 做出豁免或闭环决策

2. **P0-A-3（重量，预计2-4小时）**
   - WSL2交叉编译libsmb2
   - 编写smb_stream.cpp包装层（第一版先用本地文件fopen验证机制）
   - 修改main.cpp注册stream_cb
   - 修改Android.mk集成libsmb2
   - WSL2构建APK
   - Windows侧部署到Redroid
   - 本地文件stream_cb测试（通过nassmb://协议播放本地文件）
   - 如有SMB凭证，进行真实SMB测试；否则标记阻塞

---

## 五、验收标准

### P0-A-2验收

- [ ] 证据3直接采集尝试完成（无论成功/失败，有命令输出记录）
- [ ] GPU频率空闲vs播放对比数据采集完成
- [ ] CPU占用精确数据采集完成（10轮top）
- [ ] 真实4K播放≥30秒，截图正常
- [ ] 显式豁免决策记录（如直接证据不可得）或证据3采集成功
- [ ] 文档23/28状态更新

### P0-A-3验收

- [ ] libsmb2交叉编译成功，产出x86_64 .a/.so
- [ ] APK构建成功，包含libsmb2
- [ ] stream_cb注册成功（mpv不报错，识别nassmb://协议）
- [ ] 本地文件通过nassmb://协议可正常播放（首帧+≥30秒+Seek）
- [ ] 如有SMB凭证：真实SMB流首帧+≥60秒+Seek验证
- [ ] 如无SMB凭证：记录阻塞，本地机制验证通过
- [ ] 安全：SMB凭证处理逻辑不写入日志/代码

### 退出条件

- P0-A-2状态更新为✅（部分证据闭环，含显式豁免记录）
- P0-A-3：stream_cb机制验证通过（本地文件或SMB均可）
- 无未修复的严重/高问题
- 相关文档同步更新
- commit完成（不push）

---

## 六、构建验证门禁

```bash
# WSL2中构建mpv-android（含libsmb2）
cd /mnt/e/Qin/ai/redroid_player/github/mpv-android
./buildall.sh

# Windows侧部署测试
adb connect 192.168.192.159:5555
adb -s 192.168.192.159:5555 install -r build_output/mpv-android-x86_64-vaapi-debug.apk
# 本地文件测试（先验证stream_cb机制）
adb -s 192.168.192.159:5555 shell am start -a android.intent.action.VIEW -d "nassmb://local/data/local/tmp/test.mp4" -t "video/*" -n is.xyz.mpv/.MPVActivity
```

---

## 七、待用户确认项

1. **SMB凭证**：是否提供飞牛NAS的SMB账号、密码、测试文件路径？
   - 如提供：可进行真实SMB流测试
   - 如不提供：仅做本地文件stream_cb机制验证，真实SMB测试留待P0-C-1
