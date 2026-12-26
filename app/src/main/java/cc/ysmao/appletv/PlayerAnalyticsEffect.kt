package cc.ysmao.appletv

import android.app.Activity
import android.content.SharedPreferences
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

@Composable
internal fun PlayerAnalyticsEffect(
    activity: Activity?,
    player: ExoPlayer,
    url: String,
    progressPrefs: SharedPreferences,
    originalScreenBrightness: Float,
    currentSpeed: () -> Float,
    isTemporaryBoost: () -> Boolean,
    offlineOnly: Boolean,
    vodId: Int,
    sourceName: String,
    permissionGranted: Boolean?,
    firstFrameRendered: () -> Boolean,
    videoAspectRatio: () -> Float?,
    mediaLoadGeneration: () -> Int,
    onIsPlayingChanged: (Boolean) -> Unit,
    onHasStartedPlayback: () -> Unit,
    onUserPauseRequested: (Boolean) -> Unit,
    onIncrementMediaLoadGeneration: () -> Unit,
    onPlaybackStateChanged: (Int) -> Unit,
    onBufferingSinceChanged: (Long) -> Unit,
    onBufferingSecondsChanged: (Int) -> Unit,
    onControlsVisible: (Boolean) -> Unit,
    onVideoTrackSelected: (Boolean) -> Unit,
    onRenderedVideoSizeChanged: (String) -> Unit,
    onVideoAspectRatioChanged: (Float?) -> Unit,
    onPlaybackError: (String) -> Unit,
    onMediaLoadInProgress: (Boolean) -> Unit,
    onMediaLoadCompleted: (Boolean) -> Unit,
    onMediaLoadCompletedAt: (Long) -> Unit,
    onDownloadRateChanged: (Long) -> Unit,
    onLastMediaDataAtChanged: (Long) -> Unit,
    onFirstFrameRendered: () -> Unit,
    onFirstFrameWaitSinceChanged: (Long) -> Unit,
    onFirstFrameWaitSecondsChanged: (Int) -> Unit,
    onTemporaryBoostChanged: (Boolean) -> Unit,
    onGestureHintChanged: (String) -> Unit,
    onReportPlaybackError: (Int, String) -> Unit
) {
    DisposableEffect(activity, player, url) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val mediaLoadGenerations = mutableMapOf<String, Int>()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                onIsPlayingChanged(playing)
                if (playing) {
                    onHasStartedPlayback()
                    onUserPauseRequested(false)
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                onIncrementMediaLoadGeneration()
                mediaLoadGenerations.clear()
                onMediaLoadInProgress(false)
                onMediaLoadCompleted(false)
                onLastMediaDataAtChanged(0L)
                onDownloadRateChanged(0L)
            }
            override fun onPlaybackStateChanged(state: Int) {
                onPlaybackStateChanged(state)
                onBufferingSinceChanged(if (state == Player.STATE_BUFFERING) System.currentTimeMillis() else 0L)
                if (state != Player.STATE_BUFFERING) onBufferingSecondsChanged(0)
                if (state == Player.STATE_BUFFERING && firstFrameRendered() && videoAspectRatio() != null &&
                    (permissionGranted == true || offlineOnly)) onControlsVisible(true)
                android.util.Log.d("YSMaoPlayer", "state=$state url=$url")
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val videoSelected = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_VIDEO && group.isSelected
                }
                val audioSelected = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_AUDIO && group.isSelected
                }
                onVideoTrackSelected(videoSelected)
                android.util.Log.d("YSMaoPlayer", "tracksChanged videoSelected=$videoSelected audioSelected=$audioSelected tracks=$tracks")
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val renderedSize = "${videoSize.width}x${videoSize.height}"
                onRenderedVideoSizeChanged(renderedSize)
                val rawRatio = if (videoSize.width > 0 && videoSize.height > 0 &&
                    videoSize.pixelWidthHeightRatio > 0f) {
                    videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio / videoSize.height.toFloat()
                } else 0f
                val ratio = rawRatio.takeIf { it.isFinite() && it > 0f }
                onVideoAspectRatioChanged(ratio)
                if (firstFrameRendered() && ratio != null) onControlsVisible(true)
                android.util.Log.d("YSMaoPlayer", "videoSize=$renderedSize aspectRatio=$ratio rotation=${videoSize.unappliedRotationDegrees}")
            }
            override fun onPlayerError(error: PlaybackException) {
                onPlaybackError(error.message ?: "视频加载失败，请重试或返回详情页更换线路。")
                if (!offlineOnly && vodId > 0) onReportPlaybackError(vodId, sourceName)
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
                    mediaLoadGenerations[loadEventInfo.uri.toString()] = mediaLoadGeneration()
                    onMediaLoadInProgress(true)
                    onMediaLoadCompleted(false)
                    onMediaLoadCompletedAt(0L)
                }
            }
            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration()) {
                        onMediaLoadInProgress(false)
                        onMediaLoadCompleted(true)
                        onMediaLoadCompletedAt(System.currentTimeMillis())
                        val elapsedMs = loadEventInfo.loadDurationMs
                        val bytes = loadEventInfo.bytesLoaded.coerceAtLeast(0L)
                        if (elapsedMs >= 150L && bytes >= 32L * 1024L) {
                            onDownloadRateChanged(bytes * 1_000L / elapsedMs)
                            onLastMediaDataAtChanged(System.currentTimeMillis())
                        }
                    }
                    android.util.Log.d("YSMaoPlayer", "mediaLoadCompleted host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} acceptedGeneration=${requestGeneration == mediaLoadGeneration()}")
                }
            }
            override fun onLoadCanceled(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration()) {
                        onMediaLoadInProgress(false)
                        onMediaLoadCompleted(false)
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
                    if (requestGeneration == mediaLoadGeneration()) {
                        onMediaLoadInProgress(false)
                        onMediaLoadCompleted(false)
                    }
                    android.util.Log.w("YSMaoPlayer", "hlsSegmentLoadError host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} canceled=$wasCanceled error=${error.javaClass.simpleName}:${error.message}")
                }
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                onFirstFrameRendered()
                onFirstFrameWaitSinceChanged(0L)
                onFirstFrameWaitSecondsChanged(0)
                if (videoAspectRatio() != null) onControlsVisible(true)
                android.util.Log.d("YSMaoPlayer", "firstFrame renderedAt=$renderTimeMs ratio=${videoAspectRatio()}")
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
                progressPrefs.edit().putLong("progress_" + url, lastPosition).apply()
            }
            if (isTemporaryBoost()) {
                onTemporaryBoostChanged(false)
                runCatching { player.setPlaybackSpeed(currentSpeed()) }
            }
            onGestureHintChanged("")
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = originalScreenBrightness
                window.attributes = attrs
            }
        }
    }
}
