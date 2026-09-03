package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTraceTest {

    @Test
    fun section_usesFixedName_andPairsBeginEnd() {
        val events = mutableListOf<String>()
        val trace = TimelineTrace(object : TimelineTraceSink {
            override fun begin(name: String) {
                events += "begin:$name"
            }

            override fun end() {
                events += "end"
            }
        })

        val result = trace.section(TimelineTraceSection.FRAME) { "ok" }

        assertEquals("ok", result)
        assertEquals(listOf("begin:Timeline::Frame", "end"), events)
    }
}
