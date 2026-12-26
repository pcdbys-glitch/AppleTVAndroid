package cc.ysmao.appletv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player

@Composable
internal fun BoxScope.PlayerNetworkStatusOverlay(
    showNetworkMonitor: Boolean,
    embedded: Boolean,
    offlineOnly: Boolean,
    activeDlnaDevice: DlnaDevice?,
    permissionGranted: Boolean?,
    playbackError: String,
    playbackState: Int,
    mediaLoadInProgress: Boolean,
    mediaLoadCompleted: Boolean,
    isPlaying: Boolean,
    hasStartedPlayback: Boolean,
    downloadRateBps: Long,
    lastMediaDataAtMs: Long
) {
    val visible = showNetworkMonitor && !embedded && !offlineOnly &&
        activeDlnaDevice == null && permissionGranted == true && playbackError.isBlank() &&
        playbackState != Player.STATE_ENDED && (
            playbackState == Player.STATE_BUFFERING ||
            playbackState == Player.STATE_IDLE ||
            mediaLoadInProgress ||
            mediaLoadCompleted ||
            isPlaying ||
            (hasStartedPlayback && !isPlaying && playbackState == Player.STATE_READY)
        )
    if (!visible) return

    val statusLabel = when {
        playbackState == Player.STATE_BUFFERING && hasStartedPlayback -> "正在缓冲"
        playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE -> "正在连接"
        mediaLoadInProgress -> "正在加载"
        mediaLoadCompleted && !isPlaying -> "正在加载"
        isPlaying -> "正在播放 · 空闲"
        else -> "已暂停"
    }
    val networkDemandActive = mediaLoadInProgress ||
        playbackState == Player.STATE_BUFFERING || mediaLoadCompleted
    val hasFreshSpeedSample = downloadRateBps > 0L && lastMediaDataAtMs > 0L &&
        System.currentTimeMillis() - lastMediaDataAtMs <= 4_000L
    val rateLabel = when {
        !networkDemandActive -> ""
        !hasFreshSpeedSample -> "测速中"
        downloadRateBps >= 1024L * 1024L ->
            String.format(java.util.Locale.US, "%.1f MB/s", downloadRateBps / (1024.0 * 1024.0))
        downloadRateBps >= 1024L ->
            String.format(java.util.Locale.US, "%.0f KB/s", downloadRateBps / 1024.0)
        else -> "$downloadRateBps B/s"
    }
    if (statusLabel.isNotBlank()) {
        Row(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 78.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xB817202B))
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(
                    when {
                        playbackState == Player.STATE_BUFFERING -> Color(0xFFFFC66D)
                        isPlaying -> Color(0xFF65D6A0)
                        else -> Color(0xFF9AA8B8)
                    }
                )
            )
            Text(statusLabel, color = Color(0xFFE5EBF2),
                style = MaterialTheme.typography.labelSmall, maxLines = 1)
            if (rateLabel.isNotBlank()) {
                Box(Modifier.width(1.dp).height(12.dp).background(Color(0x557F8B99)))
                Text(rateLabel, color = Color.White, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
