package `is`.xyz.mpv.home

import androidx.annotation.DrawableRes

// 屏② 侧栏抽屉条目类型
enum class DrawerItemType {
    HOME,              // 主页
    LOCAL,             // 本地文件
    RECYCLE_BIN,       // 回收站（角标显示数量）
    ADD_NAS,           // 添加 NAS 配置
    SMB_ROOT,          // NAS 多根（每根一项）
    QUICK_ACCESS,      // 快速访问管理
    SETTINGS           // 设置
}

// 侧栏抽屉数据模型
data class DrawerEntry(
    val type: DrawerItemType,
    val title: String,
    @DrawableRes val iconRes: Int? = null,
    val rootId: Long? = null,        // 仅 SMB_ROOT 类型使用
    val badgeCount: Int = 0          // 仅 RECYCLE_BIN 类型使用
)
