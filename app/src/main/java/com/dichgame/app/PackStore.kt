package com.dichgame.app

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bộ nhớ dịch theo hồ sơ và game: gói có sẵn (VietHoa), dữ liệu cộng đồng đã tải và phần người dùng tự thêm
 * (từ điển riêng, thẻ nhân vật, câu đã sửa). Phần của người dùng luôn được ưu tiên.
 */
object PackStore {
    /** Tên game đang chơi: phần trước dấu phẩy của ô "Đang chơi game", hoặc tên hồ sơ nếu không phải hồ sơ mặc định. */
    fun gameName(p: Prefs): String =
        GamePackMatch.title(p.game, p.profile, p.selectedGameTitle, Prefs.DEFAULT_PROFILE)

    private fun genreOf(p: Prefs, name: String): String =
        Catalog.genreOf(name).ifEmpty { p.game.substringAfter(',', "").trim() }

    // ---- bảng thuật ngữ ----
    private var termKey = ""
    private var termMap: TermMap? = null

    /** Thuật ngữ đang dùng: từ điển riêng trước, rồi gói có sẵn (nếu bật). */
    @Synchronized
    fun terms(p: Prefs): TermMap {
        val name = gameName(p)
        val key = p.glossary + "\u0000" + name + "\u0000" + p.game + "\u0000" + (p.packOn || p.aiAuto)
        termMap?.let { if (key == termKey) return it }
        val user = p.glossary.lines().mapNotNull { l ->
            val i = l.indexOf('=')
            if (i <= 0) null else l.substring(0, i).trim() to l.substring(i + 1).trim()
        }
        val built = if (p.packOn || p.aiAuto) VietHoa.termsFor(name, genreOf(p, name)) else emptyList()
        return TermMap(user + built).also { termMap = it; termKey = key }
    }

    /** Thẻ nhân vật đang dùng: của người dùng trước, rồi có sẵn (nếu bật). */
    fun cast(p: Prefs): List<Character> {
        val builtin = if (p.packOn || p.aiAuto) VietHoa.castFor(gameName(p)).joinToString("\n") else ""
        return Cast.parse(p.cast + "\n" + builtin).distinctBy { it.name.lowercase() }
    }

    // ---- bộ nhớ câu thoại ----
    private fun slug(profile: String): String =
        profile.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').take(40) + "_" + Integer.toHexString(profile.hashCode())

    private fun legacyLinesFile(ctx: Context, profile: String) = File(File(ctx.filesDir, "lines"), slug(profile) + ".tsv")
    private fun scopedDir(ctx: Context, profile: String) = File(File(ctx.filesDir, "lines-v2"), slug(profile))

    private fun linesFile(ctx: Context, profile: String): File {
        val prefs = Prefs(ctx)
        val game = GamePackMatch.title(prefs.gameOf(profile), profile,
            prefs.selectedGameTitleOf(profile), Prefs.DEFAULT_PROFILE)
        return linesFileForGame(ctx, profile, game)
    }

    private fun linesFileForGame(ctx: Context, profile: String, game: String): File {
        // Keep existing named-profile data; never copy it into a different game.
        val scopedGame = GamePackMatch.storageGame(profile, game)
        if (scopedGame.isEmpty()) return legacyLinesFile(ctx, profile)
        val digest = GamePackMatch.storageHash(scopedGame)
        return File(scopedDir(ctx, profile), digest + ".tsv")
    }

    private fun readFile(f: File): List<Pair<String, String>> {
        if (!f.exists() && !File(f.path + ".bak").exists()) return emptyList()
        return AtomicFile(f).openRead().bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { l ->
                val t = l.indexOf('\t')
                if (t <= 0) null else l.substring(0, t) to l.substring(t + 1)
            }.toList()
        }
    }

    private fun cloudFile(local: File) = File(local.path + ".cloud")
    data class CloudInfo(val version: Int, val sha256: String, val source: String?)
    private data class CloudData(val info: CloudInfo, val lines: List<Pair<String, String>>)
    // Invalidate an ongoing download if its destination is deleted.
    private var deletionEpoch = 0L

    private fun readCloudHeader(reader: java.io.BufferedReader): CloudInfo {
        val header = reader.readLine()?.split('\t', limit = 4) ?: error("Dữ liệu cộng đồng đã lưu bị trống.")
        require(header.size in 3..4 && header[0] == "DG-CLOUD-1") { "Dữ liệu cộng đồng đã lưu không hợp lệ." }
        val version = header[1].toInt()
        require(version > 0 && Regex("^[0-9a-f]{64}$").matches(header[2]))
        val source = header.getOrNull(3)?.takeIf { it.isNotBlank() }
        return CloudInfo(version, header[2], source)
    }

    @Synchronized
    fun cloudInfo(ctx: Context, profile: String, game: String): CloudInfo? =
        runCatching { readCloudInfo(linesFileForGame(ctx, profile, game)) }.getOrNull()

    private fun readCloudInfo(local: File): CloudInfo? {
        val f = cloudFile(local)
        if (!f.exists() && !File(f.path + ".bak").exists()) return null
        return AtomicFile(f).openRead().bufferedReader(Charsets.UTF_8).use { readCloudHeader(it) }
    }

    @Synchronized
    fun deleteCloud(ctx: Context, profile: String, game: String) {
        deletionEpoch++
        markCloudDeleted(linesFileForGame(ctx, profile, game))
        AtomicFile(cloudFile(linesFileForGame(ctx, profile, game))).delete()
        mem = null; memKey = ""
    }

    private fun cloudDeleted(local: File) = File(local.path + ".cloud-disabled")

    private fun markCloudDeleted(local: File) {
        val marker = cloudDeleted(local)
        marker.parentFile?.mkdirs()
        marker.writeText("1")
    }

    @Synchronized fun autoCloudEpoch(ctx: Context, profile: String, game: String): Long? =
        if (cloudDeleted(linesFileForGame(ctx, profile, game)).exists()) null else deletionEpoch

    private fun readCloud(local: File): CloudData? {
        val f = cloudFile(local)
        if (!f.exists() && !File(f.path + ".bak").exists()) return null
        return AtomicFile(f).openRead().bufferedReader(Charsets.UTF_8).use { reader ->
            val info = readCloudHeader(reader)
            val rows = ArrayList<Pair<String, String>>()
            reader.forEachLine { line ->
                val i = line.indexOf('\t')
                require(i > 0 && rows.size < PackText.MAX_LINES)
                rows.add(line.substring(0, i) to line.substring(i + 1))
            }
            CloudData(info, rows)
        }
    }

    private fun combined(local: File): List<Pair<String, String>> =
        RemotePack.mergeOffline(readCloud(local)?.lines.orEmpty(), readFile(local))

    @Synchronized
    fun readLines(ctx: Context, profile: String): List<Pair<String, String>> {
        return readAvailable(linesFile(ctx, profile))
    }

    private fun readAvailable(f: File): List<Pair<String, String>> {
        val local = runCatching { readFile(f) }.getOrDefault(emptyList())
        val cloud = runCatching { readCloud(f)?.lines.orEmpty() }.getOrDefault(emptyList())
        return RemotePack.mergeOffline(cloud, local)
    }

    @Synchronized
    private fun saveCloud(target: CloudTarget, source: String, version: Int, sha256: String, rows: List<Pair<String, String>>) {
        val local = target.file
        require(target.current()) { "Đồng bộ đã bị hủy." }
        require(target.epoch == deletionEpoch) { "Dữ liệu vừa được xóa trong lúc tải. Hãy tải lại nếu cần." }
        val previous = readCloudInfo(local)
        requireSameSource(previous, source)
        require(previous == null || version >= previous.version) { "Bản trên máy chủ cũ hơn bản đang lưu. Giữ nguyên bản đang lưu." }
        val unique = RemotePack.mergeOffline(rows, emptyList())
        val total = RemotePack.mergeOffline(unique, readFile(local)).size
        require(total <= PackText.MAX_LINES) { "Kho vượt giới hạn số câu. Không thay đổi dữ liệu." }
        val f = cloudFile(local)
        f.parentFile?.mkdirs()
        val atomic = AtomicFile(f)
        val output = atomic.startWrite()
        try {
            val writer = output.bufferedWriter(Charsets.UTF_8)
            writer.write("DG-CLOUD-1\t$version\t$sha256\t$source")
            writer.newLine()
            for ((original, vi) in unique) {
                writer.write(original.replace('\t', ' ').replace('\r', ' ').replace('\n', ' '))
                writer.write("\t")
                writer.write(vi.replace('\t', ' ').replace('\r', ' ').replace('\n', ' '))
                writer.newLine()
            }
            writer.flush()
            require(target.current()) { "Đồng bộ đã bị hủy." }
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
        cloudDeleted(local).delete()
        mem = null; memKey = ""
    }

    /** Số câu cộng đồng đã lưu cho một game. */
    @Synchronized
    fun cloudLineCount(ctx: Context, profile: String, game: String): Int =
        runCatching { readCloud(linesFileForGame(ctx, profile, game))?.lines?.size }.getOrNull() ?: 0

    /** Người dùng đã tự xóa dữ liệu cộng đồng của game này và chưa tải lại. */
    @Synchronized
    fun cloudRemovedByUser(ctx: Context, profile: String, game: String): Boolean =
        cloudDeleted(linesFileForGame(ctx, profile, game)).exists()

    fun lineCount(ctx: Context, profile: String): Int = readLines(ctx, profile).size

    /** Chỉ đọc các câu được lưu trực tiếp trên máy; không trộn dữ liệu từ kho Cloud. */
    @Synchronized
    fun localLines(ctx: Context, profile: String): List<Pair<String, String>> =
        readFile(linesFile(ctx, profile))

    /** Sửa một câu đã nhập trên máy. Dữ liệu Cloud cùng game không bị thay đổi. */
    @Synchronized
    fun editLocalLine(ctx: Context, profile: String, oldSource: String, newSource: String, newTranslation: String): Boolean {
        val f = linesFile(ctx, profile)
        val updated = TranslationLineMerge.edit(readFile(f), oldSource, newSource, newTranslation) ?: return false
        require(RemotePack.mergeOffline(readCloud(f)?.lines.orEmpty(), updated).size <= PackText.MAX_LINES) {
            "Kho vượt giới hạn số câu. Không thay đổi dữ liệu."
        }
        writeManagedLocalLines(f, updated)
        mem = null; memKey = ""
        return true
    }

    /** Xóa một câu lưu trên máy; bản cùng nội dung trong kho Cloud không bị xóa. */
    @Synchronized
    fun deleteLocalLine(ctx: Context, profile: String, source: String): Boolean {
        val f = linesFile(ctx, profile)
        val updated = TranslationLineMerge.delete(readFile(f), source) ?: return false
        writeManagedLocalLines(f, updated)
        mem = null; memKey = ""
        return true
    }

    private fun writeManagedLocalLines(f: File, rows: List<Pair<String, String>>) {
        f.parentFile?.mkdirs()
        val atomic = AtomicFile(f)
        val output = atomic.startWrite()
        try {
            val writer = output.bufferedWriter(Charsets.UTF_8)
            for ((original, vi) in rows) {
                writer.write(original); writer.write("\t"); writer.write(vi); writer.newLine()
            }
            writer.flush()
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    /** Thêm câu người dùng tự sửa (trùng câu gốc thì lấy bản mới). Trả về số câu tra được sau khi gộp. */
    @Synchronized
    fun addLines(ctx: Context, profile: String, add: List<Pair<String, String>>): Int {
        // Đọc và ghi đúng một tệp đích; đọc lỗi thì không ghi đè.
        val f = linesFile(ctx, profile)
        val list = TranslationLineMerge.merge(readFile(f), add, preserveExisting = false)
        if (list.size > PackText.MAX_LINES)
            throw java.io.IOException("Kho vượt giới hạn câu; không thay đổi dữ liệu đang lưu.")
        require(RemotePack.mergeOffline(readCloud(f)?.lines.orEmpty(), list).size <= PackText.MAX_LINES) {
            "Kho vượt giới hạn số câu. Không thay đổi dữ liệu."
        }
        writeManagedLocalLines(f, list)
        mem = null; memKey = ""
        return readAvailable(f).size
    }

    /** Xóa các câu lưu trên máy của game đang chọn; dữ liệu cộng đồng đã tải được giữ. */
    @Synchronized
    fun deleteLocalLines(ctx: Context, profile: String) {
        AtomicFile(linesFile(ctx, profile)).delete()
        mem = null; memKey = ""
    }

    @Synchronized
    fun deleteProfileLines(ctx: Context, profile: String) {
        deletionEpoch++
        val legacy = legacyLinesFile(ctx, profile)
        AtomicFile(legacy).delete()
        AtomicFile(cloudFile(legacy)).delete()
        scopedDir(ctx, profile).deleteRecursively()
        mem = null; memKey = ""
    }

    private var memKey = ""
    private var mem: TransMemory? = null

    /** Bộ nhớ câu thoại đang dùng: gói có sẵn (nếu bật) rồi câu đã nhập; câu nhập sau đè câu có sẵn. */
    @Synchronized
    fun memory(ctx: Context, p: Prefs): TransMemory {
        val profile = p.profile
        val name = gameName(p)
        val f = linesFileForGame(ctx, profile, name)
        val cf = cloudFile(f)
        val builtEnabled = p.packOn || p.aiAuto
        val key = profile + "\u0000" + name + "\u0000" + builtEnabled + "\u0000" + f.lastModified() + "\u0000" + f.length() + "\u0000" + cf.lastModified() + "\u0000" + cf.length()
        mem?.let { if (key == memKey) return it }
        val built = if (builtEnabled) VietHoa.linesFor(name) else emptyList()
        val saved = readAvailable(f)
        return TransMemory(built + saved).also { mem = it; memKey = key }
    }

    /** Số mục có sẵn cho game: (thuật ngữ, nhân vật, câu thoại). */
    fun builtinCounts(name: String, genre: String): Triple<Int, Int, Int> =
        Triple(VietHoa.termsFor(name, genre).size, VietHoa.castFor(name).size, VietHoa.linesFor(name).size)

    // ---- dữ liệu cộng đồng ----

    private const val MAX_CATALOG_BYTES = 512_000
    private const val MAX_MANIFEST_BYTES = 64_000
    private const val MAX_PAGE_BYTES = 4_000_000

    private fun httpsUrl(link: String): URL {
        val url = URL(link.trim())
        require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null && url.ref == null) {
            "Chỉ nhận link HTTPS hợp lệ."
        }
        return url
    }

    /** Tải một tệp văn bản nhỏ của kho cộng đồng. Chạy ở luồng nền. */
    fun fetchText(link: String, limit: Int = MAX_CATALOG_BYTES, current: () -> Boolean = { true }): String =
        fetchWithRetry(httpsUrl(link), limit) { current() && !Thread.currentThread().isInterrupted }
            .toString(Charsets.UTF_8)

    /** Link manifest của [game] trong danh mục. Danh mục mặc định chưa tồn tại (404) được coi là chưa có gì. */
    fun catalogSource(link: String, game: String, platform: String? = null): String? {
        val raw = try {
            fetchText(link)
        } catch (e: CloudHttpError) {
            if (e.code == 404 && link == CommunityData.DEFAULT_CATALOG) return null
            throw e
        }
        return RemotePack.catalogSource(raw, game, platform)
    }

    /** Nơi ghi dữ liệu cộng đồng của một game, chốt lại lúc bắt đầu tải. */
    class CloudTarget internal constructor(
        internal val file: File,
        internal val epoch: Long,
        val previous: CloudInfo?,
        val current: () -> Boolean
    )

    /**
     * Chuẩn bị ghi cho đúng hồ sơ và game đang chọn. [autoEpoch] chỉ dùng cho lần tải tự động:
     * người dùng đã xóa dữ liệu của game thì không tự tải lại.
     */
    fun cloudTarget(ctx: Context, p: Prefs, profile: String, game: String, autoEpoch: Long? = null,
                    active: () -> Boolean = { true }): CloudTarget {
        require(game.isNotBlank()) { "Hãy chọn game trước khi tải dữ liệu." }
        require(p.profile == profile && gameName(p) == game) { "Game hoặc hồ sơ đã thay đổi." }
        val file = linesFileForGame(ctx, profile, game)
        val (previous, epoch) = synchronized(this) { readCloudInfo(file) to deletionEpoch }
        val current = {
            active() && p.profile == profile && gameName(p) == game && synchronized(this) {
                epoch == deletionEpoch && (autoEpoch == null || (autoEpoch == epoch && !cloudDeleted(file).exists()))
            }
        }
        return CloudTarget(file, epoch, previous, current)
    }

    /** Tải gói có manifest .dichgame.json (kiểm tra đúng game và SHA-256) rồi lưu. Trả về false nếu đã là bản mới nhất. */
    fun syncManifest(target: CloudTarget, link: String, game: String): Boolean {
        val url = httpsUrl(link)
        require(url.path.endsWith(".dichgame.json", true)) { "Link dữ liệu cộng đồng không hợp lệ." }
        val source = url.toExternalForm()
        require(source.length <= 2048 && source.none { it.isISOControl() }) { "Link dữ liệu cộng đồng không hợp lệ." }
        requireSameSource(target.previous, source)
        val manifest = RemotePack.parse(
            fetchWithRetry(url, MAX_MANIFEST_BYTES, target.current).toString(Charsets.UTF_8), game)
        when (RemotePack.versionDecision(target.previous?.version, target.previous?.sha256, manifest.version, manifest.sha256)) {
            RemotePack.Decision.SAME -> if (target.previous?.source != null) return false
            RemotePack.Decision.REJECT -> throw java.io.IOException("Bản trên máy chủ cũ hơn hoặc trùng phiên bản nhưng khác nội dung.")
            RemotePack.Decision.INSTALL -> Unit
        }
        val pack = RemotePack.verify(manifest, fetchWithRetry(manifest.url, manifest.bytes, target.current))
        val filtered = LocFormat.filter(pack.lines, "cloud")
        require(filtered.pairs.isNotEmpty()) { "Không có câu Việt hóa hợp lệ." }
        saveCloud(target, source, manifest.version, manifest.sha256, filtered.pairs)
        return true
    }

    /** Tải toàn bộ câu đã duyệt của kho GTA VI rồi lưu. Trả về false nếu đã là bản mới nhất, null nếu kho còn trống. */
    fun syncGta6(target: CloudTarget): Boolean? {
        requireSameSource(target.previous, CommunityData.GTA6_SOURCE)
        val info = CommunityData.gta6Info(
            fetchText(CommunityData.GTA6_BASE + "/manifest", MAX_MANIFEST_BYTES, target.current))
        if (info.verified == 0) return null
        val signature = CommunityData.gta6Signature(info)
        if (signature != null && target.previous?.sha256 == signature) return false
        val rows = CommunityData.gta6All(PackText.MAX_LINES) { after ->
            fetchText("${CommunityData.GTA6_SOURCE}?after=$after&limit=${CommunityData.PAGE_SIZE}",
                MAX_PAGE_BYTES, target.current)
        }
        val filtered = LocFormat.filter(rows, "cloud").pairs
        if (filtered.isEmpty()) return null
        val hash = signature ?: CommunityData.fingerprint(filtered)
        if (target.previous?.sha256 == hash) return false
        saveCloud(target, CommunityData.GTA6_SOURCE,
            CommunityData.nextVersion(target.previous?.version, System.currentTimeMillis()), hash, filtered)
        return true
    }

    private fun requireSameSource(previous: CloudInfo?, source: String) {
        require(previous?.source == null || previous.source == source) {
            "Dữ liệu đang lưu lấy từ nguồn khác. Giữ lâu game trong Kho game, xóa dữ liệu đã lưu rồi tải lại để đổi nguồn."
        }
    }

    internal class CloudHttpError(val code: Int) : java.io.IOException("Máy chủ trả HTTP $code.")

    private fun fetchWithRetry(url: URL, limit: Int, current: () -> Boolean): ByteArray {
        for (attempt in 0..2) {
            if (!current()) throw java.io.IOException("Game hoặc kho đã thay đổi. Hãy tải lại.")
            try {
                return fetchBounded(url, limit, current)
            } catch (e: java.io.IOException) {
                val retry = if (e is CloudHttpError) RemotePack.retryableHttp(e.code)
                    else e is java.net.SocketTimeoutException || e is java.net.ConnectException ||
                        e is java.net.UnknownHostException || e is java.net.SocketException || e is java.io.EOFException
                if (!retry || attempt == 2 || !current()) throw e
                Thread.sleep(500L shl attempt)
            }
        }
        throw java.io.IOException("Không tải được dữ liệu cộng đồng.")
    }

    private fun fetchBounded(url: URL, limit: Int, current: () -> Boolean): ByteArray {
        val c = url.openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 10000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "DichGame")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (c.responseCode != 200) throw CloudHttpError(c.responseCode)
            if (c.contentLengthLong > limit) throw java.io.IOException("File lớn hơn kích thước cho phép.")
            val data = c.inputStream.use { it.readNBytesCapped(limit, current) }
            if (c.contentLengthLong >= 0 && c.contentLengthLong != data.size.toLong()) throw java.io.EOFException("Việc tải dữ liệu bị gián đoạn.")
            return data
        } finally { c.disconnect() }
    }

    private fun java.io.InputStream.readNBytesCapped(max: Int, current: () -> Boolean = { true }): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(1 shl 14)
        while (true) {
            if (!current()) throw java.io.IOException("Game hoặc kho đã thay đổi. Hãy tải lại.")
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw java.io.IOException("File vượt giới hạn $max byte.")
        }
        return out.toByteArray()
    }
}
