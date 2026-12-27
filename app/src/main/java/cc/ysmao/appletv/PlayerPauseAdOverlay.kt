package cc.ysmao.appletv

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun PlayerPauseAdOverlay(
    visible: Boolean,
    adConfig: HomePluginConfig?,
    context: Context,
    scope: CoroutineScope,
    onDismiss: () -> Unit
) {
    val analyticsScope = scope
    var imageImpressionTracked by androidx.compose.runtime.remember(visible, adConfig?.pauseAdMediaUrl) {
        androidx.compose.runtime.mutableStateOf(false)
    }

    if (visible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true &&
        adConfig.pauseAdMediaType == "video") {
        ModernAdPlayback(
            mediaType = "video",
            mediaUrl = adConfig.pauseAdMediaUrl,
            durationSeconds = 300,
            skipEnabled = true,
            skipAfterSeconds = 0,
            clickUrl = adConfig.pauseAdLink,
            muted = true,
            statSlot = "pause",
            onFinished = onDismiss
        )
    } else if (visible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true) {
        Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = posterUrl(adConfig.pauseAdMediaUrl),
                contentDescription = "暂停广告",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                    .heightIn(max = 280.dp).clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = adConfig.pauseAdLink.isNotBlank()) {
                        trackAdEvent(analyticsScope, context, "ad_click", "pause")
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(adConfig.pauseAdLink))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                contentScale = ContentScale.Fit,
                onError = { onDismiss() },
                onSuccess = {
                    if (!imageImpressionTracked) {
                        imageImpressionTracked = true
                        trackAdEvent(analyticsScope, context, "ad_impression", "pause")
                    }
                }
            )
            Row(Modifier.align(Alignment.TopEnd).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("广告", color = Color.White, modifier = Modifier
                    .clip(RoundedCornerShape(16.dp)).background(Color(0xAA17191D))
                    .padding(horizontal = 10.dp, vertical = 6.dp))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭广告", tint = Color.White)
                }
            }
        }
    }
}
