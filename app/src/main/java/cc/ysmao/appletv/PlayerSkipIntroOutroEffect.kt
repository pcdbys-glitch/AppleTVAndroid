package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableBooleanStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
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

    // Media3 reports seek discontinuities directly. Keep the first position of a drag
    // until the UI releases it, so rapid slider/gesture seeks cannot disappear between polls.
    val seekEventPending = remember(player) { mutableBooleanStateOf(false) }
    val seekEventStartPosition = remember(player) { mutableLongStateOf(0L) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    if (!seekEventPending.booleanValue) {
                        seekEventStartPosition.longValue = oldPosition.positionMs
                    }
                    seekEventPending.booleanValue = true
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, movieId, movieName, url, skipConfigKey, skipConfig, offlineOnly) {
        var previousPosition = player.currentPosition.coerceAtLeast(0L)
        var introHandled = false
        var outroHandled = false
        var playbackInitialized = false

        while (true) {
            delay(250L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val currentDuration = latestDuration
            val isSeeking = latestSeekBarDragging || latestGestureSeeking

            // Wait until a slider/gesture drag ends, then consume the recorded Media3 seek.
            // This also works while paused and does not depend on catching a 250ms polling window.
            if (isSeeking) {
                previousPosition = at
                continue
            }
            val canEvaluate = latestAutoSkipEnabled &&
                latestPlaybackState == Player.STATE_READY &&
                !latestSkipSettingsVisible && !latestShowResumeDialog && latestActiveDlnaDevice == null &&
                !latestManualSelectionRequired && latestFirstFrameRendered &&
                latestPlayerPanel.isBlank()

            if (!canEvaluate) {
                // Keep a completed seek pending while a temporary UI panel or first-frame
                // transition blocks evaluation. Explicitly discard it only when auto-skip
                // is disabled or playback has moved to a remote/manual-selection session.
                if (!latestAutoSkipEnabled || latestActiveDlnaDevice != null ||
                    latestManualSelectionRequired
                ) {
                    seekEventPending.booleanValue = false
                    previousPosition = at
                }
                // While a temporary UI/lifecycle gate is active, preserve the last
                // evaluated position so an outro crossed underneath it is handled on return.
                continue
            }

            val seekChangedPosition = seekEventPending.booleanValue &&
                kotlin.math.abs(at - seekEventStartPosition.longValue) > 500L
            seekEventPending.booleanValue = false

            if (canEvaluate) {
                val introEnd = skipConfig.introEndMs
                val introConfigured = introEnd > 0L &&
                    (currentDuration <= 1L || introEnd < currentDuration)

                // On startup, or after a manual seek back into the intro, move to its end.
                // Do not use a fixed 5-second startup window: configured intros can be longer.
                val landedInsideIntro = seekChangedPosition && introConfigured &&
                    at < introEnd && at >= 0L
                val startedInsideIntro = player.isPlaying && !playbackInitialized &&
                    introConfigured && at < introEnd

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
                val crossedOutroDuringPlayback = player.isPlaying && outroConfigured &&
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
