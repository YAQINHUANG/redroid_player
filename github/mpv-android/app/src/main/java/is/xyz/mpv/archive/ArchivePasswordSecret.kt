package `is`.xyz.mpv.archive

import java.util.Arrays

/** 归档密码的短生命周期容器；不提供 String 转换，也不参与任务序列化。 */
class ArchivePasswordSecret(password: CharArray) : AutoCloseable {
    init {
        require(password.size <= MAX_CODE_UNITS) { "密码长度超过限制" }
    }

    private val value = password.copyOf()
    @Volatile
    private var cleared = false

    @Synchronized
    fun copyForNative(): CharArray = value.copyOf()

    @Synchronized
    fun clear() {
        if (cleared) return
        Arrays.fill(value, '\u0000')
        cleared = true
    }

    fun isCleared(): Boolean = cleared

    override fun close() = clear()

    override fun toString(): String = "ArchivePasswordSecret(cleared=$cleared)"

    companion object {
        const val MAX_CODE_UNITS = 1024
    }
}
