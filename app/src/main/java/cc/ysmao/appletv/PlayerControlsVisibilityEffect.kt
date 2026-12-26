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

    LaunchedEffect(
        isPlaying, player.playWhenReady, playbackState, playerScreenResumed, userPauseRequested,
        activeDlnaDevice, index, hasStartedPlayback, adConfig?.pauseAdEnabled,
        adConfig?.pauseAdExpiresAt, adConfig?.pauseAdMediaType, adConfig?.pauseAdDelay,
        adConfig?.pauseAdFrequency, adConfig?.pauseAdMediaUrl, adConfig?.adVipFree, adConfig?.adSvipFree,
        pauseAdDismissed, pauseAdShownCount, isVip, offlineOnly
    ) {
        if (isPlaying) {
            setPauseAdVisible(false)
            setPauseAdDismissed(false)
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
                !(cfg.hasAdExemptions() && isVip) && !pauseAdDismissed && underLimit
            if (eligible) {
                delay((cfg!!.pauseAdDelay.coerceIn(0, 600) * 1000L))
                val stillExplicitlyPaused = userPauseRequested && !player.playWhenReady &&
                    playbackState == Player.STATE_READY && playerScreenResumed && activeDlnaDevice == null
                if (stillExplicitlyPaused && !pauseAdDismissed && cfg.pauseAdEnabled == 1 &&
                    (cfg.pauseAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.pauseAdExpiresAt)) {
                    setPauseAdVisible(true)
                    incrementPauseAdShownCount()
                    setControlsVisible(false)
                }
            }
        }
    }
}
