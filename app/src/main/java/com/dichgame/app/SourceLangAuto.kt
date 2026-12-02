package com.dichgame.app

/**
 * Tự nhận ngôn ngữ của chữ trong video để chọn đúng bộ dịch và bộ đọc chữ. Đổi sang chữ viết khác hẳn (Anh sang Nhật, Hàn, Nga...)
 * ngay khi một câu đủ chắc chắn; đổi giữa các ngôn ngữ cùng chữ Latin (Anh sang Pháp...) khi [needed] câu liên tiếp cùng chỉ về một
 * ngôn ngữ. Không bao giờ đổi sang tiếng Việt (video đã có phụ đề Việt thì giữ nguyên ngôn ngữ đang dùng). Không phụ thuộc Android.
 */
class SourceLangAuto(current: String, private val needed: Int = 3) {
    private val tracker = LangSwitchTracker(current, needed)
    var current: String = current
        private set

    fun reset(lang: String) { current = lang; tracker.current = lang }

    /** Trả về mã ngôn ngữ mới nếu vừa xác nhận video đổi sang ngôn ngữ khác, ngược lại null. */
    fun observe(text: String): String? {
        val g = LangDetect.guess(OcrGuard.clean(text)) ?: return null
        if (g.lang == "vi") { tracker.current = current; return null }
        val ambiguous = (current == "ja" && g.lang == "zh") || (current == "uk" && g.lang == "ru") || (current == "zh" && g.lang == "ja" && g.script == 'H')
        val otherScript = LangDetect.scriptOfLang(g.lang) != LangDetect.scriptOfLang(current)
        if (otherScript && !ambiguous && g.script != 'L' && g.confidence >= 0.6f && OcrGuard.letterCount(text) >= 2) {
            current = g.lang
            tracker.current = g.lang
            return g.lang
        }
        val r = tracker.observe(g) ?: return null
        current = r
        return r
    }
}
