package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry

// 排序字段
enum class SortField {
    NAME,
    MODIFIED,
    SIZE;

    fun comparator(naturalSort: Boolean): Comparator<SmbEntry> = when (this) {
        NAME -> if (naturalSort) NaturalOrderComparator else StringCaseComparator
        MODIFIED -> compareBy { it.mtime }
        SIZE -> compareBy { it.size }
    }
}

// 排序方向
enum class SortDir { ASC, DESC }

// 自然数字排序比较器：file1 < file2 < file10
object NaturalOrderComparator : Comparator<SmbEntry> {
    override fun compare(a: SmbEntry, b: SmbEntry): Int {
        return naturalCompare(a.name, b.name)
    }

    // 自然数比较：数字部分按数值比较，非数字部分按字符比较（不区分大小写）
    private fun naturalCompare(s1: String, s2: String): Int {
        var i = 0
        var j = 0
        while (i < s1.length && j < s2.length) {
            val c1 = s1[i]
            val c2 = s2[j]
            if (c1.isDigit() && c2.isDigit()) {
                // 提取连续数字
                val start1 = i
                while (i < s1.length && s1[i].isDigit()) i++
                val start2 = j
                while (j < s2.length && s2[j].isDigit()) j++
                val num1 = s1.substring(start1, i).trimStart('0')
                val num2 = s2.substring(start2, j).trimStart('0')
                // 先按长度比较（更长数值更大），再按字符串比较
                val lenCmp = num1.length.compareTo(num2.length)
                if (lenCmp != 0) return lenCmp
                val numCmp = num1.compareTo(num2)
                if (numCmp != 0) return numCmp
            } else {
                // 非数字字符：不区分大小写比较
                val lc1 = c1.lowercaseChar()
                val lc2 = c2.lowercaseChar()
                if (lc1 != lc2) return lc1.compareTo(lc2)
                i++
                j++
            }
        }
        // 其中一个已到末尾，短者在前
        return (s1.length - i).compareTo(s2.length - j)
    }
}

// 普通字符串比较器（不区分大小写）
object StringCaseComparator : Comparator<SmbEntry> {
    override fun compare(a: SmbEntry, b: SmbEntry): Int {
        return a.name.lowercase().compareTo(b.name.lowercase())
    }
}

// 排序管理器：目录恒在文件前，目录组与文件组分别应用方向
object SortManager {
    fun sort(entries: List<SmbEntry>, field: SortField, dir: SortDir, naturalSort: Boolean): List<SmbEntry> {
        val comparator = field.comparator(naturalSort)
        val dirs = entries.filter { it.isDirectory }.sortedWith(comparator)
        val files = entries.filter { !it.isDirectory }.sortedWith(comparator)
        // DESC 时目录组与文件组分别 reverse，保持目录在前
        val orderedDirs = if (dir == SortDir.DESC) dirs.reversed() else dirs
        val orderedFiles = if (dir == SortDir.DESC) files.reversed() else files
        return orderedDirs + orderedFiles
    }
}
