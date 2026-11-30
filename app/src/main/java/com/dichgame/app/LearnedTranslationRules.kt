package com.dichgame.app

import java.util.Locale

/**
 * Những quy tắc thuần Kotlin được kiểm thử riêng: chỉ ghi nhớ câu đủ dài để giảm
 * nguy cơ áp một bản dịch phụ thuộc ngữ cảnh cho câu ngắn như "Yes", "No".
 */
internal object LearnedTranslationRules {
    private val whitespace = Regex("\\s+")
    fun normalize(text: String): String = text.trim().replace(whitespace, " ").lowercase(Locale.ROOT)

    fun key(game: String, lang: String, speaker: String?, ui: Boolean, source: String): String =
        listOf(normalize(game), lang.lowercase(Locale.ROOT), if (ui) "menu" else "dialogue",
            normalize(speaker.orEmpty()), normalize(source)).joinToString("\u0001")

    /** Evict oldest automatically learned entry, never a correction made by the user. */
    fun evictionKey(entries: Iterable<Pair<String, Boolean>>): String? =
        entries.firstOrNull { !it.second }?.first

    /** Keys a bulk "clear memory" may remove: AI entries only, never the user's corrections. */
    fun clearableKeys(entries: Iterable<Pair<String, Boolean>>): List<String> =
        entries.filterNot { it.second }.map { it.first }

    fun canRemember(source: String, vi: String): Boolean {
        val src = source.trim()
        val translated = vi.trim()
        if (src.length !in 12..500 || translated.length !in 3..1400) return false
        if (src.count { it.isLetter() } < 8) return false
        if (src.contains('\u0000') || translated.contains('\u0000')) return false
        return normalize(src) != normalize(translated)
    }
}
