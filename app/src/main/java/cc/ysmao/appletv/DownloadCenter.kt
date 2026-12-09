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
import java.io.File
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

data class DownloadEntry(val id: String, val name: String, val url: String)

object OfflineDownloads {
    val entries = mutableStateListOf<DownloadEntry>()
    @Volatile private var manager: DownloadManager? = null

    fun initialize(context: Context) {
        if (manager != null) return
        synchronized(this) {
            if (manager != null) return
            val app = context.applicationContext
            val database = StandaloneDatabaseProvider(app)
            val cache = SimpleCache(File(app.cacheDir, "offline_media"), NoOpCacheEvictor(), database)
            val cacheFactory = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
            manager = DownloadManager(app, database, cache, cacheFactory, Executors.newFixedThreadPool(2))
            val raw = app.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE).getString("entries", "[]")
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    entries.add(DownloadEntry(item.getString("id"), item.getString("name"), item.getString("url")))
                }
            }
        }
    }

    fun enqueue(context: Context, episode: PlayEpisode): Boolean {
        initialize(context)
        val id = episode.url.hashCode().toString()
        if (entries.any { it.id == id }) return false
        val request = DownloadRequest.Builder(id, Uri.parse(episode.url))
            .setMimeType(if (episode.url.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        manager?.addDownload(request)
        val entry = DownloadEntry(id, episode.name, episode.url)
        entries.add(entry)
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
            array.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url))
        }
        context.applicationContext.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE)
            .edit().putString("entries", array.toString()).apply()
    }
}
