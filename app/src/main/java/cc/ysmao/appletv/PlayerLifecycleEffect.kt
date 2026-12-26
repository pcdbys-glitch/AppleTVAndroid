package cc.ysmao.appletv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.exoplayer.ExoPlayer

@Composable
internal fun PlayerLifecycleEffect(
    lifecycleOwner: LifecycleOwner,
    player: ExoPlayer,
    onResume: () -> Unit,
    onPause: () -> Unit
) {
    val resume = rememberUpdatedState(onResume)
    val pause = rememberUpdatedState(onPause)
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resume.value()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> pause.value()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
