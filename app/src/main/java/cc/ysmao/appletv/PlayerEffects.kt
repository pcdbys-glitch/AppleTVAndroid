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

@Composable
internal fun PlayerHistoryEffect(player: ExoPlayer, url: String, prefs: android.content.SharedPreferences) {
    LaunchedEffect(player, url) {
        while (true) {
            delay(1_000L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val total = player.duration
            if (at > 0L && total > 0L && at < total - 30_000L) {
                prefs.edit().putLong("progress_" + url, at).apply()
            }
        }
    }
}

@Composable
internal fun PlayerAutoNextEffect(
    playbackState: Int,
    index: Int,
    lastIndex: Int,
    enabled: Boolean,
    cancelledValue: Boolean,
    casting: Boolean,
    cancelled: () -> Boolean,
    setCountdown: (Int) -> Unit,
    advance: () -> Unit
) {
    LaunchedEffect(playbackState, index, enabled, cancelledValue, casting) {
        if (!casting && playbackState == Player.STATE_ENDED && index < lastIndex && enabled && !cancelledValue) {
            setCountdown(5)
            repeat(5) {
                delay(1_000L)
                if (cancelled() || playbackState != Player.STATE_ENDED) return@LaunchedEffect
                setCountdown(4 - it)
            }
            if (!cancelled() && playbackState == Player.STATE_ENDED && index < lastIndex) advance()
        } else {
            setCountdown(0)
        }
    }
}
