package com.dichgame.app

/**
 * Thay các mục liên quan bằng một mục mới tại vị trí xuất hiện sớm nhất,
 * tránh đẩy câu đã được sửa xuống cuối hàng đợi và làm đảo thứ tự hội thoại.
 */
internal fun <T> java.util.ArrayDeque<T>.replaceRelatedPreservingPosition(
    replacement: T,
    matches: (T) -> Boolean,
): Boolean {
    val snapshot = toList()
    val keep = snapshot.map { item -> !matches(item) }
    val firstMatch = keep.indexOfFirst { !it }
    if (firstMatch < 0) return false

    clear()
    snapshot.forEachIndexed { index, item ->
        if (index == firstMatch) addLast(replacement)
        if (keep[index]) addLast(item)
    }
    return true
}

/** Chỉ coi hai dòng có thể là cùng người nói khi một bên chưa rõ tên hoặc hai tên trùng nhau. */
internal fun subtitleSpeakersMayMatch(first: String?, second: String?): Boolean =
    first.isNullOrBlank() || second.isNullOrBlank() || first.equals(second, ignoreCase = true)
