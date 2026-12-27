package cc.ysmao.appletv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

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
    var impressionTracked by remember(sessionKey, mediaUrl, statSlot) { mutableStateOf(false) }
    fun trackImpression() {
        if (!impressionTracked) {
            impressionTracked = true
            trackAdEvent(statScope, context, "ad_impression", statSlot)
        }
    }
    fun openAdLink() {
        if (clickUrl.isNotBlank()) {
            trackAdEvent(statScope, context, "ad_click", statSlot)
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
    var playedMs by remember(sessionKey, mediaUrl) { mutableLongStateOf(0L) }
    var imageLoaded by remember(sessionKey, mediaUrl) { mutableStateOf(false) }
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
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) trackImpression()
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
    LaunchedEffect(adPlayer, sessionKey, mediaUrl, durationSeconds) {
        if (mediaUrl.isBlank()) {
            finishAd()
        } else if (adPlayer != null) {
            runCatching {
                adPlayer.setMediaItem(MediaItem.fromUri(mediaUrl))
                adPlayer.volume = if (muted) 0f else 1f
                adPlayer.prepare()
                adPlayer.playWhenReady = true
            }.onFailure { finishAd() }
        }
        val durationMs = durationSeconds.coerceIn(1, 300) * 1000L
        val skipMs = skipAfterSeconds.coerceIn(0, 120) * 1000L
        var lastTick = android.os.SystemClock.elapsedRealtime()
        while (!completed && playedMs < durationMs) {
            delay(100L)
            val now = android.os.SystemClock.elapsedRealtime()
            val shouldCount = if (adPlayer != null) adPlayer.isPlaying else imageLoaded
            if (shouldCount) playedMs += (now - lastTick).coerceAtLeast(0L)
            lastTick = now
            val skipLeft = skipMs - playedMs
            remaining = ((skipLeft.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        }
        if (!completed && playedMs >= durationMs) finishAd()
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
                onSuccess = { imageLoaded = true; trackImpression() },
                onError = { finishAd() })
        } else {
            Text("广告暂不可用", color = Color.White)
        }
        Row(
            Modifier.align(Alignment.TopEnd).zIndex(10f).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "广告",
                color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
            if (clickUrl.isNotBlank() && adPlayer != null) {
                Box(
                    Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0x99000000)).clickable { openAdLink() }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text("查看", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (skipEnabled) {
                if (remaining > 0) {
                    // A countdown is informational only; the skip action does not
                    // appear until the required watched time has elapsed.
                    Box(
                        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(0x99000000))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "${remaining}秒后可跳过",
                            color = Color.LightGray,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else if (!completed) {
                    Box(
                        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC111820))
                            .clickable { finishAd() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text("跳过", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
