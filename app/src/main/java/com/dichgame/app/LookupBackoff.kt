package com.dichgame.app

/** Tạm ngừng hỏi một máy chủ tra cứu đang lỗi, để câu thoại không phải chờ vô ích trước khi dịch. */
internal class LookupBackoff(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var failures = 0
    private var resumeAt: Long? = null

    @Synchronized
    fun ready(): Boolean = resumeAt?.let { now() - it >= 0 } ?: true

    @Synchronized
    fun answered() {
        failures = 0
        resumeAt = null
    }

    /** [code] là mã HTTP, null nếu không nối được hoặc quá giờ. */
    @Synchronized
    fun failed(code: Int?) {
        if (code == REJECTED_REQUEST) return
        failures++
        if (code == MISSING_SERVICE) resumeAt = now() + MISSING_MILLIS
        else if (failures >= FAILURES_BEFORE_PAUSE) resumeAt = now() + PAUSE_MILLIS
    }

    companion object {
        const val MISSING_MILLIS = 600_000L
        const val PAUSE_MILLIS = 60_000L
        private const val FAILURES_BEFORE_PAUSE = 2
        private const val REJECTED_REQUEST = 400
        private const val MISSING_SERVICE = 404
    }
}
