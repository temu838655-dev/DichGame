package com.dichgame.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Nhật ký lỗi lúc dịch, đọc giọng, quét chữ: mọi lỗi chỉ ghi vào đây, không hiện lên màn hình khi đang chơi.
 * Lỗi giống hệt nhau trong thời gian ngắn gộp thành một dòng kèm số lần. Khóa API và mã thông báo được che trước khi ghi.
 * Không phụ thuộc Android; nơi lưu lâu dài cắm vào [store] khi app khởi động.
 */
object ErrorLog {
    const val AREA_KEY = "Khóa API"
    const val AREA_TRANSLATE = "Dịch"
    const val AREA_VOICE = "Giọng đọc"
    const val AREA_OCR = "Quét chữ"
    const val AREA_AUDIO = "Âm thanh"
    const val AREA_LISTEN = "Nhận giọng nói"
    const val AREA_SYSTEM = "Hệ thống"

    const val MAX_ENTRIES = 120
    const val MAX_MESSAGE = 240
    const val DEDUPE_MS = 10 * 60_000L

    interface Store {
        fun load(): String
        fun save(text: String)
    }

    class Entry(val area: String, val message: String, val code: Int, val first: Long, val last: Long, val count: Int)

    @Volatile var store: Store? = null
    private val entries = ArrayList<Entry>()
    private var loaded = false

    private val SECRETS = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{20,}") to "AIza…",
        Regex("sk-[A-Za-z0-9_\\-]{16,}") to "sk-…",
        Regex("(?i)(bearer\\s+)[A-Za-z0-9._\\-]{8,}") to "$1…",
        Regex("(?i)((?:api[_-]?key|key|token|authorization|x-goog-api-key)\\s*[=:]\\s*)[^&\\s,;\"']{6,}") to "$1…",
    )

    /** Che khóa/mã thông báo trong [s] và rút gọn về một dòng. */
    fun redact(s: String): String {
        var t = s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim()
        for ((re, to) in SECRETS) t = re.replace(t, to)
        if (t.length > MAX_MESSAGE) t = t.substring(0, MAX_MESSAGE) + "…"
        return t
    }

    @Synchronized private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val text = try { store?.load().orEmpty() } catch (_: Throwable) { "" }
        entries.clear()
        for (line in text.lines()) parse(line)?.let { entries.add(it) }
    }

    /** Ghi một lỗi. Không bao giờ ném lỗi và không bao giờ hiện gì lên màn hình. */
    fun add(area: String, message: String, code: Int = 0, now: Long = System.currentTimeMillis()) {
        try {
            val msg = redact(message)
            if (msg.isEmpty()) return
            synchronized(this) {
                ensureLoaded()
                val i = entries.indexOfFirst { it.area == area && it.message == msg && it.code == code && now - it.last <= DEDUPE_MS }
                if (i >= 0) {
                    val e = entries.removeAt(i)
                    entries.add(0, Entry(e.area, e.message, e.code, e.first, now, e.count + 1))
                } else {
                    entries.add(0, Entry(area, msg, code, now, now, 1))
                }
                while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
                persist()
            }
        } catch (_: Throwable) {
        }
    }

    fun add(area: String, e: Throwable, now: Long = System.currentTimeMillis()) {
        val code = (e as? AiException)?.code ?: 0
        add(area, e.message ?: e.javaClass.simpleName, code, now)
    }

    @Synchronized fun isEmpty(): Boolean { ensureLoaded(); return entries.isEmpty() }
    @Synchronized fun size(): Int { ensureLoaded(); return entries.size }
    @Synchronized fun snapshot(): List<Entry> { ensureLoaded(); return entries.toList() }

    @Synchronized fun clear() {
        ensureLoaded()
        entries.clear()
        persist()
    }

    /** Nội dung hiện trong màn Nhật ký lỗi: mới nhất ở trên cùng. */
    @Synchronized fun render(): String {
        ensureLoaded()
        val f = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US)
        return entries.joinToString("\n") { e ->
            val code = if (e.code != 0) " · mã ${e.code}" else ""
            val times = if (e.count > 1) " (×${e.count}, từ ${f.format(Date(e.first))})" else ""
            "${f.format(Date(e.last))} · ${e.area}$code · ${e.message}$times"
        }
    }

    /** Chỉ dùng cho kiểm thử: bỏ trạng thái trong bộ nhớ để đọc lại từ [store]. */
    @Synchronized fun resetForTest() { entries.clear(); loaded = false; store = null }

    private fun persist() {
        val s = store ?: return
        try { s.save(entries.joinToString("\n") { serialize(it) }) } catch (_: Throwable) { }
    }

    private fun serialize(e: Entry) = listOf(e.first, e.last, e.count, e.code, e.area, e.message).joinToString("\t")

    private fun parse(line: String): Entry? {
        val p = line.split('\t', limit = 6)
        if (p.size < 6) return null
        return Entry(
            area = p[4], message = p[5], code = p[3].toIntOrNull() ?: return null,
            first = p[0].toLongOrNull() ?: return null, last = p[1].toLongOrNull() ?: return null,
            count = p[2].toIntOrNull() ?: return null,
        )
    }
}
