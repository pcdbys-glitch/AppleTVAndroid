package cc.ysmao.appletv

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/**
 * Starts a lightweight secondary HLS reader only while the main stream is
 * persistently stalled or running low on buffered media.
 *
 * The secondary player is always released when the episode, permission,
 * foreground playback state, or cast state changes.
 */
@Composable
internal fun PlayerHlsPreloadEffect(
    context: Context,
    player: ExoPlayer,
    url: String,
    offlineOnly: Boolean,
    activeDlnaDevice: DlnaDevice?,
    permissionGranted: Boolean?,
    hasStartedPlayback: Boolean
) {
    LaunchedEffect(player, url, offlineOnly, activeDlnaDevice, permissionGranted, hasStartedPlayback) {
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
                val buffering = player.playbackState == androidx.media3.common.Player.STATE_BUFFERING

                if (buffering) {
                    if (lastBufferingAtMs == 0L) lastBufferingAtMs = now
                } else {
                    lastBufferingAtMs = 0L
                }

                val healthy = !activelyTryingToPlay || (!buffering && mainBufferAhead >= 15_000L)
                if (healthy && preloader != null) {
                    preloader?.release()
                    preloader = null
                    prepared = false
                    lastSeekAtMs = 0L
                }

                val sustainedStall = buffering && lastBufferingAtMs > 0L &&
                    now - lastBufferingAtMs >= 1_200L
                val lowBuffer = player.playbackState == androidx.media3.common.Player.STATE_READY &&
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
                                .setUri(url)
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
        }
    }
}
