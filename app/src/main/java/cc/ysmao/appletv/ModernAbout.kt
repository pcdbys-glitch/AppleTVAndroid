package cc.ysmao.appletv

import android.content.Context
import android.media.AudioManager
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun ModernAboutPage(
    scrollState: androidx.compose.foundation.ScrollState,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit
) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty().ifBlank { "1.0" }
    }
    var contactEmail by remember { mutableStateOf("") }
    var showAboutIntro by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        contactEmail = StartupDataCache.loadAppConfig(context)?.contactEmail?.trim().orEmpty()
    }
    Column(
        Modifier.fillMaxSize().background(ModernBg).verticalScroll(scrollState)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF20242B))
            }
            Text("关于", color = Color(0xFF20242B),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Color.White).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            AsyncImage(model = R.drawable.ic_launcher_foreground, contentDescription = "影视猫图标",
                modifier = Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)))
            Text("影视猫", color = Color(0xFF20242B),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
            Text("让每一次观影，都更简单", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            Text("Version $versionName", color = Color(0xFF9299A5), style = MaterialTheme.typography.labelMedium)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Color.White).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Row(Modifier.fillMaxWidth().clickable { showAboutIntro = true }.padding(vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = ModernMuted)
                Spacer(Modifier.width(13.dp))
                Text("关于影视猫", color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = Color(0xFFA0A5AE))
            }
            HorizontalDivider(color = Color(0xFFF0F2F5))
            if (contactEmail.isNotBlank()) {
                Row(Modifier.fillMaxWidth().clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(contactEmail))))
                    }.onFailure {
                        android.widget.Toast.makeText(context, "未找到可用的邮件应用", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.MailOutline, null, tint = ModernMuted)
                    Spacer(Modifier.width(13.dp))
                    Text("联系邮箱", color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(contactEmail, color = ModernMuted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(5.dp))
                    Icon(Icons.Default.ChevronRight, null, tint = Color(0xFFA0A5AE))
                }
                HorizontalDivider(color = Color(0xFFF0F2F5))
            }
            Row(Modifier.fillMaxWidth().clickable(onClick = onCheckUpdates).padding(vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Refresh, null, tint = ModernMuted)
                Spacer(Modifier.width(13.dp))
                Text("检查更新", color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = Color(0xFFA0A5AE))
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("影视猫 · 用心做好观影体验", color = Color(0xFFA0A8B4),
                style = MaterialTheme.typography.labelSmall)
            Text("Copyright © ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}", color = Color(0xFFB5BAC2),
                style = MaterialTheme.typography.labelSmall)
        }
    }
    if (showAboutIntro) {
        AlertDialog(
            onDismissRequest = { showAboutIntro = false },
            title = { Text("关于影视猫", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
            text = { Text("影视猫专注于提供简洁、流畅的影视浏览与观影体验，支持影片搜索、在线播放、收藏、观看历史、投屏和离线下载。", color = Color(0xFF526071)) },
            confirmButton = { TextButton(onClick = { showAboutIntro = false }) { Text("知道了", color = ModernAccent) } },
            containerColor = Color.White
        )
    }
}
