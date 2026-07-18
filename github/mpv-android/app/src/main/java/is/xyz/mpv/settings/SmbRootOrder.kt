package `is`.xyz.mpv.settings

/** SMB 根列表重排（上移/下移） */
object SmbRootOrder {
    /** dir: -1 上移，+1 下移；成功返回 true */
    fun move(ids: MutableList<Long>, index: Int, dir: Int): Boolean {
        val target = index + dir
        if (index !in ids.indices || target !in ids.indices) return false
        val tmp = ids[index]
        ids[index] = ids[target]
        ids[target] = tmp
        return true
    }
}
