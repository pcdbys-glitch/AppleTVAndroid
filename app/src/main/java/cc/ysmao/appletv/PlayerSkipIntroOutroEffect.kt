package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/** Applies per-title intro/outro markers during playback, seeking, and high-speed playback. */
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
        var wasSeeking = false
        var seekStartPosition = previousPosition

        while (true) {
            delay(250L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val currentDuration = latestDuration
            val isSeeking = latestSeekBarDragging || latestGestureSeeking

            // Remember the seek target transition instead of discarding it. Once the user
            // releases the control, apply the same per-title markers to the resulting position.
            if (isSeeking) {
                if (!wasSeeking) seekStartPosition = previousPosition
                wasSeeking = true
                previousPosition = at
                continue
            }
            val seekJustEnded = wasSeeking
            wasSeeking = false
            val seekChangedPosition = seekJustEnded &&
                kotlin.math.abs(at - seekStartPosition) > 500L

            val canEvaluate = latestAutoSkipEnabled && player.isPlaying &&
                latestPlaybackState == Player.STATE_READY &&
                !latestSkipSettingsVisible && !latestShowResumeDialog && latestActiveDlnaDevice == null &&
                !latestManualSelectionRequired && latestFirstFrameRendered &&
                latestPlayerPanel.isBlank()

            if (canEvaluate) {
                val introEnd = skipConfig.introEndMs
                val introConfigured = introEnd > 0L &&
                    (currentDuration <= 1L || introEnd < currentDuration)

                // On startup, or after a manual seek back into the intro, move to its end.
                // Do not use a fixed 5-second startup window: configured intros can be longer.
                val landedInsideIntro = seekChangedPosition && introConfigured &&
                    at < introEnd && at >= 0L
                val startedInsideIntro = !playbackInitialized && introConfigured &&
                    at < introEnd

                if (landedInsideIntro || (!introHandled && startedInsideIntro)) {
                    introHandled = true
                    player.seekTo(introEnd)
                    previousPosition = introEnd
                    playbackInitialized = true
                    continue
                }

                playbackInitialized = true

                val outroStart = skipConfig.outroStartMs
                val outroConfigured = outroStart > 0L &&
                    (currentDuration <= 1L || outroStart < currentDuration)
                if (seekChangedPosition && outroConfigured && at < outroStart) {
                    // Rewinding before the outro marker makes it eligible to trigger again.
                    outroHandled = false
                }
                val crossedOutroDuringPlayback = outroConfigured &&
                    previousPosition < outroStart && at >= outroStart
                val landedInsideOutro = seekChangedPosition && outroConfigured && at >= outroStart

                // No delta ceiling: high playback speeds can cross the marker between polls.
                if (!outroHandled && (crossedOutroDuringPlayback || landedInsideOutro)) {
                    outroHandled = true
                    if (latestAutoNextEnabled && latestIndex < latestLastEpisodeIndex) {
                        latestOnEpisodeSelected(latestIndex + 1)
                    } else if (currentDuration > 1L) {
                        player.seekTo((currentDuration - 500L).coerceAtLeast(outroStart))
                    }
                    previousPosition = at
                    continue
                }
            }
            previousPosition = at
        }
    }
}
