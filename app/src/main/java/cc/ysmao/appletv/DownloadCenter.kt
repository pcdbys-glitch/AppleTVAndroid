package cc.ysmao.appletv

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.mutableStateListOf
import androidx.media3.common.MimeTypes
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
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
    val hlsSegmentsCompleted: Int = 0,
    val hlsSegmentsTotal: Int = 0,
    val errorMessage: String? = null,
    val movieId: Int = 0
)

object OfflineDownloads {
    val entries = mutableStateListOf<DownloadEntry>()
    @Volatile private var manager: DownloadManager? = null
    @Volatile private var downloadPermissionGranted: Boolean = false
    @Volatile private var appContext: Context? = null
    // Distinct from a task the user paused manually (stop reason 1).
    private const val AUTOMATIC_STOP_REASON = 2
    @Volatile var isPausedByUser: Boolean = false
        private set
    @Volatile private var offlineCache: SimpleCache? = null
    @Volatile private var streamCache: SimpleCache? = null
    @Volatile private var offlineDirectory: File? = null
    private val progressSamples = mutableMapOf<String, Pair<Long, Long>>()
    private data class HlsSegmentRef(val cacheKey: String, val position: Long = 0L, val length: Long = -1L)
    private val segmentRefs = mutableMapOf<String, List<HlsSegmentRef>>()
    private val segmentScanRunning = mutableSetOf<String>()
    private val segmentCountRunning = mutableSetOf<String>()
    private val segmentScanLastAttempt = mutableMapOf<String, Long>()
    private val segmentExecutor = Executors.newSingleThreadExecutor()
    private val segmentLock = Any()

    private fun stableId(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun updateEntry(download: Download, finalException: Exception?) {
        val index = entries.indexOfFirst { it.id == download.request.id }
        if (index < 0) return
        val now = SystemClock.elapsedRealtime()
        val previous = progressSamples[download.request.id]
        val elapsed = if (previous != null) now - previous.first else 0L
        val delta = if (previous != null) download.bytesDownloaded - previous.second else 0L
        val oldSpeed = entries[index].speedBytesPerSecond
        val speed = when {
            download.state != Download.STATE_DOWNLOADING -> 0L
            previous == null -> 0L
            elapsed >= 500L && delta > 0L -> {
                val instant = delta * 1000L / elapsed
                if (oldSpeed > 0L) (oldSpeed * 0.55 + instant * 0.45).toLong() else instant
            }
            elapsed >= 1800L -> 0L
            else -> oldSpeed
        }
        if (previous == null || elapsed >= 500L) {
            progressSamples[download.request.id] = now to download.bytesDownloaded
        }
        entries[index] = entries[index].copy(
            state = if (finalException != null) Download.STATE_FAILED else download.state,
            percent = if (download.state == Download.STATE_COMPLETED) 100f else download.percentDownloaded,
            bytesDownloaded = download.bytesDownloaded,
            contentLength = download.contentLength,
            speedBytesPerSecond = speed,
            hlsSegmentsCompleted = if (download.state == Download.STATE_COMPLETED)
                entries[index].hlsSegmentsTotal else entries[index].hlsSegmentsCompleted,
            errorMessage = finalException?.message
        )
        if (download.state == Download.STATE_COMPLETED || download.state == Download.STATE_FAILED ||
            download.state == Download.STATE_REMOVING) {
            progressSamples.remove(download.request.id)
            synchronized(segmentLock) {
                segmentRefs.remove(download.request.id)
                segmentScanLastAttempt.remove(download.request.id)
            }
        }
    }

    // Media3 progress changes do not trigger DownloadManager.Listener callbacks.
    // Poll byte-level progress and inspect HLS cache spans for fully cached segments.
    fun refreshProgress() {
        val target = manager ?: return
        target.currentDownloads.forEach { download -> updateEntry(download, null) }
        entries.toList().filter { it.state == Download.STATE_DOWNLOADING && it.url.contains(".m3u8", ignoreCase = true) }.forEach { entry ->
            ensureHlsSegmentIndex(entry)
            refreshHlsSegmentCount(entry.id)
        }
    }

    private fun fetchPlaylist(url: String): Pair<String, List<String>>? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            setRequestProperty("Referer", "https://ysmao.cc/")
            setRequestProperty("Accept", "*/*")
        }
        return try {
            // Playlist text is untrusted input. Bound both retained text and line count
            // so a malformed manifest cannot grow the app heap without limit.
            val lines = mutableListOf<String>()
            var totalChars = 0
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (lines.size < 30_000) {
                    val line = reader.readLine() ?: break
                    totalChars += line.length
                    if (totalChars > 2 * 1024 * 1024) break
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) lines.add(trimmed)
                }
            }
            connection.url.toString() to lines
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun resolveHlsSegments(
        playlistUrl: String,
        visited: MutableSet<String>,
        output: MutableSet<HlsSegmentRef>,
        depth: Int = 0
    ) {
        if (depth > 4 || !visited.add(playlistUrl)) return
        val fetched = fetchPlaylist(playlistUrl) ?: return
        val baseUrl = fetched.first
        val lines = fetched.second
        fun resolve(raw: String): String = runCatching { URL(URL(baseUrl), raw.trim()).toString() }.getOrDefault(raw.trim())

        val variantUrls = mutableListOf<String>()
        val audioUrls = mutableListOf<String>()
        var expectingVariant = false
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF", true)) {
                expectingVariant = true
            } else if (expectingVariant && !line.startsWith("#")) {
                variantUrls.add(resolve(line))
                expectingVariant = false
            }
            // Match Media3 HlsDownloader.mediaPlaylistUrls: variants and audio renditions.
            // Subtitle playlists are not included in its offline segment set.
            if (line.startsWith("#EXT-X-MEDIA:", true) && line.contains("TYPE=AUDIO", true)) {
                val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                if (!uri.isNullOrBlank()) audioUrls.add(resolve(uri))
            }
        }
        if (variantUrls.isNotEmpty() || audioUrls.isNotEmpty()) {
            (variantUrls + audioUrls).distinct().forEach { resolveHlsSegments(it, visited, output, depth + 1) }
            return
        }

        var pendingRangeLength = -1L
        var pendingRangeOffset = -1L
        val previousRangeEnd = mutableMapOf<String, Long>()
        for (line in lines) {
            if (output.size >= 20_000) break
            if (line.startsWith("#EXT-X-BYTERANGE:", true)) {
                val parts = line.substringAfter(':').trim().split("@", limit = 2)
                pendingRangeLength = parts[0].toLongOrNull() ?: -1L
                pendingRangeOffset = parts.getOrNull(1)?.toLongOrNull() ?: -1L
            } else if (!line.startsWith("#")) {
                val segmentUrl = resolve(line)
                val rangeLength = pendingRangeLength
                val rangeOffset = if (rangeLength > 0L) {
                    if (pendingRangeOffset >= 0L) pendingRangeOffset else previousRangeEnd[segmentUrl] ?: 0L
                } else 0L
                if (rangeLength > 0L) previousRangeEnd[segmentUrl] = rangeOffset + rangeLength
                output.add(HlsSegmentRef(segmentUrl, rangeOffset, rangeLength))
                pendingRangeLength = -1L
                pendingRangeOffset = -1L
            }
        }
    }

    private fun ensureHlsSegmentIndex(entry: DownloadEntry) {
        synchronized(segmentLock) {
            if (segmentRefs.containsKey(entry.id) || entry.id in segmentScanRunning) return
            if (SystemClock.elapsedRealtime() - (segmentScanLastAttempt[entry.id] ?: 0L) < 30000L) return
            segmentScanRunning.add(entry.id)
            segmentScanLastAttempt[entry.id] = SystemClock.elapsedRealtime()
        }
        segmentExecutor.execute {
            val refs = linkedSetOf<HlsSegmentRef>()
            resolveHlsSegments(entry.url, mutableSetOf(), refs)
            synchronized(segmentLock) {
                segmentScanRunning.remove(entry.id)
                val stillDownloading = entries.any {
                    it.id == entry.id && it.state == Download.STATE_DOWNLOADING
                }
                if (refs.isNotEmpty() && stillDownloading) segmentRefs[entry.id] = refs.toList()
            }
            refreshHlsSegmentCount(entry.id)
        }
    }

    private fun refreshHlsSegmentCount(id: String) {
        val refs = synchronized(segmentLock) {
            if (id in segmentCountRunning) return
            segmentRefs[id]?.also { segmentCountRunning.add(id) }
        } ?: return
        val cache = offlineCache ?: run {
            synchronized(segmentLock) { segmentCountRunning.remove(id) }
            return
        }
        segmentExecutor.execute {
            try {
                val completed = refs.count { segment ->
                    runCatching {
                        val length = if (segment.length > 0L) segment.length
                        else ContentMetadata.getContentLength(cache.getContentMetadata(segment.cacheKey))
                        length > 0L && cache.isCached(segment.cacheKey, segment.position, length)
                    }.getOrDefault(false)
                }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    val index = entries.indexOfFirst { it.id == id }
                    if (index >= 0) {
                        val old = entries[index]
                        entries[index] = old.copy(
                            hlsSegmentsCompleted = if (old.state == Download.STATE_COMPLETED) refs.size else completed,
                            hlsSegmentsTotal = refs.size
                        )
                    }
                }
            } finally {
                synchronized(segmentLock) { segmentCountRunning.remove(id) }
            }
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
            synchronized(segmentLock) {
                segmentRefs.remove(download.request.id)
                segmentScanLastAttempt.remove(download.request.id)
            }
        }
    }

    fun initialize(context: Context) {
        if (manager != null) return
        synchronized(this) {
            if (manager != null) return
            val app = context.applicationContext
            appContext = app
            val prefs = app.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            isPausedByUser = prefs.getBoolean("paused_by_user", false)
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
                LeastRecentlyUsedCacheEvictor(256L * 1024L * 1024L),
                database
            )
            offlineCache = downloadsCache
            streamCache = playbackCache

            val upstream = upstreamDataSourceFactory()
            val downloadCacheFactory = CacheDataSource.Factory()
                .setCache(downloadsCache)
                .setUpstreamDataSourceFactory(upstream)
            val downloadManager = DownloadManager(
                app, database, downloadsCache, downloadCacheFactory, Executors.newFixedThreadPool(4)
            )
            val savedParallelCount = prefs.getInt("max_parallel_downloads", 2)
            downloadManager.maxParallelDownloads = if (savedParallelCount <= 0) Int.MAX_VALUE else savedParallelCount.coerceIn(1, 4)
            downloadManager.addListener(listener)
            // Media3 may restore queued work from its index on process start.
            // Hold the queue until the app has revalidated server-side permission.
            downloadManager.pauseDownloads()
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
                        download.contentLength, 0L, 0, 0, null, item.optInt("movieId", 0)
                    ))
                }
                persist(app)
            }
            // DownloadService resumes the manager when it is recreated. Persist a distinct
            // stop reason before handing the manager to it until the app revalidates permission.
            setAutomaticStop(downloadManager, true)
        }
    }

    internal fun downloadManager(context: Context): DownloadManager {
        initialize(context)
        return checkNotNull(manager)
    }

    private fun setAutomaticStop(target: DownloadManager, stop: Boolean) {
        runCatching {
            target.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    val download = cursor.download
                    if (download.state == Download.STATE_COMPLETED ||
                        download.state == Download.STATE_FAILED ||
                        download.state == Download.STATE_REMOVING) continue
                    if (stop && download.stopReason == Download.STOP_REASON_NONE) {
                        target.setStopReason(download.request.id, AUTOMATIC_STOP_REASON)
                    } else if (!stop && download.stopReason == AUTOMATIC_STOP_REASON) {
                        target.setStopReason(download.request.id, Download.STOP_REASON_NONE)
                    }
                }
            }
        }
    }

    private fun startServiceIfNeeded(target: DownloadManager) {
        val app = appContext ?: return
        if (!downloadPermissionGranted || isPausedByUser) return
        val pending = runCatching {
            target.downloadIndex.getDownloads().use { cursor ->
                var found = false
                while (cursor.moveToNext()) {
                    val d = cursor.download
                    if (d.state != Download.STATE_COMPLETED && d.state != Download.STATE_FAILED &&
                        d.state != Download.STATE_REMOVING) { found = true; break }
                }
                found
            }
        }.getOrDefault(false)
        if (pending) runCatching {
            DownloadService.startForeground(app, OfflineDownloadService::class.java)
        }
    }

    private fun upstreamDataSourceFactory(): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .setDefaultRequestProperties(mapOf("Referer" to "https://ysmao.cc/", "Accept" to "*/*"))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(30000)

    /** Clears only online playback cache; offline downloads are stored in a separate SimpleCache. */
    fun clearPlaybackCache(context: Context? = null): Boolean {
        val cache = streamCache
        if (cache == null) {
            val appContext = context?.applicationContext ?: return false
            return runCatching { File(appContext.cacheDir, "stream_cache").deleteRecursively(); true }
                .getOrDefault(false)
        }
        return runCatching {
            cache.keys.toList().forEach { key -> cache.removeResource(key) }
            true
        }.getOrDefault(false)
    }

    fun mediaSourceFactory(context: Context, offlineOnly: Boolean = false): DefaultMediaSourceFactory {
        initialize(context)
        val selectedCache = if (offlineOnly) checkNotNull(offlineCache) else checkNotNull(streamCache)
        val factory = CacheDataSource.Factory().setCache(selectedCache)
        if (!offlineOnly) factory.setUpstreamDataSourceFactory(upstreamDataSourceFactory())
        val mediaSourceFactory = DefaultMediaSourceFactory(factory)
        if (!offlineOnly) {
            // Bounded retries with Media3's backoff; offline playback remains untouched.
            mediaSourceFactory.setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))
        }
        return mediaSourceFactory
    }

    fun isCompleted(id: String): Boolean {
        val entry = entries.firstOrNull { it.id == id || it.url.hashCode().toString() == id || it.url == id } ?: return false
        return entry.state == Download.STATE_COMPLETED
    }

    fun enqueue(context: Context, episode: PlayEpisode): Boolean {
        initialize(context)
        if (!downloadPermissionGranted) return false
        // Preserve an existing legacy hashCode ID for the same URL, if present.
        if (entries.any { it.url == episode.url }) return false
        val id = stableId(episode.url)
        if (entries.any { it.id == id }) return false
        val request = DownloadRequest.Builder(id, Uri.parse(episode.url))
            .setMimeType(if (episode.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        val target = manager ?: return false
        val entry = DownloadEntry(id, episode.name, episode.url, episode.movieName, episode.poster, episode.episodeNumber, movieId = episode.movieId)
        entries.add(entry)
        persist(context)
        val added = runCatching {
            if (isPausedByUser) {
                target.addDownload(request, AUTOMATIC_STOP_REASON)
            } else {
                DownloadService.sendAddDownload(context.applicationContext, OfflineDownloadService::class.java, request, true)
            }
        }.isSuccess
        if (!added) {
            entries.removeAll { it.id == id }
            persist(context)
        }
        return added
    }

    // Per-task stop reason preserves the task's existing cached media segments.
    fun pause(entry: DownloadEntry) {
        manager?.setStopReason(entry.id, 1)
    }

    fun resume(entry: DownloadEntry): Boolean {
        if (!downloadPermissionGranted || isPausedByUser) return false
        val target = manager ?: return false
        target.setStopReason(entry.id, Download.STOP_REASON_NONE)
        target.resumeDownloads()
        startServiceIfNeeded(target)
        return true
    }

    fun maxParallelDownloads(): Int {
        val appManager = manager ?: return 2
        return if (appManager.maxParallelDownloads == Int.MAX_VALUE) -1
            else appManager.maxParallelDownloads.coerceIn(1, 4)
    }

    fun setMaxParallelDownloads(context: Context, count: Int) {
        val normalized = if (count <= 0) -1 else count.coerceIn(1, 4)
        context.applicationContext.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            .edit().putInt("max_parallel_downloads", normalized).apply()
        manager?.maxParallelDownloads = if (normalized < 0) Int.MAX_VALUE else normalized
    }

    fun pauseAll() {
        isPausedByUser = true
        appContext?.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("paused_by_user", true)?.apply()
        manager?.let { target ->
            setAutomaticStop(target, true)
            target.pauseDownloads()
        }
    }

    fun setDownloadPermissionAllowed(allowed: Boolean) {
        if (downloadPermissionGranted == allowed) return
        downloadPermissionGranted = allowed
        manager?.let { target ->
            val canRun = allowed && !isPausedByUser
            setAutomaticStop(target, !canRun)
            if (canRun) {
                target.resumeDownloads()
                startServiceIfNeeded(target)
            } else target.pauseDownloads()
        }
    }

    fun resumeAll() {
        if (!downloadPermissionGranted) return
        isPausedByUser = false
        appContext?.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            ?.edit()?.putBoolean("paused_by_user", false)?.apply()
        manager?.let { target ->
            setAutomaticStop(target, false)
            target.resumeDownloads()
            startServiceIfNeeded(target)
        }
    }

    fun retry(context: Context, entry: DownloadEntry): Boolean {
        if (!downloadPermissionGranted) return false
        val target = manager ?: return false
        if (entry.state != Download.STATE_FAILED) return false
        val request = DownloadRequest.Builder(entry.id, Uri.parse(entry.url))
            .setMimeType(if (entry.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        target.removeDownload(entry.id)
        target.addDownload(request, if (isPausedByUser) AUTOMATIC_STOP_REASON else Download.STOP_REASON_NONE)
        if (!isPausedByUser) {
            target.resumeDownloads()
            startServiceIfNeeded(target)
        }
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
                .put("movieName", it.movieName).put("poster", it.poster).put("episodeNumber", it.episodeNumber).put("movieId", it.movieId))
        }
        context.applicationContext.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            .edit().putString("entries", array.toString()).apply()
    }
}
