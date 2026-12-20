package com.um.carpool.core.ui

/** Measures the first rendered feed item after the Firestore listener is attached. */
class PerformanceBenchmark(private val nanoTime: () -> Long = System::nanoTime) {
    private var startNanos: Long? = null
    private var endNanos: Long? = null

    @Synchronized
    fun queryStarted() {
        if (startNanos == null) startNanos = nanoTime()
    }

    @Synchronized
    fun itemDrawn() {
        if (startNanos != null && endNanos == null) endNanos = nanoTime()
    }

    val elapsedMillis: Double?
        @Synchronized get() {
            val start = startNanos ?: return null
            val end = endNanos ?: return null
            return (end - start) / 1_000_000.0
        }

    companion object {
        const val FEED_LIMIT_MILLIS = 2_000.0
    }
}
