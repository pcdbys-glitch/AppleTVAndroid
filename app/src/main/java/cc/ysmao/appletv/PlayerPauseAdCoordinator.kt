package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/** Owns the explicitly-paused ad eligibility, delay and per-session frequency policy. */
@Composable
internal fun PlayerPauseAdCoordinator(
    isPlaying: Boolean,
    player: ExoPlayer,
    playbackState: Int,
    playerScreenResumed: Boolean,
    userPauseRequested: Boolean,
    activeDlnaDevice: DlnaDevice?,
    index: Int,
    hasStartedPlayback: Boolean,
    adConfig: HomePluginConfig?,
    isVip: Boolean,
    offlineOnly: Boolean,
    pauseAdDismissed: Boolean,
    pauseAdVisible: Boolean,
    pauseAdShownCount: Int,
    setPauseAdVisible: (Boolean) -> Unit,
    setPauseAdDismissed: (Boolean) -> Unit,
    incrementPauseAdShownCount: () -> Unit,
    setControlsVisible: (Boolean) -> Unit
) {
    LaunchedEffect(
        isPlaying, player.playWhenReady, playbackState, playerScreenResumed, userPauseRequested,
        activeDlnaDevice, index, hasStartedPlayback, adConfig?.pauseAdEnabled,
        adConfig?.pauseAdExpiresAt, adConfig?.pauseAdMediaType, adConfig?.pauseAdDelay,
        adConfig?.pauseAdFrequency, adConfig?.pauseAdMediaUrl, adConfig?.adVipFree, adConfig?.adSvipFree,
        pauseAdDismissed, pauseAdVisible, pauseAdShownCount, isVip, offlineOnly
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
                !(cfg.hasAdExemptions() && isVip) && !pauseAdDismissed && !pauseAdVisible && underLimit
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
