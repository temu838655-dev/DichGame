package com.dichgame.app

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Toast

/**
 * Sửa bản dịch sai: lịch sử gần đây chỉ nằm trong bộ nhớ; bản sửa được lưu bền vững theo game, ngôn ngữ và người nói.
 * Bản sửa thủ công được ưu tiên trước gói dịch, bộ nhớ AI và dịch trên máy.
 */
class CorrectActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = Prefs(this)
        val profile = p.profile
        val game = PackStore.gameName(p)
        val list = RecentLines.snapshot().take(15)
        screen("Sửa bản dịch") {
            put(Ui.tv(this@CorrectActivity,
                "Các câu vừa dịch (mới nhất ở trên). Bản sửa được lưu riêng theo game, ngôn ngữ nguồn và người nói; chỉ câu bạn bấm Lưu mới được ghi lại. " +
                    "Lịch sử tạm sẽ mất khi bắt đầu lần dịch mới hoặc tắt app.", 13f, Ui.SUB), 0, 12)
            if (list.isEmpty()) {
                put(Ui.tv(this@CorrectActivity, "Chưa có câu nào. Bắt đầu dịch, đợi vài câu hiện ra rồi quay lại đây.", 15f, Ui.TEXT), 0, 12)
            }
            for (e in list) {
                val c = Ui.card(this@CorrectActivity)
                val who = e.speaker?.let { "$it: " }.orEmpty()
                c.addView(Ui.tv(this@CorrectActivity, who + e.orig, 13f, Ui.SUB), Ui.lpm(this@CorrectActivity, 0, 6))
                val f = Ui.field(this@CorrectActivity, "Bản dịch", e.vi)
                f.isSingleLine = false
                f.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                f.minLines = 1
                f.maxLines = 6
                c.addView(f)
                if (e.unsure) c.addView(Ui.tv(this@CorrectActivity, "Bản dịch này app còn nghi ngờ (?).", 12f, Ui.SUB), Ui.lpm(this@CorrectActivity, 4, 0))
                c.addView(Ui.button(this@CorrectActivity, "Lưu bản sửa") {
                    if (profile != p.profile || game != PackStore.gameName(p)) {
                        Toast.makeText(this@CorrectActivity, "Game đã thay đổi. Hãy mở lại màn hình sửa bản dịch.", Toast.LENGTH_LONG).show()
                        return@button
                    }
                    val t = f.text.toString().trim()
                    if (t.isEmpty() || t == e.vi) {
                        Toast.makeText(this@CorrectActivity, "Chưa có gì thay đổi.", Toast.LENGTH_SHORT).show()
                    } else {
                        val queued = LearnedTranslations.saveManual(
                            this@CorrectActivity, profile, game, e.lang, e.speaker, false, e.orig, t
                        ) { durable ->
                            runOnUiThread {
                                Toast.makeText(this@CorrectActivity,
                                    if (durable) "Đã lưu an toàn bản sửa cho ${e.speaker ?: "người nói chưa xác định"} · ${e.lang.uppercase()}."
                                    else "Chưa thể ghi bản sửa xuống máy. App sẽ thử lưu lại; hãy giữ ứng dụng mở thêm một chút.",
                                    if (durable) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                            }
                        }
                        if (!queued) Toast.makeText(this@CorrectActivity,
                            "Không thể đưa bản sửa vào hàng đợi lưu. Hãy kiểm tra dung lượng bộ nhớ.",
                            Toast.LENGTH_LONG).show()
                    }
                }, Ui.lpm(this@CorrectActivity, 8, 0, WRAP_CONTENT))
                put(c, 0, 10)
            }
        }
    }
}
