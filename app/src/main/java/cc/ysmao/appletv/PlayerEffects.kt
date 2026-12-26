package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

@Composable
internal fun PlayerSpeedEffect(player: ExoPlayer, speed: Float, boostSpeed: Float, temporaryBoost: Boolean) {
    LaunchedEffect(player, speed, boostSpeed, temporaryBoost) {
        player.setPlaybackSpeed(if (temporaryBoost) boostSpeed else speed)
    }
}

@Composable
internal fun PlayerProgressEffect(
    player: ExoPlayer,
    episodeUrl: String,
    playbackState: () -> Int,
    bufferingSinceMs: () -> Long,
    update: (Long, Long, Long, Int) -> Unit
) {
    val state = rememberUpdatedState(playbackState)
    val since = rememberUpdatedState(bufferingSinceMs)
    val onUpdate = rememberUpdatedState(update)
    LaunchedEffect(player, episodeUrl) {
        while (true) {
            val start = since.value()
            val seconds = if (state.value() == Player.STATE_BUFFERING && start > 0L)
                ((System.currentTimeMillis() - start) / 1000L).toInt() else 0
            onUpdate.value(player.currentPosition.coerceAtLeast(0L),
                player.duration.takeIf { it > 0L } ?: 1L,
                player.bufferedPosition.coerceAtLeast(0L), seconds)
            delay(400)
        }
    }
}

@Composable
internal fun PlayerEmbeddedEffect(embedded: Boolean, closePanels: () -> Unit) {
    LaunchedEffect(embedded) {
        if (embedded) closePanels()
    }
}

@Composable
internal fun PlayerMediaCompletionEffect(completed: Boolean, clear: () -> Unit) {
    LaunchedEffect(completed) {
        if (completed) {
            delay(1_000L)
            clear()
        }
    }
}
