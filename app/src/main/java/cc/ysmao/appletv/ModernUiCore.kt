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

internal val ModernBg = Color(0xFFF6F7F9)
internal val ModernCard = Color(0xFFFFFFFF)
internal val ModernRaised = Color(0xFFE9EDF2)
internal val ModernAccent = Color(0xFF2878D0)
internal val ModernMuted = Color(0xFF687383)

/** Formats CMS vod_time values as a Beijing calendar date. */
internal fun formatVodUpdateDate(raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(value)) return value.take(10)
    val timestamp = value.toLongOrNull() ?: return null
    if (timestamp <= 0L) return null
    val millis = if (timestamp >= 100_000_000_000L) timestamp else timestamp * 1000L
    if (millis !in 1L..32_503_680_000_000L) return null
    return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).apply {
        timeZone = java.util.TimeZone.getTimeZone("Asia/Shanghai")
    }.format(java.util.Date(millis))
}

/** Limits registration usernames by Unicode code point, not UTF-16 code unit. */
internal fun limitAccountNameLength(value: String, maxCodePoints: Int = 16): String {
    val count = value.codePointCount(0, value.length)
    if (count <= maxCodePoints) return value
    return value.substring(0, value.offsetByCodePoints(0, maxCodePoints))
}

/** Returns a UI cooldown only when the server explicitly reports a send-rate limit. */
internal fun serverSendRateLimitCooldown(message: String?, fallbackSeconds: Int): Int {
    val text = message.orEmpty()
    if (!Regex("频繁|稍后再试|稍后发送|冷却|发送过于|发送间隔|秒后|分钟后|请在.*后").containsMatchIn(text)) return 0
    val seconds = Regex("(\\d+)\\s*秒").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val minutes = Regex("(\\d+)\\s*分钟").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val parsed = seconds ?: minutes?.times(60)
    return (parsed ?: fallbackSeconds).coerceIn(1, 3600)
}


/** Converts only known, user-safe registration API errors into display text. */
internal fun safeRegistrationErrorMessage(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val json = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return null
    val candidates = listOf(
        json.optString("msg"),
        json.optString("message"),
        json.optJSONObject("data")?.optString("msg").orEmpty()
    )
    val message = candidates.firstOrNull { it.isNotBlank() && it != "null" }?.trim()
        ?: return null
    val lower = message.lowercase(java.util.Locale.ROOT)
    val duplicateEmail = message.contains("邮箱已注册") ||
        message.contains("邮箱已存在") ||
        message.contains("邮箱已被使用") ||
        message.contains("邮箱已经被使用") ||
        message.contains("该邮箱已被注册") ||
        message.contains("邮箱重复") ||
        ((lower.contains("email") || lower.contains("e-mail")) &&
            (lower.contains("already") || lower.contains("exists") ||
                lower.contains("duplicate") || lower.contains("taken")))
    if (duplicateEmail) return "该邮箱已被注册，请更换邮箱或直接登录。"
    // Never surface stack traces, SQL errors, filesystem paths, or HTML error pages.
    val unsafe = Regex("(?i)\\b(sqlstate|select\\s|insert\\s|update\\s|delete\\s|exception|stack trace|fatal error|warning:|\\.php\\b|/var/|/www/|\\bat\\s+[\\w.$]+\\()")
    if (message.length > 100 || unsafe.containsMatchIn(message) || message.contains("<") || message.contains(">")) return null
    return message
}

internal fun cleanVodDescription(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val decoded = android.text.Html.fromHtml(
        raw,
        android.text.Html.FROM_HTML_MODE_LEGACY
    ).toString()
    val withoutExecutableBlocks = decoded.replace(
        Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>"),
        ""
    )
    val withLineBreaks = withoutExecutableBlocks
        .replace(Regex("(?i)<br\\s*/?>|</p\\s*>|</div\\s*>|</li\\s*>|</h[1-6]\\s*>"), "\n")
    val plainText = withLineBreaks.replace(Regex("<[^>]*>"), "")
    return android.text.Html.fromHtml(
        plainText,
        android.text.Html.FROM_HTML_MODE_LEGACY
    ).toString()
        .replace('\u00A0', ' ')
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
        .trim()
}

internal fun formatUpdateBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    return when {
        value >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", value / (1024.0 * 1024.0 * 1024.0))
        value >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", value / (1024.0 * 1024.0))
        value >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", value / 1024.0)
        else -> "$value B"
    }
}

internal fun appUpdateDeviceKey(context: Context): String {
    val prefs = context.getSharedPreferences("app_device", Context.MODE_PRIVATE)
    return prefs.getString("device_key", null) ?: run {
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver, android.provider.Settings.Secure.ANDROID_ID
        ).orEmpty()
        val source = if (androidId.isNotBlank()) androidId + ":" + context.packageName
            else java.util.UUID.randomUUID().toString()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
        digest.joinToString("") { byte -> "%02x".format(byte) }.also {
            prefs.edit().putString("device_key", it).apply()
        }
    }
}

internal fun verifyDownloadedUpdate(
    context: Context,
    uri: Uri,
    expectedSha256: String,
    expectedVersionCode: Long,
    expectedVersionName: String
): String? {
    val temp = runCatching { java.io.File.createTempFile("ysmao-update-", ".apk", context.cacheDir) }.getOrNull()
        ?: return "无法创建校验临时文件"
    return try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            java.io.FileOutputStream(temp).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        } ?: return "无法读取下载文件"
        if (temp.length() <= 0L) return "下载文件为空"
        if (!expectedSha256.matches(Regex("(?i)[a-f0-9]{64}"))) return "后台未提供有效的 SHA256"
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (!actual.equals(expectedSha256, true)) return "SHA256 不匹配：下载文件与后台发布文件不同"

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            else android.content.pm.PackageManager.GET_SIGNATURES
        val archive = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(temp.absolutePath, android.content.pm.PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(temp.absolutePath, flags)
        } ?: return "APK 解析失败：文件不是有效的 Android 安装包"
        if (archive.packageName != context.packageName) return "包名不匹配：安装包不是当前影视猫应用"
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        if (expectedVersionCode > 0 && archiveCode != expectedVersionCode) {
            return "versionCode 不匹配：后台填写 $expectedVersionCode，APK 内部实际为 $archiveCode"
        }
        val archiveName = archive.versionName.orEmpty()
        if (expectedVersionName.isNotBlank() && archiveName != expectedVersionName) {
            return "versionName 不匹配：后台填写 $expectedVersionName，APK 内部实际为 ${archiveName.ifBlank { "空" }}"
        }
        val installed = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, flags)
        }
        fun signers(info: android.content.pm.PackageInfo): List<String> {
            return if (Build.VERSION.SDK_INT >= 28) {
                info.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.sorted().orEmpty()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.map { it.toCharsString() }?.sorted().orEmpty()
            }
        }
        val downloadedSigners = signers(archive)
        val installedSigners = signers(installed)
        if (downloadedSigners.isEmpty() || installedSigners.isEmpty()) return "无法读取 APK 签名证书"
        if (downloadedSigners != installedSigners) return "签名不一致：新 APK 与手机当前安装版本不是同一签名证书"
        null
    } catch (e: Exception) {
        "校验过程异常：${e.javaClass.simpleName}"
    } finally {
        temp.delete()
    }
}


internal fun newestOnly(items: List<Movie>): List<Movie> {
    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    fun releaseYear(movie: Movie): Int? =
        Regex("(?:19|20)\\d{2}").find(movie.vodYear.orEmpty())?.value?.toIntOrNull()

    val eligibleYears = items.mapNotNull(::releaseYear).filter { it <= currentYear }
    val newest = eligibleYears.maxOrNull()
    // Future-dated records are never shown on homepage. Keep unknown years so
    // incomplete CMS metadata does not hide otherwise valid titles.
    return items.filter { movie ->
        val year = releaseYear(movie)
        year == null || (year <= currentYear && (newest == null || year >= newest - 3))
    }.sortedByDescending { releaseYear(it) ?: 0 }
}

internal fun posterUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isBlank()) return null
    return CmsClient.resolveCmsUrl(value)
}

internal suspend fun checkFeaturePermission(feature: String): Boolean? {
    // Read the shared account snapshot first; refresh it only when stale or when
    // the signed-in account changes. Actual protected endpoints still authorize server-side.
    return CmsClient.featurePermission(feature)
}

@Composable
internal fun ModernPoster(movie: Movie, width: Int = 116, onClick: () -> Unit) {
    Column(Modifier.width(width.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height((width * 1.43f).dp).clip(RoundedCornerShape(13.dp)).background(ModernRaised)) {
            AsyncImage(posterUrl(movie.vodPic), movie.vodName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (!movie.vodRemarks.isNullOrBlank()) Text(movie.vodRemarks.orEmpty(), color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(Color(0xE6263444), RoundedCornerShape(topStart = 9.dp, bottomEnd = 10.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
        Text(movie.vodName, color = Color(0xFF20242B), fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(movie.vodYear.orEmpty(), color = ModernMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun ModernAnnouncementDialog(
    notice: CmsAnnouncement,
    forced: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    BackHandler(enabled = forced) { }
    Dialog(
        onDismissRequest = { if (!forced) onDismiss() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = !forced,
            dismissOnClickOutside = !forced,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.90f).widthIn(max = 460.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color.White,
            shadowElevation = 18.dp
        ) {
            Column {
                Box(
                    Modifier.fillMaxWidth().background(
                        Brush.linearGradient(listOf(Color(0xFF6B63D9), Color(0xFF9B78E8)))
                    ).padding(horizontal = 22.dp, vertical = 22.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Default.Campaign, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text(
                                when {
                                    notice.type == "card" -> "专属兑换福利"
                                    forced -> "重要通知 · 请确认"
                                    notice.type == "maintenance" -> "服务维护通知"
                                    notice.type == "activity" -> "活动公告"
                                    notice.type == "important" -> "重要公告"
                                    else -> "站点公告"
                                },
                                color = Color.White.copy(alpha = 0.92f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(notice.title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                                .format(java.util.Date(notice.createdAt * 1000L)),
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(notice.content, color = Color(0xFF344054), style = MaterialTheme.typography.bodyMedium)
                    if (notice.type == "card" && notice.cardCode.isNotBlank()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFFF5F8FC))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                        .background(Color(0xFFE8F0FF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.CardGiftcard, null, tint = Color(0xFF5279D8), modifier = Modifier.size(19.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("兑换卡密", color = Color(0xFF25344B), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("专属兑换码 · 请妥善保存", color = Color(0xFF7B8798), style = MaterialTheme.typography.labelSmall)
                                }
                                Text("点击复制", color = Color(0xFF5279D8), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                    .background(Color.White)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(notice.cardCode))
                                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                                    }.padding(horizontal = 14.dp, vertical = 17.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    notice.cardCode,
                                    modifier = Modifier.weight(1f),
                                    color = Color(0xFF18263B),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        letterSpacing = 1.1.sp
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Default.ContentCopy, null, tint = Color(0xFF5279D8), modifier = Modifier.size(19.dp))
                            }
                            Text(
                                "轻触卡密即可复制",
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(0xFF69788D),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    if (forced) {
                        Button(
                            onClick = onConfirm,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7568DB))
                        ) { Text("我知道了", fontWeight = FontWeight.Bold) }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onDismiss) { Text("关闭", color = ModernMuted) }
                            TextButton(onClick = onConfirm) { Text("我知道了", color = ModernAccent, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}

internal fun refreshAgeLabel(timestamp: Long): String {
    if (timestamp <= 0L) return "尚无成功更新记录"
    val elapsed = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    return when {
        elapsed < 60_000L -> "刚刚"
        elapsed < 60L * 60L * 1000L -> "${elapsed / 60_000L} 分钟前"
        elapsed < 24L * 60L * 60L * 1000L -> "${elapsed / (60L * 60L * 1000L)} 小时前"
        else -> "${elapsed / (24L * 60L * 60L * 1000L)} 天前"
    }
}

@Composable
internal fun ModernSection(title: String, subtitle: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        if (action != null) TextButton(onClick = action) { Text("全部", color = ModernAccent) }
    }
}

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

internal fun formatWatchClock(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val remain = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, remain) else "%02d:%02d".format(minutes, remain)
}

internal data class WatchHistoryEntry(
    val title: String, val poster: String, val episode: String, val url: String,
    val timestamp: Long, val movieId: Int = 0
)

internal fun readWatchHistory(context: Context): List<WatchHistoryEntry> {
    val history = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
    val records = history.getString("items", "").orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        when {
            parts.size >= 6 -> WatchHistoryEntry(parts[0], parts[1], parts[2], parts[3], parts[4].toLongOrNull() ?: 0L, parts[5].toIntOrNull() ?: 0)
            parts.size >= 5 -> WatchHistoryEntry(parts[0], parts[1], parts[2], parts[3], parts[4].toLongOrNull() ?: 0L)
            parts.size >= 3 -> WatchHistoryEntry(parts[0], "", parts[0], parts[1], parts[2].toLongOrNull() ?: 0L)
            else -> null
        }
    }.toList()
    // Keep only the newest episode record for each series.
    return records.distinctBy { record ->
        if (record.movieId > 0) "id:${record.movieId}"
        else "title:${record.title.trim().lowercase(java.util.Locale.ROOT)}"
    }
}

@Composable
internal fun formatEpochDate(epochSeconds: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        .format(java.util.Date(epochSeconds * 1000L))

internal fun writeFavorite(context: Context, movie: Movie, saved: Boolean) {
    val id = movie.vodId.toString()
    val fav = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    val meta = context.getSharedPreferences("favorite_meta", Context.MODE_PRIVATE)
    if (saved) {
        val line = listOf(movie.vodName, movie.vodPic.orEmpty(), movie.vodRemarks.orEmpty())
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
        fav.edit().putBoolean(id, true).apply()
        meta.edit().putString(id, line).apply()
    } else {
        fav.edit().remove(id).apply()
        meta.edit().remove(id).apply()
    }
}

internal data class FavoriteSnapshot(val id: Int, val name: String, val poster: String, val remarks: String)

internal fun readFavoriteSnapshots(context: Context): List<FavoriteSnapshot> {
    val fav = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    val meta = context.getSharedPreferences("favorite_meta", Context.MODE_PRIVATE)
    return fav.all.filterValues { it == true }.keys.mapNotNull { key ->
        val id = key.toIntOrNull() ?: return@mapNotNull null
        val parts = meta.getString(key, "").orEmpty().split('\t')
        FavoriteSnapshot(id, parts.getOrNull(0).orEmpty(), parts.getOrNull(1).orEmpty(), parts.getOrNull(2).orEmpty())
    }.sortedByDescending { it.id }
}
