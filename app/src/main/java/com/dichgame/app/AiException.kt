package com.dichgame.app

/**
 * [retryAfterMs]: máy chủ bảo chờ bao lâu rồi thử lại (0 nếu không nói). [perDay]: hết hạn mức theo ngày (chờ tới hôm sau).
 * [badKey]: chính khóa này sai, hết hạn hoặc bị thu hồi.
 */
class AiException(
    val code: Int, message: String, val retryAfterMs: Long = 0L, val perDay: Boolean = false, val badKey: Boolean = false, val billingLimit: Boolean = false,
) : Exception(message)
