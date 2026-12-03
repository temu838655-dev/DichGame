package com.dichgame.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Kho game: chọn game đang chơi. Mỗi game có hồ sơ và bộ nhớ dịch riêng; chọn game thì dữ liệu dịch
 * của cộng đồng được tải vào bộ nhớ dịch của đúng game đó. Giữ lâu một game để xem chi tiết.
 */
class KhoGameActivity : Activity() {
    private lateinit var p: Prefs
    private var tab = TAB_PLAYED
    private var query = ""
    private var editing = false

    private lateinit var editButton: TextView
    private lateinit var tabsHost: FrameLayout
    private lateinit var listHost: LinearLayout

    /** Game cộng đồng đang có dữ liệu (theo lần hỏi máy chủ gần nhất). */
    private var index: List<String>? = null
    private var indexLoading = false
    private var indexError: String? = null
    private var saved: List<String> = emptyList()
    private var community: List<String> = emptyList()
    private var communityKeys: Set<String> = emptySet()
    private var savedKeys: Set<String> = emptySet()
    private var resumedOnce = false
    private var chosen: Dialog? = null

    private val consolePlatforms = listOf(Plat.PS5, Plat.PS4, Plat.XBOX)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        p = Prefs(this)
        tab = b?.getInt(STATE_TAB) ?: if (p.played.isEmpty()) TAB_ALL else TAB_PLAYED
        query = b?.getString(STATE_QUERY).orEmpty()
        if (BuildConfig.DEBUG && b == null) tab = intent.getIntExtra("tab", tab).coerceIn(TAB_PLAYED, TAB_VIET)
        index = CommunitySync.cachedIndex(this, p)
        readSaved()
        buildScreen()
        refreshIndex()
        if (BuildConfig.DEBUG && b == null) {
            intent.getStringExtra("detail")?.let { find(it)?.let(::detail) }
            intent.getStringExtra("pick")?.let { find(it)?.let { name -> pick(name) } }
        }
    }

    private fun find(part: String): String? =
        Catalog.GAMES.firstOrNull { it.first.contains(part, ignoreCase = true) }?.first

    override fun onDestroy() {
        chosen?.dismiss()
        chosen = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_TAB, tab)
        outState.putString(STATE_QUERY, query)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        // quay lại từ Hồ sơ game hoặc Bộ nhớ dịch: game đang chọn và dữ liệu có thể đã đổi
        if (resumedOnce) {
            p = Prefs(this)
            reloadData()
        }
        resumedOnce = true
    }

    private fun dp(n: Number) = Ui.dp(this, n)

    private fun key(name: String) = name.trim().lowercase(Locale.ROOT)

    private fun rounded(color: Int, radius: Number, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1).coerceAtLeast(1), stroke)
    }

    private fun clickable(v: View, radius: Number, onClick: () -> Unit) {
        v.isClickable = true
        v.isFocusable = true
        Ui.ripple(v, radius)
        v.setOnClickListener { onClick() }
    }

    // ---------------- khung màn hình ----------------

    private fun buildScreen() {
        window.statusBarColor = BACKDROP
        window.navigationBarColor = SHEET
        val root = FrameLayout(this)
        root.setBackgroundColor(BACKDROP)
        val sheet = Ui.vbox(this)
        sheet.background = GradientDrawable().apply {
            setColor(SHEET)
            val r = dp(30).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }

        val header = Ui.hbox(this)
        header.setPadding(dp(18), dp(14), dp(14), dp(10))
        header.addView(Ui.tv(this, "Kho game", 30f, Ui.TEXT, true).apply { maxLines = 1 },
            Ui.lp(0, WRAP_CONTENT, 1f))
        editButton = Ui.tv(this, "Sửa", 18f, GOLD_SOFT, true).apply { gravity = Gravity.CENTER; minWidth = dp(56) }
        clickable(editButton, 22) { toggleEdit() }
        header.addView(editButton, Ui.lp(WRAP_CONTENT, dp(48)))
        val close = FrameLayout(this)
        close.background = rounded(ROUND_FILL, 24)
        close.contentDescription = "Đóng Kho game"
        close.addView(ToolIcon(this, ToolIcon.Kind.CLOSE, Ui.TEXT), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        clickable(close, 24) { finish() }
        header.addView(close, Ui.lp(dp(48), dp(48)).apply { leftMargin = dp(8) })
        sheet.addView(header)

        val content = Ui.vbox(this)
        content.setPadding(dp(16), 0, dp(16), dp(20))
        content.addView(searchBox(), Ui.lp(MATCH_PARENT, dp(52)))
        tabsHost = FrameLayout(this)
        tabsHost.clipChildren = false
        tabsHost.clipToPadding = false
        content.clipChildren = false
        content.addView(tabsHost, Ui.lpm(this, 10, 0))

        val actions = Ui.hbox(this)
        actions.addView(pillButton(null, "＋  Game khác") { custom() }, Ui.lp(0, dp(52), 1f))
        actions.addView(pillButton(ToolIcon.Kind.GEAR, "Hồ sơ game") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, SettingsActivity::class.java)
                .putExtra("page", "profile").putExtra("fromKho", true), REQUEST_PROFILE)
        }, Ui.lp(0, dp(52), 1f).apply { leftMargin = dp(12) })
        content.addView(actions, Ui.lpm(this, 14, 0))

        listHost = Ui.vbox(this)
        content.addView(listHost, Ui.lpm(this, 16, 0))

        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(content)
        sheet.addView(scroll, Ui.lp(MATCH_PARENT, 0, 1f))

        val footer = Ui.tv(this, "Yêu cầu thêm game vào kho", 16f, GOLD_SOFT, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(56)
        }
        clickable(footer, 18) { requestGame(query) }
        sheet.addView(footer, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        root.addView(sheet, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { topMargin = dp(8) })
        setContentView(root)
        fitSystemBars()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(BACKDROP))
        drawTabs()
        fill()
    }

    private fun searchBox(): View {
        val box = Ui.hbox(this)
        box.background = rounded(FIELD, 16)
        box.setPadding(dp(14), 0, dp(8), 0)
        box.addView(ToolIcon(this, ToolIcon.Kind.SEARCH, MUTED), Ui.lp(dp(22), dp(22)))
        val input = EditText(this).apply {
            hint = "Tìm game"
            setText(query)
            setTextColor(Ui.TEXT)
            setHintTextColor(MUTED)
            textSize = 17f
            background = null
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setPadding(dp(10), 0, 0, 0)
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val next = s?.toString().orEmpty().trim()
                if (next != query) { query = next; fill() }
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        box.addView(input, Ui.lp(0, MATCH_PARENT, 1f))
        return box
    }

    private fun pillButton(icon: ToolIcon.Kind?, label: String, onClick: () -> Unit): View {
        val row = Ui.hbox(this)
        row.gravity = Gravity.CENTER
        row.background = rounded(PILL_FILL, 26, PILL_LINE)
        if (icon != null) row.addView(ToolIcon(this, icon, Ui.TEXT), Ui.lp(dp(20), dp(20)).apply { rightMargin = dp(8) })
        row.addView(Ui.tv(this, label, 15.5f, Ui.TEXT, true).apply { maxLines = 1 })
        row.contentDescription = label.removePrefix("＋  ")
        clickable(row, 26, onClick)
        return row
    }

    /** Ba tab; tab Việt hóa có số đỏ là số game thật sự đang có dữ liệu cộng đồng. */
    private fun drawTabs() {
        tabsHost.removeAllViews()
        val track = Ui.hbox(this)
        track.background = rounded(TRACK, 26)
        track.setPadding(dp(3), dp(3), dp(3), dp(3))
        listOf("Đã chơi", "Tất cả", "Việt hóa").forEachIndexed { i, label ->
            val on = i == tab
            val item = Ui.tv(this, label, 15f, Ui.TEXT, on).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                if (on) background = rounded(SEGMENT_ON, 23)
                isSelected = on
            }
            clickable(item, 23) {
                if (tab != i) {
                    tab = i
                    if (i != TAB_PLAYED) editing = false
                    drawTabs()
                    fill()
                    if (i == TAB_VIET && indexError != null) refreshIndex()
                }
            }
            track.addView(item, Ui.lp(0, dp(46), 1f))
        }
        tabsHost.addView(track, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        if (community.isNotEmpty()) {
            val badge = Ui.tv(this, community.size.toString(), 12f, Ui.TEXT, true).apply {
                gravity = Gravity.CENTER
                minWidth = dp(28)
                setPadding(dp(7), dp(1), dp(7), dp(1))
                background = rounded(BADGE_RED, 12)
                contentDescription = "${community.size} game có dữ liệu Việt hóa"
            }
            tabsHost.addView(badge, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END)
                .apply { rightMargin = dp(8) })
        }
    }

    // ---------------- dữ liệu cộng đồng ----------------

    private fun readSaved() {
        saved = CommunitySync.savedGames(this, p)
        savedKeys = saved.map(::key).toSet()
        community = CommunityData.distinctTitles(index.orEmpty() + saved)
        communityKeys = community.map(::key).toSet()
    }

    private fun reloadData() {
        readSaved()
        drawTabs()
        fill()
    }

    private fun refreshIndex() {
        if (indexLoading) return
        indexLoading = true
        indexError = null
        if (tab == TAB_VIET && community.isEmpty()) fill()
        val app = applicationContext
        Thread {
            var result: List<String>? = null
            var error: String? = null
            try {
                result = CommunitySync.refreshIndex(app, Prefs(app))
            } catch (e: Exception) {
                error = CommunitySync.describe(e)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                indexLoading = false
                indexError = error
                val before = communityKeys
                if (result != null) index = result
                readSaved()
                drawTabs()
                // chỉ vẽ lại lưới khi có gì thật sự đổi, để ảnh bìa không nháy
                if (tab == TAB_VIET || before != communityKeys) fill()
            }
        }.start()
    }

    // ---------------- lưới game ----------------

    private fun toggleEdit() {
        if (!editing && p.played.isEmpty()) {
            Toast.makeText(this, "Chưa có game nào trong mục Đã chơi.", Toast.LENGTH_SHORT).show()
            return
        }
        editing = !editing
        if (editing) tab = TAB_PLAYED
        drawTabs()
        fill()
    }

    private fun fill() {
        editButton.text = if (editing) "Xong" else "Sửa"
        listHost.removeAllViews()
        if (tab == TAB_VIET && community.isEmpty()) {
            communityState()
            return
        }
        if (tab == TAB_VIET && indexError != null && !indexLoading) {
            val note = Ui.tv(this, "Đang hiện danh sách đã lưu. Chạm để thử cập nhật lại.", 13f, MUTED).apply {
                gravity = Gravity.CENTER
                minHeight = dp(44)
            }
            clickable(note, 14) { refreshIndex() }
            listHost.addView(note)
        }
        val base = when (tab) {
            TAB_PLAYED -> p.played
            TAB_VIET -> community
            else -> CommunityData.distinctTitles(Catalog.GAMES.map { it.first } + community)
        }
        val q = query.lowercase(Locale.ROOT)
        val list = if (q.isEmpty()) base else base.filter { it.lowercase(Locale.ROOT).contains(q) }
        if (list.isEmpty()) {
            if (query.isNotEmpty()) {
                emptyState("Không thấy “$query” trong mục này.", "Chơi game tên “$query”") { pick(query) }
            } else {
                editing = false
                editButton.text = "Sửa"
                emptyState("Chưa có game nào bạn đã chơi.", "Xem tất cả game") { tab = TAB_ALL; drawTabs(); fill() }
            }
            return
        }
        val current = PackStore.gameName(p)
        for (row in list.chunked(COLUMNS)) {
            val line = Ui.hbox(this)
            line.gravity = Gravity.TOP
            for (column in 0 until COLUMNS) {
                val name = row.getOrNull(column)
                val tile = if (name == null) View(this) else cell(name, GamePackMatch.selected(current, name))
                line.addView(tile, Ui.lp(0, WRAP_CONTENT, 1f).apply { if (column > 0) leftMargin = dp(12) })
            }
            listHost.addView(line, Ui.lpm(this, 0, 16))
        }
        listHost.addView(Ui.tv(this,
            if (editing) "Chạm vào game để bỏ khỏi Đã chơi. Bộ nhớ dịch của game vẫn được giữ."
            else "Giữ lâu một game để xem cách chơi và dữ liệu dịch.", 12.5f, MUTED).apply { gravity = Gravity.CENTER })
    }

    private fun communityState() {
        val error = indexError
        when {
            indexLoading -> listHost.addView(skeleton())
            error != null -> emptyState("Chưa tải được danh sách.\n$error", "Thử lại") { refreshIndex() }
            else -> emptyState(
                "Cộng đồng chưa có dữ liệu Việt hóa cho game nào.\nApp vẫn dịch được bằng AI hoặc dịch máy.",
                "Yêu cầu thêm game vào kho") { requestGame(query) }
        }
    }

    /** Khung chờ cùng dáng lưới ảnh bìa, mờ tỏ nhẹ cho tới khi có danh sách. */
    private fun skeleton(): View {
        val box = Ui.vbox(this)
        box.contentDescription = "Đang tải danh sách dữ liệu cộng đồng"
        repeat(SKELETON_ROWS) {
            val line = Ui.hbox(this)
            for (column in 0 until COLUMNS) {
                val cell = Ui.vbox(this)
                val cover = object : View(this) {
                    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                        val width = View.MeasureSpec.getSize(widthMeasureSpec)
                        setMeasuredDimension(width, (width * CoverView.RATIO).toInt())
                    }
                }
                cover.background = rounded(FIELD, 14)
                cell.addView(cover)
                val label = View(this)
                label.background = rounded(FIELD, 6)
                cell.addView(label, Ui.lp(MATCH_PARENT, dp(12)).apply {
                    topMargin = dp(10); leftMargin = dp(14); rightMargin = dp(14)
                })
                line.addView(cell, Ui.lp(0, WRAP_CONTENT, 1f).apply { if (column > 0) leftMargin = dp(12) })
            }
            box.addView(line, Ui.lpm(this, 0, 16))
        }
        val pulse = ObjectAnimator.ofFloat(box, View.ALPHA, 1f, 0.45f).apply {
            duration = 750
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }
        box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { pulse.start() }
            override fun onViewDetachedFromWindow(v: View) { pulse.cancel() }
        })
        return box
    }

    private fun emptyState(message: String, action: String, onAction: () -> Unit) {
        val box = Ui.vbox(this)
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(12), dp(28), dp(12), dp(28))
        box.addView(ToolIcon(this, ToolIcon.Kind.GAMEPAD, MUTED), Ui.lp(dp(52), dp(52)))
        box.addView(Ui.tv(this, message, 14.5f, MUTED).apply { gravity = Gravity.CENTER }, Ui.lpm(this, 12, 16))
        box.addView(pillButton(null, action, onAction), Ui.lp(MATCH_PARENT, dp(52)))
        listHost.addView(box)
    }

    private fun cell(name: String, selected: Boolean): View {
        val column = Ui.vbox(this)
        val frame = FrameLayout(this)
        val cover = CoverView(this, name)
        cover.chosen = selected && !editing
        cover.badge = when {
            key(name) in savedKeys -> "✓ Việt hóa"
            key(name) in communityKeys -> "Việt hóa"
            else -> null
        }
        frame.addView(cover, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        Covers.get(this, name) { bitmap -> cover.bmp = bitmap }
        if (editing) {
            val remove = FrameLayout(this)
            remove.background = rounded(BADGE_RED, 16)
            remove.addView(ToolIcon(this, ToolIcon.Kind.CLOSE, Ui.TEXT), FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
            frame.addView(remove, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END)
                .apply { topMargin = dp(6); rightMargin = dp(6) })
        }
        column.addView(frame)
        column.addView(Ui.tv(this, name, 14f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        })
        column.contentDescription = name +
            (if (selected) ", đang chọn" else "") +
            (if (key(name) in communityKeys) ", có dữ liệu Việt hóa" else "") +
            (if (editing) ", chạm để bỏ khỏi Đã chơi" else "")
        clickable(column, 14) {
            if (editing) {
                p.removePlayed(name)
                reloadData()
            } else pick(name)
        }
        if (!editing) column.setOnLongClickListener { detail(name); true }
        return column
    }

    // ---------------- chọn game ----------------

    /** Đặt game này làm game đang chơi: hồ sơ riêng của game, tên game và thể loại. */
    private fun select(name: String, platform: Plat? = null) {
        val genre = Catalog.genreOf(name)
        val isNew = !p.profiles.contains(name)
        if (isNew) p.addProfile(name) else p.profile = name
        p.game = if (genre.isEmpty()) name else "$name, $genre"
        p.selectedGameTitle = name
        if (platform != null) p.selectedPlatform = platform.name
        else if (isNew) p.selectedPlatform = consolePlatforms.firstOrNull { it in Catalog.platformsOf(name) }?.name ?: "PS5"
        p.addPlayed(name)
    }

    /** Tên gõ tay trùng game đã biết (khác chữ hoa thường) thì dùng đúng tên đó, để không tách thành hai hồ sơ. */
    private fun knownName(typed: String): String {
        val name = typed.trim()
        return (p.played + Catalog.GAMES.map { it.first } + community)
            .firstOrNull { it.equals(name, ignoreCase = true) } ?: name
    }

    private fun pick(typed: String, platform: Plat? = null, reload: Boolean = false) {
        val name = knownName(typed)
        if (name.isEmpty()) return
        select(name, platform)
        setResult(RESULT_OK)
        reloadData()
        chosenDialog(name, reload)
    }

    private fun startTranslating() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("go", true))
        finish()
    }

    /** Hộp "Đã chọn game": hiện thật trạng thái tải dữ liệu cộng đồng vào bộ nhớ dịch của game. */
    private fun chosenDialog(name: String, reload: Boolean) {
        chosen?.dismiss()
        val dialog = Dialog(this)
        chosen = dialog
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = Ui.vbox(this)
        box.background = rounded(DIALOG, 30, DIALOG_LINE)
        box.setPadding(dp(24), dp(24), dp(24), dp(18))
        box.addView(Ui.tv(this, "Đã chọn $name", 21f, Ui.TEXT, true))
        box.addView(Ui.tv(this, "Hồ sơ của game này đã sẵn sàng.", 16f, DIALOG_TEXT), Ui.lpm(this, 12, 0))
        val note = Ui.tv(this, "", 15f, DIALOG_NOTE)
        box.addView(note, Ui.lpm(this, 16, 0))

        val statusRow = Ui.hbox(this)
        val spinner = ProgressBar(this)
        statusRow.addView(spinner, Ui.lp(dp(20), dp(20)).apply { rightMargin = dp(10) })
        val status = Ui.tv(this, "", 14f, Ui.TEXT, true)
        statusRow.addView(status, Ui.lp(0, WRAP_CONTENT, 1f))
        box.addView(statusRow, Ui.lpm(this, 14, 0))

        val extra = Ui.tv(this, "", 15f, GOLD_SOFT, true).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = dp(44) }
        box.addView(extra, Ui.lpm(this, 2, 0))

        fun show(noteText: String, statusText: String?, busy: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
            note.text = noteText
            statusRow.visibility = if (statusText == null) View.GONE else View.VISIBLE
            status.text = statusText.orEmpty()
            spinner.visibility = if (busy) View.VISIBLE else View.GONE
            extra.visibility = if (action == null) View.GONE else View.VISIBLE
            extra.text = action.orEmpty()
            if (action != null) clickable(extra, 14, onAction)
        }

        val profile = p.profile
        val game = PackStore.gameName(p)
        val platform = p.selectedPlatform

        fun download() {
            show("Đang tìm dữ liệu cộng đồng cho game này. Bạn có thể bắt đầu dịch ngay, việc tải vẫn chạy tiếp.",
                "Đang tải dữ liệu cộng đồng…", busy = true)
            val app = applicationContext
            Thread {
                val outcome = CommunitySync.sync(app, Prefs(app), profile, game, platform)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    reloadData()
                    if (!dialog.isShowing) return@runOnUiThread
                    when (outcome) {
                        is CommunitySync.Outcome.Ready -> show(MATCH_NOTE,
                            if (outcome.changed) "✓ Đã lưu ${outcome.lines} câu vào bộ nhớ dịch của game này."
                            else "✓ Bộ nhớ dịch của game đang có ${outcome.lines} câu cộng đồng.")
                        CommunitySync.Outcome.NoData -> show(
                            "Cộng đồng chưa có dữ liệu Việt hóa cho game này. App sẽ dịch bằng bộ dịch bạn chọn (AI hoặc dịch máy).",
                            null, action = "Yêu cầu thêm dữ liệu cho game này") { requestGame(name) }
                        is CommunitySync.Outcome.Failed -> show(
                            if (outcome.savedLines > 0) MATCH_NOTE
                            else "Chưa có dữ liệu cộng đồng trên máy. Bạn vẫn chơi được, app dịch bằng bộ dịch đã chọn.",
                            "Chưa tải được: ${outcome.reason}" +
                                (if (outcome.savedLines > 0) "\nĐang dùng ${outcome.savedLines} câu đã lưu." else ""),
                            action = "Thử lại") { download() }
                    }
                }
            }.start()
        }

        val buttons = Ui.hbox(this)
        fun dialogButton(label: String, onClick: () -> Unit): TextView =
            Ui.tv(this, label, 16.5f, GOLD_SOFT, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                background = rounded(DIALOG_BUTTON, 26)
                clickable(this, 26, onClick)
            }
        buttons.addView(dialogButton("Để sau") { dialog.dismiss() }, Ui.lp(0, dp(52), 1f))
        buttons.addView(dialogButton("Bắt đầu dịch") { dialog.dismiss(); startTranslating() },
            Ui.lp(0, dp(52), 1.2f).apply { leftMargin = dp(10) })
        box.addView(buttons, Ui.lpm(this, 14, 0))

        val scroll = ScrollView(this)
        scroll.addView(box)
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.86f).toInt().coerceAtMost(dp(420)), WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dialog.show()

        if (!reload && PackStore.cloudRemovedByUser(this, profile, game)) {
            show("Bạn đã xóa dữ liệu cộng đồng của game này.", null, action = "Tải lại dữ liệu") { download() }
        } else download()
    }

    private fun custom() {
        val input = Ui.field(this, "Tên game bạn đang chơi", query)
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Game khác")
            .setView(padded(input))
            .setPositiveButton("Chọn") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) Toast.makeText(this, "Hãy nhập tên game.", Toast.LENGTH_SHORT).show() else pick(name)
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun requestGame(prefill: String) {
        val input = Ui.field(this, "Tên game bạn muốn có", prefill)
        val box = padded(input)
        box.addView(Ui.tv(this, "Yêu cầu được gửi bằng một mục trên trang GitHub của app, cần có tài khoản GitHub.", 13f, Ui.SUB),
            Ui.lpm(this, 10, 0))
        AlertDialog.Builder(this, R.style.DgDialog)
            .setTitle("Yêu cầu thêm game")
            .setView(box)
            .setPositiveButton("Mở GitHub") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) Toast.makeText(this, "Hãy nhập tên game.", Toast.LENGTH_SHORT).show()
                else web("https://github.com/" + com.dichgame.update.Update.REPO + "/issues/new?title=" +
                    Uri.encode("[Yêu cầu game] $name") + "&body=" +
                    Uri.encode("Tên game: $name\nMáy chơi: ${p.selectedPlatform}\n\nĐề nghị thêm dữ liệu Việt hóa vào kho cộng đồng."))
            }
            .setNegativeButton("Hủy", null).show()
    }

    private fun padded(child: View): LinearLayout = Ui.vbox(this).apply {
        setPadding(dp(20), dp(10), dp(20), 0)
        addView(child)
    }

    // ---------------- chi tiết game ----------------

    private fun detail(name: String) {
        val genre = Catalog.genreOf(name)
        val platforms = Catalog.platformsOf(name).intersect(consolePlatforms.toSet())
        Ui.sheet(this) { sheet ->
            val head = Ui.hbox(this@KhoGameActivity)
            head.gravity = Gravity.TOP
            val big = CoverView(this@KhoGameActivity, name)
            Covers.get(this@KhoGameActivity, name) { bitmap -> big.bmp = bitmap }
            head.addView(big, Ui.lp(dp(108), WRAP_CONTENT))
            val info = Ui.vbox(this@KhoGameActivity)
            info.addView(Ui.tv(this@KhoGameActivity, name, 21f, Ui.TEXT, true))
            if (genre.isNotEmpty()) info.addView(Ui.tv(this@KhoGameActivity,
                genre.replaceFirstChar { it.uppercase() }, 13.5f, Ui.SUB), Ui.lpm(this@KhoGameActivity, 2, 0))
            if (platforms.isNotEmpty()) {
                val row = Ui.hbox(this@KhoGameActivity)
                for (platform in platforms) row.addView(Ui.badge(this@KhoGameActivity, platform.label),
                    Ui.lp(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(6) })
                info.addView(row, Ui.lpm(this@KhoGameActivity, 10, 0))
            }
            head.addView(info, Ui.lp(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(14) })
            addView(head)

            val fallback = platforms.firstOrNull() ?: Plat.PS5
            var chosenPlatform = if (PackStore.gameName(p).equals(name, ignoreCase = true))
                consolePlatforms.firstOrNull { it.name == p.selectedPlatform && (platforms.isEmpty() || it in platforms) } ?: fallback
            else fallback

            addView(dataCard(name, sheet) { chosenPlatform }, Ui.lpm(this@KhoGameActivity, 12, 0))
            addView(termsCard(name, genre), Ui.lpm(this@KhoGameActivity, 10, 0))

            val guide = Ui.tv(this@KhoGameActivity, "", 13f, Ui.TEXT)
            val apps = Ui.vbox(this@KhoGameActivity)
            val sources = Ui.vbox(this@KhoGameActivity)
            val chips = Ui.hbox(this@KhoGameActivity)
            fun showPlatform(selected: Plat) {
                chosenPlatform = selected
                chips.removeAllViews()
                for (platform in consolePlatforms) {
                    val on = platform == selected
                    val chip = Ui.tv(this@KhoGameActivity, platform.label, 13.5f, if (on) ON_GOLD else Ui.TEXT, on).apply {
                        gravity = Gravity.CENTER
                        minWidth = dp(72)
                        background = if (on) Ui.goldBg(this@KhoGameActivity, 22) else Ui.bg(this@KhoGameActivity, Ui.CARD2, 22, Ui.LINE, 1)
                    }
                    clickable(chip, 22) { showPlatform(platform) }
                    chips.addView(chip, Ui.lp(WRAP_CONTENT, dp(44)).apply { rightMargin = dp(8) })
                }
                guide.text = RemotePlay.guide(selected)
                apps.removeAllViews()
                for (app in RemotePlay.forPlatform(selected)) apps.addView(
                    Ui.button(this@KhoGameActivity, "${app.name}  ·  ${app.desc}") { openApp(app) }, Ui.lpm(this@KhoGameActivity, 6, 0))
                showSources(sources, selected, name)
            }
            addView(Ui.tv(this@KhoGameActivity, "Cách chơi và dịch", 16f, Ui.TEXT, true), Ui.lpm(this@KhoGameActivity, 14, 6))
            addView(HorizontalScrollView(this@KhoGameActivity).apply {
                isHorizontalScrollBarEnabled = false
                addView(chips)
            })
            addView(guide, Ui.lpm(this@KhoGameActivity, 8, 0))
            addView(apps)
            addView(Ui.tv(this@KhoGameActivity,
                "Thông tin máy chơi game chỉ để tham khảo, có thể đã thay đổi. Game PS4 chạy được trên PS5 và game Xbox One chạy được trên Xbox Series nhờ tương thích ngược.",
                11.5f, Ui.SUB), Ui.lpm(this@KhoGameActivity, 10, 0))
            addView(Ui.tv(this@KhoGameActivity, "Bản Việt hóa (mod) của cộng đồng", 16f, Ui.TEXT, true), Ui.lpm(this@KhoGameActivity, 14, 4))
            addView(Ui.tv(this@KhoGameActivity,
                "Các nhóm Việt hóa làm bản vá sửa chữ trong chính file game, cài vào game bạn đã có. Đó là việc khác với dịch phụ đề của app này và dùng được cùng lúc. " +
                    "App chỉ mở trang gốc của họ, không tải hộ hay chép lại nội dung.", 12f, Ui.SUB))
            addView(sources, Ui.lpm(this@KhoGameActivity, 4, 0))
            addView(Ui.tv(this@KhoGameActivity, NguonVietHoa.SAFETY, 11.5f, Ui.SUB), Ui.lpm(this@KhoGameActivity, 8, 0))
            showPlatform(chosenPlatform)

            addView(Ui.button(this@KhoGameActivity, "Chọn game này", true) { sheet.dismiss(); pick(name, chosenPlatform) },
                Ui.lpm(this@KhoGameActivity, 16, 0))
            addView(Ui.button(this@KhoGameActivity, "Sao chép tên game") {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("game", name))
                Toast.makeText(this@KhoGameActivity, "Đã sao chép: $name", Toast.LENGTH_SHORT).show()
            }, Ui.lpm(this@KhoGameActivity, 8, 0))
        }
    }

    private fun dataCard(name: String, sheet: Dialog, platform: () -> Plat): View {
        val card = Ui.card(this, 14)
        card.addView(Ui.tv(this, "Dữ liệu dịch cộng đồng", 16f, Ui.GOLD, true))
        val lines = PackStore.cloudLineCount(this, name, name)
        card.addView(Ui.tv(this,
            when {
                lines > 0 -> "Đã lưu $lines câu trong bộ nhớ dịch của game này, dùng được cả khi mất mạng."
                PackStore.cloudRemovedByUser(this, name, name) -> "Bạn đã xóa dữ liệu cộng đồng của game này."
                else -> "Chưa có dữ liệu cộng đồng của game này trên máy."
            }, 13.5f, Ui.TEXT), Ui.lpm(this, 6, 10))
        card.addView(Ui.button(this, if (lines > 0) "Cập nhật dữ liệu" else "Tải dữ liệu") {
            sheet.dismiss()
            pick(name, platform(), reload = true)
        })
        card.addView(Ui.button(this, "Bộ nhớ dịch của game này") {
            sheet.dismiss()
            select(name, platform())
            setResult(RESULT_OK)
            Toast.makeText(this, "Đã chọn $name.", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, PackActivity::class.java))
        }, Ui.lpm(this, 8, 0))
        if (lines > 0) card.addView(Ui.button(this, "Xóa dữ liệu cộng đồng đã lưu") {
            AlertDialog.Builder(this, R.style.DgDialog)
                .setMessage("Xóa $lines câu cộng đồng của $name? Câu bạn tự sửa và bộ nhớ AI được giữ.")
                .setPositiveButton("Xóa") { _, _ ->
                    PackStore.deleteCloud(this, name, name)
                    sheet.dismiss()
                    reloadData()
                }
                .setNegativeButton("Hủy", null).show()
        }, Ui.lpm(this, 8, 0))
        return card
    }

    private fun termsCard(name: String, genre: String): View {
        val (own, byGenre, common) = VietHoa.counts(name, genre)
        val cast = VietHoa.castFor(name)
        val samples = VietHoa.linesFor(name).size
        val card = Ui.card(this, 14)
        card.addView(Ui.tv(this, "Thuật ngữ và câu mẫu có sẵn", 16f, Ui.GOLD, true))
        card.addView(Ui.tv(this,
            "Thuật ngữ: ${own + byGenre + common} ($own theo game/series, $byGenre theo thể loại, $common dùng chung)" +
                (if (cast.isNotEmpty()) "\nThẻ nhân vật: ${cast.size} người" else "") +
                "\nCâu mẫu dùng chung hoặc theo series: $samples", 13.5f, Ui.TEXT), Ui.lpm(this, 6, 0))
        card.addView(Ui.tv(this,
            "Giúp giữ cách gọi nhất quán khi dịch. Đây là thuật ngữ và câu mẫu do dự án tự soạn, không phải bản Việt hóa đầy đủ và không phải bản dịch chính thức.",
            12f, Ui.SUB), Ui.lpm(this, 6, 0))
        return card
    }

    private fun showSources(host: LinearLayout, platform: Plat, game: String) {
        host.removeAllViews()
        for (source in NguonVietHoa.forPlatform(platform)) {
            val card = Ui.vbox(this)
            card.background = Ui.bg(this, Ui.CARD2, 14, Ui.LINE, 1)
            card.setPadding(dp(12), dp(12), dp(12), dp(12))
            card.addView(Ui.tv(this, source.name, 14.5f, Ui.TEXT, true))
            card.addView(Ui.tv(this, source.note, 12f, Ui.SUB), Ui.lpm(this, 2, 0))
            val row = Ui.hbox(this)
            row.addView(Ui.button(this, "Mở trang") { web(source.url) }, Ui.lp(0, WRAP_CONTENT, 1f))
            val search = NguonVietHoa.searchUrl(source, game)
            if (search != null) row.addView(Ui.button(this, "Tìm game này") { web(search) },
                Ui.lp(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(8) })
            card.addView(row, Ui.lpm(this, 8, 0))
            host.addView(card, Ui.lpm(this, 6, 0))
        }
    }

    private fun web(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {
            Toast.makeText(this, "Không mở được trình duyệt.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openApp(app: RemoteApp) {
        val launch = packageManager.getLaunchIntentForPackage(app.pkg)
        if (launch != null) { startActivity(launch); return }
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.pkg}"))) } catch (_: Exception) {
            web("https://play.google.com/store/apps/details?id=${app.pkg}")
        }
    }

    private companion object {
        const val TAB_PLAYED = 0
        const val TAB_ALL = 1
        const val TAB_VIET = 2
        const val COLUMNS = 3
        const val SKELETON_ROWS = 2
        const val REQUEST_PROFILE = 8
        const val STATE_TAB = "kho_tab"
        const val STATE_QUERY = "kho_query"
        const val MATCH_NOTE = "Lưu ý Việt hóa: app đọc chữ tiếng Anh trên màn hình rồi so với dữ liệu cộng đồng đã lưu cho game này. " +
            "Câu đọc sai chữ hoặc không khớp vẫn do bộ dịch bạn chọn (AI hoặc dịch máy) xử lý."

        val BACKDROP = Color.parseColor("#0B0B0A")
        val SHEET = Color.parseColor("#1C1B19")
        val FIELD = Color.parseColor("#2C2A27")
        val TRACK = Color.parseColor("#282623")
        val SEGMENT_ON = Color.parseColor("#66635E")
        val ROUND_FILL = Color.parseColor("#35322E")
        val PILL_FILL = Color.parseColor("#232220")
        val PILL_LINE = Color.parseColor("#4A453E")
        val GOLD_SOFT = CoverView.SELECT_GOLD
        val ON_GOLD = Color.parseColor("#2A1A08")
        val BADGE_RED = CoverView.BADGE_RED
        val MUTED = Color.parseColor("#A29E97")
        val DIALOG = Color.parseColor("#F73A3835")
        val DIALOG_LINE = Color.parseColor("#33FFFFFF")
        val DIALOG_TEXT = Color.parseColor("#E4E0DA")
        val DIALOG_NOTE = Color.parseColor("#C4C0B9")
        val DIALOG_BUTTON = Color.parseColor("#2A2825")
    }
}
