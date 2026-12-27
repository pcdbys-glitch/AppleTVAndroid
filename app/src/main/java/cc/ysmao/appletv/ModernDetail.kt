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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModernDetail(
    movie: Movie, vm: MovieViewModel, permissionGranted: Boolean? = null, offlineEpisode: PlayEpisode? = null,
    onBack: () -> Unit, onDownload: (PlayEpisode) -> Unit,
    resumeHistory: WatchHistoryEntry? = null,
    onResumeHistoryHandled: () -> Unit = {},
    onLogin: () -> Unit
) {
    val detail by vm.detail.collectAsState()
    val homeState by vm.state.collectAsState()
    LaunchedEffect(movie.vodId, movie.vodName, offlineEpisode?.url, permissionGranted) {
        if (offlineEpisode == null && permissionGranted != null) {
            // Wait for the playback permission result before loading detail data.
            // Otherwise the unauthorised detail response may briefly contain no routes.
            vm.loadDetail(movie.vodId, movie.vodName, includePlaybackData = permissionGranted)
        }
    }
    // A shared ViewModel can briefly expose the previous movie while the next detail request starts.
    // Never let another movie's detail payload drive this page or its player lifecycle.
    val data = detail.movie?.takeIf { it.vodId == movie.vodId } ?: movie
    val context = LocalContext.current
    val detailListState = rememberLazyListState()
    val episodeGridState = rememberLazyGridState()
    val prefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorite by remember(data.vodId) { mutableStateOf(prefs.getBoolean(data.vodId.toString(), false)) }
    var sourceIndex by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableIntStateOf(0) }
    var descending by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var expanded by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var showMovieInfo by remember(data.vodId, adConfig) { mutableStateOf(false) }
    var showSourceMismatch by remember { mutableStateOf(false) }
    var sourceMismatchMessage by remember { mutableStateOf("") }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadSelection by remember { mutableStateOf(setOf<String>()) }
    var loginPrompt by remember { mutableStateOf(false) }
    val sources = remember(data.vodPlayFrom, data.vodPlayUrl, CmsClient.playerRemarks, offlineEpisode?.url, OfflineDownloads.entries.toList()) {
        offlineEpisode?.let { current ->
            val completed = androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
            val localEpisodes = OfflineDownloads.entries.filter {
                it.state == completed && if (current.movieId > 0) {
                    it.movieId == current.movieId
                } else {
                    it.movieId == 0 && it.movieName.ifBlank { it.name } == current.movieName.ifBlank { current.name } && it.poster == current.poster
                }
            }.sortedBy { if (it.episodeNumber > 0) it.episodeNumber else Int.MAX_VALUE }.map {
                PlayEpisode(it.name, it.url, it.movieName, it.poster, it.episodeNumber, it.movieId)
            }
            listOf(PlaySource("离线缓存", localEpisodes.ifEmpty { listOf(current) }))
        }
            ?: parsePlaySources(data, CmsClient.playerRemarks)
    }
    val eps = sources.getOrNull(sourceIndex)?.episodes.orEmpty()
    var selectedEpisodeIndex by remember(data.vodId, offlineEpisode?.url) {
        mutableIntStateOf(if (offlineEpisode != null) eps.indexOfFirst { it.url == offlineEpisode.url }.coerceAtLeast(0) else 0)
    }
    var awaitingManualEpisodeSelection by remember(data.vodId) { mutableStateOf(false) }
    LaunchedEffect(sourceIndex, descending, selectedEpisodeIndex, eps.size) {
        if (eps.isNotEmpty()) {
            val orderedIndex = if (descending) eps.lastIndex - selectedEpisodeIndex else selectedEpisodeIndex
            if (orderedIndex >= 15) expanded = true
            val targetIndex = orderedIndex.coerceIn(0, eps.lastIndex)
            kotlinx.coroutines.yield()
            episodeGridState.animateScrollToItem((targetIndex - 4).coerceAtLeast(0))
        }
    }
    fun switchPlaybackSource(newIndex: Int) {
        if (newIndex !in sources.indices || newIndex == sourceIndex) return
        val currentEpisode = eps.getOrNull(selectedEpisodeIndex)
        val targetEpisodes = sources[newIndex].episodes
        if (currentEpisode == null) {
            sourceIndex = newIndex
            selectedEpisodeIndex = -1
            awaitingManualEpisodeSelection = true
            descending = false
            expanded = false
            sourceMismatchMessage = "已切换到「${sources[newIndex].name}」，请选择要播放的集数。"
            showSourceMismatch = true
            return
        }
        val matchedIndex = matchEpisodeIndex(currentEpisode, targetEpisodes)
        sourceIndex = newIndex
        descending = false
        expanded = false
        if (matchedIndex >= 0) {
            awaitingManualEpisodeSelection = false
            showSourceMismatch = false
            selectedEpisodeIndex = matchedIndex
        } else {
            // A different remark format must never block source switching or guess an episode.
            // Stop playback until the user explicitly chooses an episode from this source.
            awaitingManualEpisodeSelection = true
            selectedEpisodeIndex = -1
            sourceMismatchMessage = "新线路「${sources[newIndex].name}」共有 ${targetEpisodes.size} 集，与上一条线路的集数备注不同。请选择要播放的集数。"
            showSourceMismatch = true
        }
    }
    val adConfig = homeState.adConfig
    val detailSessionPrefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val detailUsername = detailSessionPrefs.getString("username", "").orEmpty()
    var detailIsVip by remember(detailUsername, adConfig) { mutableStateOf(false) }
    var detailVipChecked by remember(detailUsername, adConfig) { mutableStateOf(false) }
    LaunchedEffect(detailUsername, adConfig) {
        detailVipChecked = false
        detailIsVip = if (detailUsername.isBlank() || adConfig == null) false
            else adConfig.isAdExempt(StartupDataCache.loadMemberInfo(context, detailUsername))
        detailVipChecked = true
    }
    var lastConfirmedEpisodeIndex by remember(data.vodId) { mutableIntStateOf(0) }
    LaunchedEffect(selectedEpisodeIndex, awaitingManualEpisodeSelection) {
        if (!awaitingManualEpisodeSelection && selectedEpisodeIndex >= 0) {
            lastConfirmedEpisodeIndex = selectedEpisodeIndex
        }
    }
    // A pending manual selection is not an episode change. Keep the last confirmed
    // ad/player key stable until the user actually chooses an episode.
    val adEpisodeKey = if (adConfig?.prerollEachEpisode == 1) {
        if (awaitingManualEpisodeSelection || selectedEpisodeIndex < 0) lastConfirmedEpisodeIndex
        else selectedEpisodeIndex
    } else 0
    var preRollComplete by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) {
        mutableStateOf(offlineEpisode != null)
    }
    var preRollStarted by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) { mutableStateOf(false) }
    var preRollReleasePending by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) { mutableStateOf(false) }
    var memberIsVip by remember(data.vodId, adConfig) { mutableStateOf(false) }
    var vipStatusLoaded by remember(data.vodId, adConfig) { mutableStateOf(false) }
    LaunchedEffect(adConfig) {
        val cfg = adConfig
        memberIsVip = false
        vipStatusLoaded = cfg == null || !cfg.hasAdExemptions()
        if (cfg != null && cfg.hasAdExemptions()) {
            val username = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE).getString("username", "").orEmpty()
            memberIsVip = cfg.isAdExempt(StartupDataCache.loadMemberInfo(context, username))
            vipStatusLoaded = true
        }
    }
    LaunchedEffect(preRollReleasePending) {
        if (preRollReleasePending) {
            // Let Compose dispose and release the ad player before constructing the main player.
            delay(180L)
            preRollComplete = true
            preRollReleasePending = false
        }
    }
    LaunchedEffect(eps.firstOrNull()?.url, adEpisodeKey, permissionGranted, offlineEpisode?.url, adConfig, homeState.adConfigLoaded, memberIsVip, vipStatusLoaded) {
        if (offlineEpisode != null) {
            preRollComplete = true
            preRollStarted = false
        } else if (permissionGranted == true && !preRollComplete) {
            val cfg = adConfig
            if (cfg == null) {
                if (homeState.adConfigLoaded) preRollComplete = true
                // Wait for the plugin configuration request before deciding whether pre-roll is disabled.
            } else if (cfg.hasAdExemptions() && !vipStatusLoaded) {
                // Wait for membership verification before deciding whether to show a paid ad.
            } else {
                val needsAd = cfg.prerollEnabled == 1 && (cfg.prerollExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.prerollExpiresAt) && cfg.prerollMediaUrl.isNotBlank() &&
                    !(cfg.hasAdExemptions() && memberIsVip)
                if (needsAd) preRollStarted = true
                else { preRollComplete = true; preRollStarted = false }
            }
        }
    }
    LaunchedEffect(sources, resumeHistory?.url, resumeHistory?.episode, detail.loading, detail.error, offlineEpisode?.url) {
        if (offlineEpisode != null) return@LaunchedEffect
        val target = resumeHistory ?: return@LaunchedEffect
        if (detail.loading) return@LaunchedEffect
        if (sources.isEmpty()) {
            if (detail.error != null || detail.movie?.vodName == movie.vodName) onResumeHistoryHandled()
            return@LaunchedEffect
        }
        val exactSource = sources.indexOfFirst { source -> source.episodes.any { it.url == target.url } }
        val matchedSource = if (exactSource >= 0) exactSource else
            sources.indexOfFirst { source -> source.episodes.any { it.name.equals(target.episode, true) } }
        if (matchedSource >= 0) {
            sourceIndex = matchedSource
            val targetEpisodes = sources[matchedSource].episodes
            selectedEpisodeIndex = targetEpisodes.indexOfFirst { it.url == target.url }.takeIf { it >= 0 }
                ?: targetEpisodes.indexOfFirst { it.name.equals(target.episode, true) }.coerceAtLeast(0)
            onResumeHistoryHandled()
        } else if (detail.movie?.vodId == movie.vodId || detail.error != null) {
            onResumeHistoryHandled()
        }
    }
    var fullScreen by remember(offlineEpisode?.url) { mutableStateOf(offlineEpisode != null) }
    var landscapeMode by remember { mutableStateOf(true) }
    BackHandler(fullScreen && offlineEpisode == null) { fullScreen = false }
    PlayerWindowMode(fullScreen = fullScreen, landscapeMode = landscapeMode)
    val player: ExoPlayer? = remember(data.vodId, offlineEpisode?.url, adEpisodeKey, preRollComplete) {
        if (!preRollComplete) null else {
            val renderersFactory = DefaultRenderersFactory(context.applicationContext)
                .setEnableDecoderFallback(true)
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(25_000, 60_000, 3_000, 6_000)
                .setTargetBufferBytes(64 * 1024 * 1024)
                .build()
            ExoPlayer.Builder(context.applicationContext, renderersFactory)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, offlineEpisode != null))
                .build()
        }
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    val ordered = if (descending) eps.asReversed() else eps
    val shown = if (expanded) ordered else ordered.take(15)
    Scaffold(
        containerColor = Color(0xFFF5F5F3),
        topBar = {}
    ) { padding ->
        Box(Modifier.fillMaxSize().background(if (fullScreen) Color.Black else Color(0xFFF5F5F3))) {
            if (!fullScreen) {
                LazyColumn(
            state = detailListState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (eps.isNotEmpty()) item {
                Spacer(Modifier.fillMaxWidth().height(LocalConfiguration.current.screenWidthDp.dp * (9f / 16f)))
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .clickable { showMovieInfo = true }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        data.vodName,
                        color = Color(0xFF202833),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                            .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "影片信息" },
                            modifier = Modifier.weight(1f), color = Color(0xFF858585),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        if (data.vodId > 0) {
                            IconButton(onClick = {
                                val loggedIn = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                                    .getString("username", "").orEmpty().isNotBlank()
                                if (!loggedIn) loginPrompt = true else {
                                    val nextSaved = !favorite
                                    favorite = nextSaved
                                    writeFavorite(context, data, nextSaved)
                                }
                            }, modifier = Modifier.size(30.dp)) {
                                Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = if (favorite) "取消收藏" else "收藏",
                                    tint = if (favorite) Color(0xFFE45B78) else Color(0xFF858585),
                                    modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!data.vodRemarks.isNullOrBlank()) {
                            Surface(color = Color(0xFFEAF3FF), shape = RoundedCornerShape(7.dp)) {
                                Text("更新状态：${data.vodRemarks}", color = Color(0xFF2878D0),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        formatVodUpdateDate(data.vodTime)?.let { updateDate ->
                            Surface(color = Color(0xFFF4F5F7), shape = RoundedCornerShape(7.dp)) {
                                Text("最近更新：$updateDate", color = Color(0xFF6F7782),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "查看影片详情 / 了解更多",
                            color = Color(0xFF8A8F98),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xFF8A8F98),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (adConfig != null && adConfig.detailBannerEnabled == 1 &&
                (adConfig.detailBannerExpiresAt <= 0L || System.currentTimeMillis() / 1000L < adConfig.detailBannerExpiresAt) &&
                adConfig.detailBannerImage.isNotBlank() &&
                (!adConfig.hasAdExemptions() || detailVipChecked) && !(adConfig.hasAdExemptions() && detailIsVip)) {
                item {
                    ModernImageAd(adConfig.detailBannerImage, adConfig.detailBannerLink,
                        "详情页横幅广告", Modifier.padding(horizontal = 16.dp), heightDp = 96f)
                }
            }
            if (sources.isNotEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("选集播放", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium)
                             Spacer(Modifier.weight(1f))
                            data.vodRemarks?.trim()?.takeIf { it.isNotBlank() }?.let { latestRemark ->
                                Text(latestRemark, color = Color(0xFF536477),
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(sources.size) { idx ->
                                val src = sources[idx]
                                Surface(
                                    modifier = Modifier.height(36.dp).clickable { switchPlaybackSource(idx) },
                                    shape = RoundedCornerShape(50),
                                    color = if (idx == sourceIndex) Color(0xFF2878D0) else Color(0xFFF1F3F6),
                                    border = if (idx == sourceIndex)
                                        androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2878D0)) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (idx == sourceIndex) Icon(Icons.Default.Check, null,
                                            tint = Color.White, modifier = Modifier.size(14.dp))
                                        Text(src.name, color = if (idx == sourceIndex) Color.White else Color(0xFF536174),
                                            maxLines = 1, style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (idx == sourceIndex) FontWeight.SemiBold else FontWeight.Medium)
                                    }
                                }
                            }
                        }
                        Divider(color = Color(0xFFEBEBE8))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("全部剧集", color = Color(0xFF303030), fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { descending = !descending }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Icon(Icons.Default.SwapVert, null, modifier = Modifier.size(17.dp))
                                Text(if (descending) "倒序" else "正序")
                            }
                            TextButton(onClick = { downloadSelection = emptySet(); showDownloads = true },
                                contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp)); Text("下载")
                            }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            state = episodeGridState,
                            modifier = Modifier.fillMaxWidth()
                                .height(if (expanded) 252.dp else (((shown.size + 3) / 4).coerceAtMost(3) * 46 + 4).dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gridItems(shown, key = { it.url }) { ep ->
                                val episodePosition = eps.indexOf(ep)
                                val isCurrentEpisode = episodePosition == selectedEpisodeIndex
                                Surface(
                                    modifier = Modifier.fillMaxWidth().height(42.dp)
                                        .clickable {
                                            selectedEpisodeIndex = episodePosition
                                            awaitingManualEpisodeSelection = false
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrentEpisode) Color(0xFFE8F2FF) else Color(0xFFF3F5F8),
                                    border = if (isCurrentEpisode)
                                        androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2878D0))
                                    else null
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(ep.name,
                                            modifier = Modifier.fillMaxWidth().then(
                                                if (isCurrentEpisode) Modifier.basicMarquee(
                                                    iterations = Int.MAX_VALUE,
                                                    initialDelayMillis = 900,
                                                    repeatDelayMillis = 900
                                                ) else Modifier
                                            ),
                                            color = if (isCurrentEpisode) Color(0xFF1768B5) else Color(0xFF465264),
                                            fontWeight = if (isCurrentEpisode) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1, softWrap = false,
                                            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                        if (eps.size > 12) {
                            Row(modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { expanded = !expanded },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                                    Text(if (expanded) "收起剧集" else "展开全部 ${eps.size} 集",
                                        color = Color(0xFF2878D0), fontWeight = FontWeight.SemiBold)
                                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null, tint = Color(0xFF2878D0),
                                        modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp),
                        contentAlignment = Alignment.Center) {
                        when {
                            permissionGranted == null -> Text("正在验证会员身份…", color = Color(0xFF858585))
                            detail.loading -> Text("正在加载播放线路…", color = Color(0xFF858585))
                            detail.error != null -> Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("线路加载失败，请稍后重试", color = Color(0xFF858585))
                                TextButton(onClick = {
                                    vm.loadDetail(movie.vodId, movie.vodName, includePlaybackData = permissionGranted == true)
                                }) { Text("重新加载") }
                            }
                            permissionGranted == false -> Text("当前账号暂无播放权限", color = Color(0xFF858585))
                            else -> Text("暂无可播放内容", color = Color(0xFF858585))
                        }
                    }
                }
            }
        }
            }
            if (eps.isNotEmpty()) {
                val playbackSurfaceModifier = if (fullScreen) Modifier.fillMaxSize().background(Color.Black)
                    else Modifier.align(Alignment.TopCenter)
                        .padding(top = padding.calculateTopPadding() + 10.dp)
                        .fillMaxWidth().aspectRatio(16f / 9f)
                        .background(Color.Black)
                if (player == null && preRollStarted && adConfig != null) {
                    ModernAdPlayback(
                        modifier = playbackSurfaceModifier,
                        sessionKey = Triple(data.vodId, offlineEpisode?.url, adEpisodeKey),
                        mediaType = adConfig.prerollMediaType,
                        mediaUrl = adConfig.prerollMediaUrl,
                        durationSeconds = adConfig.prerollDuration,
                        skipEnabled = adConfig.prerollSkipEnabled == 1,
                        skipAfterSeconds = adConfig.prerollSkipAfter,
                        clickUrl = adConfig.prerollClickUrl,
                        statSlot = "preroll",
                        onFinished = { preRollStarted = false; preRollReleasePending = true }
                    )
                } else if (player != null) {
                ModernPlayer(
                    modifier = playbackSurfaceModifier,
                    episodes = eps, vodId = data.vodId, initialIndex = selectedEpisodeIndex, selectedIndex = selectedEpisodeIndex,
                    player = player, permissionGranted = if (offlineEpisode != null) true else permissionGranted,
                    adConfig = adConfig, isVip = memberIsVip || (adConfig?.hasAdExemptions() == true && !vipStatusLoaded),
                    onEpisodeSelected = {
                        selectedEpisodeIndex = it
                        awaitingManualEpisodeSelection = false
                    },
                    manualSelectionRequired = awaitingManualEpisodeSelection,
                    offlineOnly = offlineEpisode != null,
                    onBack = {
                        if (offlineEpisode != null) onBack()
                        else if (fullScreen) fullScreen = false else onBack()
                    },
                    onDownload = onDownload,
                    embedded = !fullScreen,
                    sourceOptions = sources, selectedSourceIndex = sourceIndex,
                    onSourceSelected = { newSourceIndex -> switchPlaybackSource(newSourceIndex) },
                    onToggleFullscreen = { videoLandscape ->
                        if (offlineEpisode == null) {
                            if (fullScreen) fullScreen = false else {
                                fullScreen = true
                                landscapeMode = videoLandscape
                            }
                        }
                    },
                    onToggleOrientation = {
                        if (!fullScreen) { fullScreen = true; landscapeMode = true }
                        else landscapeMode = !landscapeMode
                    },
                )
                } else {
                    Box(playbackSurfaceModifier, contentAlignment = Alignment.Center) {
                        if (permissionGranted == null || permissionGranted == true) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(color = Color.White)
                                Text(if (permissionGranted == null) "正在验证会员身份…" else "正在准备广告…", color = Color.White)
                            }
                        } else {
                            Text("当前账号暂无播放权限", color = Color.White)
                        }
                    }
                }
            }
        }
    }
    if (showDownloads) Dialog(onDismissRequest = { showDownloads = false }) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color.White,
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFEAF3FF),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Download, contentDescription = null,
                                tint = ModernAccent, modifier = Modifier.size(23.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("选择下载内容", color = Color(0xFF202833),
                            fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("选择需要离线观看的剧集", color = Color(0xFF8792A0),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { showDownloads = false }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭",
                            tint = Color(0xFF8993A0), modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("剧集列表", color = Color(0xFF303B49),
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Text("${downloadSelection.size} / ${eps.size} 已选择",
                        color = ModernAccent, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium)
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF5F8FC)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            downloadSelection = if (downloadSelection.size == eps.size && eps.isNotEmpty())
                                emptySet() else eps.map { ep -> ep.url }.toSet()
                        }.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = downloadSelection.size == eps.size && eps.isNotEmpty(),
                            onCheckedChange = {
                                downloadSelection = if (it) eps.map { ep -> ep.url }.toSet() else emptySet()
                            },
                            colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                        )
                        Text("全选全部剧集", modifier = Modifier.weight(1f),
                            color = Color(0xFF354253), style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium)
                        Text("${eps.size} 集", color = Color(0xFF8994A2),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (if (descending) eps.asReversed() else eps).forEachIndexed { index, ep ->
                        val selected = ep.url in downloadSelection
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) Color(0xFFF0F6FF) else Color.Transparent)
                                .clickable {
                                    downloadSelection = if (selected) downloadSelection - ep.url
                                        else downloadSelection + ep.url
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = {
                                    downloadSelection = if (it) downloadSelection + ep.url
                                        else downloadSelection - ep.url
                                },
                                colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                            )
                            Text(ep.name, modifier = Modifier.weight(1f),
                                color = Color(0xFF354253), style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) {
                                Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFEAF7F0)) {
                                    Text("已下载", modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        color = Color(0xFF32845B), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showDownloads = false },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF687586))
                    ) {
                        Text("取消", fontWeight = FontWeight.Medium)
                    }
                    Button(
                        enabled = downloadSelection.isNotEmpty(),
                        onClick = {
                            eps.filter { it.url in downloadSelection }.forEach(onDownload)
                            showDownloads = false
                            downloadSelection = emptySet()
                        },
                        modifier = Modifier.weight(1.7f).height(48.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ModernAccent,
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFE5EAF0),
                            disabledContentColor = Color(0xFF9AA5B2)
                        )
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("加入下载（${downloadSelection.size}）",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false)
                    }
                }
            }
        }
    }
    if (showMovieInfo) Dialog(onDismissRequest = { showMovieInfo = false }) {
        Surface(Modifier.fillMaxWidth().heightIn(max = 680.dp), shape = RoundedCornerShape(24.dp), color = Color.White) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("影片详情", modifier = Modifier.weight(1f), color = Color(0xFF1D1D1F),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { showMovieInfo = false }) {
                        Icon(Icons.Default.Close, "关闭", tint = Color(0xFF858585))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                    AsyncImage(posterUrl(data.vodPic), data.vodName,
                        Modifier.width(104.dp).height(146.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(data.vodName, color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                            .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "暂无" },
                            color = Color(0xFF858585), style = MaterialTheme.typography.bodySmall)
                        Text("导演：${data.vodDirector?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                        Text("演员：${data.vodActor?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                        Text("更新：${data.vodRemarks?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider(color = Color(0xFFEEF0F3))
                Text("剧情简介", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Text(cleanVodDescription(data.vodContent).ifBlank { "暂无剧情简介" },
                    color = Color(0xFF59616B), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (showSourceMismatch) Dialog(onDismissRequest = { showSourceMismatch = false }) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f).widthIn(max = 330.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF20242B),
            shadowElevation = 20.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF493923),
                        modifier = Modifier.size(34.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.List, null, tint = Color(0xFFE9B45F),
                                modifier = Modifier.size(19.dp))
                        }
                    }
                    Text("无法自动匹配集数", color = Color.White,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text(sourceMismatchMessage, color = Color(0xFFB9C1CC),
                    fontSize = 13.sp, lineHeight = 19.sp)
                Button(
                    onClick = {
                        showSourceMismatch = false
                        // In the embedded detail player, episode selection happens in the
                        // detail-page grid; expand it so every episode is immediately available.
                        expanded = true
                        awaitingManualEpisodeSelection = true
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE0A344),
                        contentColor = Color(0xFF20242B)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Text("去选择集数", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
    if (loginPrompt) AlertDialog(
        onDismissRequest = { loginPrompt = false }, title = { Text("需要登录") },
        text = { Text("登录网站会员账号后即可收藏影片。") },
        confirmButton = { TextButton(onClick = { loginPrompt = false; onLogin() }) { Text("去登录") } },
        dismissButton = { TextButton(onClick = { loginPrompt = false }) { Text("取消") } }
    )
}
