package cc.ysmao.appletv

import android.content.Context
import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Isolated popup-ad presentation. Scheduling and eligibility are owned by the ad coordinator. */
@Composable
internal fun AdPopupDialog(
    config: HomePluginConfig,
    context: Context,
    preferences: SharedPreferences,
    scope: CoroutineScope,
    onDismiss: () -> Unit
) {
    var imageLoaded by remember(config.popupAdImage) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.88f).widthIn(max = 420.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            shadowElevation = 22.dp
        ) {
            Box {
                AsyncImage(
                    model = posterUrl(config.popupAdImage),
                    onSuccess = {
                        if (!imageLoaded) {
                            imageLoaded = true
                            val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                            val count = if (preferences.getString("count_day", "") == dayKey)
                                preferences.getInt("count", 0) else 0
                            preferences.edit().putString("count_day", dayKey).putInt("count", count + 1)
                                .putLong("last_shown_at", System.currentTimeMillis()).apply()
                            if (context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                                    .getString("username", "").orEmpty().isNotBlank()) {
                                scope.launch { runCatching { CmsClient.api.trackEvent("ad_impression", slot = "popup") } }
                            }
                        }
                    },
                    onError = { onDismiss() },
                    contentDescription = "广告",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).aspectRatio(0.75f)
                        .clickable(enabled = config.popupAdClickUrl.isNotBlank()) {
                            onDismiss()
                            scope.launch { runCatching { CmsClient.api.trackEvent("ad_click", slot = "popup") } }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(config.popupAdClickUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                    contentScale = ContentScale.Fit
                )
                Text(
                    "广告",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                        .clip(RoundedCornerShape(7.dp)).background(Color(0xAA111820))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        .size(36.dp).clip(RoundedCornerShape(50)).background(Color(0xCC111820))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭广告", tint = Color.White)
                }
            }
        }
    }
}
