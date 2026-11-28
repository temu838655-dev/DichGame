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

/**
 * Job cũ chỉ bị bỏ sớm khi còn việc mới hơn đang chờ. Nếu đây là câu cuối,
 * vẫn dịch dù đã trễ để không làm mất lời thoại duy nhất trong cảnh.
 */
internal fun shouldSkipStaleQueuedJob(
    ageMs: Long,
    hasNewerJobs: Boolean,
    maxAgeMs: Long = 8_000L,
): Boolean = hasNewerJobs && ageMs > maxAgeMs

/** Chỉ coi hàng đợi có việc mới hơn nếu timestamp của ít nhất một job thực sự lớn hơn. */
internal fun hasNewerQueuedJob(candidateSeenAt: Long, queuedSeenAt: Iterable<Long>): Boolean =
    queuedSeenAt.any { it > candidateSeenAt }
