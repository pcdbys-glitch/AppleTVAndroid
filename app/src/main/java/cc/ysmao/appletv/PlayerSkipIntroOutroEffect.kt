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
    LaunchedEffect(
        movieId, movieName, url, skipConfigKey, skipConfig, autoSkipEnabled,
        skipSettingsVisible, showResumeDialog, activeDlnaDevice, manualSelectionRequired,
        offlineOnly, firstFrameRendered
    ) {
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
                    if (!introHandled && skipConfig.introEndMs > 0L && at <= 5_000L &&
                        (duration <= 1L || skipConfig.introEndMs < duration)
                    ) {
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
                    if (autoNextEnabled && index < lastEpisodeIndex) {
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
}
