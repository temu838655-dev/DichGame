package com.dichgame.app

import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

internal class CloudHttpError(val code: Int) : java.io.IOException("Máy chủ trả HTTP $code.")

/** Quy tắc thuần Kotlin cho dữ liệu dịch cộng đồng: chọn nguồn và đọc phản hồi, không mạng, không Android. */
internal object CommunityData {
    const val DEFAULT_CATALOG =
        "https://raw.githubusercontent.com/temu838655-dev/DichGame/main/community/catalog.json"
    const val GTA6_GAME = "Grand Theft Auto VI"
    const val GTA6_BASE = "https://dichgame-gta6-api.temu838655.workers.dev/v1/gta6"
    const val GTA6_SOURCE = "$GTA6_BASE/lines"
    const val PAGE_SIZE = 500
    private const val MAX_CATALOG_GAMES = 2_000
    private const val SPARE_PAGES = 20

    /** Nguồn có sẵn của app mà trả 404 nghĩa là chưa công bố gì, trả về null. Lỗi khác vẫn ném ra. */
    fun published(load: () -> String): String? =
        try {
            load()
        } catch (e: CloudHttpError) {
            if (e.code == 404) null else throw e
        }

    sealed class Plan {
        data class Pack(val manifestUrl: String) : Plan()
        object Gta6 : Plan()
        object None : Plan()
    }

    /**
     * Danh mục người dùng tự đặt là nguồn duy nhất. Nếu không đặt: danh mục mặc định, rồi nguồn đã lưu,
     * rồi kho riêng của GTA VI. [catalog] trả về link manifest của game, hoặc null nếu danh mục không có.
     */
    fun plan(configured: String, game: String, saved: String?, catalog: (String) -> String?): Plan {
        if (configured.isNotBlank()) return catalog(configured.trim())?.let { Plan.Pack(it) } ?: Plan.None
        val builtIn = runCatching { catalog(DEFAULT_CATALOG) }
        builtIn.getOrNull()?.let { return Plan.Pack(it) }
        if (saved == GTA6_SOURCE) return Plan.Gta6
        if (!saved.isNullOrBlank()) return Plan.Pack(saved)
        if (GamePackMatch.selected(game, GTA6_GAME)) return Plan.Gta6
        builtIn.exceptionOrNull()?.let { throw it }
        return Plan.None
    }

    /** Tên các game mà danh mục có gói tải được. */
    fun catalogGames(raw: String): List<String> {
        val obj = JSONObject(raw)
        require(obj.getInt("schema") in 1..2) { "Phiên bản danh mục chưa được hỗ trợ." }
        val entries = obj.getJSONArray("games")
        require(entries.length() <= MAX_CATALOG_GAMES) { "Danh mục quá lớn." }
        val out = ArrayList<String>()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val manifest = entry.optString("manifest").trim()
            if (manifest.startsWith("https://") && manifest.endsWith(".dichgame.json", true)) {
                out.add(entry.optString("game"))
            }
        }
        return distinctTitles(out)
    }

    fun distinctTitles(names: List<String>): List<String> =
        names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }

    data class Gta6Info(val verified: Int, val updatedAt: String?)

    fun gta6Info(raw: String): Gta6Info {
        val obj = gta6Object(raw)
        val verified = if (obj.isNull("verified")) 0 else obj.getInt("verified")
        val updated = if (obj.isNull("updated_at")) null else obj.get("updated_at").toString()
        return Gta6Info(maxOf(0, verified), updated)
    }

    /** Null nghĩa là máy chủ không cho biết dữ liệu có đổi hay không, phải tải lại. */
    fun gta6Signature(info: Gta6Info): String? =
        info.updatedAt?.let { sha256("gta6|${info.verified}|$it") }

    private class Page(val rows: List<Pair<String, String>>, val next: Long?)

    private fun page(raw: String, after: Long): Page {
        val obj = gta6Object(raw)
        val lines = obj.getJSONArray("lines")
        require(lines.length() <= PAGE_SIZE) { "Máy chủ trả trang dữ liệu quá lớn." }
        val rows = ArrayList<Pair<String, String>>()
        for (i in 0 until lines.length()) {
            val line = lines.getJSONObject(i)
            if (line.isNull("source_text") || line.isNull("translated_text")) continue
            val source = line.getString("source_text")
            val translated = line.getString("translated_text")
            if (source.isNotBlank() && translated.isNotBlank()) rows.add(source to translated)
        }
        val next = if (obj.isNull("next")) null else obj.getLong("next")
        require(next == null || next > after) { "Máy chủ trả trang dữ liệu bị lặp." }
        return Page(rows, next)
    }

    /** Tải đủ mọi trang. [fetch] trả về trang nằm sau mã dòng được đưa vào. */
    fun gta6All(maxLines: Int, fetch: (Long) -> String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var after = 0L
        repeat(maxLines / PAGE_SIZE + SPARE_PAGES) {
            val result = page(fetch(after), after)
            out.addAll(result.rows)
            require(out.size <= maxLines) { "Dữ liệu cộng đồng vượt giới hạn $maxLines câu." }
            after = result.next ?: return out
        }
        throw IllegalStateException("Máy chủ trả quá nhiều trang dữ liệu.")
    }

    fun fingerprint(rows: List<Pair<String, String>>): String =
        sha256(rows.joinToString("\n") { it.first + "\t" + it.second })

    /** Phiên bản cho nguồn không tự đánh số: số phút hiện tại, luôn lớn hơn bản đang lưu. */
    fun nextVersion(previous: Int?, nowMillis: Long): Int =
        maxOf((nowMillis / 60_000L).toInt(), (previous ?: 0) + 1)

    private fun gta6Object(raw: String): JSONObject {
        val obj = JSONObject(raw)
        require(GamePackMatch.selected(obj.getString("game"), GTA6_GAME)) { "Dữ liệu không đúng game." }
        return obj
    }

    private fun sha256(text: String): String = GamePackMatch.storageHash(text)
}
