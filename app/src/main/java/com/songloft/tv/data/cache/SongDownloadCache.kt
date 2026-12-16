package com.songloft.tv.data.cache

import android.content.Context
import android.util.Log
import com.songloft.tv.data.api.ApiClient
import com.songloft.tv.data.api.UrlHelper
import com.songloft.tv.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "SongDownloadCache"
private const val DIR = "offline_songs"
private const val INDEX = "index.json"

/** 本机下载缓存的一条索引记录。 */
data class CachedSong(
    val songId: Long,
    val serverUrl: String,
    val path: String,
    val size: Long,
    val title: String,
    val artist: String?,
    val format: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("song_id", songId)
        put("server_url", serverUrl)
        put("path", path)
        put("size", size)
        put("title", title)
        put("artist", artist)
        put("format", format)
    }

    companion object {
        fun fromJson(o: JSONObject) = CachedSong(
            songId = o.getLong("song_id"),
            // 旧版索引没有 server_url：视为未知服务器，加载后按当前服务器清理
            serverUrl = o.optString("server_url"),
            path = o.getString("path"),
            size = o.optLong("size"),
            title = o.optString("title"),
            artist = o.optString("artist").ifEmpty { null },
            format = o.optString("format").ifEmpty { null },
        )
    }
}

/** 缓存操作结果。 */
sealed class CacheResult {
    object Cached : CacheResult()
    object Limit : CacheResult()
    object Failed : CacheResult()
    object AlreadyCached : CacheResult()
}

/**
 * 用户主动下载到本机的歌曲缓存（区别于 [PlaybackCache] 的边播边缓存）。
 * 文件落在 `filesDir/offline_songs/`，索引 JSON 持久化；播放时优先读本地文件，
 * 断网可播。上限：首数 + 容量并存，先到哪个就停（0 = 不限制）。
 * 索引按服务器地址隔离，换服务器后旧服务器的条目会被清理、不会误播。
 */
class SongDownloadCache(private val context: Context) {
    /** 保护索引的加载/清理/写入；下载等耗时 IO 不在锁内进行。 */
    private val stateMutex = Mutex()

    /** 串行化下载，避免并发批量任务争抢带宽/写冲突。 */
    private val downloadMutex = Mutex()

    /** 不可变快照，供主线程 cachedPathSync 无锁读取。 */
    @Volatile
    private var index: Map<Long, CachedSong> = emptyMap()
    @Volatile
    private var loaded = false

    /** 已按该服务器完成过期清理；null 表示尚未清理。 */
    private var purgedServer: String? = null

    private val indexFile: File get() = File(dir(), INDEX)

    fun dir(): File = File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }

    /** 调用方必须已持 [stateMutex]。 */
    private suspend fun loadLocked() {
        if (loaded) return
        val f = indexFile
        val parsed: Map<Long, CachedSong> = if (f.exists()) {
            withContext(Dispatchers.IO) {
                runCatching { parseIndex(f.readText()) }
                    .onFailure { Log.w(TAG, "load index failed", it) }
                    .getOrDefault(emptyMap())
            }
        } else {
            emptyMap()
        }
        index = parsed
        loaded = true
    }

    private fun parseIndex(text: String): Map<Long, CachedSong> {
        val out = LinkedHashMap<Long, CachedSong>()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return out
        val arr = if (trimmed.startsWith("[")) {
            // 兼容早期版本的 JSON 数组索引（无 server_url 字段）
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).optJSONArray("items") ?: JSONArray()
        }
        for (i in 0 until arr.length()) {
            val e = CachedSong.fromJson(arr.getJSONObject(i))
            out[e.songId] = e
        }
        return out
    }

    /** 只保留当前服务器的缓存；切换服务器后旧条目和文件在这里清掉。调用方必须已持 [stateMutex]。 */
    private suspend fun purgeOtherServersLocked() {
        val server = UrlHelper.currentServerUrl
        if (server.isBlank() || purgedServer == server) return
        val stale = index.values.filter { it.serverUrl != server }
        if (stale.isNotEmpty()) {
            stale.forEach { runCatching { File(it.path).delete() } }
            val keep = LinkedHashMap(index)
            stale.forEach { keep.remove(it.songId) }
            index = keep
            saveLocked()
        }
        purgedServer = server
    }

    private suspend fun ensureReadyLocked() {
        loadLocked()
        purgeOtherServersLocked()
    }

    /** 调用方必须已持 [stateMutex]。 */
    private suspend fun saveLocked() {
        val arr = JSONArray()
        index.values.forEach { arr.put(it.toJson()) }
        val root = JSONObject().apply {
            put("version", 1)
            put("items", arr)
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(dir(), "$INDEX.tmp")
                tmp.writeText(root.toString())
                val target = indexFile
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    target.writeText(root.toString())
                    tmp.delete()
                }
            }.onFailure { Log.w(TAG, "save index failed", it) }
        }
    }

    suspend fun isCached(songId: Long): Boolean = stateMutex.withLock {
        ensureReadyLocked()
        index.containsKey(songId)
    }

    /** 同步查内存索引（播放热路径用）；未加载或服务器不匹配时返回 null。 */
    fun cachedPathSync(songId: Long): String? {
        val server = UrlHelper.currentServerUrl
        if (!loaded || server.isBlank()) return null
        val e = index[songId] ?: return null
        if (e.serverUrl != server) return null
        return e.path.takeIf { File(it).exists() }
    }

    /** 启动时预热索引（IO 线程读盘），供 buildMediaItem 同步查。 */
    suspend fun warmUp() {
        withContext(Dispatchers.IO) {
            stateMutex.withLock { ensureReadyLocked() }
        }
    }

    suspend fun playablePath(songId: Long): String? = stateMutex.withLock {
        ensureReadyLocked()
        val e = index[songId] ?: return@withLock null
        val f = File(e.path)
        if (f.exists()) return@withLock f.absolutePath
        // 文件被外部删掉 → 惰性清理索引
        index = LinkedHashMap(index).apply { remove(songId) }
        saveLocked()
        null
    }

    suspend fun cachedCount(): Int = stateMutex.withLock {
        ensureReadyLocked()
        index.size
    }

    suspend fun totalBytes(): Long = stateMutex.withLock {
        ensureReadyLocked()
        totalBytesLocked()
    }

    /** 调用方必须已持 [stateMutex]。 */
    private fun totalBytesLocked(): Long = index.values.sumOf { it.size }

    /** 调用方必须已持 [stateMutex]。 */
    private fun meetsLimitLocked(maxSongs: Int, maxBytes: Long): Boolean =
        (maxSongs > 0 && index.size >= maxSongs) ||
            (maxBytes > 0 && totalBytesLocked() >= maxBytes)

    suspend fun cache(
        song: Song,
        url: String,
        maxSongs: Int,
        maxBytes: Long,
    ): CacheResult = withContext(Dispatchers.IO) {
        if (UrlHelper.currentServerUrl.isBlank()) return@withContext CacheResult.Failed

        // 预检查：只短暂持锁，不阻塞设置页的占用查询/心跳
        val pre: CacheResult? = stateMutex.withLock {
            ensureReadyLocked()
            when {
                index.containsKey(song.id) -> CacheResult.AlreadyCached
                meetsLimitLocked(maxSongs, maxBytes) -> CacheResult.Limit
                else -> null
            }
        }
        if (pre != null) return@withContext pre

        return@withContext downloadMutex.withLock {
            // 拿到下载锁后再确认一次，避免并发任务重复下载同一首
            val dup = stateMutex.withLock {
                ensureReadyLocked()
                index.containsKey(song.id)
            }
            if (dup) return@withLock CacheResult.AlreadyCached

            val ext = song.format?.takeIf { Regex("^[a-zA-Z0-9]{1,5}$").matches(it) } ?: "audio"
            val target = File(dir(), "${song.id}.$ext")
            val tmp = runCatching { File.createTempFile("${song.id}-", ".part", dir()) }.getOrNull()
                ?: return@withLock CacheResult.Failed
            val usedBefore = if (maxBytes > 0) {
                stateMutex.withLock { ensureReadyLocked(); totalBytesLocked() }
            } else {
                0L
            }
            try {
                val req = Request.Builder().url(UrlHelper.resolve(url) ?: url).build()
                // 复用 ApiClient 的 OkHttpClient：AuthInterceptor 自动带 token，401 由 TokenAuthenticator 刷新
                ApiClient.getHttpClient().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "cache ${song.id} failed: HTTP ${resp.code}")
                        tmp.delete()
                        return@withLock CacheResult.Failed
                    }
                    val body = resp.body
                    if (body == null) {
                        tmp.delete()
                        return@withLock CacheResult.Failed
                    }
                    // 已知长度且剩余空间不够时直接放弃，避免整首下完再删
                    if (maxBytes > 0) {
                        val len = body.contentLength()
                        if (len >= 0 && usedBefore + len > maxBytes) {
                            tmp.delete()
                            return@withLock CacheResult.Limit
                        }
                    }
                    body.byteStream().use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                val commitResult = stateMutex.withLock {
                    commitLocked(song, tmp, target, ext, maxSongs, maxBytes)
                }
                commitResult
            } catch (e: CancellationException) {
                tmp.delete()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "cache ${song.id} failed", e)
                tmp.delete()
                CacheResult.Failed
            }
        }
    }

    /** 下载完成后落索引；调用方必须已持 [stateMutex]。 */
    private suspend fun commitLocked(
        song: Song,
        tmp: File,
        target: File,
        ext: String,
        maxSongs: Int,
        maxBytes: Long,
    ): CacheResult {
        ensureReadyLocked()
        if (index.containsKey(song.id)) {
            tmp.delete()
            return CacheResult.AlreadyCached
        }
        if (maxSongs > 0 && index.size >= maxSongs) {
            tmp.delete()
            return CacheResult.Limit
        }
        val size = tmp.length()
        if (maxBytes > 0 && totalBytesLocked() + size > maxBytes) {
            tmp.delete()
            return CacheResult.Limit
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.delete()
            return CacheResult.Failed
        }
        val entry = CachedSong(
            songId = song.id,
            serverUrl = UrlHelper.currentServerUrl,
            path = target.absolutePath,
            size = size,
            title = song.title,
            artist = song.artist,
            format = ext,
        )
        index = LinkedHashMap(index).apply { put(song.id, entry) }
        saveLocked()
        return CacheResult.Cached
    }

    suspend fun cacheBatch(
        songs: List<Song>,
        urlOf: suspend (Song) -> String,
        maxSongs: Int,
        maxBytes: Long,
    ): Triple<Int, Int, Int> {
        var cached = 0
        var skipped = 0
        var failed = 0
        for ((i, s) in songs.withIndex()) {
            when (cache(s, urlOf(s), maxSongs, maxBytes)) {
                is CacheResult.Cached, is CacheResult.AlreadyCached -> cached++
                is CacheResult.Limit -> {
                    // 容量/首数到顶后整体结束，避免后续歌曲每首都下载完再删
                    skipped += songs.size - i
                    break
                }
                is CacheResult.Failed -> failed++
            }
        }
        return Triple(cached, skipped, failed)
    }

    suspend fun remove(songId: Long) = stateMutex.withLock {
        ensureReadyLocked()
        val e = index[songId] ?: return@withLock
        runCatching { File(e.path).delete() }
        index = LinkedHashMap(index).apply { remove(songId) }
        saveLocked()
    }

    suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            stateMutex.withLock {
                loaded = true
                // 连同残留的 .part/.tmp 一起清掉
                dir().listFiles()?.forEach { f -> runCatching { if (f.isFile) f.delete() } }
                index = emptyMap()
                purgedServer = UrlHelper.currentServerUrl.takeIf { it.isNotBlank() }
                saveLocked()
            }
        }
    }
}
