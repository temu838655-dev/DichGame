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
    val matching = snapshot.indices.filter { matches(snapshot[it]) }
    if (matching.isEmpty()) return false
    val first = matching.first()
    clear()
    snapshot.forEachIndexed { index, item ->
        if (index == first) addLast(replacement)
        if (!matches(item)) addLast(item)
    }
    return true
}
