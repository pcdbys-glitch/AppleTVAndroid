package cc.ysmao.appletv

import android.app.Activity
import android.media.AudioManager
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Player touch interaction: tap visibility, double-tap playback, long-press speed,
 * horizontal seeking, and vertical brightness/volume adjustment.
 */
internal fun Modifier.playerGestureModifier(
    player: ExoPlayer,
    controlsLocked: Boolean,
    controlsVisible: Boolean,
    boostSpeed: Float,
    speed: Float,
    temporaryBoost: Boolean,
    duration: Long,
    embedded: Boolean,
    audioManager: AudioManager,
    activity: Activity?,
    scope: CoroutineScope,
    onControlsVisible: (Boolean) -> Unit,
    onUserPauseRequested: (Boolean) -> Unit,
    onTemporaryBoost: (Boolean) -> Unit,
    onGestureHint: (String) -> Unit,
    onGestureSeeking: (Boolean) -> Unit,
    onSeekFeedbackVisible: (Boolean) -> Unit,
    onGestureOffset: (Long) -> Unit,
    onPosition: (Long) -> Unit,
    onMuted: (Boolean) -> Unit,
    onLastAudibleVolume: (Int) -> Unit
): Modifier {
    return this
        .pointerInput(player, controlsLocked, boostSpeed, speed, controlsVisible, temporaryBoost) {
            detectTapGestures(
                onTap = {
                    if (!controlsLocked) onControlsVisible(!controlsVisible)
                },
                onDoubleTap = {
                    if (!controlsLocked) {
                        if (player.isPlaying) {
                            onUserPauseRequested(true)
                            player.pause()
                        } else {
                            onUserPauseRequested(false)
                            player.play()
                        }
                    }
                },
                onLongPress = {
                    if (!controlsLocked) {
                        onTemporaryBoost(true)
                        player.setPlaybackSpeed(boostSpeed)
                        onGestureHint("$boostSpeed 倍速播放中")
                    }
                },
                onPress = {
                    try {
                        tryAwaitRelease()
                    } finally {
                        if (temporaryBoost) {
                            onTemporaryBoost(false)
                            player.setPlaybackSpeed(speed)
                            onGestureHint("")
                        }
                    }
                }
            )
        }
        .pointerInput(duration, player, controlsLocked) {
            var dragStartPosition = 0L
            var accumulated = 0L
            detectHorizontalDragGestures(
                onDragStart = {
                    dragStartPosition = player.currentPosition.coerceAtLeast(0L)
                    accumulated = 0L
                    onGestureOffset(0L)
                    if (!controlsLocked) {
                        onGestureSeeking(true)
                        onSeekFeedbackVisible(false)
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (!controlsLocked) {
                        accumulated += (dragAmount * 80f).toLong()
                        onGestureOffset(accumulated)
                        change.consume()
                    }
                },
                onDragEnd = {
                    val target = (dragStartPosition + accumulated).coerceIn(0L, duration.coerceAtLeast(1L))
                    if (accumulated != 0L) {
                        player.seekTo(target)
                        onPosition(target)
                        onControlsVisible(true)
                        onSeekFeedbackVisible(true)
                        scope.launch {
                            delay(900L)
                            onSeekFeedbackVisible(false)
                            onGestureOffset(0L)
                        }
                    }
                    onGestureSeeking(false)
                },
                onDragCancel = {
                    onGestureSeeking(false)
                    onSeekFeedbackVisible(false)
                    onGestureOffset(0L)
                }
            )
        }
        .pointerInput(controlsLocked, embedded) {
            var adjustSide = 0
            var volumeAtDragStart = 0
            var accumulatedVolumeDrag = 0f
            var maxVolumeAtDragStart = 1
            val topSystemGestureExclusionPx = 72.dp.toPx()
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    adjustSide = if (!embedded && offset.y <= topSystemGestureExclusionPx) {
                        0
                    } else if (offset.x < size.width / 2f) -1 else 1
                    if (adjustSide > 0) {
                        volumeAtDragStart = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        maxVolumeAtDragStart =
                            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        accumulatedVolumeDrag = 0f
                    }
                },
                onVerticalDrag = { change, dragAmount ->
                    if (!controlsLocked && adjustSide != 0) {
                        if (adjustSide < 0) {
                            val attrs = activity?.window?.attributes
                            if (attrs != null) {
                                val currentBrightness =
                                    if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                attrs.screenBrightness =
                                    (currentBrightness - dragAmount / size.height.toFloat()).coerceIn(0.05f, 1f)
                                activity.window.attributes = attrs
                                onGestureHint("亮度 " + (attrs.screenBrightness * 100).toInt() + "%")
                            }
                        } else {
                            accumulatedVolumeDrag += dragAmount
                            val pixelsPerStep =
                                (size.height.toFloat() * 0.65f / maxVolumeAtDragStart).coerceAtLeast(1f)
                            val volumeSteps = (accumulatedVolumeDrag / pixelsPerStep).roundToInt()
                            val nextVolume =
                                (volumeAtDragStart - volumeSteps).coerceIn(0, maxVolumeAtDragStart)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                            onMuted(nextVolume == 0)
                            if (nextVolume > 0) onLastAudibleVolume(nextVolume)
                            onGestureHint("音量 " + ((nextVolume * 100) / maxVolumeAtDragStart) + "%")
                        }
                        change.consume()
                    }
                },
                onDragEnd = { scope.launch { delay(700); onGestureHint("") } },
                onDragCancel = { onGestureHint("") }
            )
        }
}
