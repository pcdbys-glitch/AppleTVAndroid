package cc.ysmao.appletv

import android.content.Context
import android.net.Uri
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
    val percent: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val contentLength: Long = -1L,
    val errorMessage: String? = null
)

object OfflineDownloads {
    val entries = mutableStateListOf<DownloadEntry>()
    @Volatile private var manager: DownloadManager? = null
    @Volatile private var offlineCache: SimpleCache? = null
    @Volatile private var streamCache: SimpleCache? = null
    private var appContext: Context? = null

    private val listener = object : DownloadManager.Listener {
        override fun onDownloadChanged(manager: DownloadManager, download: Download, finalException: Exception?) {
            val index = entries.indexOfFirst { it.id == download.request.id }
            if (index >= 0) entries[index] = entries[index].copy(
                state = if (finalException != null) Download.STATE_FAILED else download.state,
                percent = download.percentDownloaded,
                bytesDownloaded = download.bytesDownloaded,
                contentLength = download.contentLength,
                errorMessage = finalException?.message
            )
        }
        override fun onDownloadRemoved(manager: DownloadManager, download: Download) {
            entries.removeAll { it.id == download.request.id }
        }
    }

    fun initialize(context: Context) {
        if (manager != null) return
        synchronized(this) {
            if (manager != null) return
            val app = context.applicationContext
            appContext = app
            val database = StandaloneDatabaseProvider(app)
            // Keep the existing offline_media directory and its download index intact.
            // Online playback gets a separate bounded cache so LRU eviction can never
            // remove a user's explicitly downloaded episodes.
            val downloadsCache = SimpleCache(
                File(app.filesDir, "offline_media"),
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
            downloadManager.maxParallelDownloads = 3
            downloadManager.addListener(listener)
            manager = downloadManager

            val raw = app.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE).getString("entries", "[]")
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val id = item.getString("id")
                    val download = runCatching { downloadManager.downloadIndex.getDownload(id) }.getOrNull()
                    entries.add(DownloadEntry(
                        id, item.getString("name"), item.getString("url"),
                        item.optString("movieName", ""), item.optString("poster").takeIf { it.isNotBlank() }, item.optInt("episodeNumber", 0),
                        download?.state ?: Download.STATE_QUEUED,
                        download?.percentDownloaded ?: 0f,
                        download?.bytesDownloaded ?: 0L,
                        download?.contentLength ?: -1L
                    ))
                }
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
        if (!offlineOnly) {
            factory.setUpstreamDataSourceFactory(upstreamDataSourceFactory())
        }
        return DefaultMediaSourceFactory(factory)
    }

    fun isCompleted(id: String): Boolean {
        val entry = entries.firstOrNull { it.id == id } ?: return false
        return entry.state == Download.STATE_COMPLETED
    }

    fun enqueue(context: Context, episode: PlayEpisode): Boolean {
        initialize(context)
        val id = episode.url.hashCode().toString()
        if (entries.any { it.id == id }) return false
        val request = DownloadRequest.Builder(id, Uri.parse(episode.url))
            .setMimeType(if (episode.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        manager?.addDownload(request)
        manager?.resumeDownloads()
        entries.add(DownloadEntry(id, episode.name, episode.url, episode.movieName, episode.poster, episode.episodeNumber))
        persist(context)
        return true
    }

    fun remove(context: Context, entry: DownloadEntry) {
        manager?.removeDownload(entry.id)
        entries.removeAll { it.id == entry.id }
        persist(context)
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
