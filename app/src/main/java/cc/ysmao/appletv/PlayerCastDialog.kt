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
import androidx.compose.ui.window.DialogProperties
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
internal fun PlayerCastDialog(
    visible: Boolean, setVisible: (Boolean) -> Unit,
    searching: Boolean, setSearching: (Boolean) -> Unit,
    devices: List<DlnaDevice>, setDevices: (List<DlnaDevice>) -> Unit,
    message: String, setMessage: (String) -> Unit,
    setActiveDevice: (DlnaDevice?) -> Unit,
    player: ExoPlayer, context: Context, scope: kotlinx.coroutines.CoroutineScope
) {
    if (visible) {
        Dialog(
            onDismissRequest = { setVisible(false) },
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 18.dp
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 500.dp).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("投屏到设备", style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold, color = Color(0xFF20242B))
                            Text("确保手机与电视连接同一 Wi-Fi", color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { setVisible(false) }) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", tint = ModernMuted)
                        }
                    }
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (searching) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .padding(vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = ModernAccent)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(if (message == "正在检查投屏权限…") "正在检查投屏权限" else "正在搜索附近设备", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                                Text(if (message == "正在检查投屏权限…") "请稍候" else "请稍候，正在扫描局域网", color = ModernMuted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (devices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            devices.forEach { device ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                        .clickable {
                                            setMessage("正在连接：${device.name}")
                                            scope.launch {
                                                if (checkFeaturePermission("cast") != true) {
                                                    setMessage("当前账号暂无投屏权限，请先检查会员状态。")
                                                    setDevices(emptyList())
                                                    return@launch
                                                }
                                                player.pause()
                                                player.playWhenReady = false
                                                setActiveDevice(device)
                                            }
                                        }.padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFFF2F4F7)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Tv, null, tint = ModernAccent, modifier = Modifier.size(23.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(device.name, color = Color(0xFF263445),
                                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis)
                                        Text("DLNA 设备", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = ModernMuted)
                                }
                            }
                        }
                    } else if (!searching) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFF4F6F8)).padding(vertical = 22.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.TvOff, null, tint = Color(0xFF98A3B2), modifier = Modifier.size(34.dp))
                            Text("暂未发现可用设备", color = Color(0xFF344054), fontWeight = FontWeight.SemiBold)
                            Text(message.ifBlank { "检查电视投屏功能和 Wi-Fi 连接后重试" }, color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                    if (message.isNotBlank() && devices.isNotEmpty()) {
                        Text(message, color = if (message.contains("失败") || message.contains("暂无")) Color(0xFFB54747) else ModernMuted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    }
                    if (!searching) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    setSearching(true)
                                    setDevices(emptyList())
                                    setMessage("正在检查投屏权限…")
                                    val allowed = checkFeaturePermission("cast") == true
                                    if (!allowed) {
                                        setMessage("当前账号暂无投屏权限，请先登录并检查会员状态。")
                                        setSearching(false)
                                        return@launch
                                    }
                                    setMessage("")
                                    runCatching { DlnaRenderer.discover(context) }
                                        .onSuccess { setDevices(it); setMessage(if (it.isEmpty()) "未发现电视，请检查同一 Wi-Fi。" else "") }
                                        .onFailure { setMessage(it.message ?: "搜索失败") }
                                    setSearching(false)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !searching
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(if (searching) "正在搜索…" else "重新搜索设备")
                        }
                    }
                }
            }
        }
    }
}
