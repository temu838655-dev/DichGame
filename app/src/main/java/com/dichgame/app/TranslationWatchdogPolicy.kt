package com.dichgame.app

/**
 * Mỗi dòng dịch được cấp một cửa sổ riêng. Một request có thể đi qua Gemini
 * rồi CloudAPI; 70 giây bao phủ hai timeout mạng (8 giây kết nối + 20 giây đọc
 * mỗi lượt) và một khoảng đệm nhỏ cho xử lý/callback.
 */
internal object TranslationWatchdogPolicy {
    const val TIMEOUT_MS = 70_000L

    fun isExpired(startedAtElapsedMs: Long, nowElapsedMs: Long): Boolean =
        nowElapsedMs >= startedAtElapsedMs &&
            nowElapsedMs - startedAtElapsedMs >= TIMEOUT_MS
}
