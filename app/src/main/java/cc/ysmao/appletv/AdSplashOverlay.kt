package cc.ysmao.appletv

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope

/** Full-screen startup ad and fallback splash presentation. */
@Composable
internal fun AdSplashOverlay(
    config: HomePluginConfig?,
    splashImageUrl: String?,
    splashDuration: Int,
    vipChecked: Boolean,
    memberExempt: Boolean,
    videoFinished: Boolean,
    skipCountdown: Int,
    adStartedAtMs: Long,
    context: Context,
    scope: CoroutineScope,
    onFinished: () -> Unit,
    onImageLoaded: () -> Unit = {}
) {
    Box(Modifier.fillMaxSize().background(Color(0xFFF6F7F9))) {
        val fallbackImage = posterUrl(splashImageUrl)
        val clickUrl = config?.splashClickUrl.orEmpty()
        val adImage = posterUrl(config?.splashImage)
        val adVisible = config != null &&
            config.splashMediaType in setOf("image", "video") &&
            (if (config.splashMediaType == "video") config.splashVideo.isNotBlank() else !adImage.isNullOrBlank()) &&
            config.splashAdEnabled == 1 &&
            (config.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < config.splashAdExpiresAt) &&
            !(config.hasAdExemptions() && (!vipChecked || memberExempt))

        var imageImpressionTracked by remember(adVisible, adImage) { mutableStateOf(false) }

        if (adVisible && !videoFinished && config != null &&
            config.splashMediaType == "video" && config.splashVideo.isNotBlank()
        ) {
            ModernAdPlayback(
                sessionKey = "splash",
                mediaType = "video",
                mediaUrl = config.splashVideo,
                durationSeconds = ((splashDuration + 999) / 1000).coerceIn(1, 30),
                skipEnabled = config.splashSkipEnabled == 1,
                skipAfterSeconds = config.splashSkipAfter,
                clickUrl = clickUrl,
                statSlot = "splash",
                onFinished = onFinished
            )
        } else if (adVisible && !videoFinished && config?.splashMediaType == "image" && !adImage.isNullOrBlank()) {
            AsyncImage(
                adImage,
                "启动图片",
                Modifier.fillMaxSize().clickable(enabled = clickUrl.isNotBlank()) {
                    trackAdEvent(scope, context, "ad_click", "splash")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clickUrl))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                contentScale = ContentScale.Crop,
                onSuccess = {
                    onImageLoaded()
                    if (!imageImpressionTracked) {
                        imageImpressionTracked = true
                        trackAdEvent(scope, context, "ad_impression", "splash")
                    }
                },
                onError = { onFinished() }
            )
        } else if (!fallbackImage.isNullOrBlank()) {
            AsyncImage(
                fallbackImage,
                "影视猫开屏图片",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x22000000), Color(0xAA17202B)))
            ))
        } else {
            Box(Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(Color(0xFFEAF3FF), Color.White, Color(0xFFEAFBFC)))
            ))
        }

        if (adVisible && !videoFinished && config != null &&
            config.splashMediaType != "video" && config.splashSkipEnabled == 1 && adStartedAtMs > 0L
        ) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .zIndex(10f)
                    .padding(top = 12.dp, end = 16.dp)
                    .sizeIn(minWidth = 64.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x88000000))
                    .clickable(enabled = skipCountdown <= 0, onClick = onFinished)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (skipCountdown > 0) "${skipCountdown}秒后可跳过" else "跳过",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!adVisible || videoFinished) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AsyncImage(
                    model = R.drawable.ic_launcher_foreground,
                    contentDescription = "影视猫图标",
                    modifier = Modifier.size(88.dp)
                )
                Text(
                    "影视猫",
                    color = if (fallbackImage.isNullOrBlank()) Color(0xFF20242B) else Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black
                )
                Text("好内容，随时看", color = if (fallbackImage.isNullOrBlank()) ModernMuted else Color.White)
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator(
                    Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = if (fallbackImage.isNullOrBlank()) ModernAccent else Color.White
                )
            }
        }
    }
}
