package cc.ysmao.appletv

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout

/**
 * Owns the TextureView surface for the current ExoPlayer instance.
 * Pixels stay hidden until the current episode reports its first valid frame.
 */
@Composable
internal fun PlayerVideoSurface(
    player: ExoPlayer,
    videoAspectRatio: Float?,
    firstFrameRendered: Boolean
) {
    key(player) {
        AndroidView(
            factory = { ctx ->
                val textureView = TextureView(ctx).apply { alpha = 0f }
                AspectRatioFrameLayout(ctx).apply {
                    setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                    setAspectRatio(0f)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    addView(textureView, android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    ))
                    player.setVideoTextureView(textureView)
                    android.util.Log.d("YSMaoPlayer", "TextureView attached inside FIT frame")
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { frame ->
                val ratio = videoAspectRatio
                frame.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                if (ratio != null && ratio.isFinite() && ratio > 0f) {
                    frame.setAspectRatio(ratio)
                }
                frame.getChildAt(0)?.alpha =
                    if (firstFrameRendered && ratio != null && ratio > 0f) 1f else 0f
            },
            onRelease = { frame ->
                (frame.getChildAt(0) as? TextureView)?.let(player::clearVideoTextureView)
            }
        )
    }
}
