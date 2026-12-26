package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/** Runs per-title intro/outro markers only during ordinary, uninterrupted playback. */
@Composable
internal fun PlayerSkipIntroOutroEffect(
    player: ExoPlayer,
    movieId: Int,
    movieName: String,
    url: String,
    skipConfigKey: String,
    skipConfig: SkipIntroOutroConfig,
    autoSkipEnabled: Boolean,
    skipSettingsVisible: Boolean,
    showResumeDialog: Boolean,
    activeDlnaDevice: DlnaDevice?,
    manualSelectionRequired: Boolean,
    offlineOnly: Boolean,
    firstFrameRendered: Boolean,
    playbackState: Int,
    seekBarDragging: Boolean,
    gestureSeeking: Boolean,
    duration: Long,
    playerPanel: String,
    autoNextEnabled: Boolean,
    index: Int,
    lastEpisodeIndex: Int,
    onEpisodeSelected: (Int) -> Unit
) {
    // Keep the polling coroutine alive for one playback session while reading fresh UI/player state.
    // Restarting this loop on every state change would reset introHandled/outroHandled and can skip twice.
    val latestAutoSkipEnabled by androidx.compose.runtime.rememberUpdatedState(autoSkipEnabled)
    val latestSkipSettingsVisible by androidx.compose.runtime.rememberUpdatedState(skipSettingsVisible)
    val latestShowResumeDialog by androidx.compose.runtime.rememberUpdatedState(showResumeDialog)
    val latestActiveDlnaDevice by androidx.compose.runtime.rememberUpdatedState(activeDlnaDevice)
    val latestManualSelectionRequired by androidx.compose.runtime.rememberUpdatedState(manualSelectionRequired)
    val latestFirstFrameRendered by androidx.compose.runtime.rememberUpdatedState(firstFrameRendered)
    val latestPlaybackState by androidx.compose.runtime.rememberUpdatedState(playbackState)
    val latestSeekBarDragging by androidx.compose.runtime.rememberUpdatedState(seekBarDragging)
    val latestGestureSeeking by androidx.compose.runtime.rememberUpdatedState(gestureSeeking)
    val latestDuration by androidx.compose.runtime.rememberUpdatedState(duration)
    val latestPlayerPanel by androidx.compose.runtime.rememberUpdatedState(playerPanel)
    val latestAutoNextEnabled by androidx.compose.runtime.rememberUpdatedState(autoNextEnabled)
    val latestIndex by androidx.compose.runtime.rememberUpdatedState(index)
    val latestLastEpisodeIndex by androidx.compose.runtime.rememberUpdatedState(lastEpisodeIndex)
    val latestOnEpisodeSelected by androidx.compose.runtime.rememberUpdatedState(onEpisodeSelected)

    LaunchedEffect(player, movieId, movieName, url, skipConfigKey, skipConfig, offlineOnly) {
        var previousPosition = player.currentPosition.coerceAtLeast(0L)
        var introHandled = false
        var outroHandled = false
        var playbackInitialized = false
        while (true) {
            delay(350L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val delta = at - previousPosition
            val currentDuration = latestDuration
            val canEvaluate = latestAutoSkipEnabled && player.isPlaying &&
                latestPlaybackState == Player.STATE_READY && !latestSeekBarDragging && !latestGestureSeeking &&
                !latestSkipSettingsVisible && !latestShowResumeDialog && latestActiveDlnaDevice == null &&
                !latestManualSelectionRequired && latestFirstFrameRendered &&
                latestPlayerPanel.isBlank() && delta in 1L..5_000L
            if (canEvaluate) {
                if (!playbackInitialized) {
                    playbackInitialized = true
                    if (!introHandled && skipConfig.introEndMs > 0L && at <= 5_000L &&
                        (currentDuration <= 1L || skipConfig.introEndMs < currentDuration)
                    ) {
                        introHandled = true
                        player.seekTo(skipConfig.introEndMs)
                        previousPosition = skipConfig.introEndMs
                        continue
                    }
                }
                val outroConfigured = skipConfig.outroStartMs > 0L &&
                    (currentDuration <= 1L || skipConfig.outroStartMs < currentDuration)
                val crossedOutro = outroConfigured && at >= skipConfig.outroStartMs &&
                    previousPosition < skipConfig.outroStartMs
                if (!outroHandled && crossedOutro && at - skipConfig.outroStartMs <= 5_000L) {
                    outroHandled = true
                    if (latestAutoNextEnabled && latestIndex < latestLastEpisodeIndex) {
                        latestOnEpisodeSelected(latestIndex + 1)
                    } else if (currentDuration > 1L) {
                        player.seekTo((currentDuration - 500L).coerceAtLeast(skipConfig.outroStartMs))
                    }
                    previousPosition = at
                    continue
                }
            }
            previousPosition = at
        }
    }
}
