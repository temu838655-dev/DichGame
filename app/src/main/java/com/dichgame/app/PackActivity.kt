package com.dichgame.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast

/**
 * Bộ nhớ dịch của game đang chọn: dữ liệu cộng đồng đã tải, câu lưu trên máy và câu AI đã nhớ,
 * cùng gói thuật ngữ có sẵn, từ điển, thẻ nhân vật và giọng nhân vật.
 */
class PackActivity : Activity() {
    private lateinit var p: Prefs
    private var voicePreview: Speaker? = null
    private var syncing = false
    private var syncMessage: Pair<Pair<String, String>, String>? = null
    private var resumedOnce = false

    override fun onDestroy() {
        voicePreview?.shutdown()
        voicePreview = null
        super.onDestroy()
    }

    private fun scope(): Pair<String, String> = p.profile to PackStore.gameName(p)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        render()
    }

    override fun onResume() {
        super.onResume()
        // quay lại từ Kho game: game đang chọn có thể đã đổi
        if (resumedOnce) render()
        resumedOnce = true
    }

    private fun render() {
        p = Prefs(this)
        val name = PackStore.gameName(p)
        val genre = Catalog.genreOf(name).ifEmpty { p.game.substringAfter(',', "").trim() }
        val (bt, bc, bl) = PackStore.builtinCounts(name, genre)
        screen("Bộ nhớ dịch") {
            put(Ui.tv(this@PackActivity,
                "Mỗi game có bộ nhớ dịch riêng: dữ liệu cộng đồng đã tải, câu bạn tự sửa và câu AI đã nhớ. " +
                    "Câu khớp với chữ trên màn hình được dùng lại. Từ điển và thẻ nhân vật giữ tên riêng, xưng hô cho nhất quán.",
                13f, Ui.SUB), 0, 12)

            put(communityDataCard(name), 0, 12)

            // Của bạn
            val terms = p.glossary.lines().count { it.contains('=') }
            val cast = p.cast.lines().count { it.contains('=') }
            val localLines = PackStore.localLines(this@PackActivity, p.profile)
            val m = Ui.card(this@PackActivity)
            m.addView(Ui.section(this@PackActivity, "✏️", "Của bạn · ${p.profile}"))
            m.addView(Ui.tv(this@PackActivity,
                "$terms thuật ngữ · $cast nhân vật · ${localLines.size} câu lưu trên máy. Bản của bạn luôn được ưu tiên hơn dữ liệu cộng đồng và gói có sẵn.",
                13f, Ui.SUB), Ui.lpm(this@PackActivity, 0, 10))
            if (localLines.isNotEmpty()) m.addView(Ui.button(this@PackActivity, "Xem / sửa câu lưu trên máy (${localLines.size})") {
                reviewPackLines()
            }, Ui.lpm(this@PackActivity, 0, 8))
            m.addView(Ui.button(this@PackActivity, "Sửa từ điển (gốc = tiếng Việt)") {
                editDialog("Từ điển · ${p.profile}", "Mỗi dòng một từ: gốc = tiếng Việt", "Ví dụ:\nBonfire = Lửa trại\nTarnished = Kẻ Hoen Ố", p.glossary) { p.glossary = it }
            })
            m.addView(Ui.button(this@PackActivity, "Sửa thẻ nhân vật") {
                editDialog("Thẻ nhân vật · ${p.profile}", "Tên = nam/nữ; giọng: tên Việt; nhịp: chậm/vừa/nhanh", "Ví dụ:\nJason = nam; giọng: Hùng; ít lời; nhịp: chậm\nLucia = nữ; giọng: Mai; bộc trực; nhịp: nhanh\nBạn có thể bỏ \"giọng: ...\" để app tự dùng giọng nam/nữ trong Cài đặt.", p.cast) { p.cast = it }
            }, Ui.lpm(this@PackActivity, 8, 0))
            if (localLines.isNotEmpty()) m.addView(Ui.button(this@PackActivity, "Xóa ${localLines.size} câu lưu trên máy") {
                val expected = scope()
                AlertDialog.Builder(this@PackActivity, R.style.DgDialog)
                    .setMessage("Xóa ${localLines.size} câu lưu trên máy của hồ sơ ${p.profile}? Dữ liệu cộng đồng, bộ nhớ AI và gói có sẵn được giữ.")
                    .setPositiveButton("Xóa") { _, _ ->
                        if (scope() == expected) PackStore.deleteLocalLines(this@PackActivity, expected.first)
                        render()
                    }
                    .setNegativeButton("Hủy", null).show()
            }, Ui.lpm(this@PackActivity, 8, 0))
            put(m, 0, 12)

            // Câu AI đã dịch, lưu trên thiết bị theo hồ sơ và game.
            val learned = LearnedTranslations.count(this@PackActivity, p.profile, name)
            val learnedCard = Ui.card(this@PackActivity)
            learnedCard.addView(Ui.section(this@PackActivity, "🧠", "Câu AI đã nhớ"))
            if (name.isBlank()) learnedCard.addView(Ui.tv(this@PackActivity,
                "Hãy chọn game ở Kho game để bộ nhớ không bị trộn giữa các trò chơi.",
                12.5f, Ui.DANGER), Ui.lpm(this@PackActivity, 2, 6))
            learnedCard.addView(Ui.switchRow(this@PackActivity, "Dùng lại và tự nhớ bản dịch AI",
                "Tắt sẽ ngừng dùng và ngừng lưu câu AI mới; dữ liệu đã nhớ vẫn giữ cho đến khi bạn xóa.",
                p.learnTranslations) { enabled ->
                p.learnTranslations = enabled
                render()
            })
            learnedCard.addView(Ui.tv(this@PackActivity,
                "$learned câu đã lưu riêng cho hồ sơ ${p.profile}. Dữ liệu nằm trên thiết bị, " +
                    "không sao lưu lên đám mây; gỡ ứng dụng có thể mất dữ liệu. " +
                    "Gặp lại đúng câu và người nói sẽ không tốn lượt Gemini.",
                12.5f, Ui.SUB), Ui.lpm(this@PackActivity, 8, 10))
            if (learned > 0) {
                learnedCard.addView(Ui.button(this@PackActivity, "Xem và sửa câu đã nhớ") {
                    reviewLearnedTranslations()
                }, Ui.lpm(this@PackActivity, 2, 5))
                learnedCard.addView(Ui.button(this@PackActivity, "Tìm câu đã nhớ (gốc hoặc tiếng Việt)") {
                    searchLearnedTranslations()
                }, Ui.lpm(this@PackActivity, 2, 5))
                val auto = LearnedTranslations.autoCount(this@PackActivity, p.profile, name)
                if (auto > 0) learnedCard.addView(Ui.button(this@PackActivity, "Xóa $auto câu AI đã tự nhớ") {
                    AlertDialog.Builder(this@PackActivity, R.style.DgDialog)
                        .setTitle("Xóa bộ nhớ dịch của ${p.profile}?")
                        .setMessage("Chỉ xóa câu do AI tự ghi nhớ. Giữ nguyên câu bạn đã sửa tay, dữ liệu game, từ điển và giọng nhân vật.")
                        .setPositiveButton("Xóa bộ nhớ") { _, _ ->
                            LearnedTranslations.clear(this@PackActivity, p.profile, name)
                            render()
                        }
                        .setNegativeButton("Hủy", null).show()
                }, Ui.lpm(this@PackActivity, 4, 0))
            }
            learnedCard.addView(Ui.tv(this@PackActivity,
                "Lưu ý: AI vẫn có thể dịch sai dù qua kiểm tra. Hãy sửa hoặc xóa câu nhớ sai; " +
                    "app không tự lưu lời thoại ngắn, dễ phụ thuộc ngữ cảnh.",
                12f, Ui.SUB), Ui.lpm(this@PackActivity, 9, 0))
            put(learnedCard, 0, 12)

            // Gói có sẵn
            val a = Ui.card(this@PackActivity)
            a.addView(Ui.section(this@PackActivity, "📚", "Gói có sẵn"))
            a.addView(Ui.tv(this@PackActivity, "Hồ sơ: ${p.profile}\nGame: " + (name.ifEmpty { "chưa chọn (chọn trong Kho game)" }), 14f, Ui.TEXT))
            a.addView(Ui.tv(this@PackActivity,
                "Có sẵn: $bt thuật ngữ, $bc nhân vật, $bl câu thông báo chuẩn" + if (name.isNotEmpty() && !VietHoa.hasSpecific(name)) "\nGame này chưa có gói riêng, đang dùng gói theo thể loại và gói chung." else "",
                13f, Ui.SUB), Ui.lpm(this@PackActivity, 6, 10))
            a.addView(Ui.switchRow(this@PackActivity, "Dùng gói có sẵn", "Tắt thì chỉ dùng từ điển và thẻ nhân vật do bạn tự nhập.", p.packOn) { p.packOn = it })
            put(a, 0, 12)

            // Cảm xúc
            val e = Ui.card(this@PackActivity)
            e.addView(Ui.section(this@PackActivity, "🎭", "Cảm xúc và tiết tấu"))
            e.addView(Ui.switchRow(this@PackActivity, "Dịch theo cảm xúc và nhịp nhân vật",
                "AI nhận ra ai đang nói và họ giận, sợ, buồn hay mỉa mai, rồi chọn từ ngữ, xưng hô và nhịp câu (dồn dập hay chậm rãi) cho đúng. Dịch trên máy thì đoán qua dấu câu và chữ in hoa.", p.emoTr) { p.emoTr = it })
            e.addView(Ui.switchRow(this@PackActivity, "Hiện nhãn cảm xúc", "Dòng nhỏ có màu phía trên phụ đề, ví dụ \"giận dữ · nhanh\" (trên điện thoại).", p.emoLabel) { p.emoLabel = it }, Ui.lpm(this@PackActivity, 10, 0))
            e.addView(Ui.tv(this@PackActivity, "Muốn giọng đọc đổi theo cảm xúc, bật \"Đọc theo cảm xúc\" trong Cài đặt › Giọng đọc.", 12f, Ui.SUB), Ui.lpm(this@PackActivity, 8, 0))
            put(e, 0, 12)

            // Tự nhận diện người nói từ phụ đề và gán giọng cho từng nhân vật.
            val v = Ui.card(this@PackActivity)
            val detected = p.detectedSpeakers()
            val castCards = PackStore.cast(p)
            val known = (detected.map { name ->
                Cast.byName(name, castCards)?.names?.firstOrNull() ?: name
            } + castCards.mapNotNull { it.names.firstOrNull() })
                .distinctBy { it.trim().lowercase() }.take(300)
            v.addView(Ui.section(this@PackActivity, "🎙", "Giọng từng nhân vật"))
            v.addView(Ui.switchRow(this@PackActivity, "Tự gán giọng theo nhân vật",
                "Khi nhận diện tên người nói từ phụ đề, app tự giữ một giọng ổn định. Có thể đổi từng giọng bên dưới.",
                p.characterVoices) { enabled -> p.characterVoices = enabled; render() })
            v.addView(Ui.navRow(this@PackActivity, null,
                "Nhân vật đang nói khi game không hiện tên",
                p.activeSpeaker.ifBlank { "Chưa chọn · đọc giọng mặc định" }) {
                pickActiveSpeaker(known)
            })
            v.addView(Ui.tv(this@PackActivity,
                "Nhấn tên nhân vật để gán giọng; bấm Nghe thử trong bảng chọn để kiểm tra giọng hiện tại (sử dụng lượt Gemini).",
                12f, Ui.SUB), Ui.lpm(this@PackActivity, 6, 6))
            v.addView(Ui.tv(this@PackActivity,
                "Đã lưu ${detected.size} tên nhân vật trong hồ sơ này (gồm tên phát hiện và tên bạn tự thêm). " +
                    "Tự nhận diện chỉ đáng tin khi game có nhãn tên; " +
                    "chưa nhận diện được người nói sẽ dùng giọng mặc định. Giọng tự động không suy đoán giới tính theo tên.",
                12.5f, Ui.SUB), Ui.lpm(this@PackActivity, 8, 10))
            for (name in known.take(25)) {
                val voice = Prefs.aiVoiceLabel(p.aiVoiceFor(name, ""))
                val status = if (p.effectiveManualVoice(name) != null) "Đã chọn tay" else "Tự động"
                v.addView(Ui.navRow(this@PackActivity, null, name, "$voice · $status") { pickCharacterVoice(name) })
            }
            if (known.size > 25) v.addView(Ui.button(this@PackActivity,
                "Xem và chọn giọng cho tất cả ${known.size} nhân vật") {
                AlertDialog.Builder(this@PackActivity, R.style.DgDialog)
                    .setTitle("Nhân vật trong ${p.profile}")
                    .setItems(known.toTypedArray()) { _, index -> pickCharacterVoice(known[index]) }
                    .setNegativeButton("Đóng", null).show()
            }, Ui.lpm(this@PackActivity, 8, 0))
            v.addView(Ui.button(this@PackActivity, "＋  Thêm nhân vật và chọn giọng") {
                addCharacterVoice()
            }, Ui.lpm(this@PackActivity, 10, 0))
            if (detected.isNotEmpty()) {
                v.addView(Ui.button(this@PackActivity, "Xóa tên nhân vật nhận nhầm") {
                    deleteDetectedSpeaker(detected)
                }, Ui.lpm(this@PackActivity, 6, 0))
            }
            put(v, 0, 12)

            // Đóng góp cộng đồng: bản nháp và báo lỗi chỉ lưu trên máy, không giả vờ đã gửi lên máy chủ.
            val communityDrafts = CommunityLocalStore.drafts(this@PackActivity, p.profile, name)
            val communityReports = CommunityLocalStore.reports(this@PackActivity, p.profile, name)
            val community = Ui.card(this@PackActivity)
            community.addView(Ui.section(this@PackActivity, "🤝", "Đóng góp cộng đồng"))
            community.addView(Ui.tv(this@PackActivity,
                "Gửi bản dịch và báo câu sai để chuẩn bị đóng góp cho kho chung. Hiện tại dữ liệu được lưu riêng trên thiết bị; chưa gửi lên máy chủ và chưa được tính là VERIFIED.",
                12.5f, Ui.SUB), Ui.lpm(this@PackActivity, 0, 8))
            community.addView(Ui.tv(this@PackActivity,
                "${communityDrafts.size} bản nháp · ${communityReports.size} báo lỗi · Game: " + name.ifBlank { "chưa chọn" },
                13f, Ui.TEXT), Ui.lpm(this@PackActivity, 0, 8))
            community.addView(Ui.button(this@PackActivity, "＋  Soạn bản dịch đóng góp") { addCommunityDraft() })
            community.addView(Ui.button(this@PackActivity, "⚑  Báo câu dịch sai") { addCommunityReport() }, Ui.lpm(this@PackActivity, 8, 0))
            if (communityDrafts.isNotEmpty()) community.addView(Ui.button(this@PackActivity, "Xem bản nháp (${communityDrafts.size})") {
                showCommunityDrafts()
            }, Ui.lpm(this@PackActivity, 8, 0))
            if (communityReports.isNotEmpty()) community.addView(Ui.button(this@PackActivity, "Xem báo lỗi đã lưu (${communityReports.size})") {
                showCommunityReports()
            }, Ui.lpm(this@PackActivity, 8, 0))
            put(community, 0, 12)

            val t = Ui.card(this@PackActivity)
            t.addView(Ui.section(this@PackActivity, "🌐", "Bản Việt hoá của cộng đồng"))
            t.addView(Ui.tv(this@PackActivity,
                "Các nhóm Việt hoá do người hâm mộ làm bản vá (mod) sửa chữ trong file game, cài vào game bạn đã có. Khác với dịch phụ đề của app này và dùng song song được. " +
                    "Dịch game chỉ mở trang gốc của họ, không tải hộ, không chép lại bản vá. Mỗi bản vá có điều khoản của tác giả.", 12.5f, Ui.SUB), Ui.lpm(this@PackActivity, 0, 10))
            for (n in NguonVietHoa.ALL) {
                t.addView(Ui.button(this@PackActivity, n.name + "  ·  " + n.plats.joinToString(" ") { it.label }) {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(n.url))) } catch (_: Exception) {}
                }, Ui.lpm(this@PackActivity, 6, 0))
            }
            t.addView(Ui.tv(this@PackActivity, NguonVietHoa.SAFETY, 11.5f, Ui.SUB), Ui.lpm(this@PackActivity, 10, 0))
            put(t, 0, 0)
        }
    }

    /** Dữ liệu cộng đồng của game đang chọn: trạng thái, cập nhật, nguồn và xóa. */
    private fun communityDataCard(name: String): LinearLayout {
        val card = Ui.card(this)
        card.addView(Ui.section(this, "☁", "Dữ liệu cộng đồng"))
        if (name.isBlank()) {
            card.addView(Ui.tv(this, "Hãy chọn game để tải dữ liệu cộng đồng vào bộ nhớ dịch của game đó.", 13f, Ui.SUB),
                Ui.lpm(this, 0, 8))
            card.addView(Ui.button(this, "Mở Kho game", true) { startActivity(Intent(this, KhoGameActivity::class.java)) })
            return card
        }
        val cloud = PackStore.cloudInfo(this, p.profile, name)
        val count = PackStore.cloudLineCount(this, p.profile, name)
        card.addView(Ui.tv(this, when {
            count > 0 -> "$name: $count câu đã lưu trên máy, dùng được khi mất mạng."
            PackStore.cloudRemovedByUser(this, p.profile, name) -> "$name: bạn đã xóa dữ liệu cộng đồng của game này."
            else -> "$name: chưa có dữ liệu cộng đồng trên máy."
        }, 13.5f, Ui.TEXT), Ui.lpm(this, 0, 8))

        val message = syncMessage?.takeIf { it.first == scope() }?.second
        if (syncing) {
            val row = Ui.hbox(this)
            row.addView(ProgressBar(this), Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22)).apply { rightMargin = Ui.dp(this@PackActivity, 10) })
            row.addView(Ui.tv(this, "Đang tải dữ liệu cộng đồng…", 13f, Ui.SUB), Ui.lp(0, WRAP_CONTENT, 1f))
            card.addView(row, Ui.lpm(this, 0, 8))
        } else {
            if (message != null) card.addView(Ui.tv(this, message, 13f,
                if (message.startsWith("✓")) Ui.OK else Ui.SUB), Ui.lpm(this, 0, 8))
            card.addView(Ui.button(this, "Cập nhật ngay", true) { updateCommunity() })
        }
        card.addView(Ui.switchRow(this, "Tự cập nhật khi đang chơi",
            "Kiểm tra bản mới của game đang chơi mỗi 30 phút. Lỗi mạng không làm mất dữ liệu đã lưu.",
            p.autoPackRefresh) { p.autoPackRefresh = it }, Ui.lpm(this, 10, 0))
        card.addView(Ui.button(this, "Địa chỉ danh mục cộng đồng") { catalogDialog() }, Ui.lpm(this, 8, 0))
        if (cloud != null && !syncing) card.addView(Ui.button(this, "Xóa dữ liệu cộng đồng của game này") {
            val expected = scope()
            AlertDialog.Builder(this, R.style.DgDialog)
                .setMessage("Xóa $count câu cộng đồng của $name? Câu bạn tự sửa và bộ nhớ AI được giữ.")
                .setPositiveButton("Xóa") { _, _ ->
                    if (scope() == expected) PackStore.deleteCloud(this, expected.first, expected.second)
                    syncMessage = null
                    render()
                }
                .setNegativeButton("Hủy", null).show()
        }, Ui.lpm(this, 8, 0))
        return card
    }

    private fun updateCommunity() {
        if (syncing) return
        val expected = scope()
        val platform = p.selectedPlatform
        val app = applicationContext
        syncing = true
        syncMessage = null
        render()
        Thread {
            val outcome = CommunitySync.sync(app, Prefs(app), expected.first, expected.second, platform)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                syncing = false
                syncMessage = expected to when (outcome) {
                    is CommunitySync.Outcome.Ready ->
                        if (outcome.changed) "✓ Đã lưu ${outcome.lines} câu cộng đồng."
                        else "✓ Không có bản mới. Đang dùng ${outcome.lines} câu."
                    CommunitySync.Outcome.NoData -> "Cộng đồng chưa có dữ liệu cho game này."
                    is CommunitySync.Outcome.Failed -> "Chưa tải được: ${outcome.reason}" +
                        (if (outcome.savedLines > 0) " Dữ liệu đã lưu vẫn dùng được." else "") + " Bấm Cập nhật ngay để thử lại."
                }
                render()
            }
        }.start()
    }

    private fun catalogDialog() {
        val field = Ui.field(this, "Để trống để dùng kho mặc định", p.packCatalogUrl)
        field.setSingleLine(true)
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 20)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, "Chỉ đổi khi bạn dùng một kho cộng đồng khác. Link phải là https://…/catalog.json.", 12.5f, Ui.SUB),
            Ui.lpm(this, 0, 8))
        box.addView(field)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Danh mục cộng đồng")
            .setView(box)
            .setPositiveButton("Lưu") { _, _ ->
                val value = field.text.toString().trim()
                val valid = value.isEmpty() || runCatching {
                    val u = java.net.URL(value)
                    u.protocol == "https" && u.host.isNotBlank() && u.userInfo == null && u.ref == null
                }.getOrDefault(false)
                if (valid) {
                    p.packCatalogUrl = value
                    syncMessage = null
                } else Toast.makeText(this, "Link HTTPS không hợp lệ.", Toast.LENGTH_SHORT).show()
                render()
            }
            .setNegativeButton("Hủy", null).show()
    }

    /** Bản nháp đóng góp, chỉ lưu trên máy. */
    private fun addCommunityDraft() {
        val game = PackStore.gameName(p).trim()
        if (game.isBlank()) {
            Toast.makeText(this, "Hãy chọn game trong Kho game trước khi đóng góp.", Toast.LENGTH_LONG).show()
            return
        }
        val source = Ui.field(this, "Câu gốc trong game", "")
        val translation = Ui.field(this, "Bản dịch tiếng Việt", "")
        val contributor = Ui.field(this, "Tên đóng góp (không bắt buộc)", "")
        source.minLines = 2
        translation.minLines = 3
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 18)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, "Bản nháp sẽ gắn với game và hồ sơ hiện tại. Chưa gửi lên máy chủ, chưa công khai và không thay thế bản dịch đã xác minh.", 12.5f, Ui.SUB))
        box.addView(source, Ui.lpm(this, 0, 8))
        box.addView(translation, Ui.lpm(this, 0, 8))
        box.addView(contributor)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Soạn đóng góp · $game")
            .setView(box)
            .setPositiveButton("Lưu bản nháp") { _, _ ->
                runCatching {
                    CommunityLocalStore.addDraft(this, p.profile, game, source.text.toString(),
                        translation.text.toString(), contributor.text.toString())
                }.onSuccess {
                    Toast.makeText(this, "Đã lưu bản nháp trên thiết bị. Chưa gửi lên kho cộng đồng.", Toast.LENGTH_LONG).show()
                    render()
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Không lưu được bản nháp.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun addCommunityReport() {
        val game = PackStore.gameName(p).trim()
        if (game.isBlank()) {
            Toast.makeText(this, "Hãy chọn game trong Kho game trước khi báo lỗi.", Toast.LENGTH_LONG).show()
            return
        }
        val source = Ui.field(this, "Câu gốc hoặc câu cần báo lỗi", "")
        val reason = Ui.field(this, "Lý do (dịch sai, sai ngữ cảnh, sai tên riêng…)", "")
        source.minLines = 2
        reason.minLines = 2
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 18)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, "Báo lỗi được lưu cục bộ để bạn kiểm tra lại trước khi gửi. Không làm thay đổi câu trong kho.", 12.5f, Ui.SUB))
        box.addView(source, Ui.lpm(this, 0, 8))
        box.addView(reason)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Báo bản dịch sai · $game")
            .setView(box)
            .setPositiveButton("Lưu báo lỗi") { _, _ ->
                runCatching {
                    CommunityLocalStore.addReport(this, p.profile, game, source.text.toString(), reason.text.toString())
                }.onSuccess {
                    Toast.makeText(this, "Đã lưu báo lỗi trên thiết bị. Chưa gửi cho người kiểm duyệt.", Toast.LENGTH_LONG).show()
                    render()
                }.onFailure {
                    Toast.makeText(this, it.message ?: "Không lưu được báo lỗi.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun showCommunityDrafts() {
        val game = PackStore.gameName(p)
        val entries = CommunityLocalStore.drafts(this, p.profile, game)
        if (entries.isEmpty()) { render(); return }
        val labels = entries.map { "BẢN NHÁP · ${it.source.take(54)}\n→ ${it.translation.take(72)}" }.toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Bản nháp trên thiết bị · ${entries.size}")
            .setItems(labels) { _, index ->
                val item = entries[index]
                AlertDialog.Builder(this, R.style.DgDialog)
                    .setTitle("Bản nháp đóng góp")
                    .setMessage("Game: ${item.game}\nNgười đóng góp: ${item.contributor.ifBlank { "Không ghi tên" }}\n\n${item.source}\n\n→ ${item.translation}\n\nTrạng thái: CHƯA GỬI · CHƯA XÁC MINH")
                    .setPositiveButton("Xóa bản nháp") { _, _ ->
                        CommunityLocalStore.deleteDraft(this, p.profile, game, item.id)
                        render()
                    }
                    .setNegativeButton("Đóng", null).show()
            }
            .setNegativeButton("Đóng", null).show()
    }

    private fun showCommunityReports() {
        val game = PackStore.gameName(p)
        val entries = CommunityLocalStore.reports(this, p.profile, game)
        if (entries.isEmpty()) { render(); return }
        val labels = entries.map { "CHƯA GỬI · ${it.source.take(55)}\n${it.reason.take(72)}" }.toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Báo lỗi lưu trên thiết bị · ${entries.size}")
            .setItems(labels) { _, index ->
                val item = entries[index]
                AlertDialog.Builder(this, R.style.DgDialog)
                    .setTitle("Chi tiết báo lỗi")
                    .setMessage("Game: ${item.game}\nCâu: ${item.source}\nLý do: ${item.reason}\n\nTrạng thái: CHƯA GỬI")
                    .setPositiveButton("Xóa báo lỗi") { _, _ ->
                        CommunityLocalStore.deleteReport(this, p.profile, game, item.id)
                        render()
                    }
                    .setNegativeButton("Đóng", null).show()
            }
            .setNegativeButton("Đóng", null).show()
    }

    /** Các câu lưu trên máy, tách biệt với dữ liệu cộng đồng và bộ nhớ AI. */
    private fun reviewPackLines(search: String = "") {
        val all = PackStore.localLines(this, p.profile)
        val q = search.trim().lowercase(java.util.Locale.ROOT)
        val entries = all.filter { q.isBlank() ||
            it.first.lowercase(java.util.Locale.ROOT).contains(q) ||
            it.second.lowercase(java.util.Locale.ROOT).contains(q)
        }.take(100)
        if (entries.isEmpty()) {
            Toast.makeText(this, "Không có câu nào khớp.", Toast.LENGTH_SHORT).show()
            return
        }
        val choices = entries.map { it.first.take(68) + "\n→ " + it.second.take(88) }.toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Câu lưu trên máy · ${entries.size}/${all.size}")
            .setItems(choices) { _, index -> editPackLine(entries[index]) }
            .setPositiveButton("Tìm") { _, _ -> searchPackLines() }
            .setNegativeButton("Đóng", null).show()
    }

    private fun searchPackLines() {
        val field = Ui.field(this, "Tìm trong câu gốc hoặc tiếng Việt", "")
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Tìm câu lưu trên máy")
            .setView(field)
            .setPositiveButton("Tìm") { _, _ -> reviewPackLines(field.text.toString()) }
            .setNegativeButton("Hủy", null).show()
    }

    private fun editPackLine(entry: Pair<String, String>) {
        val source = Ui.field(this, "Câu gốc", entry.first).apply {
            minLines = 2
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val translation = Ui.field(this, "Bản tiếng Việt", entry.second).apply {
            minLines = 3
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 18)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, "Chỉ sửa câu lưu trên máy. Dữ liệu cộng đồng không bị thay đổi.", 12.5f, Ui.SUB),
            Ui.lpm(this, 0, 8))
        box.addView(source)
        box.addView(translation, Ui.lpm(this, 0, 8))
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Sửa câu Việt hóa")
            .setView(box)
            .setPositiveButton("Lưu") { _, _ ->
                val ok = runCatching {
                    PackStore.editLocalLine(this, p.profile, entry.first, source.text.toString(), translation.text.toString())
                }.getOrDefault(false)
                if (!ok) Toast.makeText(this, "Không thể lưu. Hãy kiểm tra câu gốc và bản dịch.", Toast.LENGTH_LONG).show()
                render()
            }
            .setNeutralButton("Xóa câu") { _, _ ->
                AlertDialog.Builder(this, R.style.DgDialog)
                    .setMessage("Xóa câu này khỏi dữ liệu lưu trên máy? Bản cùng câu trong dữ liệu cộng đồng (nếu có) vẫn được giữ.")
                    .setPositiveButton("Xóa") { _, _ ->
                        if (!PackStore.deleteLocalLine(this, p.profile, entry.first))
                            Toast.makeText(this, "Không tìm thấy câu để xóa.", Toast.LENGTH_SHORT).show()
                        render()
                    }
                    .setNegativeButton("Hủy", null).show()
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun searchLearnedTranslations() {
        val field = Ui.field(this, "Nhập từ/câu cần tìm trong bản gốc hoặc tiếng Việt", "")
        val box = Ui.vbox(this).apply {
            val pad = Ui.dp(this@PackActivity, 20)
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
        }
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Tìm trong bộ nhớ dịch")
            .setView(box)
            .setPositiveButton("Tìm") { _, _ ->
                reviewLearnedTranslations(field.text.toString().trim())
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun reviewLearnedTranslations(search: String = "") {
        val entries = LearnedTranslations.recent(
            this, p.profile, PackStore.gameName(p), 80, search)
        if (entries.isEmpty()) {
            Toast.makeText(this, "Không có câu dịch nào khớp từ khóa.", Toast.LENGTH_SHORT).show()
            return
        }
        val choices = entries.map { it.original.take(65) + "\n→ " + it.vi.take(85) }.toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle(if (search.isBlank()) "Câu đã nhớ · ${p.profile}" else "Kết quả: $search")
            .setItems(choices) { _, index -> editLearnedTranslation(entries[index]) }
            .setNegativeButton("Đóng", null).show()
    }

    private fun editLearnedTranslation(entry: LearnedTranslations.Entry) {
        val field = Ui.field(this, "Bản tiếng Việt chính xác", entry.vi)
        field.minLines = 3
        field.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 18)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, "Câu gốc: " + entry.original, 13f, Ui.SUB), Ui.lpm(this, 0, 8))
        box.addView(field)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Sửa bản dịch đã nhớ")
            .setView(box)
            .setPositiveButton("Lưu bản sửa") { _, _ ->
                if (!LearnedTranslations.edit(this, p.profile, entry.key, field.text.toString()))
                    Toast.makeText(this, "Bản dịch không hợp lệ.", Toast.LENGTH_SHORT).show()
                render()
            }
            .setNeutralButton("Xóa câu này") { _, _ ->
                LearnedTranslations.delete(this, p.profile, entry.key)
                render()
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun deleteDetectedSpeaker(detected: List<String>) {
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Chọn tên nhận diện sai")
            .setItems(detected.toTypedArray()) { _, index ->
                val name = detected[index]
                AlertDialog.Builder(this, R.style.DgDialog)
                    .setTitle("Xóa '$name'?")
                    .setMessage("Xóa tên này khỏi danh sách đã nhận diện và bỏ lựa chọn giọng riêng cho tên đó. Nhân vật có sẵn trong gói Việt hóa vẫn được giữ.")
                    .setPositiveButton("Xóa") { _, _ ->
                        p.forgetDetectedSpeaker(name)
                        render()
                    }
                    .setNegativeButton("Hủy", null).show()
            }
            .setNegativeButton("Đóng", null).show()
    }

    private fun pickActiveSpeaker(names: List<String>) {
        val options = (listOf("Không chọn nhân vật") + names).toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Người đang nói (không có nhãn)")
            .setItems(options) { _, index ->
                p.activeSpeaker = if (index == 0) "" else names[index - 1]
                render()
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun pickCharacterVoice(name: String) {
        val automatic = Prefs.aiVoiceLabel(p.automaticAiVoiceFor(name, ""))
        val labels = (listOf("Tự động · $automatic") + Prefs.AI_VOICES.map { it.second }).toTypedArray()
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Giọng nhân vật: $name")
            .setItems(labels) { _, index ->
                p.setManualVoice(name, if (index == 0) null else Prefs.AI_VOICES[index - 1].first)
                render()
            }
            .setNeutralButton("▶ Nghe thử") { _, _ -> previewCharacterVoice(name) }
            .setNegativeButton("Hủy", null).show()
    }

    /** Phát mẫu bằng chính giọng đã gán, không tự gọi Gemini khi người dùng chưa bấm nghe. */
    private fun previewCharacterVoice(name: String) {
        if (!p.characterVoices) {
            Toast.makeText(this, "Hãy bật Tự gán giọng theo nhân vật trước.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!p.aiVoiceOn) {
            Toast.makeText(this, "Hãy chọn Gemini AI ở Cài đặt giọng đọc và thêm khóa Gemini.", Toast.LENGTH_LONG).show()
            return
        }
        if (voicePreview == null) {
            voicePreview = Speaker(this, p).apply {
                onAiError = { message -> ErrorLog.add(ErrorLog.AREA_VOICE, message); Toast.makeText(this@PackActivity, "Không nghe thử được giọng này. Chi tiết trong Cài đặt › Nhật ký lỗi.", Toast.LENGTH_SHORT).show() }
            }
        }
        voicePreview?.speak("Xin chào, đây là giọng đọc tiếng Việt của nhân vật $name.", speakerName = name, interrupt = true)
    }

    private fun addCharacterVoice() {
        val edit = Ui.field(this, "Tên nhân vật như trong phụ đề", "")
        val box = Ui.vbox(this).apply {
            val n = Ui.dp(this@PackActivity, 20)
            setPadding(n, n / 2, n, 0)
            addView(edit)
        }
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Thêm người nói thủ công")
            .setView(box)
            .setPositiveButton("Tiếp tục") { _, _ ->
                val name = edit.text.toString().trim()
                if (name.length !in 2..40 || name.count { it.isLetter() } < 2) {
                    Toast.makeText(this, "Tên nhân vật không hợp lệ.", Toast.LENGTH_SHORT).show()
                } else {
                    p.rememberSpeaker(name, fromUser = true)
                    pickCharacterVoice(name)
                }
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun editDialog(title: String, hint: String, example: String, value: String, save: (String) -> Unit) {
        val et = Ui.field(this, hint, value)
        et.minLines = 7
        et.gravity = android.view.Gravity.TOP
        et.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val box = Ui.vbox(this)
        val pad = Ui.dp(this, 20)
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(Ui.tv(this, example, 12.5f, Ui.SUB))
        box.addView(et)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle(title).setView(box)
            .setPositiveButton("Lưu") { _, _ -> save(et.text.toString().trim()); render() }
            .setNegativeButton("Hủy", null).show()
    }
}
