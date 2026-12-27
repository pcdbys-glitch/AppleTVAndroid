package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.exoplayer.ExoPlayer

internal data class PlayerPreRollGate(
    val visible: Boolean,
    val requestPlayback: () -> Unit,
    val finish: () -> Unit
)

/** Keeps pre-roll policy outside the player screen and gates normal-playback entry points. */
@Composable
internal fun rememberPlayerPreRollGate(
    player: ExoPlayer,
    episodeUrl: String,
    config: HomePluginConfig?,
    isVip: Boolean,
    offlineOnly: Boolean,
    setControlsVisible: (Boolean) -> Unit
): PlayerPreRollGate {
    val visible = remember(player) { mutableStateOf(false) }
    val handledEpisodeUrls = remember(player) { mutableStateListOf<String>() }
    val shownOnce = remember(player) { mutableStateOf(false) }
    val latestUrl = rememberUpdatedState(episodeUrl)
    val latestConfig = rememberUpdatedState(config)
    val latestIsVip = rememberUpdatedState(isVip)
    val latestOfflineOnly = rememberUpdatedState(offlineOnly)
    val latestSetControlsVisible = rememberUpdatedState(setControlsVisible)

    val requestPlayback = remember(player) {
        {
            val cfg = latestConfig.value
            val url = latestUrl.value
            val now = System.currentTimeMillis() / 1000L
            val mediaValid = cfg != null && cfg.prerollMediaType in setOf("image", "video") &&
                cfg.prerollMediaUrl.isNotBlank()
            val active = cfg != null && cfg.prerollEnabled == 1 &&
                (cfg.prerollExpiresAt <= 0L || now < cfg.prerollExpiresAt) &&
                mediaValid && !latestOfflineOnly.value &&
                !(cfg.hasAdExemptions() && latestIsVip.value)
            val eachEpisode = cfg?.prerollEachEpisode == 1
            val alreadyHandled = if (eachEpisode) handledEpisodeUrls.contains(url) else shownOnce.value
            if (active && !alreadyHandled) {
                if (url.isNotBlank() && !handledEpisodeUrls.contains(url)) handledEpisodeUrls.add(url)
                shownOnce.value = true
                player.pause()
                player.playWhenReady = false
                latestSetControlsVisible.value(false)
                visible.value = true
            } else {
                player.playWhenReady = true
                player.play()
            }
        }
    }
    val finish = remember(player) {
        {
            if (visible.value) {
                visible.value = false
                latestSetControlsVisible.value(true)
                player.playWhenReady = true
                player.play()
            }
        }
    }
    return PlayerPreRollGate(visible.value, requestPlayback, finish)
}
