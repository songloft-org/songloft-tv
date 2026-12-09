package com.songloft.tv.data.cache

import android.content.Context
import android.util.Log
import com.songloft.tv.data.api.ApiClient
import com.songloft.tv.data.api.UrlHelper
import com.songloft.tv.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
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
    val path: String,
    val size: Long,
    val title: String,
    val artist: String?,
    val format: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("song_id", songId)
        put("path", path)
        put("size", size)
        put("title", title)
        put("artist", artist)
        put("format", format)
    }

    companion object {
        fun fromJson(o: JSONObject) = CachedSong(
            songId = o.getLong("song_id"),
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
 */
class SongDownloadCache(private val context: Context) {
    private val mutex = Mutex()
    private val client = OkHttpClient()
    private val indexFile: File get() = File(dir(), INDEX)
    private var index: MutableMap<Long, CachedSong> = LinkedHashMap()
    private var loaded = false

    fun dir(): File = File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }

    private suspend fun load() = mutex.withLock {
        if (loaded) return@withLock
        val f = indexFile
        if (f.exists()) {
            runCatching {
                val arr = JSONArray(f.readText())
                index = LinkedHashMap()
                for (i in 0 until arr.length()) {
                    val e = CachedSong.fromJson(arr.getJSONObject(i))
                    index[e.songId] = e
                }
            }.onFailure { Log.w(TAG, "load index failed", it) }
        }
        loaded = true
    }

    private suspend fun save() {
        val arr = JSONArray()
        index.values.forEach { arr.put(it.toJson()) }
        val tmp = File(dir(), "$INDEX.tmp")
        withContext(Dispatchers.IO) {
            tmp.writeText(arr.toString())
            if (indexFile.exists()) indexFile.delete()
            tmp.renameTo(indexFile)
        }
    }

    suspend fun isCached(songId: Long): Boolean {
        load(); return index.containsKey(songId)
    }

    /** 同步查内存索引（播放热路径用）；未 load 时返回 null，调用方需先 init。 */
    fun cachedPathSync(songId: Long): String? = index[songId]?.path?.takeIf { File(it).exists() }

    /** 启动时预热索引，供 buildMediaItem 同步查。 */
    suspend fun warmUp() { load() }

    suspend fun playablePath(songId: Long): String? {
        load()
        val e = index[songId] ?: return null
        val f = File(e.path)
        if (f.exists()) return f.absolutePath
        // 文件被外部删掉 → 惰性清理索引
        mutex.withLock { index.remove(songId); runCatching { save() } }
        return null
    }

    suspend fun cachedCount(): Int { load(); return index.size }
    suspend fun totalBytes(): Long { load(); return index.values.sumOf { it.size } }

    suspend fun cache(
        song: Song,
        url: String,
        maxSongs: Int,
        maxBytes: Long,
    ): CacheResult = withContext(Dispatchers.IO) {
        load()
        if (index.containsKey(song.id)) return@withContext CacheResult.AlreadyCached
        mutex.withLock {
            if (maxSongs > 0 && index.size + 1 > maxSongs) return@withLock CacheResult.Limit
            if (maxBytes > 0 && totalBytesUnsafe() + 100L > maxBytes) return@withLock CacheResult.Limit

            val ext = song.format?.takeIf { Regex("^[a-zA-Z0-9]{1,5}$").matches(it) } ?: "audio"
            val target = File(dir(), "${song.id}.$ext")
            val tmp = File(dir(), "${song.id}.part")
            try {
                val reqBuilder = Request.Builder().url(UrlHelper.resolve(url) ?: url)
                ApiClient.authInterceptor.accessToken?.let { reqBuilder.header("Authorization", "Bearer $it") }
                val req = reqBuilder.build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withLock CacheResult.Failed
                    resp.body?.byteStream()?.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withLock CacheResult.Failed
                }
                val size = tmp.length()
                if (maxBytes > 0 && totalBytesUnsafe() + size > maxBytes) {
                    tmp.delete()
                    return@withLock CacheResult.Limit
                }
                if (target.exists()) target.delete()
                tmp.renameTo(target)
                val entry = CachedSong(song.id, target.absolutePath, size, song.title, song.artist, ext)
                index[song.id] = entry
                save()
                CacheResult.Cached
            } catch (e: Exception) {
                Log.w(TAG, "cache ${song.id} failed", e)
                tmp.delete()
                CacheResult.Failed
            }
        }
    }

    /** 调用方必须已持锁。 */
    private fun totalBytesUnsafe(): Long = index.values.sumOf { it.size }

    suspend fun cacheBatch(
        songs: List<Song>,
        urlOf: suspend (Song) -> String,
        maxSongs: Int,
        maxBytes: Long,
    ): Triple<Int, Int, Int> {
        var cached = 0; var skipped = 0; var failed = 0
        for (s in songs) {
            when (cache(s, urlOf(s), maxSongs, maxBytes)) {
                is CacheResult.Cached, is CacheResult.AlreadyCached -> cached++
                is CacheResult.Limit -> skipped++
                is CacheResult.Failed -> failed++
            }
        }
        return Triple(cached, skipped, failed)
    }

    suspend fun remove(songId: Long) = mutex.withLock {
        load()
        val e = index.remove(songId) ?: return@withLock
        runCatching { File(e.path).delete() }
        save()
    }

    suspend fun clearAll() = mutex.withLock {
        load()
        index.values.forEach { runCatching { File(it.path).delete() } }
        index.clear()
        save()
    }
}
