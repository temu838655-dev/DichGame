package com.dichgame.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Ảnh bìa game cho Kho game. Không đóng gói sẵn ảnh nào trong app: khi có mạng, app tìm ảnh bìa theo tên game (không cần khóa),
 * ưu tiên ảnh **dọc**: Steam trước, rồi ảnh bìa hộp game ở trang Wikipedia của game (cho game ngoài Steam). Game nào không có
 * ảnh dọc thì dùng ảnh **ngang** (Steam, rồi Wikipedia), đặt vừa khung trên nền mờ. Không tìm được ảnh nào thì dùng ảnh vẽ sẵn
 * (màu theo tên game). Ảnh tải về lưu trên máy (thư mục đệm), lần sau dùng lại không cần mạng.
 * Ảnh bìa thuộc về nhà phát hành game. Tắt được trong Kho game.
 */
object Covers {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(3)
    private val mem = object : LruCache<String, Bitmap>(min(Runtime.getRuntime().maxMemory() / 12, 48L * 1024 * 1024).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    /** Các nơi đang chờ cùng một ảnh (chỉ dùng trên luồng chính), để không tải trùng. */
    private val waiting = HashMap<String, MutableList<(Bitmap?) -> Unit>>()
    private const val NONE_MS = 14L * 24 * 3600 * 1000
    /** Tên file ảnh bìa dọc của Steam: bản thường, rồi bản 2x cho game chỉ có bản này. */
    private val PORTRAIT_FILES = listOf("library_600x900.jpg", "library_600x900_2x.jpg")
    /** Ảnh ngang của Steam khi game không có ảnh dọc: bản 616x353 lớn hơn, không có thì bản 460x215. */
    private val WIDE_FILES = listOf("capsule_616x353.jpg", "header.jpg")
    private val BASES = listOf(
        "https://cdn.cloudflare.steamstatic.com/steam/apps/",
        "https://cdn.akamai.steamstatic.com/steam/apps/"
    )

    private fun key(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48) + "-" + Integer.toHexString(name.hashCode())

    /** Gọi lại trên luồng chính. null nghĩa là chưa có ảnh bìa (dùng ảnh vẽ sẵn). */
    fun get(ctx: Context, name: String, cb: (Bitmap?) -> Unit) {
        val k = key(name)
        mem.get(k)?.let { cb(it); return }
        val list = waiting[k]
        if (list != null) { list.add(cb); return }
        waiting[k] = mutableListOf(cb)
        val app = ctx.applicationContext
        io.execute {
            val bmp = try { load(app, name, k) } catch (_: Throwable) { null }
            main.post {
                if (bmp != null) mem.put(k, bmp)
                waiting.remove(k)?.forEach { it(bmp) }
            }
        }
    }

    private fun load(ctx: Context, name: String, k: String): Bitmap? {
        // các bản cũ lưu ảnh ngang hoặc dấu "không có" theo cách khác: xoá đi để tìm lại
        for (old in listOf("covers", "covers2")) File(ctx.cacheDir, old).takeIf { it.exists() }?.deleteRecursively()
        val dir = File(ctx.cacheDir, "covers3").apply { mkdirs() }
        val img = File(dir, "$k.jpg")
        if (img.exists()) return decode(img)
        val none = File(dir, "$k.none")
        if (none.exists() && System.currentTimeMillis() - none.lastModified() < NONE_MS) return null
        if (!Prefs(ctx).covers) return null
        // lỗi mạng ném IOException: không đánh dấu "không có", lần sau thử lại
        var bytes: ByteArray? = null
        var sid: Int? = null
        // game đã biết là không có trên Steam thì khỏi hỏi Steam
        val ps = Catalog.platformsOf(name)
        if (ps.isEmpty() || Plat.STEAM in ps) {
            sid = steamId(name)
            if (sid != null) bytes = steamFile(sid, PORTRAIT_FILES)
        }
        // 1) ảnh dọc ở Steam, 2) ảnh dọc ở Wikipedia, 3) ảnh ngang ở Steam, 4) ảnh ngang ở Wikipedia
        var art: Art? = null
        if (bytes == null) {
            art = wikiArt(name)
            if (art != null && art.portrait) bytes = fetch(art.url)?.takeIf { usable(it) }
        }
        if (bytes == null && sid != null) bytes = steamFile(sid, WIDE_FILES)
        if (bytes == null && art != null && !art.portrait) bytes = fetch(art.url)?.takeIf { usable(it) }
        if (bytes == null) { none.writeText("x"); return null }
        val tmp = File(dir, "$k.tmp")
        tmp.writeBytes(bytes)
        tmp.renameTo(img)
        val bm = decode(img)
        if (bm == null) none.writeText("x")
        return bm
    }

    /** Tải file ảnh đầu tiên dùng được trong [files] của game Steam [id]; thử cả hai máy chủ. */
    private fun steamFile(id: Int, files: List<String>): ByteArray? {
        for (file in files) for (b in BASES) {
            val bytes = fetch("$b$id/$file")?.takeIf { usable(it) }
            if (bytes != null) return bytes
        }
        return null
    }

    private class Art(val url: String, val portrait: Boolean)

    /**
     * Ảnh đầu bài ở trang Wikipedia của game (thường là bìa hộp game). Chỉ nhận khi tên bài khớp tên game, để khỏi nhầm sang
     * phim, nhạc, game khác cùng tên. Có ảnh dọc (cao hơn rộng ít nhất 15%) thì lấy ảnh dọc, không thì lấy ảnh đầu tiên khớp.
     */
    private fun wikiArt(name: String): Art? {
        val want = CoverMatch.norm(name)
        if (want.isEmpty()) return null
        val q = URLEncoder.encode("$name video game", "UTF-8")
        val url = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$q&gsrlimit=6&gsrnamespace=0" +
            "&prop=pageimages&piprop=thumbnail&pilicense=any&pithumbsize=600&format=json&formatversion=2"
        val body = fetch(url) ?: return null
        val pages = JSONObject(String(body, Charsets.UTF_8)).optJSONObject("query")?.optJSONArray("pages") ?: return null
        val cand = ArrayList<JSONObject>()
        for (i in 0 until pages.length()) cand.add(pages.getJSONObject(i))
        cand.sortBy { it.optInt("index", 99) }
        var other: Art? = null
        for (o in cand) {
            if (!CoverMatch.same(CoverMatch.norm(CoverMatch.stripGameSuffix(o.optString("title"))), want)) continue
            val th = o.optJSONObject("thumbnail") ?: continue
            val src = th.optString("source")
            val tw = th.optInt("width")
            val tl = th.optInt("height")
            if (src.isEmpty() || !src.startsWith("https://") || tw <= 0 || tl <= 0) continue
            if (tl >= tw * 1.15f) return Art(src, true)
            if (other == null) other = Art(src, false)
        }
        return other
    }

    /** Đủ lớn, giải mã được và không phải ảnh trơn một màu (Steam có lúc trả ảnh xám chờ thay vì ảnh bìa thật). */
    private fun usable(b: ByteArray?): Boolean {
        if (b == null || b.size < 1024) return false
        val bm = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = 8 }) ?: return false
        return try {
            val px = IntArray(bm.width * bm.height)
            bm.getPixels(px, 0, bm.width, 0, 0, bm.width, bm.height)
            val lum = IntArray(px.size) { i -> (Color.red(px[i]) * 3 + Color.green(px[i]) * 6 + Color.blue(px[i])) / 10 }
            !CoverMatch.isFlat(lum)
        } finally { bm.recycle() }
    }

    private fun decode(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) { f.delete(); return null }
        var s = 1
        while (o.outWidth / (s * 2) >= 330) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    private fun steamId(name: String): Int? {
        val q = URLEncoder.encode(name, "UTF-8")
        val body = fetch("https://store.steampowered.com/api/storesearch/?term=$q&cc=us&l=english") ?: return null
        val items = JSONObject(String(body, Charsets.UTF_8)).optJSONArray("items") ?: return null
        val want = CoverMatch.norm(name)
        if (want.isEmpty()) return null
        var loose: Int? = null
        for (i in 0 until items.length()) {
            val o = items.getJSONObject(i)
            val n = CoverMatch.norm(o.optString("name"))
            if (n == want) return o.optInt("id")
            // tên gần giống (bản Remastered, Edition...) chỉ nhận khi dài ngắn xấp xỉ nhau
            if (loose == null && CoverMatch.same(n, want)) loose = o.optInt("id")
        }
        return loose
    }

    /** Trả về nội dung, hoặc null nếu máy chủ nói không có (404/403). Lỗi mạng ném IOException. */
    private fun fetch(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "DichGame/1.0 (https://github.com/temu838655-dev/DichGame; app Android dịch game)")
            c.setRequestProperty("Accept-Language", "en")
            val code = c.responseCode
            if (code == 404 || code == 403) return null
            if (code != 200) throw IOException("HTTP $code")
            if (c.contentLength > 3 * 1024 * 1024) return null
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }
}

/** Ô ảnh bìa dọc: ảnh thật nếu có, không thì ảnh vẽ sẵn. Có nhãn "VIỆT HÓA" và viền vàng khi đang chọn. */
class CoverView(c: Context, private val title: String) : View(c) {
    var bmp: Bitmap? = null
        set(v) {
            field = v
            // mipmap: thu nhỏ ảnh 600x900 xuống ô nhỏ vẫn nét, không răng cưa
            v?.setHasMipMap(true)
            // ảnh ngang hoặc vuông (game không có ảnh dọc): làm nền mờ từ chính ảnh để đặt ảnh gốc nét vào giữa, không cắt, không phóng to
            backdrop = if (v != null && v.width > v.height * 0.95f) Bitmap.createScaledBitmap(v, 24, 16, true) else null
            invalidate()
        }
    private var backdrop: Bitmap? = null
    var chosen = false
        set(v) { field = v; invalidate() }
    /** Nhãn đỏ góc trên trái, ví dụ "Việt hóa"; null thì không vẽ. */
    var badge: String? = null
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    /** Vẽ ảnh với lọc song tuyến và khử nhiễu màu: thiếu cờ này ảnh bị thu phóng thô, trông vỡ và mờ. */
    private val sharp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val clip = Path()
    private val dst = RectF()
    private val tmp = RectF()
    private val initials = Catalog.initials(title)

    override fun onMeasure(w: Int, h: Int) {
        val ws = MeasureSpec.getSize(w)
        setMeasuredDimension(ws, (ws * RATIO).toInt())
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = 14f * d
        clip.reset()
        clip.addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW)
        cv.save()
        cv.clipPath(clip)
        val b = bmp
        if (b != null) {
            if (backdrop != null) landscape(cv, b, w, h) else {
                val s = max(w / b.width, h / b.height)
                val dw = b.width * s
                val dh = b.height * s
                dst.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
                p.shader = null
                cv.drawBitmap(b, null, dst, sharp)
            }
        } else poster(cv, w, h)
        cv.restore()
        badge?.let { label ->
            tp.textSize = 11f * d
            tp.color = Color.WHITE
            // ô hẹp thì nhãn vẫn chừa chỗ cho dấu chọn bên phải
            val tw = minOf(tp.measureText(label), w - 46f * d)
            if (tw < tp.measureText(label)) tp.textSize *= tw / tp.measureText(label)
            tmp.set(6f * d, 7f * d, 6f * d + tw + 12f * d, 28f * d)
            p.style = Paint.Style.FILL
            p.color = BADGE_RED
            cv.drawRoundRect(tmp, 11f * d, 11f * d, p)
            cv.drawText(label, tmp.centerX(), tmp.centerY() - (tp.descent() + tp.ascent()) / 2f, tp)
        }
        if (chosen) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f * d
            p.color = SELECT_GOLD
            tmp.set(1.5f * d, 1.5f * d, w - 1.5f * d, h - 1.5f * d)
            cv.drawRoundRect(tmp, r, r, p)
            p.style = Paint.Style.FILL
            val cx = w - 18f * d
            val cy = 18f * d
            cv.drawCircle(cx, cy, 11f * d, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.4f * d
            p.strokeCap = Paint.Cap.ROUND
            p.color = Color.parseColor("#2A1A08")
            cv.drawLine(cx - 4.5f * d, cy, cx - 1.5f * d, cy + 3.5f * d, p)
            cv.drawLine(cx - 1.5f * d, cy + 3.5f * d, cx + 5f * d, cy - 3.5f * d, p)
            p.style = Paint.Style.FILL
        }
    }

    /**
     * Ảnh ngang (460x215...): không cắt giữa rồi phóng to 2 lần như trước (vỡ, mờ). Nền là bản mờ của chính ảnh, phủ tối;
     * ảnh gốc đặt vừa chiều ngang ở giữa, chỉ thu nhỏ nên nét.
     */
    private fun landscape(cv: Canvas, b: Bitmap, w: Float, h: Float) {
        dst.set(0f, 0f, w, h)
        backdrop?.let { cv.drawBitmap(it, null, dst, sharp) }
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xB8000000.toInt(), 0x70000000, 0xD0000000.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        p.shader = null
        val ih = w * b.height / b.width
        val top = Math.round((h - ih) / 2f).toFloat()
        dst.set(0f, top, w, top + ih)
        cv.drawBitmap(b, null, dst, sharp)
        // viền sáng mảnh trên và dưới ảnh cho gọn mắt
        p.color = 0x33FFFFFF
        cv.drawRect(0f, top, w, top + 1f, p)
        cv.drawRect(0f, top + ih - 1f, w, top + ih, p)
    }

    /** Ảnh bìa vẽ sẵn khi chưa có ảnh thật: nền chuyển màu theo tên game, chữ cái đầu to ở giữa. */
    private fun poster(cv: Canvas, w: Float, h: Float) {
        val hue = Catalog.hue(title).toFloat()
        val top = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.66f))
        val bot = Color.HSVToColor(floatArrayOf((hue + 26f) % 360f, 0.72f, 0.20f))
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w * 0.45f, h, top, bot, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = 0x1EFFFFFF
        clip.reset()
        clip.moveTo(w * 0.55f, 0f); clip.lineTo(w, 0f); clip.lineTo(w, h * 0.45f); clip.lineTo(w * 0.15f, h)
        clip.lineTo(0f, h); clip.lineTo(0f, h * 0.9f); clip.close()
        cv.drawPath(clip, p)
        tp.color = 0xF2FFFFFF.toInt()
        tp.textSize = w * (if (initials.length > 3) 0.26f else 0.34f)
        cv.drawText(initials, w / 2f, h * 0.55f, tp)
        p.color = 0x66FFFFFF
        cv.drawRect(w * 0.34f, h * 0.62f, w * 0.66f, h * 0.62f + 2f * d, p)
    }

    companion object {
        /** Cao/rộng của ô ảnh bìa, đúng tỉ lệ ảnh dọc 600x900. */
        const val RATIO = 1.5f
        val SELECT_GOLD = Color.parseColor("#FFD99A")
        val BADGE_RED = Color.parseColor("#F26B6B")
    }
}
