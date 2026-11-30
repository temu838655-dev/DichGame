package com.dichgame.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** One refresh loop per active translation session. No network work on the UI thread. */
class CloudRefresh(ctx: Context) {
    private val app = ctx.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var generation = 0L
    private var enabled = false
    private var busy = false
    private var lastContext = ""
    private var next = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (!enabled) return
            val p = Prefs(app)
            val profile = p.profile
            val game = PackStore.gameName(p)
            val platform = p.selectedPlatform
            val context = profile + "\u0000" + game + "\u0000" + platform
            if (context != lastContext) { lastContext = context; generation++; next = 0L }
            val now = android.os.SystemClock.elapsedRealtime()
            if (p.autoPackRefresh && game.isNotBlank() && !busy && now >= next) {
                val token = generation
                val epoch = PackStore.autoCloudEpoch(app, profile, game)
                next = now + 30 * 60_000L
                if (epoch != null) {
                    busy = true
                    exec.execute {
                        try {
                            // Lỗi chỉ trả về kết quả, dữ liệu đã lưu trên máy được giữ nguyên.
                            CommunitySync.sync(app, p, profile, game, platform, autoEpoch = epoch) {
                                generation == token && p.autoPackRefresh && p.selectedPlatform == platform &&
                                    !Thread.currentThread().isInterrupted
                            }
                        } finally { handler.post { busy = false } }
                    }
                }
            }
            handler.postDelayed(this, 15_000L)
        }
    }
    fun start() {
        if (enabled) return
        enabled = true
        generation++
        next = 0L
        handler.post(tick)
    }
    fun stop() {
        enabled = false
        generation++
        handler.removeCallbacks(tick)
    }
    fun close() { stop(); exec.shutdownNow() }
}

