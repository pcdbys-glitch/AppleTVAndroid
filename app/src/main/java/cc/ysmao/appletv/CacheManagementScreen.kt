package cc.ysmao.appletv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CacheUsage(
    val imageBytes: Long = 0L,
    val streamBytes: Long = 0L,
    val dataBytes: Long = 0L,
    val otherBytes: Long = 0L,
    val downloadBytes: Long = 0L
) {
    val totalBytes: Long get() = imageBytes + streamBytes + dataBytes + otherBytes
}

object CacheMaintenance {
    private const val MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    private const val STREAM_CACHE_DIR = "stream_cache"
    private const val IMAGE_CACHE_DIR = "image_cache"

    private fun File.byteSize(): Long =
        if (!exists()) 0L else if (isFile) length() else listFiles()?.sumOf { it.byteSize() } ?: 0L

    fun usage(context: Context): CacheUsage {
        val cache = context.cacheDir
        val image = File(cache, IMAGE_CACHE_DIR).byteSize()
        val stream = File(cache, STREAM_CACHE_DIR).byteSize()
        val dataFile = File(context.applicationInfo.dataDir, "shared_prefs/home_cache.xml")
        val other = cache.listFiles()?.filter { it.name != IMAGE_CACHE_DIR && it.name != STREAM_CACHE_DIR }
            ?.sumOf { it.byteSize() } ?: 0L
        val downloads = File(context.filesDir, "offline_media").byteSize()
        return CacheUsage(imageBytes = image, streamBytes = stream, dataBytes = dataFile.length(), otherBytes = other, downloadBytes = downloads)
    }

    /** Seven-day age cleanup. The bounded playback cache is managed by Media3's LRU evictor. */
    fun cleanupExpiredFiles(context: Context, now: Long = System.currentTimeMillis()) {
        val root = context.cacheDir
        root.listFiles()?.filter { it.name != STREAM_CACHE_DIR }?.forEach { child ->
            pruneOldFiles(child, now)
        }
    }

    private fun pruneOldFiles(file: File, now: Long) {
        if (!file.exists()) return
        if (file.isFile) {
            if (file.lastModified() > 0L && now - file.lastModified() > MAX_AGE_MS) file.delete()
            return
        }
        file.listFiles()?.forEach { pruneOldFiles(it, now) }
        if (file.isDirectory && file.listFiles().isNullOrEmpty()) file.delete()
    }

    fun clearTemporary(context: Context) {
        // Only catalogue snapshots and app cache files are removed. User downloads live
        // under filesDir/offline_media and are intentionally outside this cleanup path.
        context.getSharedPreferences("home_cache", Context.MODE_PRIVATE).edit().clear().apply()
        context.cacheDir.listFiles()?.filter { it.name != STREAM_CACHE_DIR }?.forEach { it.deleteRecursively() }
    }

    fun format(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

@Composable
fun ModernCacheManagementPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf(CacheMaintenance.usage(context)) }
    var cleaning by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var showStreamConfirm by remember { mutableStateOf(false) }
    var clearingStream by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    fun refresh() { usage = CacheMaintenance.usage(context) }

    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F7F9))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color(0xFF20242B))
            }
            Text("缓存管理", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("当前缓存占用", color = Color(0xFF687383), style = MaterialTheme.typography.bodySmall)
            Text(CacheMaintenance.format(usage.totalBytes), color = Color(0xFF202B39),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
            Text("临时缓存合计；已下载视频单独统计，不计入此合计。",
                color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Image, null, tint = Color(0xFF2878D0))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("图片缓存", color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold)
                    Text("超过 7 天未更新的图片缓存自动清理", color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
                }
                Text(CacheMaintenance.format(usage.imageBytes), color = Color(0xFF59616B))
            }
            HorizontalDivider(color = Color(0xFFF0F2F5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, null, tint = Color(0xFF2878D0))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("播放缓冲缓存", color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold)
                    Text("自动按最近使用情况管理，容量上限 256 MB", color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
                }
                Text(CacheMaintenance.format(usage.streamBytes), color = Color(0xFF59616B))
            }
            TextButton(
                onClick = { showStreamConfirm = true },
                enabled = !cleaning && !clearingStream,
                modifier = Modifier.align(Alignment.End)
            ) {
                if (clearingStream) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("清理播放缓存")
            }
            HorizontalDivider(color = Color(0xFFF0F2F5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, null, tint = Color(0xFF2878D0))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("已下载视频", color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold)
                    Text("不会被普通缓存清理删除，请在下载管理中删除", color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
                }
                Text(CacheMaintenance.format(usage.downloadBytes), color = Color(0xFF59616B))
            }
            HorizontalDivider(color = Color(0xFFF0F2F5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, null, tint = Color(0xFF2878D0))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("其他临时文件", color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold)
                    Text("应用运行产生的临时文件", color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
                }
                Text(CacheMaintenance.format(usage.otherBytes), color = Color(0xFF59616B))
            }
            HorizontalDivider(color = Color(0xFFF0F2F5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CleaningServices, null, tint = Color(0xFF2878D0))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("首页与分类数据", color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold)
                    Text("数据缓存最多保留 7 天", color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
                }
                Text(CacheMaintenance.format(usage.dataBytes), color = Color(0xFF59616B))
            }
        }
        Button(
            onClick = { showConfirm = true },
            enabled = !cleaning,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2878D0))
        ) {
            if (cleaning) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else {
                Icon(Icons.Default.DeleteOutline, null)
                Spacer(Modifier.width(7.dp))
                Text("清理临时缓存")
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Color(0xFF2878D0), style = MaterialTheme.typography.bodySmall)
        Text("普通清理不会删除播放缓存、已下载视频、登录状态、会员资料、收藏或观看记录。下载视频请到下载管理中删除。",
            color = Color(0xFF8993A2), style = MaterialTheme.typography.bodySmall)
    }

    if (showStreamConfirm) AlertDialog(
        onDismissRequest = { if (!clearingStream) showStreamConfirm = false },
        title = { Text("清理播放缓存？", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
        text = { Text("只清理在线播放产生的缓冲数据，不会删除下载管理中的影片。正在播放的内容可能需要重新缓冲。", color = Color(0xFF59616B)) },
        confirmButton = {
            TextButton(
                enabled = !clearingStream,
                onClick = {
                    showStreamConfirm = false
                    clearingStream = true
                    scope.launch {
                        val success = withContext(Dispatchers.IO) { OfflineDownloads.clearPlaybackCache() }
                        refresh()
                        notice = if (success) "播放缓存已清理" else "播放缓存清理失败，请稍后重试"
                        clearingStream = false
                    }
                }
            ) { Text("确认清理", color = Color(0xFF2878D0)) }
        },
        dismissButton = { TextButton(onClick = { showStreamConfirm = false }) { Text("取消") } },
        containerColor = Color.White
    )

    if (showConfirm) AlertDialog(
        onDismissRequest = { showConfirm = false },
        title = { Text("清理临时缓存？", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
        text = { Text("将清理图片缓存和首页、分类缓存。播放缓冲缓存会继续由系统自动控制。", color = Color(0xFF59616B)) },
        confirmButton = {
            TextButton(onClick = {
                showConfirm = false
                cleaning = true
                scope.launch {
                    withContext(Dispatchers.IO) { CacheMaintenance.clearTemporary(context) }
                    refresh()
                    notice = "缓存已清理"
                    cleaning = false
                }
            }) { Text("确认清理", color = Color(0xFF2878D0)) }
        },
        dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("取消") } },
        containerColor = Color.White
    )
}
