package com.dichgame.app

/**
 * "Giữ câu hiện nhanh (Beta)".
 *
 * Mặc định ở chế độ "Kỹ", một câu phải được đọc giống nhau hai lần liên tiếp mới được dịch (tránh dịch chữ đang hiện dở
 * hoặc đọc nhầm). Câu chỉ chớp chưa tới nửa giây thường chỉ kịp bị đọc một lần rồi biến mất hoặc bị câu khác thay,
 * nên bị bỏ. Khi bật, câu đã đọc được một lần rồi biến mất/bị thay trước khi đủ số lần ổn định vẫn được đưa đi dịch,
 * trừ những trường hợp dễ dịch nhầm (xem [worthRescuing]). Đồng thời app quét ít nhất bốn lần mỗi giây ([scanDelay])
 * để kịp bắt câu chớp.
 */
object FlashRescue {
    /** Câu có ít hơn số chữ cái này dễ là chữ rác hoặc nhãn, không cứu. */
    const val MIN_LETTERS = 4

    /** Lần đọc cuối của câu ứng viên cách lúc này quá lâu (máy treo, tạm dừng quét) thì không còn là "vừa chớp". */
    const val MAX_GAP_MS = 1600L

    /** Chu kỳ quét tối đa khi bật tính năng: bốn lần mỗi giây. */
    const val FAST_SCAN_MS = 250L

    /** Chu kỳ quét thật sự: bật tính năng thì không để thưa hơn [FAST_SCAN_MS], kể cả khi đang ở chế độ tiết kiệm pin. */
    fun scanDelay(base: Long, on: Boolean): Long = if (on) minOf(base, FAST_SCAN_MS) else base

    /**
     * [cand] là câu ứng viên đã được đọc [reads] lần liên tiếp (chưa đủ [need] lần), lần đọc gần nhất lúc [lastReadAt].
     * Nó vừa biến mất khỏi màn hình ([next] = null) hoặc bị thay bằng [next] lúc [now]. Trả về true nếu nên dịch nó luôn.
     */
    fun worthRescuing(cand: List<Utterance>, reads: Int, need: Int, lastReadAt: Long, now: Long, next: List<Utterance>?): Boolean {
        if (cand.isEmpty() || reads < 1 || reads >= need) return false
        if (now - lastReadAt > MAX_GAP_MS) return false
        // thẻ tên đứng riêng hiện trước khi chữ chạy ra: không phải câu thoại
        val spoken = cand.filter { !it.nameLike }
        if (spoken.isEmpty()) return false
        if (spoken.any { OcrGuard.letterCount(it.text) < MIN_LETTERS }) return false
        // chữ đang hiện dần hoặc lần đọc hơi khác của cùng một câu: câu sau mới là câu đầy đủ, không cứu bản dở
        if (next != null && sameLineChanging(cand, next)) return false
        return true
    }

    /** Hai nhóm câu thực chất là cùng một dòng đang thay đổi (hiện dần, hoặc OCR đọc lệch vài ký tự). */
    fun sameLineChanging(a: List<Utterance>, b: List<Utterance>): Boolean {
        val ka = a.joinToString("") { OcrGuard.key(it.text) }
        val kb = b.joinToString("") { OcrGuard.key(it.text) }
        if (ka.isEmpty() || kb.isEmpty()) return false
        if (kb.startsWith(ka)) return true
        if (kb.length >= 3 && ka.startsWith(kb)) return true
        return OcrGuard.similarity(ka, kb) >= 0.8f
    }
}
