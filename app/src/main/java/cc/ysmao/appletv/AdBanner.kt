package cc.ysmao.appletv

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/** Shared image-ad presentation and impression/click tracking for page banners. */
@Composable
internal fun ModernImageAd(imageUrl: String, clickUrl: String, label: String, modifier: Modifier = Modifier, aspectRatio: Float = 3.25f, heightDp: Float? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statSlot = when (label) {
        "首页横幅广告" -> "home_banner"
        "首页信息流广告" -> "home_feed"
        "详情页横幅广告" -> "detail_banner"
        else -> ""
    }
    LaunchedEffect(imageUrl, statSlot) {
        if (statSlot.isNotBlank() && context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                .getString("username", "").orEmpty().isNotBlank()) {
            runCatching { CmsClient.api.trackEvent("ad_impression", slot = statSlot) }
        }
    }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ModernCard)
        .then(if (clickUrl.isNotBlank()) Modifier.clickable {
            if (statSlot.isNotBlank()) scope.launch {
                runCatching { CmsClient.api.trackEvent("ad_click", slot = statSlot) }
            }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clickUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else Modifier)) {
        AsyncImage(
            model = posterUrl(imageUrl),
            contentDescription = label,
            modifier = (if (heightDp != null) Modifier.fillMaxWidth().height(heightDp.dp)
                else Modifier.fillMaxWidth().aspectRatio(aspectRatio)).clip(RoundedCornerShape(14.dp)),
            contentScale = ContentScale.Crop
        )
        Text("广告", color = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
            .clip(RoundedCornerShape(6.dp)).background(Color(0xAA111820))
            .padding(horizontal = 7.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
    }
}
