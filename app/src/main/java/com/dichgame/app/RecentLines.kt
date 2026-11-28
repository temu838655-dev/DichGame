package com.dichgame.app

/**
 * Các câu vừa dịch gần đây (câu gốc + bản dịch), chỉ giữ trong bộ nhớ để người dùng sửa lại bản dịch sai.
 * Không ghi ra đĩa; bị xoá khi bắt đầu một lần dịch mới hoặc khi app bị tắt. Câu nào người dùng sửa mới được lưu vào gói Việt hoá của game.
 * Không phụ thuộc Android.
 */
object RecentLines {
    class Entry(val orig: String, val vi: String, val speaker: String?, val unsure: Boolean, val at: Long, val lang: String)

    private const val MAX = 40
    private val items = ArrayList<Entry>()

    /**
     * Thêm một câu. Chỉ thay bản cũ khi người nói tương thích:
     * - Hai tên đã biết khác nhau luôn là hai lượt thoại riêng.
     * - Tên chưa biết có thể ghép với một người nói duy nhất.
     * - Nếu cùng nội dung đang thuộc nhiều người nói đã biết, bản không rõ người nói
     *   được giữ riêng thay vì ghi đè tùy tiện một nhân vật.
     */
    @Synchronized
    fun add(orig: String, vi: String, speaker: String?, unsure: Boolean, at: Long, lang: String = "en") {
        if (orig.isBlank() || vi.isBlank()) return
        val k = OcrGuard.key(orig)
        if (k.isEmpty()) return

        val normalizedLang = lang.trim().lowercase(java.util.Locale.ROOT).ifEmpty { "en" }
        val sameText = items.filter { OcrGuard.key(it.orig) == k && it.lang == normalizedLang }
        val knownSpeakers = sameText.mapNotNull { normalizedSpeaker(it.speaker) }.distinct()
        val incomingSpeaker = normalizedSpeaker(speaker)

        items.removeAll { old ->
            if (OcrGuard.key(old.orig) != k || old.lang != normalizedLang) return@removeAll false
            val oldSpeaker = normalizedSpeaker(old.speaker)
            when {
                incomingSpeaker != null && oldSpeaker != null ->
                    incomingSpeaker == oldSpeaker
                incomingSpeaker == null ->
                    // Không rõ người nói chỉ được thay lịch sử nếu không có nhiều
                    // nhân vật cùng câu để lựa chọn.
                    knownSpeakers.size <= 1
                else ->
                    // Khi lịch sử đã có nhiều người nói, không xóa mục vô danh
                    // chỉ vì một nhân vật mới nói lại câu tương tự.
                    knownSpeakers.size <= 1
            }
        }

        items.add(Entry(orig.trim(), vi.trim(), speaker, unsure, at, normalizedLang))
        while (items.size > MAX) items.removeAt(0)
    }

    private fun normalizedSpeaker(speaker: String?): String? =
        speaker?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(java.util.Locale.ROOT)

    /** Mới nhất trước. */
    @Synchronized
    fun snapshot(): List<Entry> = items.asReversed().toList()

    @Synchronized
    fun clear() { items.clear() }
}
