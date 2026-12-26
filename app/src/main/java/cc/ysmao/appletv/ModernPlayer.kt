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

internal fun formatPlaybackTime(value: Long): String {
    val total = (value / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(total / 60L, total % 60L)
}


@Composable
internal fun ModernAdPlayback(
    modifier: Modifier = Modifier.fillMaxSize(),
    mediaType: String,
    mediaUrl: String,
    durationSeconds: Int,
    skipEnabled: Boolean,
    skipAfterSeconds: Int,
    clickUrl: String = "",
    muted: Boolean = false,
    statSlot: String = "preroll",
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val statScope = rememberCoroutineScope()
    LaunchedEffect(mediaUrl, statSlot) {
        if (context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                .getString("username", "").orEmpty().isNotBlank()) {
            runCatching { CmsClient.api.trackEvent("ad_impression", slot = statSlot) }
        }
    }
    fun openAdLink() {
        if (clickUrl.isNotBlank()) {
            statScope.launch {
                runCatching { CmsClient.api.trackEvent("ad_click", slot = statSlot) }
            }
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clickUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    val adPlayer = remember(mediaType, mediaUrl) {
        if (mediaType == "video" && mediaUrl.isNotBlank()) {
            ExoPlayer.Builder(context.applicationContext).build()
        } else null
    }
    var remaining by remember(mediaUrl) { mutableIntStateOf(skipAfterSeconds.coerceIn(0, 120)) }
    var completed by remember(mediaUrl) { mutableStateOf(false) }
    val latestFinished by rememberUpdatedState(onFinished)
    fun finishAd() {
        if (!completed) {
            completed = true
            latestFinished()
        }
    }
    DisposableEffect(adPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finishAd()
            }
            override fun onPlayerError(error: PlaybackException) {
                // Fail open: a broken ad must never block the actual video.
                finishAd()
            }
        }
        adPlayer?.addListener(listener)
        onDispose {
            adPlayer?.removeListener(listener)
            adPlayer?.release()
        }
    }
    LaunchedEffect(adPlayer, mediaUrl) {
        if (mediaUrl.isBlank()) {
            finishAd()
        } else if (adPlayer != null) {
            runCatching {
                adPlayer.setMediaItem(MediaItem.fromUri(mediaUrl))
                adPlayer.volume = if (muted) 0f else 1f
                adPlayer.prepare()
                adPlayer.playWhenReady = true
            }.onFailure { finishAd() }
            delay(durationSeconds.coerceIn(1, 300) * 1000L)
            finishAd()
        } else {
            delay(durationSeconds.coerceIn(1, 300) * 1000L)
            finishAd()
        }
    }
    LaunchedEffect(mediaUrl, skipAfterSeconds) {
        while (remaining > 0 && !completed) {
            delay(1000L)
            remaining -= 1
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (adPlayer != null) {
            AndroidView(
                factory = { ctx -> TextureView(ctx).also { adPlayer.setVideoTextureView(it) } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { view -> adPlayer.clearVideoTextureView(view) }
            )
        } else if (mediaUrl.isNotBlank()) {
            AsyncImage(model = mediaUrl, contentDescription = "广告",
                modifier = Modifier.fillMaxSize().clickable(enabled = clickUrl.isNotBlank()) { openAdLink() },
                contentScale = ContentScale.Fit,
                onError = { finishAd() })
        } else {
            Text("广告暂不可用", color = Color.White)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("广告", color = Color.White, modifier = Modifier
                .clip(RoundedCornerShape(20.dp)).background(Color(0x88000000)).padding(horizontal = 10.dp, vertical = 6.dp))
            if (clickUrl.isNotBlank() && adPlayer != null) {
                TextButton(onClick = { openAdLink() },
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))) {
                    Text("查看", color = Color.White)
                }
            }
            if (skipEnabled) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { finishAd() },
                    enabled = remaining <= 0,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))
                ) {
                    Text(if (remaining > 0) "跳过 $remaining 秒" else "跳过", color = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModernPlayer(
    modifier: Modifier = Modifier,
    episodes: List<PlayEpisode>,
    vodId: Int = 0,
    initialIndex: Int,
    player: ExoPlayer,
    onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit,
    offlineOnly: Boolean = false,
    permissionGranted: Boolean? = null,
    selectedIndex: Int = initialIndex,
    onEpisodeSelected: (Int) -> Unit = {},
    manualSelectionRequired: Boolean = false,
    embedded: Boolean = false,
    onToggleFullscreen: (Boolean) -> Unit = {},
    onToggleOrientation: () -> Unit = {},
    sourceOptions: List<PlaySource> = emptyList(),
    selectedSourceIndex: Int = 0,
    onSourceSelected: (Int) -> Unit = {},
    permissionCheckFailed: Boolean = false,
    onRetryPermission: () -> Unit = {},
    adConfig: HomePluginConfig? = null,
    isVip: Boolean = false
) {
    if (episodes.isEmpty()) return
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val originalScreenBrightness = remember(activity) { activity?.window?.attributes?.screenBrightness ?: -1f }
    val scope = rememberCoroutineScope()
    var index by remember(episodes, selectedIndex) { mutableIntStateOf(selectedIndex.coerceIn(0, episodes.lastIndex)) }
    var skipInitialEpisodeCallback by remember(episodes, selectedIndex) { mutableStateOf(true) }
    var playerPanel by remember { mutableStateOf("") }
    var skipSettingsVisible by remember { mutableStateOf(false) }
    var sourceDialog by remember { mutableStateOf(false) }
    var episodeDescending by remember { mutableStateOf(false) }
    val episodeRows = remember(episodes, episodeDescending) {
        (if (episodeDescending) episodes.asReversed() else episodes).chunked(4)
    }
    val episodeListState = rememberLazyListState()
    val episodeCenterOffsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { 130.dp.roundToPx() }
    val episodeListHeight = (episodeRows.size * 46 + 4).coerceAtMost(280).dp
    LaunchedEffect(embedded) {
        if (embedded) {
            playerPanel = ""
            sourceDialog = false
        }
    }
    LaunchedEffect(playerPanel, index, episodeDescending, episodes, embedded) {
        if (playerPanel == "episodes" && !embedded && episodeRows.isNotEmpty()) {
            val orderedIndex = if (episodeDescending) episodes.lastIndex - index else index
            val targetRow = orderedIndex.coerceIn(0, episodes.lastIndex) / 4
            // Keep the selected row around the upper-middle of the visible list without spacer items.
            episodeListState.animateScrollToItem(targetRow, scrollOffset = -episodeCenterOffsetPx)
        }
    }
    var downloadDialog by remember { mutableStateOf(false) }
    var selectedDownloadUrls by remember(episodes) { mutableStateOf(setOf(episodes.getOrNull(initialIndex.coerceIn(0, episodes.lastIndex))?.url.orEmpty())) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var playbackError by remember { mutableStateOf("") }
    var lastMediaDataAtMs by remember(episodes, index) { mutableLongStateOf(0L) }
    var downloadRateBps by remember(episodes, index) { mutableLongStateOf(0L) }
    var mediaLoadInProgress by remember(episodes, index) { mutableStateOf(false) }
    var mediaLoadCompleted by remember(episodes, index) { mutableStateOf(false) }
    var mediaLoadCompletedAtMs by remember(episodes, index) { mutableLongStateOf(0L) }
    var mediaLoadGeneration by remember(episodes, index) { mutableIntStateOf(0) }
    val mediaLoadGenerations = remember(episodes, index) { mutableMapOf<String, Int>() }
    var hasStartedPlayback by remember(episodes, index) { mutableStateOf(false) }
    var playerScreenResumed by remember { mutableStateOf(true) }
    var userPauseRequested by remember { mutableStateOf(false) }
    // Preserve playback intent across lifecycle pauses; a lifecycle pause is not a user pause.
    var resumeAfterLifecycle by remember { mutableStateOf(false) }
    var pauseAdVisible by remember { mutableStateOf(false) }
    var pauseAdDismissed by remember { mutableStateOf(false) }
    var pauseAdShownCount by remember { mutableIntStateOf(0) }
    var dlnaDialog by remember { mutableStateOf(false) }
    var dlnaSearching by remember { mutableStateOf(false) }
    var dlnaDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var dlnaMessage by remember { mutableStateOf("") }
    var activeDlnaDevice by remember { mutableStateOf<DlnaDevice?>(null) }
    var dlnaReadyUrl by remember { mutableStateOf("") }
    val playerPrefs = remember(context) { context.getSharedPreferences("player_settings", Context.MODE_PRIVATE) }
    var showNetworkMonitor by remember(playerPrefs) {
        mutableStateOf(playerPrefs.getBoolean("show_network_monitor", true))
    }
    var speed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("speed", 1f))
    }
    var boostSpeed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("boost_speed", 3f))
    }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    var bufferedPosition by remember { mutableLongStateOf(0L) }
    var seekBarDragging by remember { mutableStateOf(false) }
    var seekTargetPosition by remember { mutableLongStateOf(0L) }
    var bufferingSinceMs by remember { mutableLongStateOf(0L) }
    var bufferingSeconds by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var playEventSent by remember(episodes, index) { mutableStateOf(false) }
    LaunchedEffect(isPlaying, index, offlineOnly, playEventSent) {
        if (isPlaying && !offlineOnly && !playEventSent && vodId > 0) {
            playEventSent = true
            val sourceName = sourceOptions.getOrNull(selectedSourceIndex)?.name.orEmpty()
            scope.launch {
                runCatching { CmsClient.api.trackEvent("active") }
                runCatching { CmsClient.api.trackEvent("play_start", vodId, sourceName) }
            }
        }
    }
    var gestureSeeking by remember { mutableStateOf(false) }
    var seekFeedbackVisible by remember { mutableStateOf(false) }
    var gestureOffsetMs by remember { mutableLongStateOf(0L) }
    var temporaryBoost by remember { mutableStateOf(false) }
    var controlsLocked by remember { mutableStateOf(false) }
    var gestureHint by remember { mutableStateOf("") }
    var autoNextEnabled by remember(context) { mutableStateOf(playerPrefs.getBoolean("auto_next", true)) }
    var castAutoNextEnabled by remember(context) { mutableStateOf(playerPrefs.getBoolean("cast_auto_next", false)) }
    var autoNextCountdown by remember { mutableIntStateOf(0) }
    var autoNextCancelled by remember { mutableStateOf(false) }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var isMuted by remember(audioManager) { mutableStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) }
    var lastAudibleVolume by remember(audioManager) {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }
    // During a cross-source mismatch the parent intentionally sets index = -1
    // until the user chooses an episode. Never index the new source with that sentinel.
    val current = episodes.getOrNull(index) ?: episodes.firstOrNull() ?: return
    val skipConfigKey = remember(current.movieId, current.movieName) {
        SkipIntroOutroStore.key(current.movieId, current.movieName)
    }
    var skipConfig by remember(context, skipConfigKey) {
        mutableStateOf(SkipIntroOutroStore.load(context, skipConfigKey))
    }
    var autoSkipEnabled by remember(context) {
        mutableStateOf(SkipIntroOutroStore.isAutoSkipEnabled(context))
    }
    // Create the secondary player only when the main player genuinely needs help.
    // Keeping an idle second ExoPlayer alive can reserve a decoder and native buffers.
    var hlsPreloader by remember(player, current.url, offlineOnly) { mutableStateOf<ExoPlayer?>(null) }
    LaunchedEffect(player, current.url, offlineOnly, activeDlnaDevice,
        permissionGranted, hasStartedPlayback) {
        if (offlineOnly || activeDlnaDevice != null || permissionGranted != true ||
            !hasStartedPlayback) return@LaunchedEffect

        var preloader: ExoPlayer? = null
        var prepared = false
        var lastSeekAtMs = 0L
        var lastBufferingAtMs = 0L
        try {
            while (true) {
                val now = System.currentTimeMillis()
                val mainPosition = player.currentPosition.coerceAtLeast(0L)
                val mainDuration = player.duration
                val mainBufferAhead = (player.bufferedPosition - mainPosition).coerceAtLeast(0L)
                val activelyTryingToPlay = player.playWhenReady
                val buffering = player.playbackState == Player.STATE_BUFFERING

                if (buffering) {
                    if (lastBufferingAtMs == 0L) lastBufferingAtMs = now
                } else {
                    lastBufferingAtMs = 0L
                }

                val healthy = !activelyTryingToPlay ||
                    (!buffering && mainBufferAhead >= 15_000L)
                if (healthy && preloader != null) {
                    preloader?.release()
                    preloader = null
                    hlsPreloader = null
                    prepared = false
                    lastSeekAtMs = 0L
                }

                val sustainedStall = buffering && lastBufferingAtMs > 0L &&
                    now - lastBufferingAtMs >= 1_200L
                val lowBuffer = player.playbackState == Player.STATE_READY &&
                    mainBufferAhead < 8_000L
                val shouldPreload = activelyTryingToPlay && (sustainedStall || lowBuffer) &&
                    mainDuration > 0L && mainPosition < mainDuration - 5_000L

                if (shouldPreload) {
                    if (preloader == null) {
                        val preloadLoadControl = DefaultLoadControl.Builder()
                            .setBufferDurationsMs(6_000, 15_000, 1_500, 3_000)
                            .setTargetBufferBytes(12 * 1024 * 1024)
                            .build()
                        preloader = ExoPlayer.Builder(context.applicationContext)
                            .setLoadControl(preloadLoadControl)
                            .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, false))
                            .build()
                            .apply { volume = 0f }
                        hlsPreloader = preloader
                    }
                    val activePreloader = preloader ?: return@LaunchedEffect
                    val targetPosition = (mainPosition + mainBufferAhead + 2_000L)
                        .coerceAtMost((mainDuration - 1L).coerceAtLeast(0L))
                    val cachedAheadTo = activePreloader.bufferedPosition
                    val needsInitialLoad = !prepared
                    val needsAdvance = prepared &&
                        cachedAheadTo < mainPosition + 25_000L &&
                        now - lastSeekAtMs >= 10_000L

                    if (needsInitialLoad) {
                        runCatching {
                            val item = MediaItem.Builder()
                                .setUri(current.url)
                                .setMimeType(MimeTypes.APPLICATION_M3U8)
                                .build()
                            activePreloader.setMediaItem(item, targetPosition)
                            activePreloader.prepare()
                            prepared = true
                            lastSeekAtMs = now
                            android.util.Log.d("YSMaoPlayer", "HLS preload started targetMs=$targetPosition")
                        }.onFailure {
                            android.util.Log.w("YSMaoPlayer", "HLS preload start failed: ${it.javaClass.simpleName}")
                        }
                    } else if (needsAdvance) {
                        runCatching {
                            activePreloader.seekTo(targetPosition)
                            lastSeekAtMs = now
                        }.onFailure {
                            android.util.Log.w("YSMaoPlayer", "HLS preload seek failed: ${it.javaClass.simpleName}")
                        }
                    }
                }
                delay(1_500L)
            }
        } finally {
            preloader?.release()
            if (hlsPreloader === preloader) hlsPreloader = null
        }
    }
    // Buffering is a recoverable playback state, not a blocking overlay:
    // keep transport controls available while the center loading hint is shown.
    // End-of-media has its own actionable panel and must not be blocked either.
    val playerOverlayBlocking = activeDlnaDevice != null ||
        (permissionGranted == null && !offlineOnly && !isPlaying)
    var hasSelectedVideoTrack by remember(current.url) { mutableStateOf(false) }
    var renderedVideoSize by remember(current.url) { mutableStateOf("") }
    var videoAspectRatio by remember(current.url) { mutableStateOf<Float?>(null) }
    var firstFrameRendered by remember(current.url) { mutableStateOf(false) }
    var firstFrameWaitSinceMs by remember(current.url) { mutableLongStateOf(0L) }
    var firstFrameWaitSeconds by remember(current.url) { mutableIntStateOf(0) }
    val progressPrefs = remember(context) { context.getSharedPreferences("play_progress", Context.MODE_PRIVATE) }
    var pendingResumePosition by remember(episodes, index) { mutableLongStateOf(0L) }
    var showResumeDialog by remember(current.url) { mutableStateOf(false) }
    LaunchedEffect(current.url, manualSelectionRequired, playbackError) {
        if (manualSelectionRequired || playbackError.isNotBlank()) return@LaunchedEffect
        while (!firstFrameRendered && playbackError.isBlank() && !manualSelectionRequired) {
            if (firstFrameWaitSinceMs > 0L) {
                firstFrameWaitSeconds = ((System.currentTimeMillis() - firstFrameWaitSinceMs) / 1000L)
                    .coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            delay(1_000L)
        }
    }
    LaunchedEffect(current.url, manualSelectionRequired) {
        if (manualSelectionRequired) return@LaunchedEffect
        val history = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
        val safeTitle = current.movieName.ifBlank { current.name }.replace("\t", " ")
        val safePoster = current.poster.orEmpty().replace("\t", " ")
        val safeEpisode = current.name.replace("\t", " ")
        val record = listOf(safeTitle, safePoster, safeEpisode, current.url, System.currentTimeMillis().toString(), current.movieId.toString()).joinToString("\t")
        val previous = history.getString("items", "").orEmpty().lineSequence()
            .filter { line ->
                if (line.isBlank()) return@filter false
                val parts = line.split('\t')
                val previousId = parts.getOrNull(5)?.toIntOrNull() ?: 0
                val previousTitle = parts.firstOrNull().orEmpty().trim()
                if (current.movieId > 0) previousId != current.movieId
                else previousId > 0 || !previousTitle.equals(safeTitle.trim(), ignoreCase = true)
            }.toList()
        history.edit().putString("items", (listOf(record) + previous).take(30).joinToString("\n"))
            .putString("name", current.name).putString("url", current.url).apply()
    }
    LaunchedEffect(current.url, player, permissionGranted, activeDlnaDevice, manualSelectionRequired, embedded) {
        if (manualSelectionRequired) {
            userPauseRequested = false
            controlsLocked = false
            player.pause()
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
            showResumeDialog = false
            firstFrameRendered = false
            firstFrameWaitSinceMs = 0L
            firstFrameWaitSeconds = 0
            // Keep an actionable episode picker visible instead of leaving a blank player.
            controlsVisible = true
            playerPanel = if (embedded) "" else "episodes"
            playbackState = Player.STATE_IDLE
            return@LaunchedEffect
        }
        if (activeDlnaDevice != null) {
            userPauseRequested = false
            player.pause()
            player.playWhenReady = false
            showResumeDialog = false
            controlsVisible = false
            controlsLocked = true
            playerPanel = ""
            skipSettingsVisible = false
            return@LaunchedEffect
        }
        playbackError = ""
        hasSelectedVideoTrack = false
        renderedVideoSize = ""
        if (permissionGranted != true && !offlineOnly) {
            player.pause()
            player.playWhenReady = false
            showResumeDialog = false
            return@LaunchedEffect
        }
        val loadedUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val sameMediaAlreadyLoaded = loadedUri == current.url
        player.setPlaybackSpeed(speed)
        if (!sameMediaAlreadyLoaded) {
            // A new episode must render its own first frame and report its own dimensions
            // before any playback controls or video pixels are revealed.
            firstFrameRendered = false
            firstFrameWaitSinceMs = System.currentTimeMillis()
            firstFrameWaitSeconds = 0
            controlsVisible = false
            playbackState = Player.STATE_BUFFERING
            // Fully tear down the previous playlist before installing the next one.
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
            android.util.Log.d("YSMaoPlayer", "switchMedia old=$loadedUri new=${current.url}")
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(current.url)
                    // Signed/CDN URLs may hide the .m3u8 extension.
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
            )
            player.prepare()
            val savedPosition = progressPrefs.getLong("progress_" + current.url, 0L)
            pendingResumePosition = if (savedPosition > 15_000L) savedPosition else 0L
            if (pendingResumePosition > 0L && !offlineOnly && permissionGranted == true) {
                player.playWhenReady = false
                player.seekTo(pendingResumePosition)
                showResumeDialog = true
            } else {
                player.playWhenReady = permissionGranted == true || offlineOnly
                showResumeDialog = false
            }
        } else {
            pendingResumePosition = 0L
            showResumeDialog = false
        }
    }
    LaunchedEffect(player, current.url) {
        while (true) {
            delay(1_000L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val total = player.duration
            if (at > 0L && total > 0L && at < total - 30_000L) {
                progressPrefs.edit().putLong("progress_" + current.url, at).apply()
            }
        }
    }

    val castSession by CastSessionController.state.collectAsState()
    var lastCastIndex by remember { mutableIntStateOf(index) }
    LaunchedEffect(castSession, episodes) {
        val session = castSession ?: return@LaunchedEffect
        if (session.episodes.map { it.second } != episodes.map { it.url }) return@LaunchedEffect
        activeDlnaDevice = session.device
        dlnaReadyUrl = session.ready
        dlnaMessage = session.message
        lastCastIndex = session.index
        if (session.index in episodes.indices && index != session.index) index = session.index
        if (session.message.startsWith("投屏失败")) {
            activeDlnaDevice = null
            controlsLocked = false
            controlsVisible = true
            CastSessionController.stop()
        }
    }
    LaunchedEffect(activeDlnaDevice, index, castAutoNextEnabled) {
        val device = activeDlnaDevice ?: return@LaunchedEffect
        val session = CastSessionController.state.value
        if (session == null || session.device != device || session.episodes.map { it.second } != episodes.map { it.url }) {
            lastCastIndex = index
            CastSessionController.state.value = CastSession(device, episodes.map { it.name to it.url }, index, castAutoNextEnabled)
            ContextCompat.startForegroundService(context, Intent(context, DlnaCastService::class.java))
        } else if (index != lastCastIndex || session.autoNext != castAutoNextEnabled) {
            lastCastIndex = index
            CastSessionController.state.value = session.copy(index=index, autoNext=castAutoNextEnabled, ready="", message="正在切换投屏集数")
        }
    }
    LaunchedEffect(index) {
        autoNextCancelled = false
        autoNextCountdown = 0
        if (manualSelectionRequired && skipInitialEpisodeCallback) {
            skipInitialEpisodeCallback = false
        } else {
            skipInitialEpisodeCallback = false
            onEpisodeSelected(index)
        }
    }
    LaunchedEffect(playbackState, index, autoNextEnabled, autoNextCancelled, activeDlnaDevice) {
        if (activeDlnaDevice == null && playbackState == Player.STATE_ENDED && index < episodes.lastIndex && autoNextEnabled && !autoNextCancelled) {
            autoNextCountdown = 5
            repeat(5) {
                delay(1_000L)
                if (autoNextCancelled || playbackState != Player.STATE_ENDED) return@LaunchedEffect
                autoNextCountdown = 4 - it
            }
            if (!autoNextCancelled && playbackState == Player.STATE_ENDED && index < episodes.lastIndex) {
                index += 1
                onEpisodeSelected(index)
            }
        } else {
            autoNextCountdown = 0
        }
    }
    LaunchedEffect(speed, boostSpeed, temporaryBoost) {
        player.setPlaybackSpeed(if (temporaryBoost) boostSpeed else speed)
    }
    LaunchedEffect(current.url) {
        userPauseRequested = false
        // A temporary boost must never leak into the next episode.
        temporaryBoost = false
        gestureHint = ""
        player.setPlaybackSpeed(speed)
    }
    LaunchedEffect(current.url) {
        lastMediaDataAtMs = 0L
        downloadRateBps = 0L
        mediaLoadInProgress = false
        mediaLoadCompleted = false
        mediaLoadGenerations.clear()
    }
    LaunchedEffect(mediaLoadCompleted) {
        if (mediaLoadCompleted) {
            delay(1_000L)
            mediaLoadCompleted = false
        }
    }
    LaunchedEffect(player, current.url) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: 1L
            bufferedPosition = player.bufferedPosition.coerceAtLeast(0L)
            bufferingSeconds = if (playbackState == Player.STATE_BUFFERING && bufferingSinceMs > 0L)
                ((System.currentTimeMillis() - bufferingSinceMs) / 1000L).toInt() else 0
            delay(400)
        }
    }
    // Skip only when normal playback crosses a configured boundary. Large position jumps
    // are treated as user seeks, and each marker can fire only once per episode playback.
    // Each movie owns its own time markers. A movie change cancels this effect and
    // starts a fresh evaluation loop, so no previous title's marker can leak across.
    LaunchedEffect(current.movieId, current.movieName, current.url, skipConfigKey, skipConfig,
        autoSkipEnabled, skipSettingsVisible, showResumeDialog, activeDlnaDevice,
        manualSelectionRequired, offlineOnly, firstFrameRendered) {
        var previousPosition = player.currentPosition.coerceAtLeast(0L)
        var introHandled = false
        var outroHandled = false
        var playbackInitialized = false
        while (true) {
            delay(350L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val delta = at - previousPosition
            val canEvaluate = autoSkipEnabled && player.isPlaying &&
                playbackState == Player.STATE_READY && !seekBarDragging && !gestureSeeking &&
                !skipSettingsVisible && !showResumeDialog && activeDlnaDevice == null &&
                !manualSelectionRequired && firstFrameRendered &&
                playerPanel.isBlank() && delta in 1L..5_000L
            if (canEvaluate) {
                if (!playbackInitialized) {
                    playbackInitialized = true
                    if (!introHandled && skipConfig.introEndMs > 0L &&
                        at <= 5_000L &&
                        (duration <= 1L || skipConfig.introEndMs < duration)) {
                        introHandled = true
                        player.seekTo(skipConfig.introEndMs)
                        previousPosition = skipConfig.introEndMs
                        continue
                    }
                }
                val outroConfigured = skipConfig.outroStartMs > 0L &&
                    (duration <= 1L || skipConfig.outroStartMs < duration)
                val crossedOutro = outroConfigured && at >= skipConfig.outroStartMs &&
                    previousPosition < skipConfig.outroStartMs
                if (!outroHandled && crossedOutro && at - skipConfig.outroStartMs <= 5_000L) {
                    outroHandled = true
                    if (autoNextEnabled && index < episodes.lastIndex) {
                        onEpisodeSelected(index + 1)
                    } else if (duration > 1L) {
                        player.seekTo((duration - 500L).coerceAtLeast(skipConfig.outroStartMs))
                    }
                    previousPosition = at
                    continue
                }
            }
            previousPosition = at
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, index, playerPanel, playbackState, seekBarDragging) {
        // Never hide the transport controls while the user is actively dragging the seek bar.
        // When dragging ends (or is cancelled), this effect restarts the full hide delay.
        if (controlsVisible && isPlaying && !seekBarDragging && playerPanel.isBlank() &&
            playbackState != Player.STATE_BUFFERING) {
            delay(3500)
            if (!seekBarDragging && playerPanel.isBlank() &&
                playbackState != Player.STATE_BUFFERING) {
                controlsVisible = false
            }
        }
    }
    LaunchedEffect(isPlaying, player.playWhenReady, playbackState, playerScreenResumed, userPauseRequested,
        activeDlnaDevice, index, hasStartedPlayback, adConfig?.pauseAdEnabled, adConfig?.pauseAdExpiresAt,
        adConfig?.pauseAdMediaType, adConfig?.pauseAdDelay, adConfig?.pauseAdFrequency, isVip, offlineOnly) {
        if (isPlaying) {
            pauseAdVisible = false
            pauseAdDismissed = false
        } else {
            val cfg = adConfig
            val frequency = cfg?.pauseAdFrequency ?: 0
            val underLimit = frequency == 0 || pauseAdShownCount < frequency
            val explicitlyPaused = userPauseRequested && !player.playWhenReady &&
                playbackState == Player.STATE_READY && playerScreenResumed && activeDlnaDevice == null
            val eligible = explicitlyPaused && !offlineOnly && hasStartedPlayback &&
                playbackState != Player.STATE_ENDED && cfg != null && cfg.pauseAdEnabled == 1 &&
                (cfg.pauseAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.pauseAdExpiresAt) &&
                cfg.pauseAdMediaType in setOf("image", "video") && cfg.pauseAdMediaUrl.isNotBlank() &&
                !(cfg.pauseAdVipFree == 1 && isVip) && !pauseAdDismissed && underLimit
            if (eligible) {
                delay((cfg!!.pauseAdDelay.coerceIn(0, 600) * 1000L))
                val stillExplicitlyPaused = userPauseRequested && !player.playWhenReady &&
                    playbackState == Player.STATE_READY && playerScreenResumed && activeDlnaDevice == null
                if (stillExplicitlyPaused && !pauseAdDismissed && cfg != null && cfg.pauseAdEnabled == 1 && (cfg.pauseAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.pauseAdExpiresAt)) {
                    pauseAdVisible = true
                    pauseAdShownCount += 1
                    controlsVisible = false
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                playerScreenResumed = true
                // Resume only when playback was active before the app left the foreground.
                // Explicit user pauses and the resume-position confirmation remain respected.
                if (resumeAfterLifecycle) {
                    resumeAfterLifecycle = false
                    if (!userPauseRequested && !showResumeDialog &&
                        activeDlnaDevice == null && !manualSelectionRequired &&
                        (offlineOnly || permissionGranted == true) &&
                        player.currentMediaItem != null
                    ) {
                        player.playWhenReady = true
                        player.play()
                    }
                }
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                playerScreenResumed = false
                // ON_PAUSE and ON_STOP may both arrive; retain the original play intent.
                if (!resumeAfterLifecycle && player.playWhenReady &&
                    !userPauseRequested && !showResumeDialog && activeDlnaDevice == null
                ) {
                    resumeAfterLifecycle = true
                }
                if (player.isPlaying || player.playWhenReady) player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, player, current.url) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    hasStartedPlayback = true
                    userPauseRequested = false
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                // Invalidate all requests started before this seek so late callbacks
                // cannot overwrite the new position's loading state.
                mediaLoadGeneration += 1
                mediaLoadGenerations.clear()
                mediaLoadInProgress = false
                mediaLoadCompleted = false
                lastMediaDataAtMs = 0L
                downloadRateBps = 0L
            }
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                bufferingSinceMs = if (state == Player.STATE_BUFFERING) System.currentTimeMillis() else 0L
                if (state != Player.STATE_BUFFERING) bufferingSeconds = 0
                if (state == Player.STATE_BUFFERING && firstFrameRendered && videoAspectRatio != null &&
                    (permissionGranted == true || offlineOnly)) {
                    controlsVisible = true
                }
                android.util.Log.d("YSMaoPlayer", "state=$state url=${current.url}")
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                hasSelectedVideoTrack = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_VIDEO && group.isSelected
                }
                val audioSelected = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_AUDIO && group.isSelected
                }
                android.util.Log.d(
                    "YSMaoPlayer",
                    "tracksChanged videoSelected=$hasSelectedVideoTrack audioSelected=$audioSelected tracks=$tracks"
                )
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                renderedVideoSize = "${videoSize.width}x${videoSize.height}"
                val rawRatio = if (videoSize.width > 0 && videoSize.height > 0 &&
                    videoSize.pixelWidthHeightRatio > 0f) {
                    videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio / videoSize.height.toFloat()
                } else 0f
                // Media3 1.5 handles decoder rotation internally on supported Android versions.
                // Do not invert the ratio using the deprecated unappliedRotationDegrees field.
                videoAspectRatio = rawRatio.takeIf { it.isFinite() && it > 0f }
                if (firstFrameRendered && videoAspectRatio != null) controlsVisible = true
                android.util.Log.d("YSMaoPlayer", "videoSize=$renderedVideoSize aspectRatio=$videoAspectRatio rotation=${videoSize.unappliedRotationDegrees}")
            }
            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.message ?: "视频加载失败，请重试或返回详情页更换线路。"
                if (!offlineOnly && vodId > 0) {
                    val sourceName = sourceOptions.getOrNull(selectedSourceIndex)?.name.orEmpty()
                    scope.launch {
                        runCatching { CmsClient.api.trackEvent("play_error", vodId, sourceName) }
                    }
                }
                android.util.Log.e("YSMaoPlayer", "playbackError=${error.errorCodeName} message=${error.message} cause=${error.cause?.javaClass?.name}:${error.cause?.message}", error)
            }
        }
        val analyticsListener = object : AnalyticsListener {
            override fun onLoadStarted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    mediaLoadGenerations[loadEventInfo.uri.toString()] = mediaLoadGeneration
                    if (mediaLoadGeneration == mediaLoadGenerations[loadEventInfo.uri.toString()]) {
                        mediaLoadInProgress = true
                        mediaLoadCompleted = false
                        mediaLoadCompletedAtMs = 0L
                        // Keep the most recent successful sample while the next segment is loading.
                        // The polling loop clears it after 4 seconds if no fresh sample arrives.
                    }
                }
            }
            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = true
                        mediaLoadCompletedAtMs = System.currentTimeMillis()
                        // Ignore tiny/instant/cache-like loads; they are not a useful
                        // representation of network throughput.
                        val elapsedMs = loadEventInfo.loadDurationMs
                        val bytes = loadEventInfo.bytesLoaded.coerceAtLeast(0L)
                        // Ignore tiny or near-instant cache-like samples that create false spikes.
                        if (elapsedMs >= 150L && bytes >= 32L * 1024L) {
                            downloadRateBps = bytes * 1_000L / elapsedMs
                            lastMediaDataAtMs = System.currentTimeMillis()
                        }
                    }
                    android.util.Log.d(
                        "YSMaoPlayer",
                        "mediaLoadCompleted host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} acceptedGeneration=${requestGeneration == mediaLoadGeneration}"
                    )
                }
            }
            override fun onLoadCanceled(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = false
                    }
                }
            }
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = false
                    }
                    android.util.Log.w(
                        "YSMaoPlayer",
                        "hlsSegmentLoadError host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} canceled=$wasCanceled error=${error.javaClass.simpleName}:${error.message}"
                    )
                }
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                firstFrameRendered = true
                firstFrameWaitSinceMs = 0L
                firstFrameWaitSeconds = 0
                if (videoAspectRatio != null) controlsVisible = true
                android.util.Log.d("YSMaoPlayer", "firstFrame renderedAt=$renderTimeMs ratio=$videoAspectRatio")
            }
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                android.util.Log.d("YSMaoPlayer", "videoDecoder=$decoderName init=${initializationDurationMs}ms")
            }
            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                android.util.Log.d("YSMaoPlayer", "audioDecoder=$decoderName init=${initializationDurationMs}ms")
            }
        }
        player.addListener(listener)
        player.addAnalyticsListener(analyticsListener)
        onDispose {
            player.removeListener(listener)
            player.removeAnalyticsListener(analyticsListener)
            val lastPosition = player.currentPosition.coerceAtLeast(0L)
            val totalDuration = player.duration
            if (lastPosition > 0L && totalDuration > 0L && lastPosition < totalDuration - 30_000L) {
                progressPrefs.edit().putLong("progress_" + current.url, lastPosition).apply()
            }
            if (temporaryBoost) {
                temporaryBoost = false
                runCatching { player.setPlaybackSpeed(speed) }
            }
            gestureHint = ""
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = originalScreenBrightness
                window.attributes = attrs
            }
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)
                        .pointerInput(player, controlsLocked, boostSpeed, speed) {
                            detectTapGestures(
                                // Compose calls onTap only for a confirmed single tap;
                                // a recognized double-tap will invoke only onDoubleTap.
                                onTap = {
                                    if (!controlsLocked) controlsVisible = !controlsVisible
                                },
                                onDoubleTap = {
                                    if (!controlsLocked) {
                                        if (player.isPlaying) { userPauseRequested = true; player.pause() }
                                        else { userPauseRequested = false; player.play() }
                                    }
                                },
                                onLongPress = {
                                    if (!controlsLocked) {
                                        temporaryBoost = true
                                        player.setPlaybackSpeed(boostSpeed)
                                        gestureHint = "${boostSpeed} 倍速播放中"
                                    }
                                },
                                onPress = {
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        if (temporaryBoost) {
                                            temporaryBoost = false
                                            player.setPlaybackSpeed(speed)
                                            gestureHint = ""
                                        }
                                    }
                                }
                            )
                        }
                        .pointerInput(duration, player, controlsLocked) {
                            var dragStartPosition = 0L
                            var accumulated = 0L
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    dragStartPosition = player.currentPosition.coerceAtLeast(0L)
                                    accumulated = 0L
                                    gestureOffsetMs = 0L
                                    if (!controlsLocked) {
                                        gestureSeeking = true
                                        seekFeedbackVisible = false
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    if (!controlsLocked) {
                                        accumulated += (dragAmount * 80f).toLong()
                                        gestureOffsetMs = accumulated
                                        change.consume()
                                    }
                                },
                                onDragEnd = {
                                    val target = (dragStartPosition + accumulated).coerceIn(0L, duration.coerceAtLeast(1L))
                                    if (accumulated != 0L) {
                                        player.seekTo(target)
                                        position = target
                                        controlsVisible = true
                                        seekFeedbackVisible = true
                                        scope.launch {
                                            delay(900L)
                                            seekFeedbackVisible = false
                                            gestureOffsetMs = 0L
                                        }
                                    }
                                    gestureSeeking = false
                                },
                                onDragCancel = {
                                    gestureSeeking = false
                                    seekFeedbackVisible = false
                                    gestureOffsetMs = 0L
                                }
                            )
                        }
                        .pointerInput(controlsLocked, embedded) {
                            var adjustSide = 0
                            var volumeAtDragStart = 0
                            var accumulatedVolumeDrag = 0f
                            var maxVolumeAtDragStart = 1
                            val topSystemGestureExclusionPx = 72.dp.toPx()
                            detectVerticalDragGestures(
                                onDragStart = { offset ->
                                    // In fullscreen, reserve the top edge for Android's
                                    // status-bar / notification-shade swipe. Never treat
                                    // that gesture as a player brightness or volume drag.
                                    adjustSide = if (!embedded && offset.y <= topSystemGestureExclusionPx) {
                                        0
                                    } else if (offset.x < size.width / 2f) -1 else 1
                                    if (adjustSide > 0) {
                                        volumeAtDragStart = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        maxVolumeAtDragStart = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        accumulatedVolumeDrag = 0f
                                    }
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    if (!controlsLocked && adjustSide != 0) {
                                        if (adjustSide < 0) {
                                            val attrs = activity?.window?.attributes
                                            if (attrs != null) {
                                                val currentBrightness = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                                attrs.screenBrightness = (currentBrightness - dragAmount / size.height.toFloat()).coerceIn(0.05f, 1f)
                                                activity.window.attributes = attrs
                                                gestureHint = "亮度 " + (attrs.screenBrightness * 100).toInt() + "%"
                                            }
                                        } else {
                                            accumulatedVolumeDrag += dragAmount
                                            val pixelsPerStep = (size.height.toFloat() * 0.65f / maxVolumeAtDragStart).coerceAtLeast(1f)
                                            val volumeSteps = (accumulatedVolumeDrag / pixelsPerStep).roundToInt()
                                            val nextVolume = (volumeAtDragStart - volumeSteps).coerceIn(0, maxVolumeAtDragStart)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                            isMuted = nextVolume == 0
                                            if (nextVolume > 0) lastAudibleVolume = nextVolume
                                            gestureHint = "音量 " + ((nextVolume * 100) / maxVolumeAtDragStart) + "%"
                                        }
                                        change.consume()
                                    }
                                },
                                onDragEnd = { scope.launch { delay(700); gestureHint = "" } },
                                onDragCancel = { gestureHint = "" }
                            )
                        }
                    ) {
        // AndroidView.factory is not rerun when the captured player changes.
        // Key the View by the ExoPlayer instance so a new movie gets a fresh TextureView.
        androidx.compose.runtime.key(player) {
            AndroidView(
            factory = { ctx ->
                val textureView = TextureView(ctx).apply { alpha = 0f }
                AspectRatioFrameLayout(ctx).apply {
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                    setAspectRatio(0f)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    addView(textureView, android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    ))
                    // Let Media3 own TextureView.SurfaceTextureListener. A second
                    // listener replaces Media3's listener and can break surface lifecycle.
                    player.setVideoTextureView(textureView)
                    android.util.Log.d("YSMaoPlayer", "TextureView attached inside FIT frame")
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { frame ->
                val ratio = videoAspectRatio
                frame.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                if (ratio != null && ratio.isFinite() && ratio > 0f) {
                    frame.setAspectRatio(ratio)
                }
                // Keep the TextureView attached so Media3 retains surface ownership,
                // but reveal pixels only after this episode has a valid ratio and frame.
                frame.getChildAt(0)?.alpha = if (firstFrameRendered && ratio != null && ratio > 0f) 1f else 0f
            },
            onRelease = { frame ->
                (frame.getChildAt(0) as? TextureView)?.let(player::clearVideoTextureView)
            }
            )
        }

        if (activeDlnaDevice != null) {
            val castDevice = activeDlnaDevice!!
            Box(
                Modifier.fillMaxSize().background(Color(0xFF101820)).clickable { },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(Icons.Default.Cast, contentDescription = null,
                        tint = Color(0xFF8FC5FF), modifier = Modifier.size(36.dp))
                    Text("正在投屏", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(castDevice.name, color = Color(0xFFCBD5E1), fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(current.name, color = Color(0xFF94A3B8), fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (dlnaMessage.isNotBlank()) {
                        Text(dlnaMessage, color = Color(0xFF94A3B8), fontSize = 11.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                    TextButton(onClick = {
                        val device = activeDlnaDevice
                        CastSessionController.stop()
                        activeDlnaDevice = null
                        dlnaReadyUrl = ""
                        dlnaMessage = ""
                        if (device != null) scope.launch {
                            runCatching { DlnaRenderer.stop(device) }
                        }
                        player.pause()
                        controlsLocked = false
                        controlsVisible = true
                    }) {
                        Text("结束投屏", color = Color(0xFF8FC5FF), fontSize = 13.sp)
                    }
                }
            }
        }

        val showNetworkStatus = showNetworkMonitor && !embedded && !offlineOnly &&
            activeDlnaDevice == null && permissionGranted == true && playbackError.isBlank() &&
            playbackState != Player.STATE_ENDED && (
                playbackState == Player.STATE_BUFFERING ||
                playbackState == Player.STATE_IDLE ||
                mediaLoadInProgress ||
                mediaLoadCompleted ||
                isPlaying ||
                (hasStartedPlayback && !isPlaying && playbackState == Player.STATE_READY)
            )
        if (showNetworkStatus) {
            val statusLabel = when {
                playbackState == Player.STATE_BUFFERING && hasStartedPlayback -> "正在缓冲"
                playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE -> "正在连接"
                mediaLoadInProgress -> "正在加载"
                mediaLoadCompleted && !isPlaying -> "正在加载"
                isPlaying -> "正在播放 · 空闲"
                else -> "已暂停"
            }
            val networkDemandActive = mediaLoadInProgress ||
                playbackState == Player.STATE_BUFFERING || mediaLoadCompleted
            val hasFreshSpeedSample = downloadRateBps > 0L && lastMediaDataAtMs > 0L &&
                System.currentTimeMillis() - lastMediaDataAtMs <= 4_000L
            val rateLabel = when {
                !networkDemandActive -> ""
                !hasFreshSpeedSample -> "测速中"
                downloadRateBps >= 1024L * 1024L ->
                    String.format(java.util.Locale.US, "%.1f MB/s", downloadRateBps / (1024.0 * 1024.0))
                downloadRateBps >= 1024L ->
                    String.format(java.util.Locale.US, "%.0f KB/s", downloadRateBps / 1024.0)
                else -> "$downloadRateBps B/s"
            }
            if (statusLabel.isNotBlank()) {
                Row(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 78.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xB817202B))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(
                        when {
                            playbackState == Player.STATE_BUFFERING -> Color(0xFFFFC66D)
                            isPlaying -> Color(0xFF65D6A0)
                            else -> Color(0xFF9AA8B8)
                        }
                    ))
                    Text(statusLabel, color = Color(0xFFE5EBF2),
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    if (rateLabel.isNotBlank()) {
                        Box(Modifier.width(1.dp).height(12.dp).background(Color(0x557F8B99)))
                        Text(rateLabel, color = Color.White, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
        LaunchedEffect(pauseAdVisible, adConfig?.pauseAdMediaUrl, adConfig?.pauseAdMediaType) {
            if (pauseAdVisible && adConfig?.pauseAdMediaType != "video" &&
                context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                    .getString("username", "").orEmpty().isNotBlank()) {
                runCatching { CmsClient.api.trackEvent("ad_impression", slot = "pause") }
            }
        }
        if (pauseAdVisible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true &&
            adConfig.pauseAdMediaType == "video") {
            ModernAdPlayback(
                mediaType = "video",
                mediaUrl = adConfig.pauseAdMediaUrl,
                durationSeconds = 300,
                skipEnabled = true,
                skipAfterSeconds = 0,
                clickUrl = adConfig.pauseAdLink,
                muted = true,
                statSlot = "pause",
                onFinished = {
                    pauseAdVisible = false
                    pauseAdDismissed = true
                    controlsVisible = true
                }
            )
        } else if (pauseAdVisible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = posterUrl(adConfig.pauseAdMediaUrl),
                    contentDescription = "暂停广告",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                        .heightIn(max = 280.dp).clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = adConfig.pauseAdLink.isNotBlank()) {
                            scope.launch { runCatching { CmsClient.api.trackEvent("ad_click", slot = "pause") } }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(adConfig.pauseAdLink))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                    contentScale = ContentScale.Fit
                )
                Row(Modifier.align(Alignment.TopEnd).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("广告", color = Color.White, modifier = Modifier
                        .clip(RoundedCornerShape(16.dp)).background(Color(0xAA17191D))
                        .padding(horizontal = 10.dp, vertical = 6.dp))
                    IconButton(onClick = {
                        pauseAdVisible = false
                        pauseAdDismissed = true
                        controlsVisible = true
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭广告", tint = Color.White)
                    }
                }
            }
        }
        if (playbackError.isBlank() && (permissionGranted == true || offlineOnly) &&
            player.playWhenReady && (playbackState == Player.STATE_BUFFERING ||
                (!firstFrameRendered && firstFrameWaitSinceMs > 0L))) {
            Column(Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(38.dp),
                    color = Color.White,
                    strokeWidth = 3.dp
                )
                Text(
                    if (hasStartedPlayback) "视频缓冲中…" else "正在连接视频源…",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val waitedSeconds = maxOf(bufferingSeconds, firstFrameWaitSeconds)
                if (waitedSeconds >= 15) {
                    Text("网络响应较慢，已等待 ${waitedSeconds} 秒", color = Color(0xFFE3E8EF),
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        bufferingSinceMs = System.currentTimeMillis()
                        bufferingSeconds = 0
                        firstFrameWaitSinceMs = System.currentTimeMillis()
                        firstFrameWaitSeconds = 0
                        player.seekTo(player.currentPosition.coerceAtLeast(0L))
                        player.prepare()
                        player.playWhenReady = true
                    }) { Text("重新连接", color = Color.White) }
                }
            }
        } else if (permissionGranted == null && !offlineOnly && !isPlaying) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp))
                .background(Color(0xD9222933)).padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!permissionCheckFailed) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                Text(if (permissionCheckFailed) "会员验证暂时没有响应" else "正在验证会员身份…",
                    color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Text(if (permissionCheckFailed) "网络响应较慢，不会据此判定为非会员" else "正在加载播放数据…",
                    color = Color(0xFFD6DCE5), style = MaterialTheme.typography.labelSmall)
                if (permissionCheckFailed) TextButton(onClick = onRetryPermission) {
                    Text("点击重试", color = Color.White)
                }
            }
        } else if (permissionGranted == false) {
            Text("当前账号暂无播放权限", Modifier.align(Alignment.Center)
                .clip(RoundedCornerShape(14.dp)).background(Color(0xD9222933)).padding(18.dp), color = Color.White)
        }
        if (!playerOverlayBlocking && (gestureSeeking || seekFeedbackVisible)) {
            Row(
                Modifier.align(Alignment.Center).offset(y = (-76).dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xCC17191D)).padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (gestureOffsetMs >= 0) Icons.Default.FastForward else Icons.Default.FastRewind,
                    contentDescription = null, tint = Color.White
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    (if (gestureOffsetMs >= 0) "快进 " else "后退 ") +
                        "${(abs(gestureOffsetMs) / 1000L)} 秒",
                    color = Color.White, fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!playerOverlayBlocking && (permissionGranted == true || offlineOnly) && controlsLocked) {
            // Keep the unlock action right-aligned; only fullscreen applies cutout insets.
            IconButton(
                onClick = { controlsLocked = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.CenterEnd)
                    .then(if (embedded) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout))
                    .padding(end = 12.dp)
                    .size(if (embedded) 38.dp else 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99000000))
            ) {
                Icon(Icons.Default.Lock, contentDescription = "已锁定，点击解锁", tint = Color.White)
            }
        }
        if (!playerOverlayBlocking && (permissionGranted == true || offlineOnly) && gestureHint.isNotBlank()) {
            Text(gestureHint,
                Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC17191D))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        if (!playerOverlayBlocking && playbackState == Player.STATE_ENDED) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(20.dp))
                .background(Color(0xE6222933)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(if (index < episodes.lastIndex) "即将播放下一集" else if (episodes.size > 1) "已播放至最新一集" else "播放完成",
                    color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                if (index < episodes.lastIndex) {
                    Text(if (autoNextEnabled && !autoNextCancelled) "将在 $autoNextCountdown 秒后自动播放" else "自动连播已暂停",
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { autoNextCancelled = true; autoNextCountdown = 0 }) {
                            Text("取消自动播放", color = Color.White)
                        }
                        Button(onClick = { autoNextCancelled = true; index += 1; onEpisodeSelected(index) },
                            colors = ButtonDefaults.buttonColors(containerColor = ModernAccent)) { Text("立即播放") }
                    }
                } else {
                    Text(if (episodes.size > 1) "暂无新集，等待更新" else "可以重新播放当前内容",
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { player.seekTo(0L); player.play(); controlsVisible = true }) {
                            Text("重新播放", color = Color.White)
                        }
                        TextButton(onClick = onBack) { Text("返回", color = Color.White) }
                    }
                }
            }
        }
        if (!playerOverlayBlocking && playbackState != Player.STATE_ENDED &&
            (permissionGranted == true || offlineOnly) && controlsVisible && !controlsLocked) {
            // Keep the overlay on the exact video bounds. Fullscreen edge controls avoid the cutout;
            // the center transport controls must remain centered on the actual video surface.
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent, Color.Transparent, Color(0xC9000000)))
            )) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.White)
                    }
                    // Keep episode information in compact mode; only the movie title is removed.
                    Text(
                        if (offlineOnly) "离线观看 · ${current.name}" else current.name,
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (!offlineOnly) {
                        IconButton(onClick = {
                            // Show immediate feedback; permission/network discovery may take several seconds.
                            dlnaDialog = true
                            dlnaSearching = true
                            dlnaDevices = emptyList()
                            dlnaMessage = "正在检查投屏权限…"
                            scope.launch {
                                val allowed = checkFeaturePermission("cast") == true
                                if (!allowed) {
                                    dlnaSearching = false
                                    dlnaMessage = "当前账号暂无投屏权限，请先登录并检查会员状态。"
                                    return@launch
                                }
                                dlnaMessage = "正在搜索附近设备…"
                                runCatching { DlnaRenderer.discover(context) }
                                    .onSuccess {
                                        dlnaDevices = it
                                        dlnaMessage = if (it.isEmpty()) "未发现电视，请确认手机与电视连接同一 Wi-Fi，并开启电视的 DLNA 投屏。" else ""
                                    }
                                    .onFailure { dlnaMessage = it.message ?: "搜索电视失败，请检查局域网权限。" }
                                dlnaSearching = false
                            }
                        }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.Cast, contentDescription = "投屏", tint = Color.White)
                        }
                    }
                }
                if (!controlsLocked) {
                    IconButton(
                        onClick = { controlsLocked = true; controlsVisible = false },
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .then(if (embedded) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout))
                            .padding(end = 12.dp)
                            .size(if (embedded) 38.dp else 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x99000000))
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = "未锁定，点击锁定", tint = Color.White)
                    }
                }
                // The center transport button must never overlap the buffering indicator.
                if (playbackState != Player.STATE_BUFFERING) {
                    Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        IconButton(onClick = {
                            if (player.isPlaying) { userPauseRequested = true; player.pause() }
                            else { userPauseRequested = false; player.play() }
                        },
                            modifier = Modifier.size(if (embedded) 48.dp else 64.dp)) {
                            Icon(if (isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                                contentDescription = if (isPlaying) "暂停" else "播放", tint = Color.White,
                                modifier = Modifier.size(if (embedded) 42.dp else 58.dp))
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = if (embedded) 8.dp else 16.dp, vertical = 3.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatPlaybackTime(position), color = Color.White,
                            style = MaterialTheme.typography.labelSmall)
                        Canvas(
                            Modifier.weight(1f).height(26.dp).padding(horizontal = 9.dp)
                                .pointerInput(duration) {
                                    detectTapGestures { offset ->
                                        val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val target = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        position = target
                                        player.seekTo(target)
                                    }
                                }
                                .pointerInput(duration) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            seekTargetPosition = (duration.coerceAtLeast(1L) * fraction).toLong()
                                            seekBarDragging = true
                                            controlsVisible = true
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            seekTargetPosition = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        },
                                        onDragEnd = { player.seekTo(seekTargetPosition); seekBarDragging = false },
                                        onDragCancel = { seekBarDragging = false }
                                    )
                                }
                        ) {
                            val trackY = size.height / 2f
                            val displayPosition = if (seekBarDragging) seekTargetPosition else position
                            val progressX = (displayPosition.toFloat() / duration.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f) * size.width
                            drawLine(
                                color = Color(0x668B96A5),
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(size.width, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            val bufferedX = (bufferedPosition.toFloat() / duration.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f) * size.width
                            if (bufferedX > 0f) drawLine(
                                color = Color(0x99D5DCE5),
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(bufferedX, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            if (progressX > 0f) drawLine(
                                color = ModernAccent,
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(progressX, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5.dp.toPx(),
                                center = androidx.compose.ui.geometry.Offset(progressX.coerceIn(0f, size.width), trackY)
                            )
                        }
                        Text(if (seekBarDragging) "目标 " + formatPlaybackTime(seekTargetPosition) else formatPlaybackTime(duration), color = Color.White,
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Secondary play/pause control occupies the former bottom-left lock position.
                            IconButton(
                                onClick = {
                                    if (player.isPlaying) { userPauseRequested = true; player.pause() }
                                    else { userPauseRequested = false; player.play() }
                                },
                                modifier = Modifier.size(if (embedded) 34.dp else 40.dp)
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "暂停" else "播放",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = {
                                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    if (isMuted || currentVolume == 0) {
                                        val restoreVolume = lastAudibleVolume.coerceAtLeast(1)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restoreVolume, 0)
                                        lastAudibleVolume = restoreVolume
                                        isMuted = false
                                    } else {
                                        lastAudibleVolume = currentVolume.coerceAtLeast(1)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                                        isMuted = true
                                    }
                                    controlsVisible = true
                                },
                                modifier = Modifier.size(if (embedded) 34.dp else 38.dp)
                            ) {
                                Icon(
                                    if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                    contentDescription = if (isMuted) "取消静音" else "静音",
                                    tint = Color.White
                                )
                            }
                            if (!embedded && episodes.size > 1) {
                                IconButton(
                                    onClick = { if (index > 0) { index -= 1; controlsVisible = true } },
                                    enabled = index > 0,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "上一集",
                                        tint = if (index > 0) Color.White else Color(0xFF777777))
                                }
                                IconButton(
                                    onClick = { if (index < episodes.lastIndex) { index += 1; controlsVisible = true } },
                                    enabled = index < episodes.lastIndex,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "下一集",
                                        tint = if (index < episodes.lastIndex) Color.White else Color(0xFF777777))
                                }
                            }
                            if (!embedded && episodes.isNotEmpty()) {
                                Box {
                                    TextButton(
                                        onClick = { playerPanel = if (playerPanel == "episodes") "" else "episodes" },
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        Icon(Icons.Default.VideoLibrary, null, tint = Color.White,
                                            modifier = Modifier.size(if (embedded) 17.dp else 20.dp))
                                        Text("选集", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (playerPanel == "episodes") Popup(
                                        onDismissRequest = { playerPanel = "" },
                                        popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                        properties = androidx.compose.ui.window.PopupProperties(
                                            focusable = true,
                                            dismissOnBackPress = true,
                                            dismissOnClickOutside = true
                                        )
                                    ) {
                                        Surface(
                                            modifier = Modifier.width(300.dp).heightIn(max = 340.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF18212C),
                                            shadowElevation = 16.dp
                                        ) {
                                            Column(Modifier.fillMaxWidth()) {
                                                Row(
                                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("选择集数", color = Color.White, modifier = Modifier.weight(1f))
                                                    TextButton(onClick = { episodeDescending = !episodeDescending }) {
                                                        Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                                                    }
                                                }
                                                LazyColumn(
                                                    state = episodeListState,
                                                    modifier = Modifier.fillMaxWidth().height(episodeListHeight),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    items(episodeRows.size) { rowIndex ->
                                                        val row = episodeRows[rowIndex]
                                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            row.forEach { ep ->
                                                                val epIndex = episodes.indexOf(ep)
                                                                val selected = epIndex == selectedIndex
                                                                Surface(
                                                                    Modifier.weight(1f).padding(vertical = 3.dp).height(38.dp).clickable {
                                                                        index = epIndex
                                                                        onEpisodeSelected(epIndex)
                                                                        playerPanel = ""
                                                                        controlsVisible = true
                                                                    },
                                                                    shape = RoundedCornerShape(9.dp),
                                                                    color = if (selected) Color(0xFF183B59) else Color(0xFF252D38)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Text(
                                                                            ep.name,
                                                                            modifier = Modifier.fillMaxWidth().then(
                                                                                if (selected) Modifier.basicMarquee(
                                                                                    iterations = Int.MAX_VALUE,
                                                                                    initialDelayMillis = 900,
                                                                                    repeatDelayMillis = 900
                                                                                ) else Modifier
                                                                            ),
                                                                            color = if (selected) ModernAccent else Color.White,
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            maxLines = 1,
                                                                            softWrap = false,
                                                                            textAlign = TextAlign.Center
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (!embedded && sourceOptions.size > 1) {
                                TextButton(
                                    onClick = {
                                        sourceDialog = true
                                        playerPanel = "source"
                                        controlsVisible = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) {
                                    Text("线路", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (sourceDialog) Dialog(
                                onDismissRequest = { sourceDialog = false; playerPanel = "" }
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 360.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    color = Color(0xFF20242B),
                                    shadowElevation = 20.dp
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "选择播放线路",
                                                color = Color.White, fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { sourceDialog = false; playerPanel = "" },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Default.Close, null,
                                                    tint = Color(0xFFADB5C0), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Column(
                                            Modifier.fillMaxWidth().heightIn(max = 320.dp)
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            sourceOptions.forEachIndexed { sourceIndex, source ->
                                                val selected = sourceIndex == selectedSourceIndex
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().clickable {
                                                        // Route through the shared matcher. Matching episodes continue
                                                        // immediately; unmatched episodes enter explicit manual selection.
                                                        onSourceSelected(sourceIndex)
                                                        sourceDialog = false
                                                        playerPanel = ""
                                                        controlsVisible = true
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (selected) Color(0xFF293D38) else Color(0xFF2A2F38),
                                                    border = if (selected) androidx.compose.foundation.BorderStroke(
                                                        1.dp, Color(0xFF43B987)
                                                    ) else null
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                            Text(source.name, color = Color.White,
                                                                fontSize = 14.sp,
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text("${source.episodes.size} 集", color = Color(0xFF9EA8B5),
                                                                fontSize = 11.sp)
                                                        }
                                                        Icon(Icons.Default.ChevronRight, null,
                                                            tint = Color(0xFF8993A0), modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!embedded) {
                            Box {
                                TextButton(onClick = { playerPanel = if (playerPanel == "speed") "" else "speed" },
                                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                                    Text(if (temporaryBoost) "${boostSpeed}x" else "${speed}x",
                                        color = if (temporaryBoost) ModernAccent else Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                DropdownMenu(expanded = playerPanel == "speed",
                                    onDismissRequest = { playerPanel = "" },
                                    modifier = Modifier.background(Color(0xFF18212C)).width(316.dp)) {
                                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(Modifier.weight(1.15f)) {
                                            Text("常规倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).chunked(3).forEach { rates ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    rates.forEach { rate ->
                                                        TextButton(
                                                            onClick = {
                                                                speed = rate
                                                                playerPrefs.edit().putFloat("speed", rate).apply()
                                                                playerPanel = ""
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Text("${rate}x",
                                                                color = if (speed == rate) ModernAccent else Color.White,
                                                                style = MaterialTheme.typography.labelMedium)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Column(Modifier.weight(0.85f)) {
                                            Text("长按临时倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(2f, 3f, 4f).forEach { rate ->
                                                TextButton(
                                                    onClick = {
                                                        boostSpeed = rate
                                                        playerPrefs.edit().putFloat("boost_speed", rate).apply()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("${rate}x",
                                                        color = if (boostSpeed == rate) ModernAccent else Color.White,
                                                        style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Box {
                                IconButton(onClick = { playerPanel = if (playerPanel == "more") "" else "more" },
                                    modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "更多设置", tint = Color.White)
                                }
                                if (playerPanel == "more" || playerPanel == "skip") {
                                Popup(
                                    onDismissRequest = { playerPanel = ""; skipSettingsVisible = false },
                                    popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                    properties = androidx.compose.ui.window.PopupProperties(
                                        focusable = true,
                                        dismissOnBackPress = true,
                                        dismissOnClickOutside = true
                                    )
                                ) {
                                    Surface(
                                        modifier = Modifier.widthIn(max = 286.dp).heightIn(max = 390.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF18212C)
                                    ) {
                                        Column(
                                            modifier = Modifier.verticalScroll(rememberScrollState())
                                        ) {
                                            if (playerPanel == "more") {
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "手机自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (autoNextEnabled) "当前集播放结束后，自动接着播放下一集" else "当前集播放结束后，停止播放",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = autoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                autoNextEnabled = !autoNextEnabled
                                                playerPrefs.edit().putBoolean("auto_next", autoNextEnabled).apply()
                                                if (!autoNextEnabled) { autoNextCancelled = true; autoNextCountdown = 0 }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "投屏自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (castAutoNextEnabled) "当前集播放结束后，投屏自动切换下一集" else "当前集播放结束后，投屏停留在本集",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = castAutoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                castAutoNextEnabled = !castAutoNextEnabled
                                                playerPrefs.edit().putBoolean("cast_auto_next", castAutoNextEnabled).apply()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "显示播放网速",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (showNetworkMonitor) "全屏时显示播放状态和最近分片速度" else "已隐藏播放状态和网速显示",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = showNetworkMonitor,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showNetworkMonitor = !showNetworkMonitor
                                                playerPrefs.edit().putBoolean("show_network_monitor", showNetworkMonitor).apply()
                                            }
                                        )
                                            }
                                            if (playerPanel == "more") {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text("片头片尾", color = Color(0xFFF5F7FA),
                                                                fontWeight = FontWeight.SemiBold,
                                                                style = MaterialTheme.typography.bodyMedium)
                                                            Text(
                                                                if (skipConfig.introEndMs > 0L || skipConfig.outroStartMs > 0L)
                                                                    "已为本片所有集数设置跳过时间" else "为当前影片设置片头和片尾",
                                                                color = Color(0xFFB8C3D0),
                                                                style = MaterialTheme.typography.labelSmall
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        playerPanel = "skip"
                                                        skipSettingsVisible = true
                                                    }
                                                )
                                            } else if (playerPanel == "skip") {
                                                SkipIntroOutroPanel(
                                                    config = skipConfig,
                                                    autoSkipEnabled = autoSkipEnabled,
                                                    currentPositionMs = position,
                                                    durationMs = duration,
                                                    onSave = { updated ->
                                                        skipConfig = updated
                                                        SkipIntroOutroStore.save(context, skipConfigKey, updated)
                                                    },
                                                    onAutoSkipChange = { enabled ->
                                                        autoSkipEnabled = enabled
                                                        SkipIntroOutroStore.setAutoSkipEnabled(context, enabled)
                                                    },
                                                    onClear = {
                                                        SkipIntroOutroStore.clear(context, skipConfigKey)
                                                        skipConfig = SkipIntroOutroConfig()
                                                    },
                                                    onDismiss = {
                                                        skipSettingsVisible = false
                                                        playerPanel = "more"
                                                    }
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                                }
                            }
                            if (!embedded) {
                                IconButton(onClick = onToggleOrientation, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "切换横竖屏", tint = Color.White)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val ratio = videoAspectRatio ?: return@IconButton
                                    onToggleFullscreen(ratio > 1f)
                                },
                                modifier = Modifier.size(if (embedded) 36.dp else 38.dp)
                            ) {
                                Icon(
                                    if (embedded) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                                    contentDescription = if (embedded) "全屏播放" else "退出全屏",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResumeDialog && pendingResumePosition > 0L) {
        Dialog(
            onDismissRequest = {
                player.seekTo(0L)
                progressPrefs.edit().remove("progress_" + current.url).apply()
                player.play()
                showResumeDialog = false
                controlsVisible = true
            }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 20.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFEAF3FF)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = ModernAccent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(13.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "继续上次播放？",
                                color = Color(0xFF202833),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "已为你保存上次观看进度",
                                color = Color(0xFF8792A0),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp),
                        color = Color(0xFFF5F8FC)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                current.name.ifBlank { "当前播放内容" },
                                color = Color(0xFF354253),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("上次看到", color = Color(0xFF8792A0), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    formatPlaybackTime(pendingResumePosition),
                                    color = ModernAccent,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                player.seekTo(0L)
                                progressPrefs.edit().remove("progress_" + current.url).apply()
                                player.play()
                                showResumeDialog = false
                                controlsVisible = true
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE3E8EF)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF687586))
                        ) {
                            Text("从头播放", fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = {
                                player.seekTo(pendingResumePosition)
                                player.play()
                                showResumeDialog = false
                                controlsVisible = true
                            },
                            modifier = Modifier.weight(1.35f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ModernAccent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("继续播放", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (downloadDialog && !offlineOnly) {
        ModalBottomSheet(
            onDismissRequest = { downloadDialog = false },
            containerColor = Color.White,
            contentColor = Color(0xFF20242B),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD7DDE5)) }
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("下载剧集", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, color = Color(0xFF20242B))
                        Text("选择需要加入离线下载的集数", style = MaterialTheme.typography.bodySmall,
                            color = ModernMuted)
                    }
                    TextButton(onClick = { episodeDescending = !episodeDescending }) {
                        Icon(Icons.Default.SwapVert, null, modifier = Modifier.size(18.dp), tint = ModernAccent)
                        Spacer(Modifier.width(4.dp))
                        Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                    }
                    IconButton(onClick = { downloadDialog = false }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = ModernMuted)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF4F6F8)).clickable {
                            selectedDownloadUrls = if (selectedDownloadUrls.size == episodes.size) emptySet()
                                else episodes.map { it.url }.toSet()
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = episodes.isNotEmpty() && selectedDownloadUrls.size == episodes.size,
                        onCheckedChange = { checked ->
                            selectedDownloadUrls = if (checked) episodes.map { it.url }.toSet() else emptySet()
                        },
                        colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                    )
                    Text("全选", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${selectedDownloadUrls.size} / ${episodes.size} 集已选",
                        color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                }
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (if (episodeDescending) episodes.reversed() else episodes).forEach { ep ->
                        val selected = ep.url in selectedDownloadUrls
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedDownloadUrls = if (selected) selectedDownloadUrls - ep.url
                                        else selectedDownloadUrls + ep.url
                                }.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { checked ->
                                    selectedDownloadUrls = if (checked) selectedDownloadUrls + ep.url
                                        else selectedDownloadUrls - ep.url
                                },
                                colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                            )
                            Text(ep.name, color = Color(0xFF303844), modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) {
                                Text("已下载", color = Color(0xFF249B69),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        val orderedEpisodes = if (episodeDescending) episodes.reversed() else episodes
                        orderedEpisodes.filter { it.url in selectedDownloadUrls }.forEach(onDownload)
                        downloadDialog = false
                        selectedDownloadUrls = emptySet()
                    },
                    enabled = selectedDownloadUrls.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ModernAccent)
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("加入下载 · ${selectedDownloadUrls.size} 集", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
    if (dlnaDialog) {
        Dialog(onDismissRequest = { dlnaDialog = false }) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 18.dp
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 500.dp).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("投屏到设备", style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold, color = Color(0xFF20242B))
                            Text("确保手机与电视连接同一 Wi-Fi", color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { dlnaDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", tint = ModernMuted)
                        }
                    }
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dlnaSearching) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = ModernAccent)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(if (dlnaMessage == "正在检查投屏权限…") "正在检查投屏权限" else "正在搜索附近设备", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                                Text(if (dlnaMessage == "正在检查投屏权限…") "请稍候" else "请稍候，正在扫描局域网", color = ModernMuted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (dlnaDevices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            dlnaDevices.forEach { device ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                        .clickable {
                                            dlnaMessage = "正在连接：${device.name}"
                                            scope.launch {
                                                if (checkFeaturePermission("cast") != true) {
                                                    dlnaMessage = "当前账号暂无投屏权限，请先检查会员状态。"
                                                    dlnaDevices = emptyList()
                                                    return@launch
                                                }
                                                player.pause()
                                                player.playWhenReady = false
                                                activeDlnaDevice = device
                                            }
                                        }.padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFFF2F4F7)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Tv, null, tint = ModernAccent, modifier = Modifier.size(23.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(device.name, color = Color(0xFF263445),
                                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis)
                                        Text("DLNA 设备", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = ModernMuted)
                                }
                            }
                        }
                    } else if (!dlnaSearching) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFF4F6F8)).padding(vertical = 22.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.TvOff, null, tint = Color(0xFF98A3B2), modifier = Modifier.size(34.dp))
                            Text("暂未发现可用设备", color = Color(0xFF344054), fontWeight = FontWeight.SemiBold)
                            Text(dlnaMessage.ifBlank { "检查电视投屏功能和 Wi-Fi 连接后重试" }, color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                    if (dlnaMessage.isNotBlank() && dlnaDevices.isNotEmpty()) {
                        Text(dlnaMessage, color = if (dlnaMessage.contains("失败") || dlnaMessage.contains("暂无")) Color(0xFFB54747) else ModernMuted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    }
                    if (!dlnaSearching) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    dlnaSearching = true
                                    dlnaDevices = emptyList()
                                    dlnaMessage = "正在检查投屏权限…"
                                    val allowed = checkFeaturePermission("cast") == true
                                    if (!allowed) {
                                        dlnaMessage = "当前账号暂无投屏权限，请先登录并检查会员状态。"
                                        dlnaSearching = false
                                        return@launch
                                    }
                                    dlnaMessage = ""
                                    runCatching { DlnaRenderer.discover(context) }
                                        .onSuccess { dlnaDevices = it; dlnaMessage = if (it.isEmpty()) "未发现电视，请检查同一 Wi-Fi。" else "" }
                                        .onFailure { dlnaMessage = it.message ?: "搜索失败" }
                                    dlnaSearching = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !dlnaSearching
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(if (dlnaSearching) "正在搜索…" else "重新搜索设备")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerWindowMode(fullScreen: Boolean, landscapeMode: Boolean) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val window = activity?.window
    val originalOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    val controller = remember(window) { window?.let { WindowInsetsControllerCompat(it, it.decorView) } }
    val originalBarsBehavior = remember(window) {
        controller?.systemBarsBehavior ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    }
    SideEffect {
        activity?.requestedOrientation = when {
            fullScreen && landscapeMode -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            fullScreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> originalOrientation
        }
        if (fullScreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.systemBarsBehavior = originalBarsBehavior
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = originalOrientation
            controller?.systemBarsBehavior = originalBarsBehavior
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
