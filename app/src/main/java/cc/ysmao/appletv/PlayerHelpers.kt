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
    sessionKey: Any? = null,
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
    val adPlayer = remember(sessionKey, mediaType, mediaUrl) {
        if (mediaType == "video" && mediaUrl.isNotBlank()) {
            ExoPlayer.Builder(context.applicationContext).build()
        } else null
    }
    var remaining by remember(sessionKey, mediaUrl, skipAfterSeconds) { mutableIntStateOf(skipAfterSeconds.coerceIn(0, 120)) }
    var completed by remember(sessionKey, mediaUrl) { mutableStateOf(false) }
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
    LaunchedEffect(adPlayer, sessionKey, mediaUrl) {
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
    LaunchedEffect(sessionKey, mediaUrl, skipAfterSeconds) {
        val deadline = android.os.SystemClock.elapsedRealtime() + skipAfterSeconds.coerceIn(0, 120) * 1000L
        while (!completed) {
            val left = deadline - android.os.SystemClock.elapsedRealtime()
            remaining = ((left.coerceAtLeast(0L) + 999L) / 1000L).toInt()
            if (left <= 0L) break
            delay(minOf(left, 100L))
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
                    enabled = remaining <= 0 && !completed,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = Color(0x99000000),
                        contentColor = Color.White,
                        disabledContainerColor = Color(0x99000000),
                        disabledContentColor = Color.LightGray
                    )
                ) {
                    Text(if (remaining > 0) "跳过 ${remaining}秒" else "跳过",
                        style = MaterialTheme.typography.labelSmall)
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

