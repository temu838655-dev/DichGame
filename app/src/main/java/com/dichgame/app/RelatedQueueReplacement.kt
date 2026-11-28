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
    // Đánh giá mỗi phần tử đúng một lần: predicate có thể tốn chi phí hoặc phụ thuộc trạng thái.
    val keep = snapshot.map { item -> !matches(item) }
    val firstMatch = keep.indexOfFirst { shouldKeep -> !shouldKeep }
    if (firstMatch < 0) return false

    clear()
    snapshot.forEachIndexed { index, item ->
        if (index == firstMatch) addLast(replacement)
        if (keep[index]) addLast(item)
    }
    return true
}

/**
 * Chỉ coi hai dòng là cùng người nói khi ít nhất một bên chưa xác định được tên,
 * hoặc hai tên đã biết trùng nhau. Tránh sửa nhầm câu lặp của nhân vật khác.
 */
internal fun subtitleSpeakersMayMatch(first: String?, second: String?): Boolean =
    first.isNullOrBlank() || second.isNullOrBlank() || first.equals(second, ignoreCase = true)

/**
 * Bỏ phần tử có mốc thời gian cũ nhất. Nếu trùng mốc, giữ nguyên quy tắc
 * chọn phần tử xuất hiện trước trong hàng đợi để kết quả luôn xác định.
 */
internal fun <T> java.util.ArrayDeque<T>.removeOldestBy(timestamp: (T) -> Long): T? {
    val snapshot = toList()
    if (snapshot.isEmpty()) return null

    var oldestIndex = 0
    var oldestTime = timestamp(snapshot[0])
    for (index in 1 until snapshot.size) {
        val candidateTime = timestamp(snapshot[index])
        if (candidateTime < oldestTime) {
            oldestTime = candidateTime
            oldestIndex = index
        }
    }

    clear()
    snapshot.forEachIndexed { index, item ->
        if (index != oldestIndex) addLast(item)
    }
    return snapshot[oldestIndex]
}
