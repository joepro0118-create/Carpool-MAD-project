package com.um.carpool.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceBenchmarkTest {
    @Test
    fun ignoresEarlyDrawsAndRecordsOnlyTheFirstFrameAfterTheQuery() {
        var nanos = 100_000_000L
        val benchmark = PerformanceBenchmark { nanos }
        benchmark.itemDrawn()
        assertNull(benchmark.elapsedMillis)

        benchmark.queryStarted()
        nanos = 150_000_000L
        benchmark.queryStarted()
        nanos = 426_500_000L
        benchmark.itemDrawn()
        nanos = 557_000_000L
        benchmark.itemDrawn()

        assertEquals(326.5, checkNotNull(benchmark.elapsedMillis), 0.00001)
    }
}
