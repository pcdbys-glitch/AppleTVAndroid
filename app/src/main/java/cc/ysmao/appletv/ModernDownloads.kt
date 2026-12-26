package cc.ysmao.appletv

import android.content.Context
import android.media.AudioManager
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ModernDownloads(listState: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit, onRetry: (DownloadEntry) -> Unit, onPlay: (PlayEpisode) -> Unit) {
    val context = LocalContext.current
    val entries = OfflineDownloads.entries
    val detailListState = rememberLazyListState()
    fun movieKey(entry: DownloadEntry) = if (entry.movieId > 0) "id:${entry.movieId}" else "legacy:${entry.movieName.ifBlank { entry.name }}:${entry.poster.orEmpty()}"
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var manageMode by remember { mutableStateOf(false) }
    var downloadFilter by remember { mutableIntStateOf(0) }
    var selectedMovieKey by remember { mutableStateOf<String?>(null) }
    val scopedEntries = entries.filter { selectedMovieKey == null || movieKey(it) == selectedMovieKey }
    BackHandler(selectedMovieKey != null) { selectedMovieKey = null; manageMode = false; selectedIds = emptySet() }
    var confirmDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var storageBytes by remember { mutableStateOf(OfflineDownloads.storageBytes()) }
    var downloadsPaused by remember { mutableStateOf(OfflineDownloads.isPausedByUser) }
    var parallelMenuExpanded by remember { mutableStateOf(false) }
    var maxParallelDownloads by remember { mutableIntStateOf(OfflineDownloads.maxParallelDownloads()) }
    LaunchedEffect(Unit) {
        var refreshCount = 0
        while (true) {
            OfflineDownloads.refreshProgress()
            if (refreshCount % 10 == 0) storageBytes = withContext(Dispatchers.IO) { OfflineDownloads.storageBytes() }
            refreshCount++
            delay(1000)
        }
    }
    LaunchedEffect(entries.map { it.id to it.state }) { storageBytes = withContext(Dispatchers.IO) { OfflineDownloads.storageBytes() } }
    Column(Modifier.fillMaxSize().background(ModernBg).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (selectedMovieKey != null) { selectedMovieKey = null; manageMode = false; selectedIds = emptySet() } else onBack() }) { Icon(Icons.Default.ArrowBack, "返回") }
            Text(if (selectedMovieKey == null) "离线下载" else entries.firstOrNull { (if (it.movieId > 0) "id:${it.movieId}" else "legacy:${it.movieName.ifBlank { it.name }}:${it.poster.orEmpty()}") == selectedMovieKey }?.let { it.movieName.ifBlank { it.name } } ?: "下载详情", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(
                    onClick = { parallelMenuExpanded = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("同时下载", color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(3.dp))
                    Text(if (maxParallelDownloads < 0) "全部" else "$maxParallelDownloads", color = ModernAccent,
                        fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.ArrowDropDown, null, tint = ModernMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = parallelMenuExpanded,
                    onDismissRequest = { parallelMenuExpanded = false }
                ) {
                    listOf(1, 2, 3, 4, -1).forEach { count ->
                        DropdownMenuItem(
                            text = { Text(if (count < 0) "全部" else "$count 个") },
                            onClick = {
                                OfflineDownloads.setMaxParallelDownloads(context, count)
                                maxParallelDownloads = count
                                parallelMenuExpanded = false
                            },
                            trailingIcon = {
                                if (maxParallelDownloads == count) Icon(Icons.Default.Check, null, tint = ModernAccent)
                            }
                        )
                    }
                }
            }
            TextButton(onClick = {
                manageMode = !manageMode
                selectedIds = emptySet()
            }) { Text(if (manageMode) "完成" else "管理", color = ModernAccent) }
        }
        if (manageMode) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { selectedIds = scopedEntries.map { it.id }.toSet() }) { Text("全选") }
                TextButton(onClick = {
                    selectedIds = scopedEntries.map { it.id }.filterNot { it in selectedIds }.toSet()
                }) { Text("反选") }
                Text("已选 ${selectedIds.size} 项", color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = { confirmDeleteIds = selectedIds }) {
                    Text("删除", color = Color(0xFFD14D54))
                }
            }
        }
        if (selectedMovieKey == null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("下载完成后可直接离线观看", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                Text("本地占用约 " + OfflineDownloads.formatBytes(storageBytes),
                    color = ModernMuted, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = {
                if (downloadsPaused) {
                    OfflineDownloads.resumeAll()
                } else {
                    OfflineDownloads.pauseAll()
                }
                downloadsPaused = OfflineDownloads.isPausedByUser
            }) {
                Icon(if (downloadsPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, modifier = Modifier.size(17.dp))
                Text(if (downloadsPaused) "全部继续" else "全部暂停")
            }
        }
        Spacer(Modifier.height(12.dp))
        if (selectedMovieKey == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("全部", "下载中", "已完成", "失败").forEachIndexed { index, label ->
                TextButton(onClick = { downloadFilter = index }) {
                    Text(label, color = if (downloadFilter == index) ModernAccent else ModernMuted)
                }
            }
        }
        val filteredEntries = scopedEntries.filter {
            when (if (selectedMovieKey != null) 0 else downloadFilter) {
                1 -> it.state != androidx.media3.exoplayer.offline.Download.STATE_COMPLETED && it.state != androidx.media3.exoplayer.offline.Download.STATE_FAILED
                2 -> it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
                3 -> it.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED
                else -> true
            }
        }
        if (filteredEntries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无下载任务", color = ModernMuted)
        } else {
            val grouped = filteredEntries.groupBy { movieKey(it) }
            if (selectedMovieKey == null) {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(grouped.keys.toList(), key = { it }) { group ->
                        val episodes = grouped[group].orEmpty()
                        val allEpisodes = entries.filter { movieKey(it) == group }
                        val first = episodes.first()
                        val movie = first.movieName.ifBlank { first.name }
                        val completedCount = allEpisodes.count { it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED }
                        val activeCount = allEpisodes.count { it.state == androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING }
                        val failedCount = allEpisodes.count { it.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED }
                        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp))
                            .clickable { selectedMovieKey = group; manageMode = false; selectedIds = emptySet() }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (manageMode) Checkbox(checked = episodes.all { it.id in selectedIds }, onCheckedChange = { checked ->
                                val ids = episodes.map { it.id }.toSet()
                                selectedIds = if (checked) selectedIds + ids else selectedIds - ids
                            })
                            AsyncImage(posterUrl(first.poster), movie, Modifier.size(76.dp, 104.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(movie, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(if (completedCount == allEpisodes.size) "已下载 $completedCount 集" else "已完成 $completedCount / ${allEpisodes.size} 集",
                                    color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                                if (activeCount > 0 || failedCount > 0) Text(listOfNotNull(if (activeCount > 0) "$activeCount 集下载中" else null, if (failedCount > 0) "$failedCount 集失败" else null).joinToString(" · "),
                                    color = if (failedCount > 0) Color(0xFFB54747) else ModernAccent, style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Default.ChevronRight, "进入下载详情", tint = ModernMuted)
                        }
                    }
                }
            } else {
                val episodes = grouped[selectedMovieKey].orEmpty()
                val movie = episodes.first()
                LazyColumn(state = detailListState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(posterUrl(movie.poster), movie.movieName, Modifier.size(84.dp, 112.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(14.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(movie.movieName.ifBlank { movie.name }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text("已下载 " + episodes.count { it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED } + " / " + episodes.size + " 集", color = ModernMuted)
                                Text("占用约 " + OfflineDownloads.formatBytes(episodes.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }), color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    items(episodes, key = { it.id }) { entry ->
                var menuOpen by remember { mutableStateOf(false) }
                val completed = entry.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
                val failed = entry.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED
                val percentKnown = entry.percent >= 0f && entry.percent.isFinite()
                val percent = if (completed) 100f else entry.percent.coerceIn(0f, 100f)
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(14.dp))
                    .then(if (manageMode) Modifier.clickable { selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id } else Modifier.combinedClickable(
                        onClick = {
                            when {
                                completed -> onPlay(PlayEpisode(entry.name, entry.url, entry.movieName, entry.poster, entry.episodeNumber, entry.movieId))
                                failed -> onRetry(entry)
                                entry.state == androidx.media3.exoplayer.offline.Download.STATE_STOPPED -> OfflineDownloads.resume(entry)
                                else -> OfflineDownloads.pause(entry)
                            }
                        },
                        onLongClick = { manageMode = true; selectedIds = setOf(entry.id) }
                    ))
                    .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (manageMode) Checkbox(checked = entry.id in selectedIds, onCheckedChange = { checked ->
                        selectedIds = if (checked) selectedIds + entry.id else selectedIds - entry.id
                    })
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        if (completed) Text("已下载 · " + OfflineDownloads.formatBytes(entry.bytesDownloaded.coerceAtLeast(0L)), color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        if (!completed) {
                            Text(when (entry.state) {
                                androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING -> "下载中"
                                androidx.media3.exoplayer.offline.Download.STATE_QUEUED -> "等待下载"
                                androidx.media3.exoplayer.offline.Download.STATE_STOPPED -> "已暂停"
                                androidx.media3.exoplayer.offline.Download.STATE_FAILED -> "下载失败"
                                else -> "处理中"
                            }, color = if (failed) Color(0xFFB54747) else ModernMuted, style = MaterialTheme.typography.labelSmall)
                            if (entry.state == androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING) {
                                val fraction = if (entry.hlsSegmentsTotal > 0) (entry.hlsSegmentsCompleted.toFloat() / entry.hlsSegmentsTotal).coerceIn(0f, 1f) else if (percentKnown) percent / 100f else -1f
                                if (fraction >= 0f) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(if (entry.speedBytesPerSecond > 0) OfflineDownloads.formatBytes(entry.speedBytesPerSecond) + "/s" else "正在准备下载", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (!manageMode) {
                        if (completed) Icon(Icons.Default.CheckCircle, "已下载", tint = ModernAccent, modifier = Modifier.size(20.dp))
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "更多操作", tint = ModernMuted) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (!completed) DropdownMenuItem(
                                    text = { Text(if (failed) "重新下载" else if (entry.state == androidx.media3.exoplayer.offline.Download.STATE_STOPPED) "继续下载" else "暂停下载") },
                                    onClick = {
                                        menuOpen = false
                                        when {
                                            failed -> onRetry(entry)
                                            entry.state == androidx.media3.exoplayer.offline.Download.STATE_STOPPED -> OfflineDownloads.resume(entry)
                                            else -> OfflineDownloads.pause(entry)
                                        }
                                    }
                                )
                                DropdownMenuItem(text = { Text("删除下载", color = Color(0xFFD14D54)) }, onClick = { menuOpen = false; confirmDeleteIds = setOf(entry.id) })
                            }
                        }
                    }
                }
            }
            }
        }
    }
    }
    val deleteIds = confirmDeleteIds
    if (deleteIds != null) {
        val bytes = entries.filter { it.id in deleteIds }.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
        AlertDialog(
            onDismissRequest = { confirmDeleteIds = null },
            title = { Text("删除下载内容？") },
            text = { Text("将删除所选 " + deleteIds.size + " 个下载任务及其对应本地缓存。已下载约 " +
                OfflineDownloads.formatBytes(bytes) + "，实际释放空间以缓存清理结果为准。") },
            confirmButton = { TextButton(onClick = {
                OfflineDownloads.removeMany(context, deleteIds)
                selectedIds = selectedIds - deleteIds
                confirmDeleteIds = null
            }) { Text("确认删除", color = Color(0xFFD14D54)) } },
            dismissButton = { TextButton(onClick = { confirmDeleteIds = null }) { Text("取消") } }
        )
    }
}
