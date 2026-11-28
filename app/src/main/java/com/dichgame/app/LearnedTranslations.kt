package com.dichgame.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Những quy tắc thuần Kotlin được kiểm thử riêng: chỉ ghi nhớ câu đủ dài để giảm
 * nguy cơ áp một bản dịch phụ thuộc ngữ cảnh cho câu ngắn như "Yes", "No".
 */
internal object LearnedTranslationRules {
    private val whitespace = Regex("\\s+")
    fun normalize(text: String): String = text.trim().replace(whitespace, " ").lowercase(Locale.ROOT)

    fun key(game: String, lang: String, speaker: String?, ui: Boolean, source: String): String =
        listOf(normalize(game), lang.trim().lowercase(Locale.ROOT), if (ui) "menu" else "dialogue",
            normalize(speaker.orEmpty()), normalize(source)).joinToString("\u0001")

    /** Evict oldest automatically learned entry, never a correction made by the user. */
    fun evictionKey(entries: Iterable<Pair<String, Boolean>>): String? =
        entries.firstOrNull { !it.second }?.first

    fun canRemember(source: String, vi: String): Boolean {
        val src = source.trim()
        val translated = vi.trim()
        if (src.length !in 12..500 || translated.length !in 3..1400) return false
        if (src.count { it.isLetter() } < 8) return false
        if (src.contains('\u0000') || translated.contains('\u0000')) return false
        return normalize(src) != normalize(translated)
    }

    fun isAutomaticEntryForGame(manual: Boolean, entryGame: String, game: String): Boolean =
        !manual && entryGame.equals(game, ignoreCase = true)

    /** Manual corrections may be short, but must still be bounded and non-empty. */
    fun canSaveManual(source: String, vi: String): Boolean {
        val src = source.trim()
        val translated = vi.trim()
        return src.length in 1..2000 && translated.length in 1..1400 &&
            !src.contains('\u0000') && !translated.contains('\u0000')
    }
}

/**
 * Bộ nhớ dịch AI lâu dài, lưu nội bộ theo hồ sơ game; không gửi dữ liệu tới server mới.
 * Khớp chính xác câu gốc + người nói + ngôn ngữ + loại phụ đề/menu, KHÔNG tìm gần đúng.
 * Dữ liệu được ghi bằng AtomicFile và ghi gom trên một luồng I/O.
 */
object LearnedTranslations {
    data class Entry(val key: String, val game: String, val original: String, val vi: String, val manual: Boolean)

    private const val LIMIT = 2500
    private val lock = Any()
    private val loaded = HashMap<String, LinkedHashMap<String, Entry>>()
    private val pending = HashSet<String>()
    private val scheduled = HashSet<String>()
    private val readOnly = HashSet<String>()
    private val writeFailures = HashMap<String, Int>()
    private val writer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "DichGame-Learned-Translations").apply { isDaemon = true }
    }

    private fun file(ctx: Context, profile: String): File {
        val safe = profile.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').take(40)
        return File(File(ctx.filesDir, "learned_translations"),
            safe + "_" + Integer.toHexString(profile.hashCode()) + ".json")
    }

    /** Must be called under lock. */
    private fun data(ctx: Context, profile: String): LinkedHashMap<String, Entry> =
        loaded.getOrPut(profile) {
            val map = LinkedHashMap<String, Entry>()
            try {
                val f = file(ctx, profile)
                // AtomicFile có thể phục hồi từ .bak sau khi app bị tắt giữa lúc ghi.
                val backup = File(f.path + ".bak")
                if (f.exists() || backup.exists()) {
                    require(maxOf(f.length(), backup.length()) < 12_000_000) { "Translation cache exceeds safe read limit" }
                    val items = JSONArray(String(AtomicFile(f).readFully(), Charsets.UTF_8))
                    for (i in 0 until items.length()) {
                        val o = items.optJSONObject(i) ?: continue
                        val key = o.optString("key")
                        val source = o.optString("source")
                        val vi = o.optString("vi")
                        if (key.isNotEmpty() && source.isNotBlank() && vi.isNotBlank()) {
                            map.remove(key)
                            map[key] = Entry(key, o.optString("game"), source, vi, o.optBoolean("manual"))
                            if (map.size > LIMIT) LearnedTranslationRules.evictionKey(map.values.map { it.key to it.manual })?.let { map.remove(it) }
                        }
                    }
                }
            } catch (e: Exception) {
                // Keep damaged data intact rather than overwriting it with an empty cache.
                readOnly.add(profile)
                android.util.Log.w("DG_LEARN", "Translation store could not be read; preserving original file", e)
            }
            map
        }

    private fun json(items: Collection<Entry>): String {
        val a = JSONArray()
        for (v in items) a.put(JSONObject().put("key", v.key)
            .put("game", v.game).put("source", v.original).put("vi", v.vi).put("manual", v.manual))
        return a.toString()
    }

    /** Must be called under lock. */
    private fun schedule(ctx: Context, profile: String) {
        if (profile in readOnly) return
        pending.add(profile)
        if (!scheduled.add(profile)) return
        val app = ctx.applicationContext
        writer.schedule({
            val snapshot = synchronized(lock) {
                scheduled.remove(profile)
                if (!pending.remove(profile)) null else json(data(app, profile).values)
            }
            if (snapshot != null) {
                val target = AtomicFile(file(app, profile))
                target.baseFile.parentFile?.mkdirs()
                var stream: java.io.FileOutputStream? = null
                try {
                    stream = target.startWrite()
                    stream.write(snapshot.toByteArray(Charsets.UTF_8))
                    target.finishWrite(stream)
                    synchronized(lock) { writeFailures.remove(profile) }
                } catch (e: Exception) {
                    if (stream != null) runCatching { target.failWrite(stream) }
                    android.util.Log.w("DG_LEARN", "Could not save learned translations", e)
                    synchronized(lock) {
                        val failures = (writeFailures[profile] ?: 0) + 1
                        writeFailures[profile] = failures
                        if (failures <= 3) schedule(app, profile)
                    }
                }
            }
        }, 300, TimeUnit.MILLISECONDS)
    }

    fun lookup(ctx: Context, profile: String, game: String, lang: String, speaker: String?,
               ui: Boolean, source: String): Entry? = synchronized(lock) {
        if (game.isBlank()) return@synchronized null
        data(ctx, profile)[LearnedTranslationRules.key(game, lang, speaker, ui, source)]
    }

    /**
     * Lưu bản sửa trực tiếp từ người chơi. Khóa giữ riêng game, ngôn ngữ và người nói;
     * bản sửa được phép ngắn vì người dùng đã chủ động xác nhận nội dung.
     */
    fun saveManual(ctx: Context, profile: String, game: String, lang: String, speaker: String?,
                   ui: Boolean, source: String, corrected: String,
                   onComplete: ((Boolean) -> Unit)? = null): Boolean {
        val original = source.trim()
        val vi = corrected.trim()
        if (game.isBlank() || !LearnedTranslationRules.canSaveManual(original, vi)) return false
        val app = ctx.applicationContext
        val snapshot = synchronized(lock) {
            val map = data(app, profile)
            if (profile in readOnly) return false
            val key = LearnedTranslationRules.key(game, lang, speaker, ui, original)
            if (!map.containsKey(key) && map.size >= LIMIT) {
                val victim = LearnedTranslationRules.evictionKey(map.values.map { it.key to it.manual }) ?: return false
                map.remove(victim)
            }
            map.remove(key)
            map[key] = Entry(key, game, original, vi, true)
            json(map.values)
        }
        // A user-confirmed correction is flushed immediately on the single I/O
        // executor; do not report durable success while it is only in memory.
        return try {
            writer.execute {
                val target = AtomicFile(file(app, profile))
                target.baseFile.parentFile?.mkdirs()
                var stream: java.io.FileOutputStream? = null
                val saved = try {
                    stream = target.startWrite()
                    stream.write(snapshot.toByteArray(Charsets.UTF_8))
                    target.finishWrite(stream)
                    synchronized(lock) {
                        writeFailures.remove(profile)
                    }
                    true
                } catch (e: Exception) {
                    if (stream != null) runCatching { target.failWrite(stream) }
                    android.util.Log.w("DG_LEARN", "Could not persist manual correction", e)
                    synchronized(lock) {
                        val failures = (writeFailures[profile] ?: 0) + 1
                        writeFailures[profile] = failures
                        if (failures <= 3) schedule(app, profile)
                    }
                    false
                }
                // UI callbacks are observers only; a callback failure must not terminate the writer task.
                runCatching { onComplete?.invoke(saved) }
            }
            true
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The executor is unavailable: do not call schedule() on the same rejected executor.
            // The caller receives false and can tell the user that durable saving was not queued.
            false
        }
    }

    /** Ghi một câu AI đã được TranslationGuard đánh giá OK, không ghi đè bản sửa tay. */
    fun remember(ctx: Context, profile: String, game: String, lang: String, speaker: String?,
                 ui: Boolean, source: String, vi: String) {
        if (game.isBlank() || !LearnedTranslationRules.canRemember(source, vi)) return
        synchronized(lock) {
            val key = LearnedTranslationRules.key(game, lang, speaker, ui, source)
            val map = data(ctx, profile)
            if (profile in readOnly || map.containsKey(key)) return
            if (map.size >= LIMIT) {
                val victim = LearnedTranslationRules.evictionKey(map.values.map { it.key to it.manual }) ?: return
                map.remove(victim)
            }
            map[key] = Entry(key, game, source.trim(), vi.trim(), false)
            schedule(ctx, profile)
        }
    }

    fun recent(ctx: Context, profile: String, game: String, limit: Int = 50,
               search: String = ""): List<Entry> = synchronized(lock) {
        val query = LearnedTranslationRules.normalize(search)
        data(ctx, profile).values.filter {
            it.game.equals(game, ignoreCase = true) &&
                (query.isEmpty() || LearnedTranslationRules.normalize(it.original).contains(query) ||
                    LearnedTranslationRules.normalize(it.vi).contains(query))
        }.takeLast(limit.coerceIn(1, 100)).asReversed()
    }

    fun count(ctx: Context, profile: String, game: String): Int = synchronized(lock) {
        data(ctx, profile).values.count { it.game.equals(game, ignoreCase = true) }
    }

    /** Manual corrections remain active even when automatic AI learning is disabled. */
    fun manualCount(ctx: Context, profile: String, game: String): Int = synchronized(lock) {
        data(ctx, profile).values.count { it.manual && it.game.equals(game, ignoreCase = true) }
    }

    /** Người dùng sửa bản dịch: ưu tiên bản sửa, không cho AI tự ghi đè. */
    fun edit(ctx: Context, profile: String, key: String, corrected: String): Boolean {
        val vi = corrected.trim()
        if (vi.isEmpty() || vi.length > 1400) return false
        synchronized(lock) {
            val map = data(ctx, profile)
            if (profile in readOnly) return false
            val old = map[key] ?: return false
            map.remove(key)
            map[key] = old.copy(vi = vi, manual = true)
            schedule(ctx, profile)
            return true
        }
    }

    fun delete(ctx: Context, profile: String, key: String) {
        synchronized(lock) {
            if (data(ctx, profile).remove(key) != null) schedule(ctx, profile)
        }
    }

    fun clear(ctx: Context, profile: String, game: String) {
        synchronized(lock) {
            val map = data(ctx, profile)
            val keys = map.values.filter { LearnedTranslationRules.isAutomaticEntryForGame(it.manual, it.game, game) }.map { it.key }
            for (key in keys) map.remove(key)
            if (keys.isNotEmpty()) schedule(ctx, profile)
        }
    }

    /** Khi xóa hồ sơ game, xóa mọi bản dịch của hồ sơ đó. */
    fun clearProfile(ctx: Context, profile: String) {
        synchronized(lock) {
            data(ctx, profile).clear()
            schedule(ctx, profile)
        }
    }
}
