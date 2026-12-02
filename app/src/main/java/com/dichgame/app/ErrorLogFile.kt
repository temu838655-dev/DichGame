package com.dichgame.app

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Nơi lưu lâu dài của [ErrorLog]: một tệp văn bản, ghi ở luồng nền để không làm khựng lúc đang chơi. */
class ErrorLogFile(private val file: File) : ErrorLog.Store {
    private val pending = AtomicReference<String?>(null)
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "DichGame-errlog").apply { isDaemon = true } }

    override fun load(): String = try { if (file.isFile) file.readText() else "" } catch (_: Throwable) { "" }

    override fun save(text: String) {
        pending.set(text)
        try {
            io.execute {
                val t = pending.getAndSet(null) ?: return@execute
                try {
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(t)
                    if (!tmp.renameTo(file)) { file.writeText(t); tmp.delete() }
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }
}
