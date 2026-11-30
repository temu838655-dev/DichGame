package com.dichgame.app

import android.content.Context
import org.json.JSONArray

/** Đưa dữ liệu cộng đồng vào bộ nhớ dịch riêng của từng game. Mọi hàm đều chặn, chỉ gọi ở luồng nền. */
object CommunitySync {
    sealed class Outcome {
        data class Ready(val lines: Int, val changed: Boolean) : Outcome()
        object NoData : Outcome()
        data class Failed(val reason: String, val savedLines: Int) : Outcome()
    }

    private const val PREF = "community"
    private const val KEY_NAMES = "index"
    private const val KEY_ORIGIN = "index_origin"
    private const val MAX_MANIFEST_BYTES = 64_000

    /**
     * Tải dữ liệu cho đúng hồ sơ và game đang chọn. [autoEpoch] chỉ dùng khi tự cập nhật lúc đang chơi.
     * Lỗi mạng không bao giờ xóa dữ liệu đã lưu.
     */
    fun sync(ctx: Context, p: Prefs, profile: String, game: String, platform: String?,
             autoEpoch: Long? = null, active: () -> Boolean = { true }): Outcome {
        val app = ctx.applicationContext
        return try {
            val target = PackStore.cloudTarget(app, p, profile, game, autoEpoch, active)
            val plan = CommunityData.plan(p.packCatalogUrl, game, target.previous?.source) { link ->
                PackStore.catalogSource(link, game, platform)
            }
            val changed = when (plan) {
                is CommunityData.Plan.Pack -> PackStore.syncManifest(target, plan.manifestUrl, game)
                CommunityData.Plan.Gta6 -> PackStore.syncGta6(target) == true
                CommunityData.Plan.None -> false
            }
            val lines = PackStore.cloudLineCount(app, profile, game)
            if (lines == 0) Outcome.NoData else Outcome.Ready(lines, changed)
        } catch (e: Exception) {
            Outcome.Failed(describe(e), PackStore.cloudLineCount(app, profile, game))
        }
    }

    fun describe(e: Throwable): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
            "Không có mạng hoặc máy chủ không phản hồi."
        else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }

    /** Game đã có dữ liệu cộng đồng lưu trên máy này, dùng được cả khi mất mạng. */
    fun savedGames(ctx: Context, p: Prefs): List<String> =
        p.played.filter { PackStore.cloudInfo(ctx, it, it) != null }

    /** Danh sách game có dữ liệu ở lần hỏi trước; null nếu chưa hỏi được lần nào. */
    fun cachedIndex(ctx: Context, p: Prefs): List<String>? {
        val sp = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (sp.getString(KEY_ORIGIN, null) != origin(p)) return null
        return runCatching {
            val a = JSONArray(sp.getString(KEY_NAMES, null) ?: return null)
            (0 until a.length()).map { a.getString(it) }
        }.getOrNull()
    }

    /** Hỏi lại máy chủ game nào đang có dữ liệu. Ném lỗi nếu không biết được gì. */
    fun refreshIndex(ctx: Context, p: Prefs): List<String> {
        val configured = p.packCatalogUrl.trim()
        val names = ArrayList<String>()
        var failure: Exception? = null
        fun ask(load: () -> List<String>) {
            try { names.addAll(load()) } catch (e: Exception) { failure = e }
        }
        if (configured.isNotEmpty()) {
            ask { CommunityData.catalogGames(PackStore.fetchText(configured)) }
        } else {
            ask {
                try {
                    CommunityData.catalogGames(PackStore.fetchText(CommunityData.DEFAULT_CATALOG))
                } catch (e: PackStore.CloudHttpError) {
                    if (e.code == 404) emptyList() else throw e
                }
            }
            ask {
                val info = CommunityData.gta6Info(
                    PackStore.fetchText(CommunityData.GTA6_BASE + "/manifest", MAX_MANIFEST_BYTES))
                if (info.verified > 0) listOf(CommunityData.GTA6_GAME) else emptyList()
            }
        }
        failure?.let {
            if (names.isEmpty()) throw it
            // Một nguồn lỗi tạm thời không được làm biến mất game đã biết.
            names.addAll(cachedIndex(ctx, p).orEmpty())
        }
        val result = CommunityData.distinctTitles(names)
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_ORIGIN, origin(p))
            .putString(KEY_NAMES, JSONArray(result).toString())
            .apply()
        return result
    }

    private fun origin(p: Prefs): String = p.packCatalogUrl.trim().ifEmpty { CommunityData.DEFAULT_CATALOG }
}
