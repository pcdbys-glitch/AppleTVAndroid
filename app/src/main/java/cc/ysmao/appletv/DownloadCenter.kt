package cc.ysmao.appletv

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.mutableStateListOf
import androidx.media3.common.MimeTypes
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

data class DownloadEntry(
    val id: String,
    val name: String,
    val url: String,
    val movieName: String = "",
    val poster: String? = null,
    val episodeNumber: Int = 0,
    val state: Int = Download.STATE_QUEUED,
    // Media3 returns a negative percentage when the total length is unknown.
    val percent: Float = -1f,
    val bytesDownloaded: Long = 0L,
    val contentLength: Long = -1L,
    val speedBytesPerSecond: Long = 0L,
    val errorMessage: String? = null
)

object OfflineDownloads {
    val entries = mutableStateListOf<DownloadEntry>()
    @Volatile private var manager: DownloadManager? = null
    @Volatile private var offlineCache: SimpleCache? = null
    @Volatile private var streamCache: SimpleCache? = null
    @Volatile private var offlineDirectory: File? = null
    private val progressSamples = mutableMapOf<String, Pair<Long, Long>>()

    private fun stableId(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun updateEntry(download: Download, finalException: Exception?) {
        val index = entries.indexOfFirst { it.id == download.request.id }
        if (index < 0) return
        val now = SystemClock.elapsedRealtime()
        val previous = progressSamples[download.request.id]
        val speed = if (previous != null && now > previous.first &&
            download.bytesDownloaded >= previous.second) {
            ((download.bytesDownloaded - previous.second) * 1000L / (now - previous.first))
        } else 0L
        progressSamples[download.request.id] = now to download.bytesDownloaded
        entries[index] = entries[index].copy(
            state = if (finalException != null) Download.STATE_FAILED else download.state,
            percent = if (download.state == Download.STATE_COMPLETED) 100f else download.percentDownloaded,
            bytesDownloaded = download.bytesDownloaded,
            contentLength = download.contentLength,
            speedBytesPerSecond = speed,
            errorMessage = finalException?.message
        )
    }

    // Media3 progress updates do not trigger DownloadManager.Listener callbacks.
    // Poll current downloads while the download screen is visible.
    fun refreshProgress() {
        val target = manager ?: return
        target.currentDownloads.forEach { download ->
            updateEntry(download, null)
        }
    }

    private val listener = object : DownloadManager.Listener {
        override fun onDownloadChanged(manager: DownloadManager, download: Download, finalException: Exception?) {
            updateEntry(download, finalException)
        }
        override fun onDownloadRemoved(manager: DownloadManager, download: Download) {
            val replacement = runCatching { manager.downloadIndex.getDownload(download.request.id) }.getOrNull()
            if (replacement != null) return
            entries.removeAll { it.id == download.request.id }
            progressSamples.remove(download.request.id)
        }
    }

    fun initialize(context: Context) {
        if (manager != null) return
        synchronized(this) {
            if (manager != null) return
            val app = context.applicationContext
            val database = StandaloneDatabaseProvider(app)
            // Explicit downloads stay in app-private storage. Streaming cache is separate.
            val downloadDirectory = File(app.filesDir, "offline_media")
            offlineDirectory = downloadDirectory
            val downloadsCache = SimpleCache(
                downloadDirectory,
                NoOpCacheEvictor(),
                database
            )
            val playbackCache = SimpleCache(
                File(app.cacheDir, "stream_cache"),
                LeastRecentlyUsedCacheEvictor(512L * 1024L * 1024L),
                database
            )
            offlineCache = downloadsCache
            streamCache = playbackCache

            val upstream = upstreamDataSourceFactory()
            val downloadCacheFactory = CacheDataSource.Factory()
                .setCache(downloadsCache)
                .setUpstreamDataSourceFactory(upstream)
            val downloadManager = DownloadManager(
                app, database, downloadsCache, downloadCacheFactory, Executors.newFixedThreadPool(3)
            )
            downloadManager.maxParallelDownloads = 2
            downloadManager.addListener(listener)
            manager = downloadManager

            val raw = app.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
                .getString("entries", "[]")
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val id = item.getString("id")
                    val download = runCatching { downloadManager.downloadIndex.getDownload(id) }.getOrNull()
                    // Do not invent an active queue entry when the Media3 index has no task.
                    if (download == null) continue
                    entries.add(DownloadEntry(
                        id, item.getString("name"), item.getString("url"),
                        item.optString("movieName", ""),
                        item.optString("poster").takeIf { it.isNotBlank() },
                        item.optInt("episodeNumber", 0),
                        download.state, download.percentDownloaded, download.bytesDownloaded,
                        download.contentLength, 0L, null
                    ))
                }
                persist(app)
            }
        }
    }

    private fun upstreamDataSourceFactory(): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .setDefaultRequestProperties(mapOf("Referer" to "https://ysmao.cc/", "Accept" to "*/*"))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(30000)

    fun mediaSourceFactory(context: Context, offlineOnly: Boolean = false): DefaultMediaSourceFactory {
        initialize(context)
        val selectedCache = if (offlineOnly) checkNotNull(offlineCache) else checkNotNull(streamCache)
        val factory = CacheDataSource.Factory().setCache(selectedCache)
        if (!offlineOnly) factory.setUpstreamDataSourceFactory(upstreamDataSourceFactory())
        return DefaultMediaSourceFactory(factory)
    }

    fun isCompleted(id: String): Boolean {
        val entry = entries.firstOrNull { it.id == id || it.url.hashCode().toString() == id || it.url == id } ?: return false
        return entry.state == Download.STATE_COMPLETED
    }

    fun enqueue(context: Context, episode: PlayEpisode): Boolean {
        initialize(context)
        // Preserve an existing legacy hashCode ID for the same URL, if present.
        if (entries.any { it.url == episode.url }) return false
        val id = stableId(episode.url)
        if (entries.any { it.id == id }) return false
        val request = DownloadRequest.Builder(id, Uri.parse(episode.url))
            .setMimeType(if (episode.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        val target = manager ?: return false
        target.addDownload(request)
        target.resumeDownloads()
        entries.add(DownloadEntry(id, episode.name, episode.url, episode.movieName, episode.poster, episode.episodeNumber))
        persist(context)
        return true
    }

    fun pauseAll() {
        manager?.pauseDownloads()
    }

    fun resumeAll() {
        manager?.resumeDownloads()
    }

    fun retry(context: Context, entry: DownloadEntry): Boolean {
        val target = manager ?: return false
        if (entry.state != Download.STATE_FAILED) return false
        val request = DownloadRequest.Builder(entry.id, Uri.parse(entry.url))
            .setMimeType(if (entry.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        target.removeDownload(entry.id)
        target.addDownload(request)
        target.resumeDownloads()
        val index = entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) entries[index] = entry.copy(
            state = Download.STATE_QUEUED, percent = -1f, bytesDownloaded = 0L,
            contentLength = -1L, speedBytesPerSecond = 0L, errorMessage = null
        )
        persist(context)
        return true
    }

    fun remove(context: Context, entry: DownloadEntry) {
        // Media3 removes this task's cache spans from offline_media. Never delete the
        // whole cache directory: that would damage other downloads and the cache index.
        manager?.removeDownload(entry.id)
        entries.removeAll { it.id == entry.id }
        progressSamples.remove(entry.id)
        persist(context)
    }

    fun removeMany(context: Context, selectedIds: Set<String>) {
        selectedIds.toList().forEach { id ->
            val entry = entries.firstOrNull { it.id == id } ?: return@forEach
            remove(context, entry)
        }
    }

    fun storageBytes(): Long {
        val root = offlineDirectory ?: return 0L
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "未知"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        do { value /= 1024.0; unit++ } while (value >= 1024.0 && unit < units.lastIndex)
        return String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[unit])
    }

    private fun persist(context: Context) {
        val array = JSONArray()
        entries.forEach {
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)
                .put("movieName", it.movieName).put("poster", it.poster).put("episodeNumber", it.episodeNumber))
        }
        context.applicationContext.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            .edit().putString("entries", array.toString()).apply()
    }
}
