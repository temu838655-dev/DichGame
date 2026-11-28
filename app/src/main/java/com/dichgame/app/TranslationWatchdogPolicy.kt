package com.dichgame.app

/**
 * Mỗi dòng dịch được cấp một cửa sổ riêng. Chế độ AI tự động có thể đợi khóa Gemini
 * đang bận tối đa 30 giây, gọi Gemini (8 giây kết nối + 20 giây đọc), rồi thử CloudAPI
 * với timeout mạng tương tự. 95 giây bao phủ tổng thời gian đó và một khoảng đệm.
 */
internal object TranslationWatchdogPolicy {
    const val TIMEOUT_MS = 95_000L

    fun isExpired(startedAtElapsedMs: Long, nowElapsedMs: Long): Boolean =
        nowElapsedMs >= startedAtElapsedMs &&
            nowElapsedMs - startedAtElapsedMs >= TIMEOUT_MS
}
