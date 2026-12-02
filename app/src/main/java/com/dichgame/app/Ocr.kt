package com.dichgame.app

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Convert normalized Gemini coordinates [ymin,xmin,ymax,xmax] into a safe pixel rectangle.
 * Reject malformed/non-finite/out-of-range or inverted coordinates instead of silently
 * converting NaN/Infinity into (0,0) and accidentally routing text to the wrong screen region.
 * Returns [left, top, right, bottom], with a non-empty rectangle clipped to the source image.
 */
internal fun normalizedOcrBox(yMin: Double, xMin: Double, yMax: Double, xMax: Double, width: Int, height: Int): IntArray? {
    if (width <= 0 || height <= 0) return null
    val values = doubleArrayOf(yMin, xMin, yMax, xMax)
    if (values.any { !it.isFinite() || it < 0.0 || it > 1000.0 }) return null
    if (yMin >= yMax || xMin >= xMax) return null

    val left = (xMin * width / 1000.0).toInt().coerceIn(0, width - 1)
    val top = (yMin * height / 1000.0).toInt().coerceIn(0, height - 1)
    val right = (xMax * width / 1000.0).toInt().coerceIn(left + 1, width)
    val bottom = (yMax * height / 1000.0).toInt().coerceIn(top + 1, height)
    return intArrayOf(left, top, right, bottom)
}

internal fun ocrAiErrorText(e: Exception): String =
        if (e is AiException) when {
            e.billingLimit -> "Tài khoản hoặc dự án AI đã chạm giới hạn thanh toán/chi tiêu. Hãy kiểm tra billing; ứng dụng sẽ dùng phương án dịch dự phòng."
            e.code == 400 -> "AI lỗi 400: yêu cầu hoặc cấu hình không hợp lệ. Kiểm tra model và nội dung đầu vào."
            e.code == 401 || e.code == 403 -> "AI lỗi ${e.code}: khóa API sai, hết hiệu lực hoặc không có quyền. Kiểm tra khóa đang cấu hình."
            e.code == 404 -> "AI lỗi 404: không tìm thấy model hoặc endpoint. Kiểm tra cấu hình nhà cung cấp."
            e.code == 408 -> "AI hết thời gian chờ phản hồi. Kiểm tra kết nối rồi thử lại."
            e.code == 429 -> "Nhà cung cấp AI đã giới hạn tốc độ hoặc hết quota" + (if (e.retryAfterMs > 0) ", thử lại sau ${AiRetry.humanWait(e.retryAfterMs)}" else "") + ". Ứng dụng sẽ thử phương án dự phòng nếu đã cấu hình."
            e.code in 500..599 -> "Máy chủ AI đang gặp sự cố (HTTP ${e.code}). Ứng dụng sẽ thử phương án dự phòng nếu có."
            else -> "Nhà cung cấp AI trả về lỗi HTTP ${e.code}."
        } else "Không kết nối được dịch vụ AI để đọc chữ; kiểm tra mạng hoặc dùng phương án offline."

/** Một khối chữ đọc được trên màn hình, kèm khung bao (có thể null). */
/** [conf] là độ tin cậy 0..1 do ML Kit báo (trung bình các dòng, có trọng số theo độ dài); 1 nếu bộ đọc không báo. */
class Blk(val text: String, val box: Rect?, val conf: Float = 1f, val corners: FloatArray? = null, val lineCount: Int = 1)

/**
 * Đọc chữ từ ảnh chụp màn hình.
 * Chữ Latin, Nhật, Hàn, Trung, Hindi: đọc ngay trên máy bằng ML Kit.
 * Chữ Nga, Ukraina, Thái, Ả Rập, Hy Lạp, Do Thái: ML Kit không có mô hình, nên gửi ảnh cho Google Gemini đọc (cần khóa Gemini).
 * Kết quả luôn được trả về trên luồng chính.
 */
class Ocr(private val p: Prefs, private val lang: String) {
    private val main = Handler(Looper.getMainLooper())
    // Một tác vụ đang chạy + tối đa một ảnh chờ; không để ảnh OCR tích tụ vô hạn khi mạng/AI chậm.
    // RejectedExecutionException được xử lý trong read(), nơi bitmap đầu vào được giải phóng.
    private val io by lazy {
        ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(1),
            { task -> Thread(task, "DichGame-OCR-cloud").apply { isDaemon = true } },
            ThreadPoolExecutor.AbortPolicy()
        )
    }
    private val local: TextRecognizer? =
        if (Prefs.isCloudOcr(lang)) null
        else TextRecognition.getClient(
            when (lang) {
                "ja" -> JapaneseTextRecognizerOptions.Builder().build()
                "ko" -> KoreanTextRecognizerOptions.Builder().build()
                "zh" -> ChineseTextRecognizerOptions.Builder().build()
                "hi" -> DevanagariTextRecognizerOptions.Builder().build()
                else -> TextRecognizerOptions.DEFAULT_OPTIONS
            }
        )

    /** true nếu mỗi lần đọc phải gửi ảnh lên Gemini (chậm hơn và tốn lượt dùng). */
    val isCloud: Boolean get() = local == null

    /**
     * Ocr.read nhận quyền sở hữu bitmap đầu vào: chỉ giải phóng sau khi ML Kit/Gemini
     * đã đọc xong. CaptureService tạo ảnh mới ở mỗi khung hình nên không giải phóng
     * ở đây sẽ làm bộ nhớ native tăng dần trong phiên chơi dài.
     */
    private fun recycleInput(bmp: Bitmap) {
        if (!bmp.isRecycled) runCatching { bmp.recycle() }
    }

    private fun mapBlocks(r: Text): List<Blk> = r.textBlocks.map { block ->
        val quad = block.cornerPoints?.takeIf { it.size == 4 }?.flatMap { listOf(it.x.toFloat(), it.y.toFloat()) }?.toFloatArray()
        Blk(block.text, block.boundingBox, confOf(block), quad, block.lines.size.coerceAtLeast(1))
    }

    private fun processLocal(l: TextRecognizer, b: Bitmap, onOk: (List<Blk>) -> Unit, onFail: () -> Unit) {
        try {
            l.process(InputImage.fromBitmap(b, 0)).addOnSuccessListener { onOk(mapBlocks(it)) }.addOnFailureListener { onFail() }
        } catch (e: Exception) {
            onFail()
        }
    }

    @Volatile private var enhanceExec: ExecutorService? = null

    /** true nếu lần đọc gần nhất chỉ ra chữ nhờ ảnh đã làm rõ (chữ mờ): nên tiếp tục dùng cách đọc đó cho các khung kế tiếp. */
    @Volatile var lastUsedFaint = false
        private set

    private fun enhancer(): ExecutorService = enhanceExec ?: synchronized(this) {
        enhanceExec ?: Executors.newSingleThreadExecutor { r -> Thread(r, "DichGame-OCR-enhance").apply { isDaemon = true } }.also { enhanceExec = it }
    }

    /** Có ít nhất một khối trông như chữ thật (không phải rác do hạt ảnh, hoa văn). [strict]: dùng cho ảnh đã khuếch đại, đòi chặt hơn. */
    private fun hasText(blocks: List<Blk>, strict: Boolean): Boolean = blocks.any { b ->
        val c = OcrGuard.clean(b.text).replace('\n', ' ')
        OcrGuard.check(c, b.conf, if (strict) 0.5f else 0.35f).ok && (!strict || OcrGuard.letterCount(c) >= 3)
    }

    fun read(bmp: Bitmap, fail: (String) -> Unit, ok: (List<Blk>) -> Unit) = readImpl(bmp, false, fail, ok)

    /**
     * Như [read] nhưng nếu lần đọc thường không ra chữ thì đọc lại trên ảnh đã tăng tương phản cục bộ (rồi bản đảo sáng tối)
     * để bắt chữ mờ, chữ chìm trong hình video. Khung bao trả về luôn theo tọa độ của ảnh gốc.
     */
    fun readFaint(bmp: Bitmap, fail: (String) -> Unit, ok: (List<Blk>) -> Unit) = readImpl(bmp, true, fail, ok)

    private fun readImpl(bmp: Bitmap, enhance: Boolean, fail: (String) -> Unit, ok: (List<Blk>) -> Unit) {
        val l = local
        if (l != null) {
            processLocal(l, bmp, { first ->
                if (!enhance || (hasText(first, false) && meanConf(first) >= CONF_GOOD)) { if (enhance) lastUsedFaint = false; recycleInput(bmp); ok(first) }
                else enhancedPasses(l, bmp, first, ok)
            }, { recycleInput(bmp); fail("") })
            return
        }
        if (p.geminiKeys().isEmpty()) {
            recycleInput(bmp)
            fail("Chữ ${Prefs.srcNameOf(lang)} cần khóa Google Gemini. Vào Cách dịch để nhập khóa.")
            return
        }
        val model = p.geminiModel
        try {
            io.execute {
                try {
                    val blocks = cloudRead(bmp, p, model)
                    recycleInput(bmp)
                    main.post { ok(blocks) }
                } catch (e: Exception) {
                    recycleInput(bmp)
                    val m = errorText(e)
                    main.post { fail(m) }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            recycleInput(bmp)
            main.post { fail("Bộ đọc chữ đã dừng. Hãy khởi động lại dịch game.") }
        }
    }

    /** Độ tin cậy trung bình (theo độ dài chữ) của các khối trông như chữ thật; 0 nếu không có khối nào. */
    private fun meanConf(blocks: List<Blk>): Float {
        var sum = 0f
        var w = 0
        for (b in blocks) {
            val c = OcrGuard.clean(b.text).replace('\n', ' ')
            if (!OcrGuard.check(c, b.conf).ok) continue
            val n = c.length.coerceAtLeast(1)
            sum += b.conf * n
            w += n
        }
        return if (w == 0) 0f else sum / w
    }

    /**
     * Đọc lại trên ảnh đã làm rõ khi lần đọc thường không ra chữ hoặc chưa chắc chữ (dễ nhầm "me" thành "ne"),
     * rồi giữ kết quả có độ tin cậy cao hơn. Bản đảo sáng tối chỉ thử khi vẫn chưa đủ chắc.
     */
    private fun enhancedPasses(l: TextRecognizer, bmp: Bitmap, first: List<Blk>, ok: (List<Blk>) -> Unit) {
        var best: List<Blk>? = null
        var bestConf = if (hasText(first, false)) meanConf(first) else -1f
        fun finish() { lastUsedFaint = best != null; recycleInput(bmp); val r = best ?: first; main.post { ok(r) } }
        fun pass(invert: Boolean, next: (() -> Unit)?) {
            val e = try { enhanceBitmap(bmp, invert) } catch (_: Throwable) { null }
            if (e == null) { finish(); return }
            processLocal(l, e.first, { r ->
                runCatching { e.first.recycle() }
                val back = unscale(r, e.second)
                if (hasText(back, true)) {
                    val c = meanConf(back)
                    if (c > bestConf + 0.03f) { best = back; bestConf = c }
                }
                if (bestConf >= CONF_GOOD || next == null) finish() else enhancer().execute(next)
            }, { runCatching { e.first.recycle() }; finish() })
        }
        try {
            enhancer().execute { pass(false) { pass(true, null) } }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            finish()
        }
    }

    /** Ảnh đã làm rõ chữ và hệ số phóng to đã dùng (ảnh thấp được phóng đôi để nét chữ mảnh đủ lớn). */
    private fun enhanceBitmap(src: Bitmap, invert: Boolean): Pair<Bitmap, Int> {
        val scale = if (src.height < 140) 2 else 1
        val base = if (scale > 1) Bitmap.createScaledBitmap(src, src.width * scale, src.height * scale, true) else src
        val w = base.width
        val h = base.height
        val px = IntArray(w * h)
        base.getPixels(px, 0, w, 0, 0, w, h)
        if (base !== src) base.recycle()
        val y = OcrEnhance.localContrast(OcrEnhance.luma(px), w, h, (h / 6).coerceIn(8, 40), invert)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(OcrEnhance.toArgb(y), 0, w, 0, 0, w, h)
        return out to scale
    }

    private fun unscale(blocks: List<Blk>, scale: Int): List<Blk> {
        if (scale == 1) return blocks
        return blocks.map { b ->
            val r = b.box
            Blk(
                b.text,
                r?.let { Rect(it.left / scale, it.top / scale, it.right / scale, it.bottom / scale) },
                b.conf,
                b.corners?.let { c -> FloatArray(c.size) { c[it] / scale } },
                b.lineCount,
            )
        }
    }

    fun close() {
        local?.close()
        if (isCloud) io.shutdown()
        enhanceExec?.shutdown()
    }

    private fun cloudRead(bmp: Bitmap, prefs: Prefs, model: String): List<Blk> {
        val sc = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val small = if (sc < 1f)
            Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt().coerceAtLeast(1), (bmp.height * sc).toInt().coerceAtLeast(1), true)
        else bmp
        val b64 = try {
            val bos = ByteArrayOutputStream()
            try {
                check(small.compress(Bitmap.CompressFormat.JPEG, 80, bos)) { "Không mã hóa được ảnh OCR." }
                Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
            } finally {
                bos.close()
            }
        } finally {
            if (small !== bmp && !small.isRecycled) runCatching { small.recycle() }
        }
        val prompt = "Đây là ảnh chụp màn hình game. Đọc toàn bộ chữ ${Prefs.srcNameOf(lang)} trong ảnh, " +
            "gộp mỗi câu thoại, mỗi đoạn văn thành một khối, xếp từ trên xuống dưới. " +
            "Không dịch, không sửa, bỏ qua chữ không phải ${Prefs.srcNameOf(lang)} nếu đó chỉ là biểu tượng hay số liệu. " +
            "Chỉ trả về JSON dạng {\"blocks\":[{\"t\":\"nội dung\",\"b\":[ymin,xmin,ymax,xmax]}]} " +
            "với b là khung bao chuẩn hóa từ 0 đến 1000. Không có chữ thì trả {\"blocks\":[]}."
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0))
        val r = Ai.withGeminiKey(prefs, model) { key ->
            Ai.post(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                body, mapOf("x-goog-api-key" to key)
            )
        }
        return parse(AiRetry.geminiText(r), bmp.width, bmp.height)
    }

    private fun parse(raw: String, w: Int, h: Int): List<Blk> {
        val s = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr: JSONArray = try {
            JSONObject(s).optJSONArray("blocks") ?: return emptyList()
        } catch (_: Exception) {
            try { JSONArray(s) } catch (_: Exception) { return emptyList() }
        }
        val out = ArrayList<Blk>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("t").trim()
            if (t.isEmpty()) continue
            val b = o.optJSONArray("b")
            val box = if (b != null && b.length() == 4) {
                val coords = normalizedOcrBox(
                    b.optDouble(0, Double.NaN), b.optDouble(1, Double.NaN),
                    b.optDouble(2, Double.NaN), b.optDouble(3, Double.NaN), w, h
                )
                coords?.let { Rect(it[0], it[1], it[2], it[3]) }
            } else null
            out.add(Blk(t, box, lineCount = t.lines().size.coerceAtLeast(1)))
        }
        return out
    }

    internal fun errorText(e: Exception): String = ocrAiErrorText(e)

    private fun confOf(b: com.google.mlkit.vision.text.Text.TextBlock): Float = try {
        var sum = 0f
        var w = 0
        for (l in b.lines) {
            val n = l.text.length.coerceAtLeast(1)
            sum += l.confidence * n
            w += n
        }
        if (w == 0) 1f else (sum / w).coerceIn(0f, 1f)
    } catch (_: Throwable) { 1f }

    companion object {
        /** Độ tin cậy từ mức này trở lên thì khỏi đọc lại trên ảnh làm rõ. */
        private const val CONF_GOOD = 0.9f

        /**
         * Ảnh thu nhỏ 64x32 (độ sáng) để quyết định có bỏ qua một lần đọc chữ hay không. Đủ mịn để một chữ mới hiện lên
         * làm ít nhất một ô đổi rõ rệt: dùng với [sameStrict], thà đọc thừa còn hơn bỏ sót câu thoại.
         */
        fun thumbFine(b: Bitmap): IntArray {
            val t = Bitmap.createScaledBitmap(b, 64, 32, true)
            val a = IntArray(64 * 32)
            t.getPixels(a, 0, 64, 0, 0, 64, 32)
            if (t !== b) t.recycle()
            for (i in a.indices) {
                val c = a[i]
                a[i] = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
            }
            return a
        }

        /** Hai ảnh coi là y hệt chỉ khi không ô nào lệch quá [cell] mức sáng và độ lệch trung bình rất nhỏ (nhiễu nén video vẫn qua). */
        fun sameStrict(a: IntArray?, b: IntArray?, cell: Int = 14): Boolean {
            if (a == null || b == null || a.isEmpty() || a.size != b.size) return false
            var sum = 0
            for (i in a.indices) {
                val d = Math.abs(a[i] - b[i])
                if (d > cell) return false
                sum += d
            }
            return sum / a.size < 3
        }

        /** Ảnh thu nhỏ 24x12 để biết khung hình có đổi không, tránh gửi Gemini khi hình đứng yên. */
        fun thumb(b: Bitmap): IntArray {
            val t = Bitmap.createScaledBitmap(b, 24, 12, true)
            val a = IntArray(24 * 12)
            t.getPixels(a, 0, 24, 0, 0, 24, 12)
            if (t !== b) t.recycle()
            for (i in a.indices) {
                val c = a[i]
                a[i] = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
            }
            return a
        }

        fun same(a: IntArray?, b: IntArray?): Boolean {
            if (a == null || b == null || a.isEmpty() || a.size != b.size) return false
            var d = 0
            for (i in a.indices) {
                val delta = Math.abs(a[i] - b[i])
                // A localized subtitle change must not disappear in the global average.
                if (delta > 24) return false
                d += delta
            }
            return d / a.size < 6
        }
    }
}
