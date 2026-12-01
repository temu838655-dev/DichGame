package com.dichgame.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * Biểu tượng vẽ bằng nét cho thanh công cụ dịch video trên web (không phụ thuộc phông emoji).
 * [color] là màu nét, [knock] là màu nền để khoét chữ trên biểu tượng dịch.
 */
class ToolIcon(c: Context, var kind: Kind, var color: Int, private val knock: Int = 0) : View(c) {
    enum class Kind { TRANSLATE, SCAN, CC, CROP, TEXT_SIZE, SPEAKER_ON, SPEAKER_OFF, PAUSE, PLAY, SEARCH, GEAR, SUBS, DIAL, ZOOM, ROTATE, HELP, CLOSE, GAMEPAD, HOME, CHEVRON, NEXT, BACK, UI_TEXT, BOLT, BELL, WARN, DOC, GRID }

    private companion object {
        /** Bốn đỉnh của một răng: góc lệch so với giữa răng và bán kính theo cỡ biểu tượng. */
        val GEAR_TOOTH = listOf(-17.0 to 0.36f, -11.0 to 0.48f, 11.0 to 0.48f, 17.0 to 0.36f)
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()

    fun set(k: Kind, col: Int) { kind = k; color = col; invalidate() }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val s = minOf(w, h)
        val ox = (w - s) / 2f
        val oy = (h - s) / 2f
        cv.save()
        cv.translate(ox, oy)
        val d = resources.displayMetrics.density
        val sw = maxOf(1.6f * d, s * 0.075f)
        p.color = color
        p.strokeWidth = sw
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.style = Paint.Style.STROKE
        p.typeface = Typeface.DEFAULT_BOLD
        when (kind) {
            Kind.TRANSLATE -> {
                p.style = Paint.Style.FILL
                r.set(s * 0.36f, s * 0.36f, s * 0.98f, s * 0.96f)
                cv.drawRoundRect(r, s * 0.12f, s * 0.12f, p)
                p.color = knock
                p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.40f
                cv.drawText("文", s * 0.67f, s * 0.80f, p)
                p.color = color
                r.set(s * 0.02f, s * 0.04f, s * 0.64f, s * 0.64f)
                cv.drawRoundRect(r, s * 0.12f, s * 0.12f, p)
                p.color = knock
                p.style = Paint.Style.STROKE
                p.strokeWidth = sw * 0.9f
                cv.drawRoundRect(r, s * 0.12f, s * 0.12f, p)
                p.style = Paint.Style.FILL
                p.textSize = s * 0.46f
                cv.drawText("A", s * 0.33f, s * 0.50f, p)
            }
            Kind.SCAN -> {
                val a = s * 0.10f
                val b = s * 0.90f
                val q = s * 0.26f
                path.reset()
                path.moveTo(a, a + q); path.lineTo(a, a); path.lineTo(a + q, a)
                path.moveTo(b - q, a); path.lineTo(b, a); path.lineTo(b, a + q)
                path.moveTo(b, b - q); path.lineTo(b, b); path.lineTo(b - q, b)
                path.moveTo(a + q, b); path.lineTo(a, b); path.lineTo(a, b - q)
                cv.drawPath(path, p)
                cv.drawLine(s * 0.28f, s * 0.36f, s * 0.72f, s * 0.36f, p)
                cv.drawLine(s * 0.28f, s * 0.50f, s * 0.72f, s * 0.50f, p)
                cv.drawLine(s * 0.28f, s * 0.64f, s * 0.56f, s * 0.64f, p)
            }
            Kind.CC -> {
                r.set(s * 0.06f, s * 0.18f, s * 0.94f, s * 0.82f)
                cv.drawRoundRect(r, s * 0.14f, s * 0.14f, p)
                p.style = Paint.Style.FILL
                p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.36f
                cv.drawText("CC", s * 0.5f, s * 0.63f, p)
            }
            Kind.CROP -> {
                path.reset()
                path.moveTo(s * 0.28f, s * 0.04f); path.lineTo(s * 0.28f, s * 0.72f); path.lineTo(s * 0.96f, s * 0.72f)
                path.moveTo(s * 0.04f, s * 0.28f); path.lineTo(s * 0.72f, s * 0.28f); path.lineTo(s * 0.72f, s * 0.96f)
                cv.drawPath(path, p)
            }
            Kind.TEXT_SIZE -> {
                p.style = Paint.Style.FILL
                p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.52f
                cv.drawText("A", s * 0.22f, s * 0.84f, p)
                p.textSize = s * 0.86f
                cv.drawText("A", s * 0.66f, s * 0.84f, p)
            }
            Kind.SPEAKER_ON, Kind.SPEAKER_OFF -> {
                p.style = Paint.Style.STROKE
                path.reset()
                path.moveTo(s * 0.08f, s * 0.38f); path.lineTo(s * 0.26f, s * 0.38f); path.lineTo(s * 0.50f, s * 0.16f)
                path.lineTo(s * 0.50f, s * 0.84f); path.lineTo(s * 0.26f, s * 0.62f); path.lineTo(s * 0.08f, s * 0.62f); path.close()
                cv.drawPath(path, p)
                if (kind == Kind.SPEAKER_ON) {
                    r.set(s * 0.46f, s * 0.32f, s * 0.78f, s * 0.68f); cv.drawArc(r, -55f, 110f, false, p)
                    r.set(s * 0.42f, s * 0.14f, s * 0.98f, s * 0.86f); cv.drawArc(r, -55f, 110f, false, p)
                } else {
                    cv.drawLine(s * 0.64f, s * 0.38f, s * 0.92f, s * 0.62f, p)
                    cv.drawLine(s * 0.92f, s * 0.38f, s * 0.64f, s * 0.62f, p)
                }
            }
            Kind.PAUSE -> {
                p.style = Paint.Style.FILL
                r.set(s * 0.22f, s * 0.16f, s * 0.42f, s * 0.84f); cv.drawRoundRect(r, s * 0.05f, s * 0.05f, p)
                r.set(s * 0.58f, s * 0.16f, s * 0.78f, s * 0.84f); cv.drawRoundRect(r, s * 0.05f, s * 0.05f, p)
            }
            Kind.PLAY -> {
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(s * 0.26f, s * 0.14f); path.lineTo(s * 0.86f, s * 0.50f); path.lineTo(s * 0.26f, s * 0.86f); path.close()
                cv.drawPath(path, p)
            }
            Kind.SEARCH -> {
                cv.drawCircle(s * 0.42f, s * 0.42f, s * 0.28f, p)
                cv.drawLine(s * 0.63f, s * 0.63f, s * 0.90f, s * 0.90f, p)
            }
            Kind.SUBS -> {
                r.set(s * 0.06f, s * 0.18f, s * 0.94f, s * 0.82f)
                cv.drawRoundRect(r, s * 0.14f, s * 0.14f, p)
                cv.drawLine(s * 0.22f, s * 0.46f, s * 0.50f, s * 0.46f, p)
                cv.drawLine(s * 0.60f, s * 0.46f, s * 0.78f, s * 0.46f, p)
                cv.drawLine(s * 0.22f, s * 0.64f, s * 0.64f, s * 0.64f, p)
            }
            Kind.UI_TEXT -> {
                // cửa sổ menu của game: thanh tiêu đề + hai dòng danh sách (ô vuông nhỏ + chữ)
                r.set(s * 0.08f, s * 0.12f, s * 0.92f, s * 0.88f)
                cv.drawRoundRect(r, s * 0.12f, s * 0.12f, p)
                cv.drawLine(s * 0.08f, s * 0.36f, s * 0.92f, s * 0.36f, p)
                cv.drawLine(s * 0.24f, s * 0.24f, s * 0.58f, s * 0.24f, p)
                p.style = Paint.Style.FILL
                r.set(s * 0.22f, s * 0.50f, s * 0.32f, s * 0.60f)
                cv.drawRect(r, p)
                r.set(s * 0.22f, s * 0.68f, s * 0.32f, s * 0.78f)
                cv.drawRect(r, p)
                p.style = Paint.Style.STROKE
                cv.drawLine(s * 0.42f, s * 0.55f, s * 0.78f, s * 0.55f, p)
                cv.drawLine(s * 0.42f, s * 0.73f, s * 0.70f, s * 0.73f, p)
            }
            Kind.DIAL -> {
                r.set(s * 0.08f, s * 0.18f, s * 0.92f, s * 1.02f)
                cv.drawArc(r, 180f, 180f, false, p)
                cv.drawLine(s * 0.08f, s * 0.60f, s * 0.92f, s * 0.60f, p)
                cv.drawLine(s * 0.50f, s * 0.60f, s * 0.72f, s * 0.34f, p)
                p.style = Paint.Style.FILL
                cv.drawCircle(s * 0.50f, s * 0.60f, s * 0.06f, p)
                p.style = Paint.Style.STROKE
            }
            Kind.ZOOM -> {
                cv.drawCircle(s * 0.42f, s * 0.42f, s * 0.30f, p)
                cv.drawLine(s * 0.64f, s * 0.64f, s * 0.92f, s * 0.92f, p)
                cv.drawLine(s * 0.28f, s * 0.42f, s * 0.56f, s * 0.42f, p)
                cv.drawLine(s * 0.42f, s * 0.28f, s * 0.42f, s * 0.56f, p)
            }
            Kind.ROTATE -> {
                r.set(s * 0.14f, s * 0.14f, s * 0.86f, s * 0.86f)
                cv.drawArc(r, -60f, 270f, false, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(s * 0.238f, s * 0.233f); path.lineTo(s * 0.236f, s * 0.417f); path.lineTo(s * 0.080f, s * 0.327f); path.close()
                cv.drawPath(path, p)
                p.style = Paint.Style.STROKE
            }
            Kind.HELP -> {
                cv.drawCircle(s * 0.5f, s * 0.5f, s * 0.42f, p)
                p.style = Paint.Style.FILL
                p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.58f
                cv.drawText("?", s * 0.5f, s * 0.70f, p)
            }
            Kind.CLOSE -> {
                cv.drawLine(s * 0.24f, s * 0.24f, s * 0.76f, s * 0.76f, p)
                cv.drawLine(s * 0.76f, s * 0.24f, s * 0.24f, s * 0.76f, p)
            }
            Kind.GAMEPAD -> {
                r.set(s * 0.06f, s * 0.26f, s * 0.94f, s * 0.78f)
                cv.drawRoundRect(r, s * 0.24f, s * 0.24f, p)
                cv.drawLine(s * 0.20f, s * 0.52f, s * 0.40f, s * 0.52f, p)
                cv.drawLine(s * 0.30f, s * 0.42f, s * 0.30f, s * 0.62f, p)
                p.style = Paint.Style.FILL
                cv.drawCircle(s * 0.64f, s * 0.46f, s * 0.05f, p)
                cv.drawCircle(s * 0.76f, s * 0.58f, s * 0.05f, p)
                p.style = Paint.Style.STROKE
            }
            Kind.HOME -> {
                path.reset()
                path.moveTo(s * 0.12f, s * 0.50f); path.lineTo(s * 0.5f, s * 0.16f); path.lineTo(s * 0.88f, s * 0.50f)
                path.moveTo(s * 0.24f, s * 0.42f); path.lineTo(s * 0.24f, s * 0.84f); path.lineTo(s * 0.76f, s * 0.84f); path.lineTo(s * 0.76f, s * 0.42f)
                path.moveTo(s * 0.42f, s * 0.84f); path.lineTo(s * 0.42f, s * 0.60f); path.lineTo(s * 0.58f, s * 0.60f); path.lineTo(s * 0.58f, s * 0.84f)
                cv.drawPath(path, p)
            }
            Kind.BACK -> {
                path.reset()
                path.moveTo(s * 0.62f, s * 0.18f); path.lineTo(s * 0.32f, s * 0.50f); path.lineTo(s * 0.62f, s * 0.82f)
                cv.drawPath(path, p)
            }
            Kind.BOLT -> {
                // tia chớp (dịch nhanh)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(s * 0.60f, s * 0.04f); path.lineTo(s * 0.20f, s * 0.56f); path.lineTo(s * 0.46f, s * 0.56f)
                path.lineTo(s * 0.38f, s * 0.96f); path.lineTo(s * 0.80f, s * 0.40f); path.lineTo(s * 0.54f, s * 0.40f)
                path.close()
                cv.drawPath(path, p)
                p.style = Paint.Style.STROKE
            }
            Kind.CHEVRON -> {
                path.reset()
                path.moveTo(s * 0.24f, s * 0.38f); path.lineTo(s * 0.5f, s * 0.64f); path.lineTo(s * 0.76f, s * 0.38f)
                cv.drawPath(path, p)
            }
            Kind.NEXT -> {
                path.reset()
                path.moveTo(s * 0.38f, s * 0.24f); path.lineTo(s * 0.64f, s * 0.5f); path.lineTo(s * 0.38f, s * 0.76f)
                cv.drawPath(path, p)
            }
            Kind.GEAR -> {
                // bánh răng đặc 8 răng, lỗ tròn ở giữa
                p.style = Paint.Style.FILL
                path.reset()
                path.fillType = Path.FillType.EVEN_ODD
                for (tooth in 0 until 8) {
                    GEAR_TOOTH.forEachIndexed { i, (angle, radius) ->
                        val a = Math.toRadians(tooth * 45.0 + angle)
                        val x = s * (0.5f + radius * kotlin.math.cos(a).toFloat())
                        val y = s * (0.5f + radius * kotlin.math.sin(a).toFloat())
                        if (tooth == 0 && i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                }
                path.close()
                path.addCircle(s * 0.5f, s * 0.5f, s * 0.16f, Path.Direction.CW)
                cv.drawPath(path, p)
                path.fillType = Path.FillType.WINDING
                p.style = Paint.Style.STROKE
            }
            Kind.BELL -> {
                // chuông thông báo
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(s * 0.5f, s * 0.12f)
                path.cubicTo(s * 0.31f, s * 0.12f, s * 0.26f, s * 0.32f, s * 0.26f, s * 0.48f)
                path.lineTo(s * 0.26f, s * 0.60f)
                path.lineTo(s * 0.14f, s * 0.73f)
                path.lineTo(s * 0.86f, s * 0.73f)
                path.lineTo(s * 0.74f, s * 0.60f)
                path.lineTo(s * 0.74f, s * 0.48f)
                path.cubicTo(s * 0.74f, s * 0.32f, s * 0.69f, s * 0.12f, s * 0.5f, s * 0.12f)
                path.close()
                cv.drawPath(path, p)
                cv.drawCircle(s * 0.5f, s * 0.85f, s * 0.075f, p)
                p.style = Paint.Style.STROKE
            }
            Kind.WARN -> {
                // khung thoại có dấu chấm than (nhật ký lỗi)
                p.style = Paint.Style.FILL
                r.set(s * 0.08f, s * 0.10f, s * 0.92f, s * 0.74f)
                cv.drawRoundRect(r, s * 0.16f, s * 0.16f, p)
                path.reset()
                path.moveTo(s * 0.28f, s * 0.70f); path.lineTo(s * 0.24f, s * 0.92f); path.lineTo(s * 0.50f, s * 0.72f)
                path.close()
                cv.drawPath(path, p)
                p.color = knock
                p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.54f
                cv.drawText("!", s * 0.5f, s * 0.60f, p)
                p.color = color
                p.style = Paint.Style.STROKE
            }
            Kind.DOC -> {
                // tờ giấy có dòng chữ (giấy phép)
                r.set(s * 0.20f, s * 0.08f, s * 0.80f, s * 0.92f)
                cv.drawRoundRect(r, s * 0.10f, s * 0.10f, p)
                cv.drawLine(s * 0.34f, s * 0.38f, s * 0.66f, s * 0.38f, p)
                cv.drawLine(s * 0.34f, s * 0.53f, s * 0.66f, s * 0.53f, p)
                cv.drawLine(s * 0.34f, s * 0.68f, s * 0.54f, s * 0.68f, p)
            }
            Kind.GRID -> {
                // bốn ô vuông (Kho game)
                r.set(s * 0.10f, s * 0.10f, s * 0.44f, s * 0.44f); cv.drawRoundRect(r, s * 0.08f, s * 0.08f, p)
                r.set(s * 0.56f, s * 0.10f, s * 0.90f, s * 0.44f); cv.drawRoundRect(r, s * 0.08f, s * 0.08f, p)
                r.set(s * 0.10f, s * 0.56f, s * 0.44f, s * 0.90f); cv.drawRoundRect(r, s * 0.08f, s * 0.08f, p)
                r.set(s * 0.56f, s * 0.56f, s * 0.90f, s * 0.90f); cv.drawRoundRect(r, s * 0.08f, s * 0.08f, p)
            }
        }
        cv.restore()
    }
}
