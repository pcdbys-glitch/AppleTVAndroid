package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/** Coordinates control auto-hide and the explicitly-paused advertisement lifecycle. */
@Composable
internal fun PlayerControlsVisibilityEffect(
    controlsVisible: Boolean,
    isPlaying: Boolean,
    index: Int,
    playerPanel: String,
    playbackState: Int,
    seekBarDragging: Boolean,
    setControlsVisible: (Boolean) -> Unit,
    player: ExoPlayer,
    playerScreenResumed: Boolean,
    userPauseRequested: Boolean,
    activeDlnaDevice: DlnaDevice?,
    hasStartedPlayback: Boolean,
    adConfig: HomePluginConfig?,
    isVip: Boolean,
    offlineOnly: Boolean,
    pauseAdDismissed: Boolean,
    pauseAdVisible: Boolean,
    pauseAdShownCount: Int,
    setPauseAdVisible: (Boolean) -> Unit,
    setPauseAdDismissed: (Boolean) -> Unit,
    incrementPauseAdShownCount: () -> Unit
) {
    LaunchedEffect(controlsVisible, isPlaying, index, playerPanel, playbackState, seekBarDragging) {
        // Never hide the transport controls while the user is actively dragging the seek bar.
        // When dragging ends (or is cancelled), this effect restarts the full hide delay.
        if (controlsVisible && isPlaying && !seekBarDragging && playerPanel.isBlank() &&
            playbackState != Player.STATE_BUFFERING) {
            delay(3500)
            if (!seekBarDragging && playerPanel.isBlank() &&
                playbackState != Player.STATE_BUFFERING) {
                setControlsVisible(false)
            }
        }
    }

    PlayerPauseAdCoordinator(
        isPlaying = isPlaying,
        player = player,
        playbackState = playbackState,
        playerScreenResumed = playerScreenResumed,
        userPauseRequested = userPauseRequested,
        activeDlnaDevice = activeDlnaDevice,
        index = index,
        hasStartedPlayback = hasStartedPlayback,
        adConfig = adConfig,
        isVip = isVip,
        offlineOnly = offlineOnly,
        pauseAdDismissed = pauseAdDismissed,
        pauseAdVisible = pauseAdVisible,
        pauseAdShownCount = pauseAdShownCount,
        setPauseAdVisible = setPauseAdVisible,
        setPauseAdDismissed = setPauseAdDismissed,
        incrementPauseAdShownCount = incrementPauseAdShownCount,
        setControlsVisible = setControlsVisible
    )
}
