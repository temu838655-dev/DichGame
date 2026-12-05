package com.dichgame.app

/**
 * Chạy nhiều việc dịch cùng lúc nhưng giao kết quả đúng thứ tự câu xuất hiện: câu sau xong trước thì chờ câu trước,
 * không câu nào bị bỏ. Chỉ một việc treo quá [stallMs] (lưới an toàn khi callback không bao giờ trả về) mới bị bỏ qua.
 * Gọi từ một luồng duy nhất (luồng chính). Không phụ thuộc Android.
 */
internal class OrderedFlight<J, R>(private val maxInFlight: Int, private val stallMs: Long) {
    class Slot<J, R> internal constructor(val job: J, internal val startedAt: Long) {
        internal var result: R? = null
        internal var finished = false
        internal var abandoned = false

        /** Việc đã bị bỏ (đổi game, dừng dịch, treo quá lâu): kết quả trả về muộn phải được bỏ qua. */
        val cancelled: Boolean get() = abandoned
    }

    class Ready<J, R>(val job: J, val result: R?, val abandoned: Boolean)

    private val slots = java.util.ArrayDeque<Slot<J, R>>()

    val inFlight: Int get() = slots.size

    /** Chỉ tính các yêu cầu còn đang chạy; việc đã dịch xong mà chờ tới lượt hiện không chiếm chỗ của câu mới. */
    fun hasRoom(): Boolean = slots.count { !it.finished } < maxInFlight

    fun begin(job: J, now: Long): Slot<J, R> {
        val s = Slot<J, R>(job, now)
        slots.addLast(s)
        return s
    }

    /** Một việc xong ([result] null nghĩa là không có bản dịch dùng được). Trả về các việc đã tới lượt giao, đúng thứ tự. */
    fun finish(slot: Slot<J, R>, result: R?): List<Ready<J, R>> {
        if (slot.finished || slot.abandoned) return emptyList()
        slot.result = result
        slot.finished = true
        return drain()
    }

    /** Bỏ các việc đã treo quá [stallMs]; trả về các việc đã tới lượt giao. */
    fun reap(now: Long): List<Ready<J, R>> {
        for (s in slots) if (!s.finished && now - s.startedAt >= stallMs) { s.abandoned = true; s.finished = true }
        return drain()
    }

    fun clear() {
        for (s in slots) { s.abandoned = true; s.finished = true }
        slots.clear()
    }

    private fun drain(): List<Ready<J, R>> {
        val out = ArrayList<Ready<J, R>>()
        while (slots.isNotEmpty() && slots.peekFirst().finished) {
            val s = slots.pollFirst()
            out.add(Ready(s.job, s.result, s.abandoned))
        }
        return out
    }
}

/** Gom kết quả của nhiều dòng dịch song song theo đúng thứ tự dòng; gọi [onDone] đúng một lần khi đủ. */
internal class OrderedJoin<T>(private val size: Int, private val onDone: (List<T?>) -> Unit) {
    private val values = arrayOfNulls<Any?>(size)
    private val seen = BooleanArray(size)
    private var count = 0
    private var fired = false

    fun put(index: Int, value: T?) {
        if (fired || index !in 0 until size || seen[index]) return
        seen[index] = true
        values[index] = value
        count++
        if (count == size) {
            fired = true
            @Suppress("UNCHECKED_CAST")
            onDone(values.map { it as T? })
        }
    }
}
