package `is`.xyz.mpv.text

data class TextChunk(val index: Int, val text: String)

object TextReadOnlyChunker {
    const val MAX_UTF16_UNITS = 65536

    fun split(text: String, maxUnits: Int = MAX_UTF16_UNITS): List<TextChunk> {
        require(maxUnits >= 2)
        if (text.isEmpty()) return listOf(TextChunk(0, ""))
        val result = ArrayList<TextChunk>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxUnits, text.length)
            if (end < text.length && end > start && text[end - 1].isHighSurrogate()) end--
            if (end < text.length && end > start && text[end - 1] == '\r' && text[end] == '\n') end--
            if (end == start) end = minOf(start + maxUnits, text.length)
            result += TextChunk(result.size, text.substring(start, end))
            start = end
        }
        return result
    }
}
