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
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

private val ModernBg = Color(0xFFF6F7F9)
private val ModernCard = Color(0xFFFFFFFF)
private val ModernRaised = Color(0xFFE9EDF2)
private val ModernAccent = Color(0xFF2878D0)
private val ModernMuted = Color(0xFF687383)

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
private fun safeRegistrationErrorMessage(raw: String?): String? {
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

private fun cleanVodDescription(raw: String?): String {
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

private fun formatUpdateBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    return when {
        value >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", value / (1024.0 * 1024.0 * 1024.0))
        value >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", value / (1024.0 * 1024.0))
        value >= 1024L -> String.format(java.util.Locale.US, "%.0f KB", value / 1024.0)
        else -> "$value B"
    }
}

private fun appUpdateDeviceKey(context: Context): String {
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

private fun verifyDownloadedUpdate(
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


private fun newestOnly(items: List<Movie>): List<Movie> {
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

private fun posterUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isBlank()) return null
    return CmsClient.resolveCmsUrl(value)
}

private suspend fun checkFeaturePermission(feature: String): Boolean? {
    // Read the shared account snapshot first; refresh it only when stale or when
    // the signed-in account changes. Actual protected endpoints still authorize server-side.
    return CmsClient.featurePermission(feature)
}

@Composable
fun ModernAppleTVApp(vm: MovieViewModel = viewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val signedIn = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            .getString("username", "").orEmpty().isNotBlank()
        val sessionToken = SecureSessionStore.get(context, "session_token")
        if (signedIn && !sessionToken.isNullOrBlank()) {
            runCatching { CmsClient.api.trackEvent("active") }
        }
    }
    var tab by remember { mutableStateOf(0) }
    var movie by remember { mutableStateOf<Movie?>(null) }
    var category by remember { mutableStateOf<MovieCategory?>(null) }
    var offlineEpisode by remember { mutableStateOf<PlayEpisode?>(null) }
    var pendingHistoryResume by remember { mutableStateOf<WatchHistoryEntry?>(null) }
    var profilePage by remember { mutableStateOf("main") }
    var splashVisible by remember { mutableStateOf(true) }
    var splashSkipCountdown by remember { mutableIntStateOf(0) }
    var splashMemberIsVip by remember { mutableStateOf(false) }
    var splashVipChecked by remember { mutableStateOf(false) }
    var splashStartupReady by remember { mutableStateOf(false) }
    var splashVideoFinished by remember { mutableStateOf(false) }
    var splashAdStartedAtMs by remember { mutableLongStateOf(0L) }
    var popupAdVisible by remember { mutableStateOf(false) }
    val popupAdPrefs = remember(context) { context.getSharedPreferences("popup_ad_state", Context.MODE_PRIVATE) }
    var permissionMessage by remember { mutableStateOf("") }
    var playbackPermission by remember { mutableStateOf<Boolean?>(null) }
    var permissionCheckFailed by remember { mutableStateOf(false) }
    // Persist a mandatory update lock so force-update prompts survive process death/relaunch.
    val updatePrefs = remember(context) { context.getSharedPreferences("app_update_state", Context.MODE_PRIVATE) }
    val cachedForceUpdate = remember(context) {
        val prefs = updatePrefs
        val requiredVersion = prefs.getLong("force_version_code", 0L)
        val installedVersion = runCatching {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
        }.getOrDefault(Long.MAX_VALUE)
        prefs.getBoolean("force_required", false) && installedVersion < requiredVersion
    }
    var updateInfo by remember { mutableStateOf<AppUpdateData?>(null) }
    var updateAvailable by remember(context) { mutableStateOf(cachedForceUpdate) }
    var showUpdateDialog by remember(context) { mutableStateOf(cachedForceUpdate) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("") }
    var downloadId by remember(context) {
        mutableStateOf(updatePrefs.getLong("download_id", -1L).takeIf { it >= 0L })
    }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadProgressDetail by remember { mutableStateOf("") }
    var downloadComplete by remember { mutableStateOf(false) }
    var forceUpdateRequired by remember(context) { mutableStateOf(cachedForceUpdate) }
    var updateDownloadStarting by remember { mutableStateOf(false) }
    val updateDeviceKey = remember(context) { appUpdateDeviceKey(context) }
    val permissionScope = rememberCoroutineScope()
    val updateScope = rememberCoroutineScope()

    suspend fun checkAppUpdate(showLatestMessage: Boolean) {
        updateChecking = true
        updateStatus = ""
        runCatching {
            // Update checks use the same primary/backup domain router as all CMS APIs.
            val response = withTimeoutOrNull(24_000L) { CmsClient.api.appUpdate(updateDeviceKey) }
                ?: throw java.io.IOException("主域名和备用域名更新接口均连接超时")
            if (response.code != 1 || response.data == null) {
                throw IllegalStateException(response.msg ?: "获取更新信息失败")
            }
            val info = response.data
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
            updateInfo = info
            forceUpdateRequired = (info.forceUpdate && info.versionCode > installedCode) ||
                info.minVersionCode > installedCode
            updatePrefs.edit()
                .putBoolean("force_required", forceUpdateRequired)
                .putLong("force_version_code", maxOf(info.versionCode, info.minVersionCode))
                .apply()
            updateAvailable = info.versionCode > installedCode || forceUpdateRequired
            if (updateAvailable) {
                if (CmsClient.currentBaseUrl().contains("3210880.xyz")) updateStatus = "主域名暂不可用，已自动切换至备用域名。"
                showUpdateDialog = true
            } else {
                updatePrefs.edit().remove("force_required").remove("force_version_code")
                    .remove("download_id").remove("download_version").apply()
                downloadId = null
                downloadComplete = false
                if (showLatestMessage) {
                    updateStatus = "当前已经是最新版本（${packageInfo.versionName}）。"
                    showUpdateDialog = true
                } else {
                    showUpdateDialog = false
                }
            }
        }.onFailure {
            if (forceUpdateRequired) {
                // Never downgrade a known mandatory update to a dismissible prompt
                // just because a retry temporarily failed.
                updateAvailable = true
                updateStatus = it.message ?: "暂时无法获取更新信息，请检查网络后重试。"
                showUpdateDialog = true
            } else if (showLatestMessage) {
                updateInfo = null
                updateAvailable = false
                updateStatus = it.message ?: "检查更新失败，请稍后重试。"
                showUpdateDialog = true
            }
        }
        updateChecking = false
    }

    fun startApkDownload() {
        val info = updateInfo ?: return
        if (updateDownloadStarting || downloadId != null) return
        updateDownloadStarting = true
        updateStatus = "正在申请安全下载授权…"
        updateScope.launch {
            runCatching {
                val downloadUrl: String
                val token: String?
                if (info.downloadMode == "token") {
                    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                    val installedCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
                    val grant = CmsClient.api.requestUpdateDownload(updateDeviceKey, installedCode)
                    if (grant.code != 1 || grant.data == null || grant.data.token.isBlank() || grant.data.downloadPath.isBlank()) {
                        throw IllegalStateException(grant.msg ?: "获取下载授权失败，请稍后重试。")
                    }
                    downloadUrl = CmsClient.resolveCmsUrl(grant.data.downloadPath)
                    token = grant.data.token
                } else {
                    if (info.apkUrl.isBlank()) throw IllegalStateException("安装包地址暂不可用。")
                    downloadUrl = CmsClient.resolveCmsUrl(info.apkUrl)
                    token = null
                }
                updatePrefs.edit()
                    .putString("download_url", downloadUrl)
                    .putInt("download_domain_retry_count", 0)
                    .apply()
                if (!token.isNullOrBlank()) SecureSessionStore.put(context, "update_download_token", token)
                else SecureSessionStore.remove(context, "update_download_token")
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val request = DownloadManager.Request(Uri.parse(downloadUrl))
                    .setTitle("影视猫 ${info.versionName}")
                    .setDescription("正在下载新版本安装包")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "YSMao-${info.versionName}-${System.currentTimeMillis()}.apk")
                if (token != null) {
                    request.addRequestHeader("X-Update-Token", token)
                    request.addRequestHeader("X-Device-Key", updateDeviceKey)
                }
                downloadId = manager.enqueue(request)
                updatePrefs.edit().putLong("download_id", downloadId!!).putLong("download_version", info.versionCode).apply()
                downloadProgress = 0
                downloadProgressDetail = ""
                downloadComplete = false
                updateStatus = "正在下载…"
            }.onFailure {
                SecureSessionStore.remove(context, "update_download_token")
                updatePrefs.edit().remove("download_url").remove("download_domain_retry_count").apply()
                updateStatus = it.message ?: "无法开始下载。"
            }
            updateDownloadStarting = false
        }
    }

    fun installDownloadedApk() {
        val id = downloadId ?: return
        runCatching {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val uri = manager.getUriForDownloadedFile(id) ?: throw IllegalStateException("安装包文件不存在，请重新下载。")
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                updateStatus = "请允许安装此来源的应用，然后返回这里点击安装。"
            } else {
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }.onFailure { updateStatus = it.message ?: "启动安装程序失败。" }
    }
    val state by vm.state.collectAsState()
    LaunchedEffect(movie?.vodId, offlineEpisode?.url) {
        if (movie != null && offlineEpisode == null) {
            playbackPermission = null
            permissionCheckFailed = false
            val allowed = checkFeaturePermission("play")
            playbackPermission = allowed
            permissionCheckFailed = allowed == null
            if (allowed == false) permissionMessage = "当前账号暂无在线播放权限，请前往会员中心查看会员状态或兑换会员卡。"
        } else if (offlineEpisode != null) {
            permissionCheckFailed = false
            playbackPermission = true
        }
    }
    LaunchedEffect(vm) {
        // Preload shared global data during the splash screen; failures use cache.
        launch { runCatching { StartupDataCache.preload(context) } }
        // Home plugin configuration, categories and video rows are loaded by the
        // ViewModel at startup alongside the shared global data.
        OfflineDownloads.initialize(context)
        // Permission checks must not hold up the first homepage request.
        launch {
            // One request loads login/member status and all three feature permissions.
            CmsClient.refreshPermissionSnapshot()
            OfflineDownloads.setDownloadPermissionAllowed(checkFeaturePermission("download") == true)
            while (true) {
                delay(5 * 60 * 1000L)
                CmsClient.refreshPermissionSnapshot()
                OfflineDownloads.setDownloadPermissionAllowed(checkFeaturePermission("download") == true)
            }
        }
        if (state.movies.isEmpty()) vm.loadHome()
        // Refresh the homepage only when its 30-minute cache window has elapsed.
        launch {
            while (true) {
                delay(30 * 60 * 1000L)
                vm.loadHome()
            }
        }
    }
    LaunchedEffect(Unit) {
        // Check the update channel while the splash screen is visible.
        // The dialog itself is withheld until the splash screen closes.
        checkAppUpdate(false)
    }
    LaunchedEffect(state.adConfig?.splashVipFree) {
        val checkVip = state.adConfig?.splashVipFree == 1
        splashVipChecked = !checkVip
        if (checkVip) {
            val sessionPrefs = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            val username = sessionPrefs.getString("username", "").orEmpty()
            splashMemberIsVip = StartupDataCache.loadMemberInfo(context, username)?.isVip == true
        }
        splashVipChecked = true
    }
    LaunchedEffect(splashVisible, state.adConfig, state.splashImageUrl, splashVipChecked, splashMemberIsVip) {
        val cfg = state.adConfig
        val vipExempt = cfg?.splashVipFree == 1 && (!splashVipChecked || splashMemberIsVip)
        val hasImage = !state.splashImageUrl.isNullOrBlank()
        val hasVideo = cfg != null && cfg.splashMediaType == "video" && cfg.splashVideo.isNotBlank()
        val activeAd = splashVisible && cfg != null && cfg.splashAdEnabled == 1 && (cfg.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.splashAdExpiresAt) && !vipExempt &&
            (if (cfg.splashMediaType == "video") hasVideo else hasImage)
        if (activeAd) {
            if (splashAdStartedAtMs == 0L) splashAdStartedAtMs = System.currentTimeMillis()
        } else {
            splashAdStartedAtMs = 0L
        }
    }
    LaunchedEffect(splashVisible, state.adConfig?.splashAdEnabled, state.adConfig?.splashAdExpiresAt, state.adConfig?.splashSkipAfter,
        splashVipChecked, splashMemberIsVip, state.adConfig?.splashMediaType) {
        val splashAdConfig = state.adConfig
        val splashAdActive = splashAdConfig != null && splashAdConfig.splashAdEnabled == 1 && (splashAdConfig.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < splashAdConfig.splashAdExpiresAt) &&
            !(splashAdConfig.splashVipFree == 1 && (!splashVipChecked || splashMemberIsVip))
        if (splashVisible && splashAdActive && splashAdConfig != null &&
            splashAdConfig.splashMediaType != "video" && splashAdConfig.splashSkipEnabled == 1) {
            var remaining = splashAdConfig.splashSkipAfter.coerceIn(0, 30)
            splashSkipCountdown = remaining
            while (remaining > 0 && splashVisible) {
                delay(1000)
                remaining -= 1
                splashSkipCountdown = remaining
            }
        } else {
            splashSkipCountdown = 0
        }
    }
    LaunchedEffect(downloadId, updateInfo) {
        val id = downloadId ?: return@LaunchedEffect
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        while (true) {
            val cursor = manager.query(DownloadManager.Query().setFilterById(id))
            var finished = false
            if (cursor != null && cursor.moveToFirst()) {
                val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                downloadProgressDetail = if (total > 0L) "${formatUpdateBytes(done)} / ${formatUpdateBytes(total)}"
                    else "已下载 ${formatUpdateBytes(done)}（总大小暂不可知）"
                if (total > 0L) downloadProgress = ((done * 100L) / total).toInt().coerceIn(0, 100)
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    downloadProgress = 100
                    val info = updateInfo
                    if (info == null) {
                        updateStatus = "安装包已下载，正在读取更新信息…"
                    } else {
                        val verificationError = withContext(Dispatchers.IO) {
                            runCatching {
                                val uri = manager.getUriForDownloadedFile(id) ?: return@runCatching "系统未返回下载文件"
                                verifyDownloadedUpdate(context, uri, info.apkSha256, info.versionCode, info.versionName)
                            }.getOrElse { "校验过程异常：${it.javaClass.simpleName}" }
                        }
                        if (verificationError == null) {
                            downloadComplete = true
                            updateStatus = "下载完成，SHA256、包名、版本号和签名校验均通过。"
                            SecureSessionStore.remove(context, "update_download_token")
                            updatePrefs.edit().remove("download_url").remove("download_domain_retry_count").apply()
                            finished = true
                        } else {
                            manager.remove(id)
                            SecureSessionStore.remove(context, "update_download_token")
                            updatePrefs.edit().remove("download_id").remove("download_version")
                                .remove("download_url").remove("download_domain_retry_count").apply()
                            downloadId = null
                            downloadComplete = false
                            updateStatus = "校验失败：$verificationError。已删除安装包，请重新下载。"
                            finished = true
                        }
                    }
                } else if (status == DownloadManager.STATUS_FAILED) {
                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    val retryCount = updatePrefs.getInt("download_domain_retry_count", 0)
                    val failedUrl = updatePrefs.getString("download_url", "").orEmpty()
                    val alternateUrl = CmsClient.alternateCmsUrl(failedUrl)
                    if (retryCount == 0 && failedUrl.isNotBlank() && alternateUrl != failedUrl) {
                        manager.remove(id)
                        val retryRequest = DownloadManager.Request(Uri.parse(alternateUrl))
                            .setTitle("影视猫 ${updateInfo?.versionName.orEmpty()}")
                            .setDescription("正在切换备用域名重试下载")
                            .setMimeType("application/vnd.android.package-archive")
                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS,
                                "YSMao-${updateInfo?.versionName.orEmpty()}-${System.currentTimeMillis()}.apk")
                        SecureSessionStore.get(context, "update_download_token")?.takeIf { it.isNotBlank() }?.let { token ->
                            retryRequest.addRequestHeader("X-Update-Token", token)
                            retryRequest.addRequestHeader("X-Device-Key", updateDeviceKey)
                        }
                        val retryId = manager.enqueue(retryRequest)
                        downloadId = retryId
                        updatePrefs.edit().putLong("download_id", retryId)
                            .putString("download_url", alternateUrl)
                            .putInt("download_domain_retry_count", 1).apply()
                        CmsClient.preferCmsUrlHost(alternateUrl)
                        downloadProgress = 0
                        downloadProgressDetail = ""
                        updateStatus = "当前线路下载失败，正在切换备用域名重试…"
                    } else {
                        updateStatus = "下载失败（$reason），请检查网络后重新下载。"
                        SecureSessionStore.remove(context, "update_download_token")
                        updatePrefs.edit().remove("download_id").remove("download_version")
                            .remove("download_url").remove("download_domain_retry_count").apply()
                        downloadId = null
                    }
                    finished = true
                } else if (status == DownloadManager.STATUS_PAUSED) {
                    updateStatus = "系统下载暂时暂停，请检查网络或存储空间。"
                }
            } else {
                updateStatus = "系统下载任务不存在，请重新下载。"
                SecureSessionStore.remove(context, "update_download_token")
                updatePrefs.edit().remove("download_id").remove("download_version")
                    .remove("download_url").remove("download_domain_retry_count").apply()
                downloadId = null
                downloadComplete = false
                finished = true
            }
            cursor?.close()
            if (finished) break
            delay(500)
        }
    }
    LaunchedEffect(Unit) {
        val started = System.currentTimeMillis()
        delay(900)
        var waited = 0
        while (vm.state.value.loading && waited < 12000) { delay(200); waited += 200 }
        val minDuration = vm.state.value.splashDuration.coerceIn(1000, 10000).toLong()
        val elapsed = System.currentTimeMillis() - started
        if (elapsed < minDuration) delay(minDuration - elapsed)
        splashStartupReady = true
    }
    LaunchedEffect(splashVisible, splashStartupReady, state.adConfig, state.splashImageUrl,
        state.splashDuration, splashVipChecked, splashMemberIsVip, splashVideoFinished, splashAdStartedAtMs) {
        if (!splashVisible || !splashStartupReady) return@LaunchedEffect
        val cfg = state.adConfig
        if (cfg?.splashVipFree == 1 && !splashVipChecked) return@LaunchedEffect
        val vipExempt = cfg?.splashVipFree == 1 && splashMemberIsVip
        val hasImage = !state.splashImageUrl.isNullOrBlank()
        val hasVideo = cfg != null && cfg.splashMediaType == "video" && cfg.splashVideo.isNotBlank()
        val activeAd = cfg != null && cfg.splashAdEnabled == 1 && (cfg.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.splashAdExpiresAt) && !vipExempt &&
            (if (cfg.splashMediaType == "video") hasVideo else hasImage)
        if (cfg == null || !activeAd) {
            splashVisible = false
        } else if (cfg.splashMediaType == "video") {
            if (splashVideoFinished) splashVisible = false
        } else {
            val baseDuration = state.splashDuration.coerceIn(1000, 30000).toLong()
            val skipDuration = if (cfg.splashSkipEnabled == 1)
                (cfg.splashSkipAfter.coerceIn(0, 30) + 2) * 1000L else 0L
            val totalDuration = maxOf(baseDuration, skipDuration)
            val elapsed = if (splashAdStartedAtMs > 0L)
                (System.currentTimeMillis() - splashAdStartedAtMs).coerceAtLeast(0L) else 0L
            delay((totalDuration - elapsed).coerceAtLeast(0L))
            splashVisible = false
        }
    }
    var lastHomeBackAt by remember { mutableLongStateOf(0L) }
    BackHandler {
        when {
            forceUpdateRequired && showUpdateDialog -> Unit
            movie != null -> {
                val wasOffline = offlineEpisode != null
                movie = null
                offlineEpisode = null
                playbackPermission = null
                if (wasOffline && tab == 4) profilePage = "downloads"
            }
            category != null -> category = null
            tab == 4 && profilePage != "main" -> profilePage = "main"
            tab != 0 -> {
                tab = 0
                category = null
                profilePage = "main"
            }
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastHomeBackAt <= 2_000L) {
                    (context as? android.app.Activity)?.finish()
                } else {
                    lastHomeBackAt = now
                    android.widget.Toast.makeText(context, "再按一次退出应用", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val routeStateHolder = rememberSaveableStateHolder()
    // Keep each screen's scroll position alive while another route (such as the player) is shown.
    val homeListState = rememberLazyListState()
    val categoriesListState = rememberLazyListState()
    val categoryGridState = rememberLazyGridState()
    val categoryGridScope = rememberCoroutineScope()
    val searchResultsGridState = rememberLazyGridState()
    val searchDiscoverGridState = rememberLazyGridState()
    val profileScrollState = rememberScrollState()
    val memberScrollState = rememberScrollState()
    val aboutScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()
    val favoritesListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val downloadsListState = rememberLazyListState()
    val announcementsListState = rememberLazyListState()
    val routeStateKey = when {
        movie != null -> "detail:" + (if (offlineEpisode != null) "offline:" + offlineEpisode?.url else movie?.vodId?.takeIf { it > 0 }?.toString() ?: movie?.vodName ?: "unknown")
        tab == 4 -> "tab:4:$profilePage"
        else -> "tab:$tab"
    }
    Box(Modifier.fillMaxSize()) {
        routeStateHolder.SaveableStateProvider(routeStateKey) {
            when {
        movie != null -> ModernDetail(
            movie = movie!!,
            vm = vm,
            permissionGranted = if (offlineEpisode != null) true else playbackPermission,
            offlineEpisode = offlineEpisode,
            onBack = {
                val wasOffline = offlineEpisode != null
                movie = null
                offlineEpisode = null
                playbackPermission = null
                if (wasOffline && tab == 4) profilePage = "downloads"
            },
            onDownload = { episode ->
                permissionScope.launch {
                    if (checkFeaturePermission("download") == true) {
                        OfflineDownloads.setDownloadPermissionAllowed(true)
                        if (!OfflineDownloads.enqueue(context, episode)) permissionMessage = "下载任务未能创建，请稍后重试。"
                    } else {
                        OfflineDownloads.setDownloadPermissionAllowed(false)
                        permissionMessage = "下载权限暂不可用，请检查网络或会员状态后重试。"
                    }
                }
            },
            resumeHistory = pendingHistoryResume,
            onResumeHistoryHandled = { pendingHistoryResume = null },
            onLogin = { movie = null; tab = 4 }
        )
        else -> Scaffold(
            containerColor = ModernBg,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    // Four tabs as shown in the approved UI reference.
                    val destinations = listOf(0, 1, 2, 4)
                    val labels = listOf("首页", "分类", "搜索", "我的")
                    val icons = listOf(Icons.Default.Home, Icons.Default.GridView, Icons.Default.Search, Icons.Default.Person)
                    labels.forEachIndexed { index, label ->
                        val destination = destinations[index]
                        NavigationBarItem(selected = tab == destination, onClick = { tab = destination; category = null; if (destination == 4) profilePage = "main" },
                            icon = { Icon(icons[index], contentDescription = label) }, label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = ModernAccent,
                                selectedTextColor = ModernAccent, indicatorColor = ModernRaised,
                                unselectedIconColor = ModernMuted, unselectedTextColor = ModernMuted))
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    0 -> ModernHome(vm, homeListState, { movie = it }, { selectedCategory ->
                        categoryGridScope.launch { categoryGridState.scrollToItem(0) }
                        category = selectedCategory
                        vm.loadCategory(selectedCategory.typeId)
                        tab = 1
                    }, { tab = 2 }, allowAnnouncementPopup = !splashVisible)
                    1 -> ModernCategories(state, category, categoriesListState, categoryGridState,
                        { selectedCategory ->
                            categoryGridScope.launch { categoryGridState.scrollToItem(0) }
                            category = selectedCategory
                            vm.loadCategory(selectedCategory.typeId)
                        },
                        { typeId -> vm.loadCategory(typeId) },
                        { typeId -> vm.loadCategory(typeId, forceRefresh = true) },
                        { typeId, page -> vm.loadCategoryPage(typeId, page) },
                        { category = null }, { movie = it })
                    2 -> ModernSearch(vm, state.searchMovies, searchResultsGridState, searchDiscoverGridState) { movie = it }
                    3 -> ModernDownloads(downloadsListState, onBack = { tab = 4 }, onRetry = { entry ->
                         permissionScope.launch {
                             if (checkFeaturePermission("download") == true) {
                                 if (!OfflineDownloads.retry(context, entry)) permissionMessage = "下载任务暂时无法重试，请稍后再试。"
                             } else permissionMessage = "下载权限暂不可用，请检查网络或会员状态后重试。"
                         }
                     }) { episode ->
                        offlineEpisode = episode
                        movie = Movie(vodName = episode.movieName.ifBlank { episode.name }, vodPic = episode.poster)
                    }
                    else -> when (profilePage) {
                        "favorites" -> ModernFavoritesPage(favoritesListState, onBack = { profilePage = "main" }) { movie = it }
                        "member" -> ModernMemberPage(memberScrollState, onBack = { profilePage = "main" })
                        "about" -> ModernAboutPage(aboutScrollState, onBack = { profilePage = "main" }, onCheckUpdates = { updateScope.launch { checkAppUpdate(true) } })
                        "history" -> ModernHistoryPage(historyListState, onBack = { profilePage = "main" }) { record ->
                            pendingHistoryResume = record
                            offlineEpisode = null
                            movie = Movie(vodId = record.movieId, vodName = record.title, vodPic = record.poster)
                        }
                        "downloads" -> ModernDownloads(downloadsListState, onBack = { profilePage = "main" }, onRetry = { entry ->
                         permissionScope.launch {
                             if (checkFeaturePermission("download") == true) {
                                 if (!OfflineDownloads.retry(context, entry)) permissionMessage = "下载任务暂时无法重试，请稍后再试。"
                             } else permissionMessage = "下载权限暂不可用，请检查网络或会员状态后重试。"
                         }
                     }) { episode ->
                            offlineEpisode = episode
                            movie = Movie(vodName = episode.movieName.ifBlank { episode.name }, vodPic = episode.poster)
                        }
                        "announcements" -> ModernAnnouncementsPage(announcementsListState, onBack = { profilePage = "main" })
                        "cache" -> ModernCacheManagementPage(onBack = { profilePage = "main" })
                        "settings" -> ModernProfileSettings(
                            scrollState = settingsScrollState,
                            onBack = { profilePage = "main" },
                            onLogout = {
                                permissionScope.launch {
                                    runCatching { CmsClient.api.sessionLogout() }
                                    CmsClient.clearSession(context)
                                    CmsClient.invalidatePermissionSnapshot()
                                    context.getSharedPreferences("cms_session", Context.MODE_PRIVATE).edit().remove("username").remove("nickname").apply()
                                    profilePage = "main"
                                }
                            }
                        )
                        else -> ModernProfile(
                            scrollState = profileScrollState,
                            onResumeHistory = { record ->
                                pendingHistoryResume = record
                                offlineEpisode = null
                                movie = Movie(vodId = record.movieId, vodName = record.title, vodPic = record.poster)
                            },
                            onHistory = { profilePage = "history" },
                            onFavorites = { profilePage = "favorites" },
                            onDownloads = { profilePage = "downloads" },
                            onSettings = { profilePage = "settings" },
                            onCache = { profilePage = "cache" },
                            onAnnouncements = { profilePage = "announcements" },
                            onMember = { profilePage = "member" },
                            onAbout = { profilePage = "about" }
                        )
                    }
                }
            }
            }
        }
    }
    if (permissionMessage.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { permissionMessage = ""; playbackPermission = null },
            title = { Text("会员权限提示", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
            text = { Text(permissionMessage, color = Color(0xFF303846)) },
            confirmButton = { TextButton(onClick = { permissionMessage = ""; offlineEpisode = null; movie = null; tab = 4; profilePage = "main" }) { Text("前往会员中心", color = ModernAccent) } },
            dismissButton = { TextButton(onClick = { permissionMessage = ""; playbackPermission = null }) { Text("稍后", color = ModernMuted) } },
            containerColor = Color.White
        )
    }
    if (showUpdateDialog && !splashVisible) {
        Dialog(
            onDismissRequest = { if (!forceUpdateRequired) showUpdateDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = !forceUpdateRequired,
                dismissOnClickOutside = !forceUpdateRequired
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
                shape = RoundedCornerShape(28.dp),
                color = Color.White,
                shadowElevation = 24.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFFF6F8FB))
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            Modifier.size(54.dp).clip(RoundedCornerShape(17.dp))
                                .background(Color(0xFFE8F0FA)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = Color(0xFF4779B8),
                                modifier = Modifier.size(29.dp)
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                if (forceUpdateRequired) "需要立即更新" else if (updateAvailable) "发现新版本" else "检查更新",
                                color = Color(0xFF202733),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                if (forceUpdateRequired) "完成更新后即可继续使用"
                                else "影视猫 · 为你带来更好的观影体验",
                                color = Color(0xFF7B8796),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (updateInfo != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFF5F7FA))
                                .padding(horizontal = 15.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFE8F0FF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    tint = Color(0xFF477BEA),
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text("更新版本", color = Color(0xFF8993A2),
                                    style = MaterialTheme.typography.labelSmall)
                                Text("v${updateInfo!!.versionName}", color = Color(0xFF303846),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFFEAF2FF))
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text("NEW", color = Color(0xFF477BEA),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (forceUpdateRequired) {
                            Text("为了保证正常使用，请完成本次更新后再继续。", color = Color(0xFFB45309),
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                        if (updateInfo!!.releaseNotes.isNotBlank()) {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFFF4F7FB)).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("更新内容", color = Color(0xFF263548), fontWeight = FontWeight.SemiBold)
                                Text(updateInfo!!.releaseNotes.take(1200), color = Color(0xFF566273),
                                    style = MaterialTheme.typography.bodySmall, maxLines = 9, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (downloadId != null && !downloadComplete) {
                        LinearProgressIndicator(progress = downloadProgress / 100f,
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(8.dp)),
                            color = ModernAccent, trackColor = Color(0xFFE7EDF5))
                        Text("下载进度：$downloadProgress% · $downloadProgressDetail",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                    if (updateStatus.isNotBlank()) {
                        Text(updateStatus, color = ModernMuted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                    val downloadUnavailable = forceUpdateRequired && updateInfo?.downloadEnabled != true
                    val actionLabel = when {
                        downloadComplete -> "安装更新"
                        updateDownloadStarting -> "正在准备下载…"
                        downloadId != null -> "正在下载…"
                        updateChecking -> "正在检查…"
                        downloadUnavailable -> "重新检查下载配置"
                        updateAvailable -> if (updateStatus.contains("失败") || updateStatus.contains("校验")) "重新下载" else "立即下载"
                        else -> "知道了"
                    }
                    // Keep the DownloadManager ID after verification so the installer can
                    // retrieve the completed APK. A retained ID must not disable installation.
                    // A verified APK must always be installable, even if a stale checking/
                    // download-starting flag remains set from the preceding async operation.
                    val actionEnabled = downloadComplete || (
                        !updateDownloadStarting && downloadId == null && !updateChecking &&
                            ((updateAvailable && updateInfo?.downloadEnabled == true) ||
                                (forceUpdateRequired && downloadUnavailable) ||
                                (!forceUpdateRequired && !updateAvailable))
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                            .shadow(12.dp, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (actionEnabled) Brush.linearGradient(listOf(Color(0xFF2878D0), Color(0xFF36A8E8)))
                                else Brush.linearGradient(listOf(Color(0xFF9AA8B8), Color(0xFF9AA8B8)))
                            )
                            .clickable(enabled = actionEnabled) {
                                when {
                                    downloadComplete -> installDownloadedApk()
                                    forceUpdateRequired && downloadUnavailable -> updateScope.launch { checkAppUpdate(true) }
                                    updateAvailable && updateInfo?.downloadEnabled == true -> startApkDownload()
                                    forceUpdateRequired -> updateScope.launch { checkAppUpdate(true) }
                                    else -> showUpdateDialog = false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(actionLabel, color = Color.White, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    if (!forceUpdateRequired && (updateInfo != null || updateChecking)) {
                        TextButton(onClick = { showUpdateDialog = false }) { Text("稍后再说", color = ModernMuted) }
                    } else if (forceUpdateRequired) {
                        Text(
                            if (downloadUnavailable) "当前版本必须更新。后台暂未开放安装包下载，请通过下载页或重新检查获取更新。"
                            else "当前版本必须更新，完成安装前无法关闭此窗口。",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
    // Keep image popups on browsing screens only; never cover detail playback or casting.
    val popupRoute = when {
        movie != null -> ""
        tab == 0 -> "home"
        tab == 1 -> "category"
        else -> ""
    }
    LaunchedEffect(popupRoute, category?.typeId, state.adConfig?.popupAdEnabled, state.adConfig?.popupAdExpiresAt,
        state.adConfig?.popupAdImage, state.adConfig?.popupAdPages, state.adConfig?.popupAdDelay,
        state.adConfig?.popupAdDailyLimit, state.adConfig?.popupAdCooldownHours,
        state.adConfig?.popupAdVipFree,
        splashVisible, showUpdateDialog, forceUpdateRequired, movie?.vodId) {
        popupAdVisible = false
        val cfg = state.adConfig ?: return@LaunchedEffect
        if (!(cfg.popupAdEnabled == 1 && (cfg.popupAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.popupAdExpiresAt)) || popupRoute.isBlank() || cfg.popupAdImage.isBlank() ||
            splashVisible || showUpdateDialog || forceUpdateRequired) return@LaunchedEffect
        val pages = cfg.popupAdPages.split(',').map { it.trim().lowercase() }
        val pageAllowed = "both" in pages || popupRoute in pages
        if (!pageAllowed) return@LaunchedEffect
        if (cfg.popupAdVipFree == 1) {
            val sessionPrefs = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            val username = sessionPrefs.getString("username", "").orEmpty()
            if (StartupDataCache.loadMemberInfo(context, username)?.isVip == true) return@LaunchedEffect
        }
        val dayKey = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        val shownToday = if (popupAdPrefs.getString("count_day", "") == dayKey)
            popupAdPrefs.getInt("count", 0) else 0
        val dailyLimit = cfg.popupAdDailyLimit.coerceIn(0, 100)
        if (dailyLimit > 0 && shownToday >= dailyLimit) return@LaunchedEffect
        val now = System.currentTimeMillis()
        val lastShown = popupAdPrefs.getLong("last_shown_at", 0L)
        val cooldownMs = cfg.popupAdCooldownHours.coerceIn(0, 168) * 60L * 60L * 1000L
        if (cooldownMs > 0L && lastShown > 0L && now - lastShown < cooldownMs) return@LaunchedEffect
        delay(cfg.popupAdDelay.coerceIn(0, 60) * 1000L)
        if (cfg.popupAdEnabled == 1 && (cfg.popupAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.popupAdExpiresAt) && popupRoute.isNotBlank() && movie == null && !splashVisible && !showUpdateDialog && !forceUpdateRequired) {
            popupAdVisible = true
            popupAdPrefs.edit().putString("count_day", dayKey).putInt("count", shownToday + 1)
                .putLong("last_shown_at", System.currentTimeMillis()).apply()
        }
    }
    LaunchedEffect(popupAdVisible, state.adConfig?.popupAdImage) {
        if (popupAdVisible && context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                .getString("username", "").orEmpty().isNotBlank()) {
            runCatching { CmsClient.api.trackEvent("ad_impression", slot = "popup") }
        }
    }
    if (popupAdVisible && state.adConfig?.let { it.popupAdEnabled == 1 && (it.popupAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < it.popupAdExpiresAt) } == true) {
        val cfg = state.adConfig!!
        Dialog(
            onDismissRequest = { popupAdVisible = false },
            properties = androidx.compose.ui.window.DialogProperties(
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
                        model = posterUrl(cfg.popupAdImage),
                        contentDescription = "广告",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                            .clickable(enabled = cfg.popupAdClickUrl.isNotBlank()) {
                                popupAdVisible = false
                                permissionScope.launch { runCatching { CmsClient.api.trackEvent("ad_click", slot = "popup") } }
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cfg.popupAdClickUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            },
                        contentScale = ContentScale.Fit
                    )
                    Text("广告", color = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                            .clip(RoundedCornerShape(7.dp)).background(Color(0xAA111820))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    IconButton(
                        onClick = { popupAdVisible = false },
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .size(36.dp).clip(RoundedCornerShape(50)).background(Color(0xCC111820))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "关闭广告", tint = Color.White)
                    }
                }
            }
        }
    }
    if (splashVisible) {
        Box(Modifier.fillMaxSize().background(Color(0xFFF6F7F9))) {
            val splash = posterUrl(state.splashImageUrl)
            val splashConfig = state.adConfig
            val splashClickUrl = splashConfig?.splashClickUrl.orEmpty()
            val splashAdVisible = splashConfig != null && splashConfig.splashAdEnabled == 1 && (splashConfig.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < splashConfig.splashAdExpiresAt) &&
                !(splashConfig.splashVipFree == 1 && (!splashVipChecked || splashMemberIsVip))
            LaunchedEffect(splashAdVisible, splashConfig?.splashMediaType) {
                if (splashAdVisible && splashConfig?.splashMediaType != "video" &&
                    context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                        .getString("username", "").orEmpty().isNotBlank()) {
                    runCatching { CmsClient.api.trackEvent("ad_impression", slot = "splash") }
                }
            }
            if (splashAdVisible && splashConfig != null && splashConfig.splashMediaType == "video" && splashConfig.splashVideo.isNotBlank()) {
                ModernAdPlayback(
                    mediaType = "video",
                    mediaUrl = splashConfig.splashVideo,
                    durationSeconds = maxOf(
                        ((state.splashDuration + 999) / 1000).coerceIn(1, 30),
                        if (splashConfig.splashSkipEnabled == 1) splashConfig.splashSkipAfter.coerceIn(0, 30) + 2 else 1
                    ).coerceIn(1, 32),
                    skipEnabled = splashConfig.splashSkipEnabled == 1,
                    skipAfterSeconds = splashConfig.splashSkipAfter,
                    clickUrl = splashClickUrl,
                    statSlot = "splash",
                    onFinished = { splashVideoFinished = true }
                )
            } else if (!splash.isNullOrBlank() && !(splashConfig != null && splashConfig.splashAdEnabled == 1 && (splashConfig.splashAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < splashConfig.splashAdExpiresAt) &&
                splashConfig.splashVipFree == 1 && (!splashVipChecked || splashMemberIsVip))) {
                AsyncImage(splash, "影视猫开屏图片",
                    Modifier.fillMaxSize().clickable(enabled = splashAdVisible && splashClickUrl.isNotBlank()) {
                        permissionScope.launch { runCatching { CmsClient.api.trackEvent("ad_click", slot = "splash") } }
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(splashClickUrl))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }, contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xAA17202B)))))
            } else {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFEAF3FF), Color.White, Color(0xFFEAFBFC)))))
            }
            if (splashAdVisible && splashConfig != null && splashConfig.splashMediaType != "video" && splashConfig.splashSkipEnabled == 1) {
                TextButton(
                    onClick = { splashVisible = false },
                    enabled = splashSkipCountdown <= 0,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 18.dp)
                        .clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))
                ) {
                    Text(if (splashSkipCountdown > 0) "跳过 ${splashSkipCountdown}s" else "跳过",
                        color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(model = R.drawable.ic_launcher_foreground, contentDescription = "影视猫图标",
                    modifier = Modifier.size(88.dp))
                Text("影视猫", color = if (splash.isNullOrBlank()) Color(0xFF20242B) else Color.White,
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                Text("好内容，随时看", color = if (splash.isNullOrBlank()) ModernMuted else Color.White)
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp,
                    color = if (splash.isNullOrBlank()) ModernAccent else Color.White)
            }
        }
    }
    }
}

@Composable
private fun ModernPoster(movie: Movie, width: Int = 116, onClick: () -> Unit) {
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
private fun ModernAnnouncementDialog(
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

@Composable
private fun ModernSection(title: String, subtitle: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        if (action != null) TextButton(onClick = action) { Text("全部", color = ModernAccent) }
    }
}

@Composable
private fun ModernImageAd(imageUrl: String, clickUrl: String, label: String, modifier: Modifier = Modifier, aspectRatio: Float = 3.25f, heightDp: Float? = null) {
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
private fun ModernHome(vm: MovieViewModel, listState: androidx.compose.foundation.lazy.LazyListState, onMovie: (Movie) -> Unit, onCategory: (MovieCategory) -> Unit, onSearch: () -> Unit, allowAnnouncementPopup: Boolean) {
    val state by vm.state.collectAsState()
    val homeContext = LocalContext.current
    val homeSessionPrefs = remember(homeContext) { homeContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val homeUsername = homeSessionPrefs.getString("username", "").orEmpty()
    var homeIsVip by remember(homeUsername) { mutableStateOf(false) }
    LaunchedEffect(homeUsername) {
        homeIsVip = if (homeUsername.isBlank()) false
            else StartupDataCache.loadMemberInfo(homeContext, homeUsername)?.isVip == true
    }
    var notices by remember { mutableStateOf(StartupDataCache.cachedAnnouncements(homeContext)) }
    val homeNotices = remember(notices) { notices.filter { it.homeDisplay == 1 } }
    var selectedNotice by remember { mutableStateOf<CmsAnnouncement?>(null) }
    var forceNotice by remember { mutableStateOf<CmsAnnouncement?>(null) }
    var noticeIndex by remember { mutableIntStateOf(0) }
    val homeScope = rememberCoroutineScope()
    fun applyHomeNotices(data: List<CmsAnnouncement>) {
        notices = data
        val visibleCount = data.count { it.homeDisplay == 1 }
        if (noticeIndex >= visibleCount) noticeIndex = 0
        val sessionPrefs = homeContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
        val loggedIn = !sessionPrefs.getString("username", "").isNullOrBlank()
        val current = forceNotice
        val currentStillNeedsAck = current != null && data.any {
            it.id == current.id && it.noticeVersion == current.noticeVersion && it.shouldPopup == 1
        }
        if (!currentStillNeedsAck) {
            forceNotice = data.firstOrNull { notice ->
                notice.forcePopup == 1 && notice.shouldPopup == 1 &&
                    (loggedIn || sessionPrefs.getInt("guest_notice_ack_${notice.id}_${notice.noticeVersion}", 0) == 0)
            }
        }
    }
    fun refreshHomeNotices(force: Boolean = false) {
        homeScope.launch { applyHomeNotices(StartupDataCache.loadAnnouncements(homeContext, force)) }
    }
    LaunchedEffect(state.categories) {
        if (state.categories.isNotEmpty()) vm.scheduleHomeCategoryRefresh()
    }
    LaunchedEffect(Unit) {
        applyHomeNotices(StartupDataCache.cachedAnnouncements(homeContext))
        if (!StartupDataCache.isAnnouncementsFresh(homeContext)) refreshHomeNotices()
    }
    LaunchedEffect(homeNotices.size, noticeIndex) {
        if (homeNotices.size <= 1) {
            noticeIndex = 0
        } else {
            delay(5000)
            noticeIndex = (noticeIndex + 1) % homeNotices.size
        }
    }
    val categories = if (state.categories.isNotEmpty()) state.categories.distinctBy { it.typeId }
        .sortedWith(compareBy<MovieCategory> { it.typePid }.thenBy { it.typeId })
        else state.movies.distinctBy { it.typeId }.map { MovieCategory(it.typeId, 0, it.typeName.orEmpty()) }
    val topCategories = categories.filter { it.typePid == 0 }.ifEmpty { categories }
    PullToRefreshBox(
        isRefreshing = state.loading,
        onRefresh = { refreshHomeNotices(force = true); vm.loadHome(forceRefresh = true) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = R.drawable.ic_launcher_foreground, contentDescription = "影视猫图标",
                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)))
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("影视猫", color = Color(0xFF17202D), fontWeight = FontWeight.Black,
                            style = MaterialTheme.typography.headlineSmall)
                        Text("发现好片 · 享受每一刻", color = Color(0xFF8993A2),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Default.Search, contentDescription = "搜索", tint = ModernAccent,
                            modifier = Modifier.size(27.dp))
                    }
                }
            }
        }
        if (homeNotices.isNotEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(46.dp),
                contentAlignment = Alignment.Center) {
                AnimatedContent(
                targetState = noticeIndex,
                transitionSpec = {
                    (slideInHorizontally { it / 4 } + fadeIn(animationSpec = tween(220)))
                        .togetherWith(slideOutHorizontally { -it / 4 } + fadeOut(animationSpec = tween(160)))
                },
                label = "announcement-swipe-transition",
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                    .pointerInput(homeNotices.size, noticeIndex) {
                        var dragDistance = 0f
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount -> dragDistance += dragAmount },
                            onDragEnd = {
                                if (homeNotices.size > 1 && abs(dragDistance) > 36f) {
                                    val step = if (dragDistance < 0f) 1 else -1
                                    noticeIndex = (noticeIndex + step + homeNotices.size) % homeNotices.size
                                }
                                dragDistance = 0f
                            },
                            onDragCancel = { dragDistance = 0f }
                        )
                    }
            ) { animatedIndex ->
                val notice = homeNotices.getOrNull(animatedIndex) ?: homeNotices.first()
                Row(Modifier.fillMaxWidth().background(ModernCard)
                    .clickable { selectedNotice = notice }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Campaign, null, tint = ModernAccent)
                    Spacer(Modifier.width(9.dp))
                    Text(when (notice.type) { "card" -> "卡密福利"; "maintenance" -> "维护通知"; "important" -> "重要公告"; "activity" -> "活动公告"; else -> "公告" },
                        color = ModernAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(9.dp))
                    Text(notice.title, modifier = Modifier.weight(1f), color = Color(0xFF20242B),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (homeNotices.size > 1) {
                        Text("${animatedIndex + 1}/${homeNotices.size}", color = ModernMuted,
                            style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.width(4.dp))
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = ModernMuted)
                }
            }
            }
        }
        if (state.featuredMovies.isNotEmpty()) item {
            val featured = state.featuredMovies
            val pager = rememberPagerState(pageCount = { featured.size })
            LaunchedEffect(featured.size) {
                while (featured.size > 1) {
                    delay(4500)
                    pager.animateScrollToPage((pager.currentPage + 1) % featured.size)
                }
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(210.dp)) { page ->
                val hero = featured[page]
                Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(26.dp)).background(ModernRaised).clickable { onMovie(hero) }) {
                    AsyncImage(posterUrl(hero.vodPicSlide), hero.vodName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    // Cinematic lower gradient and white title copy, matching the approved reference.
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xCC101923)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("影视猫 · 今日精选", color = Color(0xFFBBD8FF), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(hero.vodName, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                        Text("立即观看  →", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        val adConfig = state.adConfig
        if (adConfig != null && adConfig.homeBannerEnabled == 1 &&
            (adConfig.homeBannerExpiresAt <= 0L || System.currentTimeMillis() / 1000L < adConfig.homeBannerExpiresAt) &&
            adConfig.homeBannerImage.isNotBlank() && !(adConfig.homeBannerVipFree == 1 && homeIsVip)) {
            item { ModernImageAd(adConfig.homeBannerImage, adConfig.homeBannerLink, "首页横幅广告", Modifier.padding(horizontal = 16.dp), heightDp = 96f) }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(topCategories.take(8)) { item ->
                    val categoryIcon = when {
                        item.typeName.contains("电影") -> Icons.Default.Movie
                        item.typeName.contains("电视") || item.typeName.contains("剧") -> Icons.Default.LiveTv
                        item.typeName.contains("综艺") -> Icons.Default.EmojiEvents
                        item.typeName.contains("动漫") -> Icons.Default.ChildCare
                        item.typeName.contains("纪录") -> Icons.Default.VideoLibrary
                        else -> Icons.Default.PlayCircle
                    }
                    Column(Modifier.width(70.dp).clip(RoundedCornerShape(14.dp))
                        .clickable { onCategory(item) }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFEAF2FF)), contentAlignment = Alignment.Center) {
                            Icon(categoryIcon, contentDescription = null, tint = ModernAccent, modifier = Modifier.size(25.dp))
                        }
                        Text(item.typeName, color = Color(0xFF303846), fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (state.loading && state.movies.isEmpty()) item {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ModernAccent) }
        }
        if (!state.loading && state.movies.isEmpty() && state.error != null) item {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("内容加载失败", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                Text(state.error.orEmpty(), color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.loadHome() }) { Text("点击重试", color = ModernAccent) }
            }
        }
        item {
            ModernSection("正在热播", "热门影视")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(newestOnly(state.movies).take(24), key = { it.vodId }) { ModernPoster(it) { onMovie(it) } }
            }
        }
        if (adConfig != null && adConfig.homeFeedEnabled == 1 &&
            (adConfig.homeFeedExpiresAt <= 0L || System.currentTimeMillis() / 1000L < adConfig.homeFeedExpiresAt) &&
            adConfig.homeFeedImage.isNotBlank() && !(adConfig.homeFeedVipFree == 1 && homeIsVip)) {
            item { ModernImageAd(adConfig.homeFeedImage, adConfig.homeFeedLink, "首页信息流广告", Modifier.padding(horizontal = 16.dp)) }
        }
        topCategories.take(8).forEach { cat ->
            val childIds = categories.filter { it.typePid == cat.typeId }.map { it.typeId }.toSet() + cat.typeId
            val cachedGroup = state.categoryMovies[cat.typeId].orEmpty()
            val group = newestOnly(cachedGroup.ifEmpty { state.movies.filter { it.typeId in childIds } })
            if (group.isNotEmpty()) item {
                ModernSection(cat.typeName, "为你挑选", { onCategory(cat) })
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(group.take(state.categoryLimit), key = { it.vodId }) { ModernPoster(it) { onMovie(it) } }
                }
            }
        }
        }
    }
    if (selectedNotice != null) {
        ModernAnnouncementDialog(
            notice = selectedNotice!!,
            forced = false,
            onDismiss = { selectedNotice = null },
            onConfirm = { selectedNotice = null }
        )
    }
    if (allowAnnouncementPopup && forceNotice != null) {
        ModernAnnouncementDialog(
            notice = forceNotice!!,
            forced = true,
            onDismiss = {},
            onConfirm = {
                val notice = forceNotice
                if (notice != null) {
                    val sessionPrefs = homeContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                    val loggedIn = !sessionPrefs.getString("username", "").isNullOrBlank()
                    if (!loggedIn) {
                        sessionPrefs.edit().putInt("guest_notice_ack_${notice.id}_${notice.noticeVersion}", 1).apply()
                        forceNotice = null
                        refreshHomeNotices(force = true)
                    } else homeScope.launch {
                        val result = runCatching { CmsClient.api.acknowledgeAnnouncement(notice.id, notice.noticeVersion) }
                        if (result.isSuccess && result.getOrNull()?.isSuccessful == true &&
                            result.getOrNull()?.body()?.code == 1) {
                            forceNotice = null
                            refreshHomeNotices(force = true)
                        } else {
                            Toast.makeText(homeContext, "确认失败，请检查网络后重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernCategories(
    state: HomeState, selected: MovieCategory?,
    rootListState: androidx.compose.foundation.lazy.LazyListState,
    categoryGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onSelect: (MovieCategory) -> Unit,
    onLoadCategory: (Int) -> Unit,
    onRefreshCategory: (Int) -> Unit,
    onLoadPage: (Int, Int) -> Unit,
    onBack: () -> Unit, onMovie: (Movie) -> Unit
) {
    val categories = if (state.categories.isNotEmpty()) state.categories.filter { it.typePid == 0 }
        else state.movies.distinctBy { it.typeId }.map { MovieCategory(it.typeId, 0, it.typeName.orEmpty()) }
    if (selected == null) {
        LazyColumn(state = rootListState, modifier = Modifier.fillMaxSize().background(ModernBg),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            item {
                Text("探索分类", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black)
                Spacer(Modifier.height(5.dp))
                Text("按喜好挑选内容，发现下一部精彩作品", color = ModernMuted,
                    style = MaterialTheme.typography.bodyMedium)
            }
            items(categories.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEachIndexed { index, cat ->
                        val icon = when {
                            cat.typeName.contains("电影") -> Icons.Default.Movie
                            cat.typeName.contains("电视剧") || cat.typeName.contains("剧") -> Icons.Default.LiveTv
                            cat.typeName.contains("综艺") -> Icons.Default.EmojiEvents
                            cat.typeName.contains("动漫") -> Icons.Default.ChildCare
                            cat.typeName.contains("短剧") -> Icons.Default.VideoLibrary
                            else -> Icons.Default.Theaters
                        }
                        val tint = listOf(Color(0xFF3979D6), Color(0xFF8A65C7), Color(0xFFDB8A42), Color(0xFF319B88))[index % 4]
                        Column(Modifier.weight(1f).height(132.dp).clip(RoundedCornerShape(20.dp))
                            .background(Color.White).clickable { onSelect(cat) }.padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween) {
                            Box(Modifier.size(43.dp).clip(RoundedCornerShape(14.dp))
                                .background(tint.copy(alpha = 0.11f)), contentAlignment = Alignment.Center) {
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(cat.typeName, color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowForward, null, tint = Color(0xFF9AA3AF),
                                    modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    } else {
        var activeTypeId by rememberSaveable(selected.typeId) { mutableIntStateOf(selected.typeId) }
        val categoryScope = rememberCoroutineScope()
        val childCategories = state.categories.filter { it.typePid == selected.typeId }
        val activeCategory = childCategories.firstOrNull { it.typeId == activeTypeId }
        val activeName = activeCategory?.typeName ?: "全部"
        val categoryItems = state.categoryMovies[activeTypeId].orEmpty()
        val isLoading = activeTypeId in state.loadingCategoryIds
        val categoryError = state.categoryErrors[activeTypeId]
        val hasMore = state.categoryHasMore[activeTypeId] == true
        val currentPage = state.categoryPages[activeTypeId] ?: 1
        var retryPage by rememberSaveable(activeTypeId) { mutableIntStateOf(currentPage) }
        Column(Modifier.fillMaxSize().background(ModernBg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "返回") }
                Column(Modifier.weight(1f)) {
                    Text(selected.typeName, color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                    Text(if (activeTypeId == selected.typeId) "全部内容" else activeName,
                        color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (childCategories.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    item {
                        val selectedChip = activeTypeId == selected.typeId
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(if (selectedChip) Color(0xFFE5F1FF) else Color.White)
                                .clickable {
                                    activeTypeId = selected.typeId
                                    categoryScope.launch { categoryGridState.scrollToItem(0) }
                                    onLoadCategory(selected.typeId)
                                }
                                .padding(horizontal = 17.dp, vertical = 9.dp)
                        ) {
                            Text("全部", color = if (selectedChip) ModernAccent else Color(0xFF586474),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selectedChip) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                    items(childCategories, key = { it.typeId }) { child ->
                        val selectedChip = activeTypeId == child.typeId
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(if (selectedChip) Color(0xFFE5F1FF) else Color.White)
                                .clickable {
                                    activeTypeId = child.typeId
                                    categoryScope.launch { categoryGridState.scrollToItem(0) }
                                    onLoadCategory(child.typeId)
                                }
                                .padding(horizontal = 17.dp, vertical = 9.dp)
                        ) {
                            Text(child.typeName, color = if (selectedChip) ModernAccent else Color(0xFF586474),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selectedChip) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                }
            }
            if (categoryItems.isEmpty() && isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ModernAccent)
                        Spacer(Modifier.height(12.dp))
                        Text("正在加载分类内容…", color = ModernMuted)
                    }
                }
            } else if (categoryItems.isEmpty() && categoryError != null) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("分类内容加载失败", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                    Text(categoryError, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onLoadCategory(activeTypeId) }) { Text("重新加载", color = ModernAccent) }
                }
            } else if (categoryItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("暂无影片数据", color = ModernMuted) }
            } else {
                if (isLoading) {
                    val loadingTransition = rememberInfiniteTransition(label = "categoryLoading")
                    val loadingOffset by loadingTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 950, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "categoryLoadingOffset"
                    )
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(3.dp)
                            .background(Color(0xFFE8EDF3))
                    ) {
                        val segmentWidth = maxWidth * 0.28f
                        Box(
                            Modifier.width(segmentWidth).fillMaxHeight()
                                .offset(x = (maxWidth - segmentWidth) * loadingOffset)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(Color(0xFF9CCBFA), ModernAccent)))
                        )
                    }
                }
                PullToRefreshBox(
                    isRefreshing = isLoading,
                    onRefresh = { onRefreshCategory(activeTypeId) },
                    modifier = Modifier.weight(1f)
                ) {
                    LazyVerticalGrid(state = categoryGridState, columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        gridItems(categoryItems, key = { it.vodId }) { ModernPoster(it, 104) { onMovie(it) } }
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (categoryError != null) Text(categoryError, color = Color(0xFFD06A6A),
                                    style = MaterialTheme.typography.bodySmall)
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        retryPage = 1
                                        categoryScope.launch { categoryGridState.scrollToItem(0) }
                                        onLoadPage(activeTypeId, 1)
                                    }, enabled = !isLoading && currentPage > 1) {
                                        Text("首页", color = if (currentPage > 1) ModernAccent else ModernMuted)
                                    }
                                    TextButton(onClick = {
                                        retryPage = currentPage - 1
                                        categoryScope.launch { categoryGridState.scrollToItem(0) }
                                        onLoadPage(activeTypeId, retryPage)
                                    }, enabled = !isLoading && currentPage > 1) {
                                        Text("上一页", color = if (currentPage > 1) ModernAccent else ModernMuted)
                                    }
                                    Text(if (isLoading) "正在加载…" else "第 $currentPage 页",
                                        color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                                    TextButton(onClick = {
                                        if (categoryError == null) retryPage = currentPage + 1
                                        categoryScope.launch { categoryGridState.scrollToItem(0) }
                                        onLoadPage(activeTypeId, retryPage)
                                    }, enabled = !isLoading && (hasMore || categoryError != null)) {
                                        Text(if (categoryError != null) "重试" else "下一页",
                                            color = if (hasMore || categoryError != null) ModernAccent else ModernMuted)
                                    }
                                }
                                if (!hasMore && categoryError == null && !isLoading) {
                                    Text("已经是最后一页", color = ModernMuted,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernSearch(
    vm: MovieViewModel, movies: List<Movie>,
    resultsGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    discoverGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onMovie: (Movie) -> Unit
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.loadRandomDiscover() }
    val context = LocalContext.current
    val historyPrefs = remember(context) { context.getSharedPreferences("search_history", Context.MODE_PRIVATE) }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var submittedKeyword by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var history by remember {
        mutableStateOf(historyPrefs.getString("items", "").orEmpty().split("\n").filter { it.isNotBlank() }.take(10))
    }
    var clockNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.searchCooldownUntilMs) {
        while (state.searchCooldownUntilMs > System.currentTimeMillis()) {
            clockNow = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
        clockNow = System.currentTimeMillis()
    }
    val remainingSeconds = ((state.searchCooldownUntilMs - clockNow).coerceAtLeast(0L) / 1000L).toInt()
    val isRateLimited = state.searchCooldownUntilMs > 0L ||
        state.searchError?.let { Regex("频繁|过快|搜索间隔|稍后再试|限制").containsMatchIn(it) } == true
    val searchBlocked = state.searchLoading || remainingSeconds > 0
    fun submitSearch(value: String) {
        val keyword = value.trim()
        if (keyword.isBlank() || searchBlocked) return
        query = keyword
        submittedKeyword = keyword
        history = (listOf(keyword) + history.filterNot { it.equals(keyword, true) }).take(10)
        historyPrefs.edit().putString("items", history.joinToString("\n")).apply()
        vm.search(keyword)
        keyboardController?.hide()
    }
    Column(Modifier.fillMaxSize().background(ModernBg)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("搜索", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, contentDescription = null, tint = ModernMuted)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索电影、电视剧或关键词", color = Color(0xFF8993A2)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { submitSearch(query) }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFF20242B), unfocusedTextColor = Color(0xFF20242B),
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        cursorColor = ModernAccent, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
                    )
                )
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = ""; submittedKeyword = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "清空", tint = ModernMuted)
                    }
                }
                IconButton(onClick = { submitSearch(query) }, enabled = !searchBlocked) {
                    if (remainingSeconds > 0) {
                        Text(remainingSeconds.toString(), color = ModernAccent, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Search, contentDescription = "搜索", tint = ModernAccent,
                            modifier = Modifier.size(26.dp))
                    }
                }
            }
            if (remainingSeconds > 0) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFEFF4FB)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = Color(0xFF3979D6))
                    Spacer(Modifier.width(8.dp))
                    Text("搜索冷却中，还需等待 $remainingSeconds 秒", color = Color(0xFF315D91),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
            if (submittedKeyword.isBlank() && query.isBlank() && history.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("最近搜索", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        history = emptyList()
                        historyPrefs.edit().remove("items").apply()
                    }) { Text("清空", color = ModernMuted) }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(history) { item ->
                        SuggestionChip(onClick = { submitSearch(item) },
                            label = { Text(item, color = Color(0xFF303844)) })
                    }
                }
            }
        }
        if (submittedKeyword.isNotBlank()) {
            when {
                state.searchLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ModernAccent)
                }
                state.searchError != null -> Column(Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFEFF4FB)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Schedule, contentDescription = null, tint = Color(0xFF3979D6),
                            modifier = Modifier.size(27.dp))
                    }
                    Text(if (isRateLimited) "搜索频率限制" else "搜索暂时失败",
                        color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                    Text(state.searchError.orEmpty(), color = ModernMuted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (remainingSeconds > 0) {
                        Text("请等待 $remainingSeconds 秒后再试", color = Color(0xFF3979D6),
                            fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(Modifier.fillMaxWidth(0.72f))
                    } else if (isRateLimited) {
                        Text("后台未返回具体等待时长，请稍后再试。", color = ModernMuted,
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { submitSearch(submittedKeyword) }) {
                            Text("稍后重试", color = ModernAccent)
                        }
                    } else {
                        TextButton(onClick = { submitSearch(submittedKeyword) }) {
                            Text("重新搜索", color = ModernAccent)
                        }
                    }
                }
                movies.isNotEmpty() -> {
                    Text("“$submittedKeyword” · 找到 ${movies.size} 部影片", color = Color(0xFF303844),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
                    LazyVerticalGrid(state = resultsGridState, columns = GridCells.Fixed(2), contentPadding = PaddingValues(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        gridItems(movies, key = { it.vodId }) { ModernPoster(it, 150) { onMovie(it) } }
                    }
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没有找到相关影片，试试其他关键词", color = Color(0xFF687383))
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, bottom = 8.dp)) {
                    Text("随便看看", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge)
                    Text("从片库随机挑选", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
                if (state.randomLoading && state.randomMovies.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = ModernAccent)
                            Spacer(Modifier.height(10.dp))
                            Text("正在随机挑选影片…", color = ModernMuted)
                        }
                    }
                } else if (state.randomMovies.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(state.randomError ?: "暂时没有推荐内容", color = ModernMuted)
                            TextButton(onClick = { vm.loadRandomDiscover() }) {
                                Text("重新加载", color = ModernAccent)
                            }
                        }
                    }
                } else {
                    if (state.randomLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    LazyVerticalGrid(state = discoverGridState, columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        gridItems(state.randomMovies, key = { it.vodId }) { ModernPoster(it, 150) { onMovie(it) } }
                    }
                }
            }
        }
    }
}


private fun formatPlaybackTime(value: Long): String {
    val total = (value / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(total / 60L, total % 60L)
}


@Composable
private fun ModernAdPlayback(
    modifier: Modifier = Modifier.fillMaxSize(),
    mediaType: String,
    mediaUrl: String,
    durationSeconds: Int,
    skipEnabled: Boolean,
    skipAfterSeconds: Int,
    clickUrl: String = "",
    muted: Boolean = false,
    statSlot: String = "preroll",
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val statScope = rememberCoroutineScope()
    LaunchedEffect(mediaUrl, statSlot) {
        if (context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                .getString("username", "").orEmpty().isNotBlank()) {
            runCatching { CmsClient.api.trackEvent("ad_impression", slot = statSlot) }
        }
    }
    fun openAdLink() {
        if (clickUrl.isNotBlank()) {
            statScope.launch {
                runCatching { CmsClient.api.trackEvent("ad_click", slot = statSlot) }
            }
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clickUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    val adPlayer = remember(mediaType, mediaUrl) {
        if (mediaType == "video" && mediaUrl.isNotBlank()) {
            ExoPlayer.Builder(context.applicationContext).build()
        } else null
    }
    var remaining by remember(mediaUrl) { mutableIntStateOf(skipAfterSeconds.coerceIn(0, 120)) }
    var completed by remember(mediaUrl) { mutableStateOf(false) }
    val latestFinished by rememberUpdatedState(onFinished)
    fun finishAd() {
        if (!completed) {
            completed = true
            latestFinished()
        }
    }
    DisposableEffect(adPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finishAd()
            }
            override fun onPlayerError(error: PlaybackException) {
                // Fail open: a broken ad must never block the actual video.
                finishAd()
            }
        }
        adPlayer?.addListener(listener)
        onDispose {
            adPlayer?.removeListener(listener)
            adPlayer?.release()
        }
    }
    LaunchedEffect(adPlayer, mediaUrl) {
        if (mediaUrl.isBlank()) {
            finishAd()
        } else if (adPlayer != null) {
            runCatching {
                adPlayer.setMediaItem(MediaItem.fromUri(mediaUrl))
                adPlayer.volume = if (muted) 0f else 1f
                adPlayer.prepare()
                adPlayer.playWhenReady = true
            }.onFailure { finishAd() }
            delay(durationSeconds.coerceIn(1, 300) * 1000L)
            finishAd()
        } else {
            delay(durationSeconds.coerceIn(1, 300) * 1000L)
            finishAd()
        }
    }
    LaunchedEffect(mediaUrl, skipAfterSeconds) {
        while (remaining > 0 && !completed) {
            delay(1000L)
            remaining -= 1
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (adPlayer != null) {
            AndroidView(
                factory = { ctx -> TextureView(ctx).also { adPlayer.setVideoTextureView(it) } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { view -> adPlayer.clearVideoTextureView(view) }
            )
        } else if (mediaUrl.isNotBlank()) {
            AsyncImage(model = mediaUrl, contentDescription = "广告",
                modifier = Modifier.fillMaxSize().clickable(enabled = clickUrl.isNotBlank()) { openAdLink() },
                contentScale = ContentScale.Fit,
                onError = { finishAd() })
        } else {
            Text("广告暂不可用", color = Color.White)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("广告", color = Color.White, modifier = Modifier
                .clip(RoundedCornerShape(20.dp)).background(Color(0x88000000)).padding(horizontal = 10.dp, vertical = 6.dp))
            if (clickUrl.isNotBlank() && adPlayer != null) {
                TextButton(onClick = { openAdLink() },
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))) {
                    Text("查看", color = Color.White)
                }
            }
            if (skipEnabled) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { finishAd() },
                    enabled = remaining <= 0,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x88000000))
                ) {
                    Text(if (remaining > 0) "跳过 $remaining 秒" else "跳过", color = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernPlayer(
    modifier: Modifier = Modifier,
    episodes: List<PlayEpisode>,
    vodId: Int = 0,
    initialIndex: Int,
    player: ExoPlayer,
    onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit,
    offlineOnly: Boolean = false,
    permissionGranted: Boolean? = null,
    selectedIndex: Int = initialIndex,
    onEpisodeSelected: (Int) -> Unit = {},
    manualSelectionRequired: Boolean = false,
    embedded: Boolean = false,
    onToggleFullscreen: (Boolean) -> Unit = {},
    onToggleOrientation: () -> Unit = {},
    sourceOptions: List<PlaySource> = emptyList(),
    selectedSourceIndex: Int = 0,
    onSourceSelected: (Int) -> Unit = {},
    permissionCheckFailed: Boolean = false,
    onRetryPermission: () -> Unit = {},
    adConfig: HomePluginConfig? = null,
    isVip: Boolean = false
) {
    if (episodes.isEmpty()) return
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val originalScreenBrightness = remember(activity) { activity?.window?.attributes?.screenBrightness ?: -1f }
    val scope = rememberCoroutineScope()
    var index by remember(episodes, selectedIndex) { mutableIntStateOf(selectedIndex.coerceIn(0, episodes.lastIndex)) }
    var skipInitialEpisodeCallback by remember(episodes, selectedIndex) { mutableStateOf(true) }
    var playerPanel by remember { mutableStateOf("") }
    var sourceDialog by remember { mutableStateOf(false) }
    var episodeDescending by remember { mutableStateOf(false) }
    val episodeRows = remember(episodes, episodeDescending) {
        (if (episodeDescending) episodes.asReversed() else episodes).chunked(4)
    }
    val episodeListState = rememberLazyListState()
    val episodeCenterOffsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { 130.dp.roundToPx() }
    val episodeListHeight = (episodeRows.size * 46 + 4).coerceAtMost(280).dp
    LaunchedEffect(embedded) {
        if (embedded) {
            playerPanel = ""
            sourceDialog = false
        }
    }
    LaunchedEffect(playerPanel, index, episodeDescending, episodes, embedded) {
        if (playerPanel == "episodes" && !embedded && episodeRows.isNotEmpty()) {
            val orderedIndex = if (episodeDescending) episodes.lastIndex - index else index
            val targetRow = orderedIndex.coerceIn(0, episodes.lastIndex) / 4
            // Keep the selected row around the upper-middle of the visible list without spacer items.
            episodeListState.animateScrollToItem(targetRow, scrollOffset = -episodeCenterOffsetPx)
        }
    }
    var downloadDialog by remember { mutableStateOf(false) }
    var selectedDownloadUrls by remember(episodes) { mutableStateOf(setOf(episodes.getOrNull(initialIndex.coerceIn(0, episodes.lastIndex))?.url.orEmpty())) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var playbackError by remember { mutableStateOf("") }
    var lastMediaDataAtMs by remember(episodes, index) { mutableLongStateOf(0L) }
    var downloadRateBps by remember(episodes, index) { mutableLongStateOf(0L) }
    var mediaLoadInProgress by remember(episodes, index) { mutableStateOf(false) }
    var mediaLoadCompleted by remember(episodes, index) { mutableStateOf(false) }
    var mediaLoadCompletedAtMs by remember(episodes, index) { mutableLongStateOf(0L) }
    var mediaLoadGeneration by remember(episodes, index) { mutableIntStateOf(0) }
    val mediaLoadGenerations = remember(episodes, index) { mutableMapOf<String, Int>() }
    var hasStartedPlayback by remember(episodes, index) { mutableStateOf(false) }
    var playerScreenResumed by remember { mutableStateOf(true) }
    var userPauseRequested by remember { mutableStateOf(false) }
    // Preserve playback intent across lifecycle pauses; a lifecycle pause is not a user pause.
    var resumeAfterLifecycle by remember { mutableStateOf(false) }
    var pauseAdVisible by remember { mutableStateOf(false) }
    var pauseAdDismissed by remember { mutableStateOf(false) }
    var pauseAdShownCount by remember { mutableIntStateOf(0) }
    var dlnaDialog by remember { mutableStateOf(false) }
    var dlnaSearching by remember { mutableStateOf(false) }
    var dlnaDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var dlnaMessage by remember { mutableStateOf("") }
    var activeDlnaDevice by remember { mutableStateOf<DlnaDevice?>(null) }
    val playerPrefs = remember(context) { context.getSharedPreferences("player_settings", Context.MODE_PRIVATE) }
    var showNetworkMonitor by remember(playerPrefs) {
        mutableStateOf(playerPrefs.getBoolean("show_network_monitor", true))
    }
    var speed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("speed", 1f))
    }
    var boostSpeed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("boost_speed", 3f))
    }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    var bufferedPosition by remember { mutableLongStateOf(0L) }
    var seekBarDragging by remember { mutableStateOf(false) }
    var seekTargetPosition by remember { mutableLongStateOf(0L) }
    var bufferingSinceMs by remember { mutableLongStateOf(0L) }
    var bufferingSeconds by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var playEventSent by remember(episodes, index) { mutableStateOf(false) }
    LaunchedEffect(isPlaying, index, offlineOnly, playEventSent) {
        if (isPlaying && !offlineOnly && !playEventSent && vodId > 0) {
            playEventSent = true
            val sourceName = sourceOptions.getOrNull(selectedSourceIndex)?.name.orEmpty()
            scope.launch {
                runCatching { CmsClient.api.trackEvent("active") }
                runCatching { CmsClient.api.trackEvent("play_start", vodId, sourceName) }
            }
        }
    }
    var gestureSeeking by remember { mutableStateOf(false) }
    var seekFeedbackVisible by remember { mutableStateOf(false) }
    var gestureOffsetMs by remember { mutableLongStateOf(0L) }
    var temporaryBoost by remember { mutableStateOf(false) }
    var controlsLocked by remember { mutableStateOf(false) }
    var gestureHint by remember { mutableStateOf("") }
    var autoNextEnabled by remember(context) { mutableStateOf(playerPrefs.getBoolean("auto_next", true)) }
    var castAutoNextEnabled by remember(context) { mutableStateOf(playerPrefs.getBoolean("cast_auto_next", false)) }
    var autoNextCountdown by remember { mutableIntStateOf(0) }
    var autoNextCancelled by remember { mutableStateOf(false) }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var isMuted by remember(audioManager) { mutableStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) }
    var lastAudibleVolume by remember(audioManager) {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }
    // During a cross-source mismatch the parent intentionally sets index = -1
    // until the user chooses an episode. Never index the new source with that sentinel.
    val current = episodes.getOrNull(index) ?: episodes.firstOrNull() ?: return
    // A silent secondary ExoPlayer can fill the shared streaming cache ahead of the
    // main player during sustained stalls. It is deliberately bounded and never
    // runs for offline playback, paused playback, or DLNA casting.
    val hlsPreloader: ExoPlayer? = remember(player, current.url, offlineOnly) {
        if (offlineOnly) null else {
            val preloadLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(8_000, 30_000, 1_500, 3_000)
                .build()
            ExoPlayer.Builder(context.applicationContext)
                .setLoadControl(preloadLoadControl)
                .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, false))
                .build()
                .apply { volume = 0f }
        }
    }
    DisposableEffect(hlsPreloader) {
        onDispose { hlsPreloader?.release() }
    }
    LaunchedEffect(hlsPreloader, player, current.url, offlineOnly, activeDlnaDevice,
        permissionGranted, hasStartedPlayback) {
        val preloader = hlsPreloader ?: return@LaunchedEffect
        if (offlineOnly || activeDlnaDevice != null || permissionGranted != true ||
            !hasStartedPlayback) return@LaunchedEffect

        var prepared = false
        var lastSeekAtMs = 0L
        var lastBufferingAtMs = 0L
        while (true) {
            val now = System.currentTimeMillis()
            val mainPosition = player.currentPosition.coerceAtLeast(0L)
            val mainDuration = player.duration
            val mainBufferAhead = (player.bufferedPosition - mainPosition).coerceAtLeast(0L)
            val activelyTryingToPlay = player.playWhenReady
            val buffering = player.playbackState == Player.STATE_BUFFERING

            if (!activelyTryingToPlay) {
                preloader.pause()
                lastBufferingAtMs = 0L
            } else if (buffering) {
                if (lastBufferingAtMs == 0L) lastBufferingAtMs = now
            } else {
                lastBufferingAtMs = 0L
            }

            val sustainedStall = buffering && lastBufferingAtMs > 0L &&
                now - lastBufferingAtMs >= 1_200L
            val lowBuffer = player.playbackState == Player.STATE_READY &&
                mainBufferAhead < 8_000L
            val shouldPreload = activelyTryingToPlay && (sustainedStall || lowBuffer) &&
                mainDuration > 0L && mainPosition < mainDuration - 5_000L

            if (shouldPreload) {
                // Start just beyond the main player's already-buffered edge so the
                // preloader focuses on later HLS segments instead of duplicating
                // the segment the main player is currently waiting for.
                val targetPosition = (mainPosition + mainBufferAhead + 2_000L)
                    .coerceAtMost((mainDuration - 1L).coerceAtLeast(0L))
                val cachedAheadTo = preloader.bufferedPosition
                val needsInitialLoad = !prepared
                val needsAdvance = prepared &&
                    cachedAheadTo < mainPosition + 25_000L &&
                    now - lastSeekAtMs >= 10_000L

                if (needsInitialLoad) {
                    runCatching {
                        val item = MediaItem.Builder()
                            .setUri(current.url)
                            .setMimeType(MimeTypes.APPLICATION_M3U8)
                            .build()
                        preloader.setMediaItem(item, targetPosition)
                        preloader.prepare()
                        prepared = true
                        lastSeekAtMs = now
                        android.util.Log.d(
                            "YSMaoPlayer",
                            "HLS preload started targetMs=$targetPosition"
                        )
                    }.onFailure {
                        android.util.Log.w("YSMaoPlayer", "HLS preload start failed: ${it.javaClass.simpleName}")
                    }
                } else if (needsAdvance) {
                    runCatching {
                        preloader.seekTo(targetPosition)
                        lastSeekAtMs = now
                        android.util.Log.d(
                            "YSMaoPlayer",
                            "HLS preload advanced targetMs=$targetPosition cachedAheadTo=$cachedAheadTo"
                        )
                    }.onFailure {
                        android.util.Log.w("YSMaoPlayer", "HLS preload seek failed: ${it.javaClass.simpleName}")
                    }
                }
            }
            delay(1_500L)
        }
    }
    // Buffering is a recoverable playback state, not a blocking overlay:
    // keep transport controls available while the center loading hint is shown.
    // End-of-media has its own actionable panel and must not be blocked either.
    val playerOverlayBlocking = permissionGranted == null && !offlineOnly && !isPlaying
    var hasSelectedVideoTrack by remember(current.url) { mutableStateOf(false) }
    var renderedVideoSize by remember(current.url) { mutableStateOf("") }
    var videoAspectRatio by remember(current.url) { mutableStateOf<Float?>(null) }
    var firstFrameRendered by remember(current.url) { mutableStateOf(false) }
    var firstFrameWaitSinceMs by remember(current.url) { mutableLongStateOf(0L) }
    var firstFrameWaitSeconds by remember(current.url) { mutableIntStateOf(0) }
    val progressPrefs = remember(context) { context.getSharedPreferences("play_progress", Context.MODE_PRIVATE) }
    var pendingResumePosition by remember(episodes, index) { mutableLongStateOf(0L) }
    var showResumeDialog by remember(current.url) { mutableStateOf(false) }
    LaunchedEffect(current.url, manualSelectionRequired, playbackError) {
        if (manualSelectionRequired || playbackError.isNotBlank()) return@LaunchedEffect
        while (!firstFrameRendered && playbackError.isBlank() && !manualSelectionRequired) {
            if (firstFrameWaitSinceMs > 0L) {
                firstFrameWaitSeconds = ((System.currentTimeMillis() - firstFrameWaitSinceMs) / 1000L)
                    .coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            delay(1_000L)
        }
    }
    LaunchedEffect(current.url, manualSelectionRequired) {
        if (manualSelectionRequired) return@LaunchedEffect
        val history = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
        val safeTitle = current.movieName.ifBlank { current.name }.replace("\t", " ")
        val safePoster = current.poster.orEmpty().replace("\t", " ")
        val safeEpisode = current.name.replace("\t", " ")
        val record = listOf(safeTitle, safePoster, safeEpisode, current.url, System.currentTimeMillis().toString(), current.movieId.toString()).joinToString("\t")
        val previous = history.getString("items", "").orEmpty().lineSequence()
            .filter { line ->
                if (line.isBlank()) return@filter false
                val parts = line.split('\t')
                val previousId = parts.getOrNull(5)?.toIntOrNull() ?: 0
                val previousTitle = parts.firstOrNull().orEmpty().trim()
                if (current.movieId > 0) previousId != current.movieId
                else previousId > 0 || !previousTitle.equals(safeTitle.trim(), ignoreCase = true)
            }.toList()
        history.edit().putString("items", (listOf(record) + previous).take(30).joinToString("\n"))
            .putString("name", current.name).putString("url", current.url).apply()
    }
    LaunchedEffect(current.url, player, permissionGranted, activeDlnaDevice, manualSelectionRequired, embedded) {
        if (manualSelectionRequired) {
            userPauseRequested = false
            controlsLocked = false
            player.pause()
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
            showResumeDialog = false
            firstFrameRendered = false
            firstFrameWaitSinceMs = 0L
            firstFrameWaitSeconds = 0
            // Keep an actionable episode picker visible instead of leaving a blank player.
            controlsVisible = true
            playerPanel = if (embedded) "" else "episodes"
            playbackState = Player.STATE_IDLE
            return@LaunchedEffect
        }
        if (activeDlnaDevice != null) {
            userPauseRequested = false
            player.pause()
            player.playWhenReady = false
            showResumeDialog = false
            return@LaunchedEffect
        }
        playbackError = ""
        hasSelectedVideoTrack = false
        renderedVideoSize = ""
        if (permissionGranted != true && !offlineOnly) {
            player.pause()
            player.playWhenReady = false
            showResumeDialog = false
            return@LaunchedEffect
        }
        val loadedUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val sameMediaAlreadyLoaded = loadedUri == current.url
        player.setPlaybackSpeed(speed)
        if (!sameMediaAlreadyLoaded) {
            // A new episode must render its own first frame and report its own dimensions
            // before any playback controls or video pixels are revealed.
            firstFrameRendered = false
            firstFrameWaitSinceMs = System.currentTimeMillis()
            firstFrameWaitSeconds = 0
            controlsVisible = false
            playbackState = Player.STATE_BUFFERING
            // Fully tear down the previous playlist before installing the next one.
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
            android.util.Log.d("YSMaoPlayer", "switchMedia old=$loadedUri new=${current.url}")
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(current.url)
                    // Signed/CDN URLs may hide the .m3u8 extension.
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
            )
            player.prepare()
            val savedPosition = progressPrefs.getLong("progress_" + current.url, 0L)
            pendingResumePosition = if (savedPosition > 15_000L) savedPosition else 0L
            if (pendingResumePosition > 0L && !offlineOnly && permissionGranted == true) {
                player.playWhenReady = false
                player.seekTo(pendingResumePosition)
                showResumeDialog = true
            } else {
                player.playWhenReady = permissionGranted == true || offlineOnly
                showResumeDialog = false
            }
        } else {
            pendingResumePosition = 0L
            showResumeDialog = false
        }
    }
    LaunchedEffect(player, current.url) {
        while (true) {
            delay(1_000L)
            val at = player.currentPosition.coerceAtLeast(0L)
            val total = player.duration
            if (at > 0L && total > 0L && at < total - 30_000L) {
                progressPrefs.edit().putLong("progress_" + current.url, at).apply()
            }
        }
    }

    LaunchedEffect(activeDlnaDevice, current.url) {
        val device = activeDlnaDevice ?: return@LaunchedEffect
        dlnaMessage = "正在向 ${device.name} 发送播放指令…"
        runCatching { DlnaRenderer.play(device, current.url, current.name) }
            .onSuccess { dlnaMessage = "正在投屏：${device.name} · ${current.name}" }
            .onFailure {
                dlnaMessage = it.message ?: "投屏播放失败"
                activeDlnaDevice = null
            }
    }
    LaunchedEffect(activeDlnaDevice, castAutoNextEnabled) {
        val device = activeDlnaDevice ?: return@LaunchedEffect
        var observedPlaying = false
        var lastPosition = 0L
        var lastDuration = 0L
        while (true) {
            val status = runCatching { DlnaRenderer.playbackStatus(device) }.getOrNull()
            if (status != null) {
                if (status.durationMs > 0L) lastDuration = status.durationMs
                if (status.positionMs > 0L) lastPosition = status.positionMs
                if (status.state == "PLAYING") {
                    observedPlaying = true
                    if (status.positionMs > 0L) lastPosition = status.positionMs
                } else if (observedPlaying && status.state in setOf("STOPPED", "NO_MEDIA_PRESENT") &&
                    lastDuration > 0L && lastPosition >= lastDuration - 8_000L) {
                    observedPlaying = false
                    lastPosition = 0L
                    if (castAutoNextEnabled && index < episodes.lastIndex) {
                        index += 1
                        onEpisodeSelected(index)
                    } else if (index >= episodes.lastIndex) {
                        dlnaMessage = "已播放至最后一集"
                    } else {
                        dlnaMessage = "本集播放完成，投屏自动连播已关闭"
                    }
                }
            }
            delay(2500L)
        }
    }
    LaunchedEffect(index) {
        autoNextCancelled = false
        autoNextCountdown = 0
        if (manualSelectionRequired && skipInitialEpisodeCallback) {
            skipInitialEpisodeCallback = false
        } else {
            skipInitialEpisodeCallback = false
            onEpisodeSelected(index)
        }
    }
    LaunchedEffect(playbackState, index, autoNextEnabled, autoNextCancelled, activeDlnaDevice) {
        if (activeDlnaDevice == null && playbackState == Player.STATE_ENDED && index < episodes.lastIndex && autoNextEnabled && !autoNextCancelled) {
            autoNextCountdown = 5
            repeat(5) {
                delay(1_000L)
                if (autoNextCancelled || playbackState != Player.STATE_ENDED) return@LaunchedEffect
                autoNextCountdown = 4 - it
            }
            if (!autoNextCancelled && playbackState == Player.STATE_ENDED && index < episodes.lastIndex) {
                index += 1
                onEpisodeSelected(index)
            }
        } else {
            autoNextCountdown = 0
        }
    }
    LaunchedEffect(speed, boostSpeed, temporaryBoost) {
        player.setPlaybackSpeed(if (temporaryBoost) boostSpeed else speed)
    }
    LaunchedEffect(current.url) {
        userPauseRequested = false
        // A temporary boost must never leak into the next episode.
        temporaryBoost = false
        gestureHint = ""
        player.setPlaybackSpeed(speed)
    }
    LaunchedEffect(current.url) {
        lastMediaDataAtMs = 0L
        downloadRateBps = 0L
        mediaLoadInProgress = false
        mediaLoadCompleted = false
        mediaLoadGenerations.clear()
    }
    LaunchedEffect(mediaLoadCompleted) {
        if (mediaLoadCompleted) {
            delay(1_000L)
            mediaLoadCompleted = false
        }
    }
    LaunchedEffect(player, current.url) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: 1L
            bufferedPosition = player.bufferedPosition.coerceAtLeast(0L)
            bufferingSeconds = if (playbackState == Player.STATE_BUFFERING && bufferingSinceMs > 0L)
                ((System.currentTimeMillis() - bufferingSinceMs) / 1000L).toInt() else 0
            delay(400)
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, index, playerPanel, playbackState) {
        if (controlsVisible && isPlaying && playerPanel.isBlank() &&
            playbackState != Player.STATE_BUFFERING) {
            delay(3500)
            if (playerPanel.isBlank() && playbackState != Player.STATE_BUFFERING) controlsVisible = false
        }
    }
    LaunchedEffect(isPlaying, player.playWhenReady, playbackState, playerScreenResumed, userPauseRequested,
        activeDlnaDevice, index, hasStartedPlayback, adConfig?.pauseAdEnabled, adConfig?.pauseAdExpiresAt,
        adConfig?.pauseAdMediaType, adConfig?.pauseAdDelay, adConfig?.pauseAdFrequency, isVip, offlineOnly) {
        if (isPlaying) {
            pauseAdVisible = false
            pauseAdDismissed = false
        } else {
            val cfg = adConfig
            val frequency = cfg?.pauseAdFrequency ?: 0
            val underLimit = frequency == 0 || pauseAdShownCount < frequency
            val explicitlyPaused = userPauseRequested && !player.playWhenReady &&
                playbackState == Player.STATE_READY && playerScreenResumed && activeDlnaDevice == null
            val eligible = explicitlyPaused && !offlineOnly && hasStartedPlayback &&
                playbackState != Player.STATE_ENDED && cfg != null && cfg.pauseAdEnabled == 1 &&
                (cfg.pauseAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.pauseAdExpiresAt) &&
                cfg.pauseAdMediaType in setOf("image", "video") && cfg.pauseAdMediaUrl.isNotBlank() &&
                !(cfg.pauseAdVipFree == 1 && isVip) && !pauseAdDismissed && underLimit
            if (eligible) {
                delay((cfg!!.pauseAdDelay.coerceIn(0, 600) * 1000L))
                val stillExplicitlyPaused = userPauseRequested && !player.playWhenReady &&
                    playbackState == Player.STATE_READY && playerScreenResumed && activeDlnaDevice == null
                if (stillExplicitlyPaused && !pauseAdDismissed && cfg != null && cfg.pauseAdEnabled == 1 && (cfg.pauseAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.pauseAdExpiresAt)) {
                    pauseAdVisible = true
                    pauseAdShownCount += 1
                    controlsVisible = false
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                playerScreenResumed = true
                // Resume only when playback was active before the app left the foreground.
                // Explicit user pauses and the resume-position confirmation remain respected.
                if (resumeAfterLifecycle) {
                    resumeAfterLifecycle = false
                    if (!userPauseRequested && !showResumeDialog &&
                        activeDlnaDevice == null && !manualSelectionRequired &&
                        (offlineOnly || permissionGranted == true) &&
                        player.currentMediaItem != null
                    ) {
                        player.playWhenReady = true
                        player.play()
                    }
                }
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                playerScreenResumed = false
                // ON_PAUSE and ON_STOP may both arrive; retain the original play intent.
                if (!resumeAfterLifecycle && player.playWhenReady &&
                    !userPauseRequested && !showResumeDialog && activeDlnaDevice == null
                ) {
                    resumeAfterLifecycle = true
                }
                if (player.isPlaying || player.playWhenReady) player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, player, current.url) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    hasStartedPlayback = true
                    userPauseRequested = false
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                // Invalidate all requests started before this seek so late callbacks
                // cannot overwrite the new position's loading state.
                mediaLoadGeneration += 1
                mediaLoadGenerations.clear()
                mediaLoadInProgress = false
                mediaLoadCompleted = false
                lastMediaDataAtMs = 0L
                downloadRateBps = 0L
            }
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                bufferingSinceMs = if (state == Player.STATE_BUFFERING) System.currentTimeMillis() else 0L
                if (state != Player.STATE_BUFFERING) bufferingSeconds = 0
                if (state == Player.STATE_BUFFERING && firstFrameRendered && videoAspectRatio != null &&
                    (permissionGranted == true || offlineOnly)) {
                    controlsVisible = true
                }
                android.util.Log.d("YSMaoPlayer", "state=$state url=${current.url}")
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                hasSelectedVideoTrack = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_VIDEO && group.isSelected
                }
                val audioSelected = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_AUDIO && group.isSelected
                }
                android.util.Log.d(
                    "YSMaoPlayer",
                    "tracksChanged videoSelected=$hasSelectedVideoTrack audioSelected=$audioSelected tracks=$tracks"
                )
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                renderedVideoSize = "${videoSize.width}x${videoSize.height}"
                val rawRatio = if (videoSize.width > 0 && videoSize.height > 0 &&
                    videoSize.pixelWidthHeightRatio > 0f) {
                    videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio / videoSize.height.toFloat()
                } else 0f
                // Media3 1.5 handles decoder rotation internally on supported Android versions.
                // Do not invert the ratio using the deprecated unappliedRotationDegrees field.
                videoAspectRatio = rawRatio.takeIf { it.isFinite() && it > 0f }
                if (firstFrameRendered && videoAspectRatio != null) controlsVisible = true
                android.util.Log.d("YSMaoPlayer", "videoSize=$renderedVideoSize aspectRatio=$videoAspectRatio rotation=${videoSize.unappliedRotationDegrees}")
            }
            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.message ?: "视频加载失败，请重试或返回详情页更换线路。"
                if (!offlineOnly && vodId > 0) {
                    val sourceName = sourceOptions.getOrNull(selectedSourceIndex)?.name.orEmpty()
                    scope.launch {
                        runCatching { CmsClient.api.trackEvent("play_error", vodId, sourceName) }
                    }
                }
                android.util.Log.e("YSMaoPlayer", "playbackError=${error.errorCodeName} message=${error.message} cause=${error.cause?.javaClass?.name}:${error.cause?.message}", error)
            }
        }
        val analyticsListener = object : AnalyticsListener {
            override fun onLoadStarted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    mediaLoadGenerations[loadEventInfo.uri.toString()] = mediaLoadGeneration
                    if (mediaLoadGeneration == mediaLoadGenerations[loadEventInfo.uri.toString()]) {
                        mediaLoadInProgress = true
                        mediaLoadCompleted = false
                        mediaLoadCompletedAtMs = 0L
                        // Keep the most recent successful sample while the next segment is loading.
                        // The polling loop clears it after 4 seconds if no fresh sample arrives.
                    }
                }
            }
            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = true
                        mediaLoadCompletedAtMs = System.currentTimeMillis()
                        // Ignore tiny/instant/cache-like loads; they are not a useful
                        // representation of network throughput.
                        val elapsedMs = loadEventInfo.loadDurationMs
                        val bytes = loadEventInfo.bytesLoaded.coerceAtLeast(0L)
                        // Ignore tiny or near-instant cache-like samples that create false spikes.
                        if (elapsedMs >= 150L && bytes >= 32L * 1024L) {
                            downloadRateBps = bytes * 1_000L / elapsedMs
                            lastMediaDataAtMs = System.currentTimeMillis()
                        }
                    }
                    android.util.Log.d(
                        "YSMaoPlayer",
                        "mediaLoadCompleted host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} acceptedGeneration=${requestGeneration == mediaLoadGeneration}"
                    )
                }
            }
            override fun onLoadCanceled(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = false
                    }
                }
            }
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
                mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    val requestGeneration = mediaLoadGenerations.remove(loadEventInfo.uri.toString())
                    if (requestGeneration == mediaLoadGeneration) {
                        mediaLoadInProgress = false
                        mediaLoadCompleted = false
                    }
                    android.util.Log.w(
                        "YSMaoPlayer",
                        "hlsSegmentLoadError host=${loadEventInfo.uri.host.orEmpty()} bytes=${loadEventInfo.bytesLoaded} durationMs=${loadEventInfo.loadDurationMs} canceled=$wasCanceled error=${error.javaClass.simpleName}:${error.message}"
                    )
                }
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                firstFrameRendered = true
                firstFrameWaitSinceMs = 0L
                firstFrameWaitSeconds = 0
                if (videoAspectRatio != null) controlsVisible = true
                android.util.Log.d("YSMaoPlayer", "firstFrame renderedAt=$renderTimeMs ratio=$videoAspectRatio")
            }
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                android.util.Log.d("YSMaoPlayer", "videoDecoder=$decoderName init=${initializationDurationMs}ms")
            }
            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                android.util.Log.d("YSMaoPlayer", "audioDecoder=$decoderName init=${initializationDurationMs}ms")
            }
        }
        player.addListener(listener)
        player.addAnalyticsListener(analyticsListener)
        onDispose {
            player.removeListener(listener)
            player.removeAnalyticsListener(analyticsListener)
            val lastPosition = player.currentPosition.coerceAtLeast(0L)
            val totalDuration = player.duration
            if (lastPosition > 0L && totalDuration > 0L && lastPosition < totalDuration - 30_000L) {
                progressPrefs.edit().putLong("progress_" + current.url, lastPosition).apply()
            }
            if (temporaryBoost) {
                temporaryBoost = false
                runCatching { player.setPlaybackSpeed(speed) }
            }
            gestureHint = ""
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { window ->
                val attrs = window.attributes
                attrs.screenBrightness = originalScreenBrightness
                window.attributes = attrs
            }
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)
                        .pointerInput(player, controlsLocked, boostSpeed, speed) {
                            detectTapGestures(
                                // Compose calls onTap only for a confirmed single tap;
                                // a recognized double-tap will invoke only onDoubleTap.
                                onTap = {
                                    if (!controlsLocked) controlsVisible = !controlsVisible
                                },
                                onDoubleTap = {
                                    if (!controlsLocked) {
                                        if (player.isPlaying) { userPauseRequested = true; player.pause() }
                                        else { userPauseRequested = false; player.play() }
                                    }
                                },
                                onLongPress = {
                                    if (!controlsLocked) {
                                        temporaryBoost = true
                                        player.setPlaybackSpeed(boostSpeed)
                                        gestureHint = "${boostSpeed} 倍速播放中"
                                    }
                                },
                                onPress = {
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        if (temporaryBoost) {
                                            temporaryBoost = false
                                            player.setPlaybackSpeed(speed)
                                            gestureHint = ""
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
                                    gestureOffsetMs = 0L
                                    if (!controlsLocked) {
                                        gestureSeeking = true
                                        seekFeedbackVisible = false
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    if (!controlsLocked) {
                                        accumulated += (dragAmount * 80f).toLong()
                                        gestureOffsetMs = accumulated
                                        change.consume()
                                    }
                                },
                                onDragEnd = {
                                    val target = (dragStartPosition + accumulated).coerceIn(0L, duration.coerceAtLeast(1L))
                                    if (accumulated != 0L) {
                                        player.seekTo(target)
                                        position = target
                                        controlsVisible = true
                                        seekFeedbackVisible = true
                                        scope.launch {
                                            delay(900L)
                                            seekFeedbackVisible = false
                                            gestureOffsetMs = 0L
                                        }
                                    }
                                    gestureSeeking = false
                                },
                                onDragCancel = {
                                    gestureSeeking = false
                                    seekFeedbackVisible = false
                                    gestureOffsetMs = 0L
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
                                    // In fullscreen, reserve the top edge for Android's
                                    // status-bar / notification-shade swipe. Never treat
                                    // that gesture as a player brightness or volume drag.
                                    adjustSide = if (!embedded && offset.y <= topSystemGestureExclusionPx) {
                                        0
                                    } else if (offset.x < size.width / 2f) -1 else 1
                                    if (adjustSide > 0) {
                                        volumeAtDragStart = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        maxVolumeAtDragStart = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        accumulatedVolumeDrag = 0f
                                    }
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    if (!controlsLocked && adjustSide != 0) {
                                        if (adjustSide < 0) {
                                            val attrs = activity?.window?.attributes
                                            if (attrs != null) {
                                                val currentBrightness = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                                attrs.screenBrightness = (currentBrightness - dragAmount / size.height.toFloat()).coerceIn(0.05f, 1f)
                                                activity.window.attributes = attrs
                                                gestureHint = "亮度 " + (attrs.screenBrightness * 100).toInt() + "%"
                                            }
                                        } else {
                                            accumulatedVolumeDrag += dragAmount
                                            val pixelsPerStep = (size.height.toFloat() * 0.65f / maxVolumeAtDragStart).coerceAtLeast(1f)
                                            val volumeSteps = (accumulatedVolumeDrag / pixelsPerStep).roundToInt()
                                            val nextVolume = (volumeAtDragStart - volumeSteps).coerceIn(0, maxVolumeAtDragStart)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                            isMuted = nextVolume == 0
                                            if (nextVolume > 0) lastAudibleVolume = nextVolume
                                            gestureHint = "音量 " + ((nextVolume * 100) / maxVolumeAtDragStart) + "%"
                                        }
                                        change.consume()
                                    }
                                },
                                onDragEnd = { scope.launch { delay(700); gestureHint = "" } },
                                onDragCancel = { gestureHint = "" }
                            )
                        }
                    ) {
        // AndroidView.factory is not rerun when the captured player changes.
        // Key the View by the ExoPlayer instance so a new movie gets a fresh TextureView.
        androidx.compose.runtime.key(player) {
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
                    // Let Media3 own TextureView.SurfaceTextureListener. A second
                    // listener replaces Media3's listener and can break surface lifecycle.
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
                // Keep the TextureView attached so Media3 retains surface ownership,
                // but reveal pixels only after this episode has a valid ratio and frame.
                frame.getChildAt(0)?.alpha = if (firstFrameRendered && ratio != null && ratio > 0f) 1f else 0f
            },
            onRelease = { frame ->
                (frame.getChildAt(0) as? TextureView)?.let(player::clearVideoTextureView)
            }
            )
        }

        val showNetworkStatus = showNetworkMonitor && !embedded && !offlineOnly &&
            activeDlnaDevice == null && permissionGranted == true && playbackError.isBlank() &&
            playbackState != Player.STATE_ENDED && (
                playbackState == Player.STATE_BUFFERING ||
                playbackState == Player.STATE_IDLE ||
                mediaLoadInProgress ||
                mediaLoadCompleted ||
                isPlaying ||
                (hasStartedPlayback && !isPlaying && playbackState == Player.STATE_READY)
            )
        if (showNetworkStatus) {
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
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 78.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xB817202B))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(
                        when {
                            playbackState == Player.STATE_BUFFERING -> Color(0xFFFFC66D)
                            isPlaying -> Color(0xFF65D6A0)
                            else -> Color(0xFF9AA8B8)
                        }
                    ))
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
        LaunchedEffect(pauseAdVisible, adConfig?.pauseAdMediaUrl, adConfig?.pauseAdMediaType) {
            if (pauseAdVisible && adConfig?.pauseAdMediaType != "video" &&
                context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                    .getString("username", "").orEmpty().isNotBlank()) {
                runCatching { CmsClient.api.trackEvent("ad_impression", slot = "pause") }
            }
        }
        if (pauseAdVisible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true &&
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
                onFinished = {
                    pauseAdVisible = false
                    pauseAdDismissed = true
                    controlsVisible = true
                }
            )
        } else if (pauseAdVisible && adConfig?.pauseAdMediaUrl?.isNotBlank() == true) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = posterUrl(adConfig.pauseAdMediaUrl),
                    contentDescription = "暂停广告",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                        .heightIn(max = 280.dp).clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = adConfig.pauseAdLink.isNotBlank()) {
                            scope.launch { runCatching { CmsClient.api.trackEvent("ad_click", slot = "pause") } }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(adConfig.pauseAdLink))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                    contentScale = ContentScale.Fit
                )
                Row(Modifier.align(Alignment.TopEnd).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("广告", color = Color.White, modifier = Modifier
                        .clip(RoundedCornerShape(16.dp)).background(Color(0xAA17191D))
                        .padding(horizontal = 10.dp, vertical = 6.dp))
                    IconButton(onClick = {
                        pauseAdVisible = false
                        pauseAdDismissed = true
                        controlsVisible = true
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭广告", tint = Color.White)
                    }
                }
            }
        }
        if (playbackError.isBlank() && (permissionGranted == true || offlineOnly) &&
            player.playWhenReady && (playbackState == Player.STATE_BUFFERING ||
                (!firstFrameRendered && firstFrameWaitSinceMs > 0L))) {
            Column(Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(38.dp),
                    color = Color.White,
                    strokeWidth = 3.dp
                )
                Text(
                    if (hasStartedPlayback) "视频缓冲中…" else "正在连接视频源…",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val waitedSeconds = maxOf(bufferingSeconds, firstFrameWaitSeconds)
                if (waitedSeconds >= 15) {
                    Text("网络响应较慢，已等待 ${waitedSeconds} 秒", color = Color(0xFFE3E8EF),
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        bufferingSinceMs = System.currentTimeMillis()
                        bufferingSeconds = 0
                        firstFrameWaitSinceMs = System.currentTimeMillis()
                        firstFrameWaitSeconds = 0
                        player.seekTo(player.currentPosition.coerceAtLeast(0L))
                        player.prepare()
                        player.playWhenReady = true
                    }) { Text("重新连接", color = Color.White) }
                }
            }
        } else if (permissionGranted == null && !offlineOnly && !isPlaying) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp))
                .background(Color(0xD9222933)).padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!permissionCheckFailed) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                Text(if (permissionCheckFailed) "会员验证暂时没有响应" else "正在验证会员身份…",
                    color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Text(if (permissionCheckFailed) "网络响应较慢，不会据此判定为非会员" else "正在加载播放数据…",
                    color = Color(0xFFD6DCE5), style = MaterialTheme.typography.labelSmall)
                if (permissionCheckFailed) TextButton(onClick = onRetryPermission) {
                    Text("点击重试", color = Color.White)
                }
            }
        } else if (permissionGranted == false) {
            Text("当前账号暂无播放权限", Modifier.align(Alignment.Center)
                .clip(RoundedCornerShape(14.dp)).background(Color(0xD9222933)).padding(18.dp), color = Color.White)
        }
        if (!playerOverlayBlocking && (gestureSeeking || seekFeedbackVisible)) {
            Row(
                Modifier.align(Alignment.Center).offset(y = (-76).dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xCC17191D)).padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (gestureOffsetMs >= 0) Icons.Default.FastForward else Icons.Default.FastRewind,
                    contentDescription = null, tint = Color.White
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    (if (gestureOffsetMs >= 0) "快进 " else "后退 ") +
                        "${(abs(gestureOffsetMs) / 1000L)} 秒",
                    color = Color.White, fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!playerOverlayBlocking && (permissionGranted == true || offlineOnly) && controlsLocked) {
            // Keep the unlock action right-aligned; only fullscreen applies cutout insets.
            IconButton(
                onClick = { controlsLocked = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.CenterEnd)
                    .then(if (embedded) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout))
                    .padding(end = 12.dp)
                    .size(if (embedded) 38.dp else 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99000000))
            ) {
                Icon(Icons.Default.Lock, contentDescription = "已锁定，点击解锁", tint = Color.White)
            }
        }
        if (!playerOverlayBlocking && (permissionGranted == true || offlineOnly) && gestureHint.isNotBlank()) {
            Text(gestureHint,
                Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC17191D))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        if (!playerOverlayBlocking && playbackState == Player.STATE_ENDED) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(20.dp))
                .background(Color(0xE6222933)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(if (index < episodes.lastIndex) "即将播放下一集" else if (episodes.size > 1) "已播放至最新一集" else "播放完成",
                    color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                if (index < episodes.lastIndex) {
                    Text(if (autoNextEnabled && !autoNextCancelled) "将在 $autoNextCountdown 秒后自动播放" else "自动连播已暂停",
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { autoNextCancelled = true; autoNextCountdown = 0 }) {
                            Text("取消自动播放", color = Color.White)
                        }
                        Button(onClick = { autoNextCancelled = true; index += 1; onEpisodeSelected(index) },
                            colors = ButtonDefaults.buttonColors(containerColor = ModernAccent)) { Text("立即播放") }
                    }
                } else {
                    Text(if (episodes.size > 1) "暂无新集，等待更新" else "可以重新播放当前内容",
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { player.seekTo(0L); player.play(); controlsVisible = true }) {
                            Text("重新播放", color = Color.White)
                        }
                        TextButton(onClick = onBack) { Text("返回", color = Color.White) }
                    }
                }
            }
        }
        if (!playerOverlayBlocking && playbackState != Player.STATE_ENDED &&
            (permissionGranted == true || offlineOnly) && controlsVisible && !controlsLocked) {
            // Keep the overlay on the exact video bounds. Fullscreen edge controls avoid the cutout;
            // the center transport controls must remain centered on the actual video surface.
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent, Color.Transparent, Color(0xC9000000)))
            )) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!embedded) {
                        IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.White)
                        }
                    }
                    // Keep episode information in compact mode; only the movie title is removed.
                    Text(
                        if (offlineOnly) "离线观看 · ${current.name}" else current.name,
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (!embedded && !offlineOnly) {
                        IconButton(onClick = {
                            // Show immediate feedback; permission/network discovery may take several seconds.
                            dlnaDialog = true
                            dlnaSearching = true
                            dlnaDevices = emptyList()
                            dlnaMessage = "正在检查投屏权限…"
                            scope.launch {
                                val allowed = checkFeaturePermission("cast") == true
                                if (!allowed) {
                                    dlnaSearching = false
                                    dlnaMessage = "当前账号暂无投屏权限，请先登录并检查会员状态。"
                                    return@launch
                                }
                                dlnaMessage = "正在搜索附近设备…"
                                runCatching { DlnaRenderer.discover(context) }
                                    .onSuccess {
                                        dlnaDevices = it
                                        dlnaMessage = if (it.isEmpty()) "未发现电视，请确认手机与电视连接同一 Wi-Fi，并开启电视的 DLNA 投屏。" else ""
                                    }
                                    .onFailure { dlnaMessage = it.message ?: "搜索电视失败，请检查局域网权限。" }
                                dlnaSearching = false
                            }
                        }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.Cast, contentDescription = "投屏", tint = Color.White)
                        }
                    }
                }
                if (!controlsLocked) {
                    IconButton(
                        onClick = { controlsLocked = true; controlsVisible = false },
                        modifier = Modifier.align(Alignment.CenterEnd)
                            .then(if (embedded) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout))
                            .padding(end = 12.dp)
                            .size(if (embedded) 38.dp else 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x99000000))
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = "未锁定，点击锁定", tint = Color.White)
                    }
                }
                // The center transport button must never overlap the buffering indicator.
                if (playbackState != Player.STATE_BUFFERING) {
                    Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        IconButton(onClick = {
                            if (player.isPlaying) { userPauseRequested = true; player.pause() }
                            else { userPauseRequested = false; player.play() }
                        },
                            modifier = Modifier.size(if (embedded) 48.dp else 64.dp)) {
                            Icon(if (isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                                contentDescription = if (isPlaying) "暂停" else "播放", tint = Color.White,
                                modifier = Modifier.size(if (embedded) 42.dp else 58.dp))
                        }
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = if (embedded) 8.dp else 16.dp, vertical = 3.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatPlaybackTime(position), color = Color.White,
                            style = MaterialTheme.typography.labelSmall)
                        Canvas(
                            Modifier.weight(1f).height(26.dp).padding(horizontal = 9.dp)
                                .pointerInput(duration) {
                                    detectTapGestures { offset ->
                                        val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val target = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        position = target
                                        player.seekTo(target)
                                    }
                                }
                                .pointerInput(duration) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            seekTargetPosition = (duration.coerceAtLeast(1L) * fraction).toLong()
                                            seekBarDragging = true
                                            controlsVisible = true
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            seekTargetPosition = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        },
                                        onDragEnd = { player.seekTo(seekTargetPosition); seekBarDragging = false },
                                        onDragCancel = { seekBarDragging = false }
                                    )
                                }
                        ) {
                            val trackY = size.height / 2f
                            val displayPosition = if (seekBarDragging) seekTargetPosition else position
                            val progressX = (displayPosition.toFloat() / duration.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f) * size.width
                            drawLine(
                                color = Color(0x668B96A5),
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(size.width, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            val bufferedX = (bufferedPosition.toFloat() / duration.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f) * size.width
                            if (bufferedX > 0f) drawLine(
                                color = Color(0x99D5DCE5),
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(bufferedX, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            if (progressX > 0f) drawLine(
                                color = ModernAccent,
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(progressX, trackY),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 5.dp.toPx(),
                                center = androidx.compose.ui.geometry.Offset(progressX.coerceIn(0f, size.width), trackY)
                            )
                        }
                        Text(if (seekBarDragging) "目标 " + formatPlaybackTime(seekTargetPosition) else formatPlaybackTime(duration), color = Color.White,
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Secondary play/pause control occupies the former bottom-left lock position.
                            IconButton(
                                onClick = {
                                    if (player.isPlaying) { userPauseRequested = true; player.pause() }
                                    else { userPauseRequested = false; player.play() }
                                },
                                modifier = Modifier.size(if (embedded) 34.dp else 40.dp)
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "暂停" else "播放",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = {
                                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    if (isMuted || currentVolume == 0) {
                                        val restoreVolume = lastAudibleVolume.coerceAtLeast(1)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restoreVolume, 0)
                                        lastAudibleVolume = restoreVolume
                                        isMuted = false
                                    } else {
                                        lastAudibleVolume = currentVolume.coerceAtLeast(1)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                                        isMuted = true
                                    }
                                    controlsVisible = true
                                },
                                modifier = Modifier.size(if (embedded) 34.dp else 38.dp)
                            ) {
                                Icon(
                                    if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                    contentDescription = if (isMuted) "取消静音" else "静音",
                                    tint = Color.White
                                )
                            }
                            if (!embedded && episodes.size > 1) {
                                IconButton(
                                    onClick = { if (index > 0) { index -= 1; controlsVisible = true } },
                                    enabled = index > 0,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "上一集",
                                        tint = if (index > 0) Color.White else Color(0xFF777777))
                                }
                                IconButton(
                                    onClick = { if (index < episodes.lastIndex) { index += 1; controlsVisible = true } },
                                    enabled = index < episodes.lastIndex,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "下一集",
                                        tint = if (index < episodes.lastIndex) Color.White else Color(0xFF777777))
                                }
                            }
                            if (!embedded && episodes.isNotEmpty()) {
                                Box {
                                    TextButton(
                                        onClick = { playerPanel = if (playerPanel == "episodes") "" else "episodes" },
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        Icon(Icons.Default.VideoLibrary, null, tint = Color.White,
                                            modifier = Modifier.size(if (embedded) 17.dp else 20.dp))
                                        Text("选集", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (playerPanel == "episodes") Popup(
                                        onDismissRequest = { playerPanel = "" },
                                        popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                        properties = androidx.compose.ui.window.PopupProperties(
                                            focusable = true,
                                            dismissOnBackPress = true,
                                            dismissOnClickOutside = true
                                        )
                                    ) {
                                        Surface(
                                            modifier = Modifier.width(300.dp).heightIn(max = 340.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF18212C),
                                            shadowElevation = 16.dp
                                        ) {
                                            Column(Modifier.fillMaxWidth()) {
                                                Row(
                                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("选择集数", color = Color.White, modifier = Modifier.weight(1f))
                                                    TextButton(onClick = { episodeDescending = !episodeDescending }) {
                                                        Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                                                    }
                                                }
                                                LazyColumn(
                                                    state = episodeListState,
                                                    modifier = Modifier.fillMaxWidth().height(episodeListHeight),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    items(episodeRows.size) { rowIndex ->
                                                        val row = episodeRows[rowIndex]
                                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            row.forEach { ep ->
                                                                val epIndex = episodes.indexOf(ep)
                                                                val selected = epIndex == selectedIndex
                                                                Surface(
                                                                    Modifier.weight(1f).padding(vertical = 3.dp).height(38.dp).clickable {
                                                                        index = epIndex
                                                                        onEpisodeSelected(epIndex)
                                                                        playerPanel = ""
                                                                        controlsVisible = true
                                                                    },
                                                                    shape = RoundedCornerShape(9.dp),
                                                                    color = if (selected) Color(0xFF183B59) else Color(0xFF252D38)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Text(
                                                                            ep.name,
                                                                            modifier = Modifier.fillMaxWidth().then(
                                                                                if (selected) Modifier.basicMarquee(
                                                                                    iterations = Int.MAX_VALUE,
                                                                                    initialDelayMillis = 900,
                                                                                    repeatDelayMillis = 900
                                                                                ) else Modifier
                                                                            ),
                                                                            color = if (selected) ModernAccent else Color.White,
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            maxLines = 1,
                                                                            softWrap = false,
                                                                            textAlign = TextAlign.Center
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (!embedded && sourceOptions.size > 1) {
                                TextButton(
                                    onClick = {
                                        sourceDialog = true
                                        playerPanel = "source"
                                        controlsVisible = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) {
                                    Text("线路", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (sourceDialog) Dialog(
                                onDismissRequest = { sourceDialog = false; playerPanel = "" }
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 360.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    color = Color(0xFF20242B),
                                    shadowElevation = 20.dp
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "选择播放线路",
                                                color = Color.White, fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { sourceDialog = false; playerPanel = "" },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Default.Close, null,
                                                    tint = Color(0xFFADB5C0), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Column(
                                            Modifier.fillMaxWidth().heightIn(max = 320.dp)
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            sourceOptions.forEachIndexed { sourceIndex, source ->
                                                val selected = sourceIndex == selectedSourceIndex
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().clickable {
                                                        // Route through the shared matcher. Matching episodes continue
                                                        // immediately; unmatched episodes enter explicit manual selection.
                                                        onSourceSelected(sourceIndex)
                                                        sourceDialog = false
                                                        playerPanel = ""
                                                        controlsVisible = true
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (selected) Color(0xFF293D38) else Color(0xFF2A2F38),
                                                    border = if (selected) androidx.compose.foundation.BorderStroke(
                                                        1.dp, Color(0xFF43B987)
                                                    ) else null
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                            Text(source.name, color = Color.White,
                                                                fontSize = 14.sp,
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text("${source.episodes.size} 集", color = Color(0xFF9EA8B5),
                                                                fontSize = 11.sp)
                                                        }
                                                        Icon(Icons.Default.ChevronRight, null,
                                                            tint = Color(0xFF8993A0), modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!embedded) {
                            Box {
                                TextButton(onClick = { playerPanel = if (playerPanel == "speed") "" else "speed" },
                                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                                    Text(if (temporaryBoost) "${boostSpeed}x" else "${speed}x",
                                        color = if (temporaryBoost) ModernAccent else Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                DropdownMenu(expanded = playerPanel == "speed",
                                    onDismissRequest = { playerPanel = "" },
                                    modifier = Modifier.background(Color(0xFF18212C)).width(316.dp)) {
                                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(Modifier.weight(1.15f)) {
                                            Text("常规倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).chunked(3).forEach { rates ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    rates.forEach { rate ->
                                                        TextButton(
                                                            onClick = {
                                                                speed = rate
                                                                playerPrefs.edit().putFloat("speed", rate).apply()
                                                                playerPanel = ""
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Text("${rate}x",
                                                                color = if (speed == rate) ModernAccent else Color.White,
                                                                style = MaterialTheme.typography.labelMedium)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Column(Modifier.weight(0.85f)) {
                                            Text("长按临时倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(2f, 3f, 4f).forEach { rate ->
                                                TextButton(
                                                    onClick = {
                                                        boostSpeed = rate
                                                        playerPrefs.edit().putFloat("boost_speed", rate).apply()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("${rate}x",
                                                        color = if (boostSpeed == rate) ModernAccent else Color.White,
                                                        style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Box {
                                IconButton(onClick = { playerPanel = if (playerPanel == "more") "" else "more" },
                                    modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "更多设置", tint = Color.White)
                                }
                                if (playerPanel == "more") {
                                Popup(
                                    onDismissRequest = { playerPanel = "" },
                                    popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                    properties = androidx.compose.ui.window.PopupProperties(
                                        focusable = true,
                                        dismissOnBackPress = true,
                                        dismissOnClickOutside = true
                                    )
                                ) {
                                    Surface(
                                        modifier = Modifier.widthIn(max = 286.dp).heightIn(max = 390.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF18212C)
                                    ) {
                                        Column(
                                            modifier = Modifier.verticalScroll(rememberScrollState())
                                        ) {
                                            if (playerPanel == "more") {
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "手机自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (autoNextEnabled) "当前集播放结束后，自动接着播放下一集" else "当前集播放结束后，停止播放",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = autoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                autoNextEnabled = !autoNextEnabled
                                                playerPrefs.edit().putBoolean("auto_next", autoNextEnabled).apply()
                                                if (!autoNextEnabled) { autoNextCancelled = true; autoNextCountdown = 0 }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "投屏自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (castAutoNextEnabled) "当前集播放结束后，投屏自动切换下一集" else "当前集播放结束后，投屏停留在本集",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = castAutoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                castAutoNextEnabled = !castAutoNextEnabled
                                                playerPrefs.edit().putBoolean("cast_auto_next", castAutoNextEnabled).apply()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "显示播放网速",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (showNetworkMonitor) "全屏时显示播放状态和最近分片速度" else "已隐藏播放状态和网速显示",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = showNetworkMonitor,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showNetworkMonitor = !showNetworkMonitor
                                                playerPrefs.edit().putBoolean("show_network_monitor", showNetworkMonitor).apply()
                                            }
                                        )
                                            }
                                        }
                                    }
                                }
                                }
                            }
                            }
                            if (!embedded) {
                                IconButton(onClick = onToggleOrientation, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "切换横竖屏", tint = Color.White)
                                }
                            }
                            IconButton(
                                onClick = {
                                    val ratio = videoAspectRatio ?: return@IconButton
                                    onToggleFullscreen(ratio > 1f)
                                },
                                modifier = Modifier.size(if (embedded) 36.dp else 38.dp)
                            ) {
                                Icon(
                                    if (embedded) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                                    contentDescription = if (embedded) "全屏播放" else "退出全屏",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResumeDialog && pendingResumePosition > 0L) {
        Dialog(
            onDismissRequest = {
                player.seekTo(0L)
                progressPrefs.edit().remove("progress_" + current.url).apply()
                player.play()
                showResumeDialog = false
                controlsVisible = true
            }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 20.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFFEAF3FF)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = ModernAccent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(13.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "继续上次播放？",
                                color = Color(0xFF202833),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "已为你保存上次观看进度",
                                color = Color(0xFF8792A0),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp),
                        color = Color(0xFFF5F8FC)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                current.name.ifBlank { "当前播放内容" },
                                color = Color(0xFF354253),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("上次看到", color = Color(0xFF8792A0), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    formatPlaybackTime(pendingResumePosition),
                                    color = ModernAccent,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                player.seekTo(0L)
                                progressPrefs.edit().remove("progress_" + current.url).apply()
                                player.play()
                                showResumeDialog = false
                                controlsVisible = true
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE3E8EF)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF687586))
                        ) {
                            Text("从头播放", fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = {
                                player.seekTo(pendingResumePosition)
                                player.play()
                                showResumeDialog = false
                                controlsVisible = true
                            },
                            modifier = Modifier.weight(1.35f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ModernAccent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("继续播放", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (downloadDialog && !offlineOnly) {
        ModalBottomSheet(
            onDismissRequest = { downloadDialog = false },
            containerColor = Color.White,
            contentColor = Color(0xFF20242B),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD7DDE5)) }
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("下载剧集", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, color = Color(0xFF20242B))
                        Text("选择需要加入离线下载的集数", style = MaterialTheme.typography.bodySmall,
                            color = ModernMuted)
                    }
                    TextButton(onClick = { episodeDescending = !episodeDescending }) {
                        Icon(Icons.Default.SwapVert, null, modifier = Modifier.size(18.dp), tint = ModernAccent)
                        Spacer(Modifier.width(4.dp))
                        Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                    }
                    IconButton(onClick = { downloadDialog = false }) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = ModernMuted)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF4F6F8)).clickable {
                            selectedDownloadUrls = if (selectedDownloadUrls.size == episodes.size) emptySet()
                                else episodes.map { it.url }.toSet()
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = episodes.isNotEmpty() && selectedDownloadUrls.size == episodes.size,
                        onCheckedChange = { checked ->
                            selectedDownloadUrls = if (checked) episodes.map { it.url }.toSet() else emptySet()
                        },
                        colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                    )
                    Text("全选", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${selectedDownloadUrls.size} / ${episodes.size} 集已选",
                        color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                }
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (if (episodeDescending) episodes.reversed() else episodes).forEach { ep ->
                        val selected = ep.url in selectedDownloadUrls
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedDownloadUrls = if (selected) selectedDownloadUrls - ep.url
                                        else selectedDownloadUrls + ep.url
                                }.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { checked ->
                                    selectedDownloadUrls = if (checked) selectedDownloadUrls + ep.url
                                        else selectedDownloadUrls - ep.url
                                },
                                colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                            )
                            Text(ep.name, color = Color(0xFF303844), modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) {
                                Text("已下载", color = Color(0xFF249B69),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        val orderedEpisodes = if (episodeDescending) episodes.reversed() else episodes
                        orderedEpisodes.filter { it.url in selectedDownloadUrls }.forEach(onDownload)
                        downloadDialog = false
                        selectedDownloadUrls = emptySet()
                    },
                    enabled = selectedDownloadUrls.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ModernAccent)
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("加入下载 · ${selectedDownloadUrls.size} 集", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
    if (dlnaDialog) {
        Dialog(onDismissRequest = { dlnaDialog = false }) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 18.dp
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("投屏到设备", style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold, color = Color(0xFF20242B))
                            Text("确保手机与电视连接同一 Wi-Fi", color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { dlnaDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", tint = ModernMuted)
                        }
                    }
                    if (dlnaSearching) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFFF4F6F8)).padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = ModernAccent)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("正在搜索附近设备", color = Color(0xFF303844), fontWeight = FontWeight.SemiBold)
                                Text("请稍候，正在扫描局域网", color = ModernMuted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (dlnaDevices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            dlnaDevices.forEach { device ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                        .background(Color(0xFFF4F6F8)).clickable {
                                            dlnaMessage = "正在连接：${device.name}"
                                            scope.launch {
                                                if (checkFeaturePermission("cast") != true) {
                                                    dlnaMessage = "当前账号暂无投屏权限，请先检查会员状态。"
                                                    dlnaDevices = emptyList()
                                                    return@launch
                                                }
                                                player.pause()
                                                player.playWhenReady = false
                                                activeDlnaDevice = device
                                            }
                                        }.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
                                            .background(Color(0xFFE7F0FC)),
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
                    } else if (!dlnaSearching && dlnaMessage.isBlank()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFF4F6F8)).padding(vertical = 24.dp, horizontal = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.TvOff, null, tint = Color(0xFF98A3B2), modifier = Modifier.size(34.dp))
                            Text("暂未发现可用设备", color = Color(0xFF344054), fontWeight = FontWeight.SemiBold)
                            Text("检查电视投屏功能和 Wi-Fi 连接后重试", color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                    if (dlnaMessage.isNotBlank()) {
                        Text(dlnaMessage, color = if (dlnaMessage.contains("失败") || dlnaMessage.contains("暂无")) Color(0xFFB54747) else ModernMuted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                dlnaSearching = true
                                dlnaDevices = emptyList()
                                val allowed = checkFeaturePermission("cast") == true
                                if (!allowed) {
                                    dlnaMessage = "当前账号暂无投屏权限，请先登录并检查会员状态。"
                                    dlnaSearching = false
                                    return@launch
                                }
                                dlnaMessage = ""
                                runCatching { DlnaRenderer.discover(context) }
                                    .onSuccess { dlnaDevices = it; if (it.isEmpty()) dlnaMessage = "未发现电视，请检查同一 Wi-Fi。" }
                                    .onFailure { dlnaMessage = it.message ?: "搜索失败" }
                                dlnaSearching = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        enabled = !dlnaSearching
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (dlnaSearching) "正在搜索…" else "重新搜索设备")
                    }
                }
            }
        }
    }
}

private fun formatWatchClock(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val remain = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, remain) else "%02d:%02d".format(minutes, remain)
}

private data class WatchHistoryEntry(
    val title: String, val poster: String, val episode: String, val url: String,
    val timestamp: Long, val movieId: Int = 0
)

private fun readWatchHistory(context: Context): List<WatchHistoryEntry> {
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
private fun formatEpochDate(epochSeconds: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        .format(java.util.Date(epochSeconds * 1000L))

private fun writeFavorite(context: Context, movie: Movie, saved: Boolean) {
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

private data class FavoriteSnapshot(val id: Int, val name: String, val poster: String, val remarks: String)

private fun readFavoriteSnapshots(context: Context): List<FavoriteSnapshot> {
    val fav = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    val meta = context.getSharedPreferences("favorite_meta", Context.MODE_PRIVATE)
    return fav.all.filterValues { it == true }.keys.mapNotNull { key ->
        val id = key.toIntOrNull() ?: return@mapNotNull null
        val parts = meta.getString(key, "").orEmpty().split('\t')
        FavoriteSnapshot(id, parts.getOrNull(0).orEmpty(), parts.getOrNull(1).orEmpty(), parts.getOrNull(2).orEmpty())
    }.sortedByDescending { it.id }
}


@Composable
private fun ModernProfile(
    scrollState: androidx.compose.foundation.ScrollState,
    onResumeHistory: (WatchHistoryEntry) -> Unit,
    onHistory: () -> Unit,
    onFavorites: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onCache: () -> Unit,
    onAnnouncements: () -> Unit,
    onMember: () -> Unit,
    onAbout: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val favoritePrefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var user by remember(context) { mutableStateOf(prefs.getString("username", "").orEmpty()) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "username") user = prefs.getString("username", "").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val memberPrefs = remember(context, user) { context.getSharedPreferences("member_cache", Context.MODE_PRIVATE) }
    var memberVip by remember(user) { mutableStateOf(memberPrefs.getBoolean("vip_$user", false)) }
    var memberGroup by remember(user) { mutableStateOf(memberPrefs.getString("group_$user", "").orEmpty()) }
    var memberType by remember(user) { mutableStateOf(memberPrefs.getString("type_$user", "vip").orEmpty()) }
    var memberVipExpires by remember(user) { mutableLongStateOf(memberPrefs.getLong("vip_expires_$user", 0L)) }
    var memberExperienceExpires by remember(user) { mutableLongStateOf(memberPrefs.getLong("experience_expires_$user", 0L)) }
    var memberLoading by remember(user) { mutableStateOf(false) }
    var noticeCount by remember { mutableIntStateOf(0) }
    val devicePrefs = remember(context) { context.getSharedPreferences("app_device", Context.MODE_PRIVATE) }
    val deviceKey = remember(context) {
        devicePrefs.getString("device_key", null) ?: run {
            val androidId = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty()
            val source = if (androidId.isNotBlank()) androidId + ":" + context.packageName else java.util.UUID.randomUUID().toString()
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
            val stableKey = digest.joinToString("") { byte -> "%02x".format(byte) }
            devicePrefs.edit().putString("device_key", stableKey).apply()
            stableKey
        }
    }
    var emailRegister by remember { mutableStateOf(true) }
    var appConfig by remember { mutableStateOf<AppConfigData?>(null) }
    LaunchedEffect(Unit) {
        appConfig = StartupDataCache.loadAppConfig(context)
        appConfig?.let {
            emailRegister = it.registrationEmailEnabled == 1 && it.cmsEmailRegistration == 1 && it.cmsPhoneRegistration != 1
        }
    }
    LaunchedEffect(user) {
        noticeCount = StartupDataCache.loadAnnouncements(context).size
        if (user.isNotBlank()) {
            memberLoading = true
            val memberData = StartupDataCache.loadMemberInfo(context, user)
            if (memberData == null && StartupDataCache.isSessionExpired(context)) {
                SecureSessionStore.remove(context, "session_token", "cookies")
                prefs.edit().remove("username").remove("nickname").apply()
                StartupDataCache.clearMemberInfo(context)
                user = ""
                memberVip = false
                memberGroup = ""
                memberType = "none"
                memberVipExpires = 0L
                memberExperienceExpires = 0L
                android.widget.Toast.makeText(context, "登录状态已失效，请重新登录", android.widget.Toast.LENGTH_LONG).show()
            } else if (memberData != null) {
                memberVip = memberData.isVip
                memberGroup = memberData.groupName.orEmpty()
                memberType = memberData.memberType
                memberVipExpires = memberData.vipExpiresAt
                memberExperienceExpires = memberData.experienceExpiresAt
                memberPrefs.edit().putBoolean("vip_$user", memberVip).putString("group_$user", memberGroup)
                    .putString("type_$user", memberType).putLong("expires_$user", memberData.expiresAt)
                    .putLong("vip_expires_$user", memberVipExpires).putLong("experience_expires_$user", memberExperienceExpires)
                    .putLong("sync_$user", System.currentTimeMillis()).apply()
            }
            memberLoading = false
        }
    }
    val historyCount = readWatchHistory(context).size
    val downloads = OfflineDownloads.entries
    val favoriteCount = favoritePrefs.all.values.count { it == true }
    var cardCode by remember { mutableStateOf("") }
    var redeemMessage by remember { mutableStateOf("") }
    var redeemLoading by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    val registrationAvailable = appConfig?.let { config ->
        config.registrationEnabled == 1 &&
            config.cmsRegistrationOpen == 1 &&
            config.cmsUserStatus == 1 &&
            ((config.registrationEmailEnabled == 1 && config.cmsEmailRegistration == 1 && config.cmsPhoneRegistration != 1) ||
                config.registrationUsernameEnabled == 1)
    } == true
    LaunchedEffect(registrationAvailable, appConfig) {
        if (appConfig != null && !registrationAvailable) register = false
    }
    var forgotPassword by remember { mutableStateOf(false) }
    var resetAccount by remember { mutableStateOf("") }
    var resetCode by remember { mutableStateOf("") }
    var resetNewPassword by remember { mutableStateOf("") }
    var resetConfirmPassword by remember { mutableStateOf("") }
    var sendingResetCode by remember { mutableStateOf(false) }
    var resetCodeCooldown by remember { mutableIntStateOf(0) }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var sendingCode by remember { mutableStateOf(false) }
    var codeCooldown by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(codeCooldown) {
        if (codeCooldown > 0) {
            delay(1000)
            codeCooldown = (codeCooldown - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(resetCodeCooldown) {
        if (resetCodeCooldown > 0) {
            delay(1000)
            resetCodeCooldown = (resetCodeCooldown - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(message) {
        if (message.isNotBlank()) {
            delay(3200)
            message = ""
        }
    }
    if (user.isNotBlank()) {
    val memberTier = resolveMemberTier(memberType, memberVip)
    val watchHistory = readWatchHistory(context)
    val recentWatch = watchHistory.firstOrNull()
    val recentProgress = recentWatch?.let {
        context.getSharedPreferences("play_progress", Context.MODE_PRIVATE).getLong("progress_" + it.url, 0L)
    } ?: 0L
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F7F9))
            .verticalScroll(scrollState).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("我的", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .then(if (memberTier != MemberTier.NONE) Modifier
                        .border(1.5.dp, Brush.linearGradient(
                            if (memberTier == MemberTier.SVIP)
                                listOf(Color(0xFF17665B), Color(0xFFBCE8D8), Color(0xFF8CCFC0))
                            else listOf(Color(0xFFB77B1C), Color(0xFFFFE7A6), Color(0xFFC38A2A))
                        ), RoundedCornerShape(20.dp))
                        .drawWithContent {
                            val glowCenter = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.12f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    if (memberTier == MemberTier.SVIP)
                                        listOf(Color(0x22388A83), Color.Transparent)
                                    else listOf(Color(0x22D39A31), Color.Transparent),
                                    center = glowCenter, radius = size.width * 0.62f
                                ),
                                radius = size.width * 0.62f, center = glowCenter
                            )
                            drawContent()
                        } else Modifier)
                    .padding(12.dp)
            ) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onSettings).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                val vipAppearance = memberTier != MemberTier.NONE
                val vipAvatarStyleEnabled = (appConfig?.vipAvatarEnabled ?: 1) == 1
                val svipAppearance = memberTier == MemberTier.SVIP
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(50)).background(
                    if (svipAppearance) Color(0xFFE0F2EC) else if (vipAppearance) Color(0xFFFFE8B8) else Color(0xFFE7F0FA)
                ), contentAlignment = Alignment.Center) {
                    if (vipAppearance) {
                        MemberAppIconAvatar(
                            isVip = vipAppearance && vipAvatarStyleEnabled,
                            isSvip = svipAppearance && vipAvatarStyleEnabled,
                            modifier = Modifier.size(54.dp)
                        )
                    } else {
                        Text(prefs.getString("nickname", "").orEmpty().ifBlank { user }.take(1),
                            color = ModernAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(prefs.getString("nickname", "").orEmpty().ifBlank { user },
                            color = if (!vipAppearance) Color(0xFF1D2735) else if (svipAppearance) Color(0xFF286B5B) else Color(0xFFB77B1C),
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val memberBadgeText = when {
                            memberLoading -> "同步中"
                            memberTier == MemberTier.VIP -> "VIP会员"
                            memberTier == MemberTier.SVIP -> "SVIP会员"
                            memberType == "expired" -> "已过期"
                            else -> "普通用户"
                        }
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                                .background(when {
                                    memberTier == MemberTier.VIP -> Color(0xFFFFE8B8)
                                    memberTier == MemberTier.SVIP -> Color(0xFFE0F2EC)
                                    else -> Color(0xFFEFF2F6)
                                }).padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (memberTier != MemberTier.NONE) {
                                Icon(Icons.Default.Star, contentDescription = null,
                                    tint = if (memberTier == MemberTier.VIP) Color(0xFF9A6818) else Color(0xFF397A67),
                                    modifier = Modifier.size(12.dp))
                            }
                            Text(memberBadgeText,
                                color = when {
                                    memberTier == MemberTier.VIP -> Color(0xFF9A6818)
                                    memberTier == MemberTier.SVIP -> Color(0xFF397A67)
                                    memberType == "expired" -> Color(0xFF9A6A35)
                                    else -> Color(0xFF687587)
                                },
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text("账号 $user · 点击管理账号", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3))
            }
            }
            HorizontalDivider(color = Color(0xFFF0F2F5), modifier = Modifier.padding(horizontal = 4.dp))
            MemberTierSurface(
                tier = memberTier,
                modifier = Modifier.fillMaxWidth().padding(12.dp).clickable(onClick = onMember),
                cornerRadius = 14.dp
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                            .background(
                                when (memberTier) {
                                    MemberTier.SVIP -> Color(0xFF1D5147)
                                    MemberTier.VIP -> Color(0xFF65451C)
                                    MemberTier.NONE -> Color.White
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Star,
                            null,
                            tint = when (memberTier) {
                                MemberTier.SVIP -> Color(0xFFD5F0E6)
                                MemberTier.VIP -> Color(0xFFFFD36E)
                                MemberTier.NONE -> ModernAccent
                            }
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            when {
                                memberLoading -> "同步中"
                                memberTier == MemberTier.VIP -> "VIP 会员"
                                memberTier == MemberTier.SVIP -> "SVIP 会员"
                                memberType == "expired" -> "会员已过期"
                                else -> "普通用户"
                            },
                            color = when (memberTier) {
                                MemberTier.SVIP -> Color(0xFFD5F0E6)
                                MemberTier.VIP -> Color(0xFFFFE3A0)
                                MemberTier.NONE -> ModernAccent
                            },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            when {
                                memberLoading -> "正在获取最新会员信息"
                                memberTier == MemberTier.VIP -> if (memberExperienceExpires > 0L) "VIP 有效期至 " + formatEpochDate(memberExperienceExpires) else "VIP 权益已生效"
                                memberTier == MemberTier.SVIP -> "SVIP" + if (memberVipExpires > 0L) " · 至 " + formatEpochDate(memberVipExpires) else ""
                                memberType == "expired" -> "会员已过期，可兑换卡密续期"
                                else -> "兑换卡密即可开通会员"
                            },
                            color = if (memberTier != MemberTier.NONE) Color(0xFFB9CDDC) else ModernMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        if (memberTier != MemberTier.NONE) "续期 / 兑换" else "兑换会员",
                        color = when (memberTier) {
                            MemberTier.SVIP -> Color(0xFFC5E8D9)
                            MemberTier.VIP -> Color(0xFFFFD98C)
                            MemberTier.NONE -> ModernAccent
                        },
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileTile(Icons.Default.History, historyCount.toString(), "历史", onHistory, Modifier.weight(1f))
            ProfileTile(Icons.Default.FavoriteBorder, favoriteCount.toString(), "收藏", onFavorites, Modifier.weight(1f))
            ProfileTile(Icons.Default.Download, downloads.size.toString(), "下载", onDownloads, Modifier.weight(1f))
            ProfileTile(Icons.Default.Campaign, noticeCount.toString(), "公告", onAnnouncements, Modifier.weight(1f))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("继续观看", color = Color(0xFF202B39), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (historyCount > 0) TextButton(onClick = onHistory, contentPadding = PaddingValues(0.dp)) { Text("全部", color = ModernAccent) }
            }
            if (recentWatch == null) {
                Text("还没有观看记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onResumeHistory(recentWatch) },
                    verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(posterUrl(recentWatch.poster), recentWatch.title,
                        Modifier.size(58.dp, 78.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(recentWatch.title, color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(recentWatch.episode.ifBlank { "继续播放" }, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                        Text(if (recentProgress > 0L) "看到 " + formatWatchClock(recentProgress) else "点击继续播放",
                            color = ModernAccent, style = MaterialTheme.typography.labelMedium)
                    }
                    Icon(Icons.Default.PlayCircle, null, tint = ModernAccent)
                }
                val historyRail = watchHistory.drop(1).distinctBy { it.title.ifBlank { it.url } }.take(8)
                if (historyRail.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(historyRail, key = { it.url }) { item ->
                            Column(Modifier.width(72.dp).clickable { onResumeHistory(item) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box {
                                    AsyncImage(posterUrl(item.poster), item.title,
                                        Modifier.size(72.dp, 100.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                                    Text(item.episode.ifBlank { java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault()).format(java.util.Date(item.timestamp)) },
                                        color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x99000000)).padding(horizontal = 4.dp, vertical = 2.dp))
                                }
                                Text(item.title, color = Color(0xFF202B39), style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
            .padding(horizontal = 16.dp, vertical = 7.dp)) {
            Text("其他功能", color = Color(0xFF202B39), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            ProfileSettingRow(Icons.Default.Campaign, "公告中心", if (noticeCount > 0) "有 $noticeCount 条可查看公告" else "查看站点公告", onAnnouncements)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Security, "账号与安全", "个人资料、邮箱与密码管理", onSettings)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.CleaningServices, "缓存管理", "查看占用空间并清理过期缓存", onCache)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Info, "关于", "版本信息与应用说明", onAbout)
        }
        Spacer(Modifier.height(12.dp))
    }
    } else {
            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color(0xFF20242B), unfocusedTextColor = Color(0xFF20242B),
                focusedLabelColor = ModernAccent, unfocusedLabelColor = ModernMuted,
                focusedBorderColor = ModernAccent, unfocusedBorderColor = Color(0xFFD8DEE8),
                cursorColor = ModernAccent, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
            )
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFEAF3FF), Color.White))).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                if (forgotPassword) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { forgotPassword = false; message = "" }) {
                            Icon(Icons.Default.ArrowBack, "返回登录", tint = Color(0xFF52647A))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("找回密码", color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                            Text("通过账号绑定邮箱验证身份", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    OutlinedTextField(resetAccount, { resetAccount = it }, Modifier.fillMaxWidth(),
                        label = { Text("用户名或邮箱") }, singleLine = true, shape = RoundedCornerShape(13.dp), colors = fieldColors)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(resetCode, { resetCode = it }, Modifier.weight(1f),
                            label = { Text("邮箱验证码") }, singleLine = true, shape = RoundedCornerShape(13.dp), colors = fieldColors)
                        OutlinedButton(onClick = {
                            if (resetAccount.isBlank()) message = "请先输入用户名或邮箱"
                            else {
                                sendingResetCode = true
                                scope.launch {
                                    val config = StartupDataCache.loadAppConfig(context, force = true)
                                        ?: StartupDataCache.cachedAppConfig(context)
                                    val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                    runCatching { CmsClient.api.sendPasswordResetCode(resetAccount.trim()) }
                                        .onSuccess { response ->
                                            val body = response.body()
                                            val errorBodyText = runCatching { response.errorBody()?.string() }.getOrNull()
                                            val errorText = body?.msg ?: errorBodyText
                                            message = if (response.isSuccessful && body?.code == 1) {
                                                body.msg ?: "请求已受理；如果账号已绑定邮箱，请留意邮箱。"
                                            } else {
                                                body?.msg ?: safeRegistrationErrorMessage(errorBodyText)
                                                    ?: "验证码发送失败，请稍后重试。"
                                            }
                                            resetCodeCooldown = when {
                                                response.isSuccessful && body?.code == 1 -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                                (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                                else -> serverSendRateLimitCooldown(errorText, wait)
                                            }
                                        }.onFailure { message = it.message ?: "验证码发送失败" }
                                    sendingResetCode = false
                                }
                            }
                        }, enabled = !sendingResetCode && resetCodeCooldown == 0 && !loading,
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color(0xFF315E8A),
                                disabledContentColor = Color(0xFF52647A),
                                containerColor = Color(0xFFEAF1FA)
                            )) {
                            Text(when { sendingResetCode -> "发送中"; resetCodeCooldown > 0 -> "${resetCodeCooldown}s"; else -> "获取验证码" },
                                color = Color(0xFF315E8A), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedTextField(resetNewPassword, { resetNewPassword = it }, Modifier.fillMaxWidth(),
                        label = { Text("新密码（至少6位）") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(13.dp), colors = fieldColors)
                    OutlinedTextField(resetConfirmPassword, { resetConfirmPassword = it }, Modifier.fillMaxWidth(),
                        label = { Text("确认新密码") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(13.dp), colors = fieldColors)
                    Button(onClick = {
                        when {
                            resetAccount.isBlank() || resetCode.isBlank() -> message = "请填写账号和邮箱验证码"
                            resetNewPassword.length < 6 -> message = "新密码至少需要6位"
                            resetNewPassword != resetConfirmPassword -> message = "两次输入的新密码不一致"
                            else -> {
                                loading = true
                                scope.launch {
                                    runCatching { CmsClient.api.resetPassword(resetAccount.trim(), resetCode.trim(), resetNewPassword, resetConfirmPassword) }
                                        .onSuccess { response ->
                                            val body = response.body()
                                            if (response.isSuccessful && body?.code == 1) {
                                                message = body.msg ?: "密码重置成功，请使用新密码登录"
                                                name = resetAccount.trim()
                                                password = ""; resetCode = ""; resetNewPassword = ""; resetConfirmPassword = ""
                                                forgotPassword = false; register = false
                                            } else message = body?.msg ?: "密码重置失败，请检查验证码"
                                        }.onFailure { message = it.message ?: "网络请求失败" }
                                    loading = false
                                }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !loading, shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF242424), contentColor = Color.White)) {
                        if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("确认重置密码")
                    }
                    TextButton(onClick = { forgotPassword = false; message = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("想起密码了？返回登录", color = Color(0xFF666666))
                    }
                    // Forgot-password feedback must be rendered in this branch too;
                    // the login/register toast below is outside this branch.
                    if (message.isNotBlank()) {
                        val isSuccess = listOf("成功", "已发送", "请查收").any { message.contains(it) }
                        val isWarning = listOf("频繁", "请先", "请填写", "不正确", "至少", "不一致").any { message.contains(it) }
                        Popup(alignment = Alignment.BottomCenter, properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
                            AnimatedVisibility(
                                visible = message.isNotBlank(),
                                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 }
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 22.dp, vertical = 28.dp)
                                        .shadow(14.dp, RoundedCornerShape(18.dp))
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.White)
                                        .border(1.dp, Color(0xFFE9EDF3), RoundedCornerShape(18.dp))
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        Modifier.size(28.dp).clip(RoundedCornerShape(50))
                                            .background(if (isSuccess) Color(0xFFE8F7EF) else if (isWarning) Color(0xFFFFF4E5) else Color(0xFFFFECEC)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (isSuccess) Icons.Default.Check else if (isWarning) Icons.Default.Info else Icons.Default.ErrorOutline,
                                            null,
                                            tint = if (isSuccess) Color(0xFF239B62) else if (isWarning) Color(0xFFCE8A28) else Color(0xFFD65353),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Text(message, color = Color(0xFF263445), style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium, modifier = Modifier.widthIn(max = 290.dp))
                                }
                            }
                        }
                    }
                } else {
                if (registrationAvailable) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFFF1F4F8)).padding(4.dp)) {
                        listOf(false to "账号登录", true to "注册账号").forEach { (isRegister, label) ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (register == isRegister) Color.White else Color.Transparent)
                                .clickable {
                                    register = isRegister
                                    message = ""
                                    if (register) emailRegister = appConfig?.registrationEmailEnabled == 1 &&
                                        appConfig?.cmsEmailRegistration == 1 && appConfig?.cmsPhoneRegistration != 1
                                }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(label, color = if (register == isRegister) ModernAccent else ModernMuted,
                                    fontWeight = if (register == isRegister) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFEAF2FD)),
                        contentAlignment = Alignment.Center) {
                        Icon(if (register) Icons.Default.PersonAddAlt1 else Icons.Default.AccountCircle, null,
                            tint = ModernAccent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text(if (register) "创建会员账号" else "欢迎回来", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                        Text(if (register) "填写信息，开启观影体验" else "登录账号，同步会员与观影记录",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(if (register) "用户名" else "用户名或邮箱") },
                    leadingIcon = { Icon(Icons.Default.PersonOutline, null, tint = Color(0xFF8292A7)) },
                    singleLine = true, shape = RoundedCornerShape(13.dp), colors = fieldColors)
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                    leadingIcon = { Icon(Icons.Default.Lock, null, tint = Color(0xFF8292A7)) },
                    singleLine = true,
                    trailingIcon = { IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            if (showPassword) "隐藏密码" else "显示密码")
                    } },
                    visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    shape = RoundedCornerShape(13.dp), colors = fieldColors)
                if (register) OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(),
                    label = { Text("确认密码") },
                    leadingIcon = { Icon(Icons.Default.Lock, null, tint = Color(0xFF8292A7)) },
                    singleLine = true,
                    trailingIcon = { IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                        Icon(if (showConfirmPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, "切换密码显示")
                    } },
                    visualTransformation = if (showConfirmPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    shape = RoundedCornerShape(13.dp), colors = fieldColors)
                if (register) {
                    if (appConfig?.registrationEmailEnabled == 1 && appConfig?.registrationUsernameEnabled == 1 && appConfig?.cmsEmailRegistration == 1 && appConfig?.cmsPhoneRegistration != 1) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { emailRegister = !emailRegister; message = ""; emailCode = "" }) {
                                Text(if (emailRegister) "切换普通注册" else "切换邮箱验证码注册", color = ModernAccent)
                            }
                            Text(if (emailRegister) "邮箱验证模式" else "普通注册模式", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    } else if (appConfig?.registrationEmailEnabled != 1 && appConfig?.registrationUsernameEnabled == 1) {
                        emailRegister = false
                        Text("当前仅开放原账号注册", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    } else if (appConfig?.registrationEmailEnabled == 1 && appConfig?.cmsEmailRegistration != 1) {
                        Text("请先在 AppleCMS 后台启用邮箱验证码注册", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (emailRegister && appConfig?.registrationEmailEnabled == 1) {
                        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("邮箱地址") },
                            leadingIcon = { Icon(Icons.Default.MailOutline, null, tint = Color(0xFF8292A7)) },
                            singleLine = true, shape = RoundedCornerShape(13.dp), colors = fieldColors)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(emailCode, { emailCode = it }, Modifier.weight(1f), label = { Text("邮箱验证码") },
                                singleLine = true, colors = fieldColors)
                            OutlinedButton(
                                onClick = {
                                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) message = "请输入正确的邮箱地址"
                                    else {
                                        sendingCode = true
                                        scope.launch {
                                            val config = StartupDataCache.loadAppConfig(context, force = true)
                                                ?: StartupDataCache.cachedAppConfig(context)
                                            val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                            runCatching { CmsClient.api.sendRegistrationCode("email", email.trim(), name.trim()) }
                                                .onSuccess { response ->
                                                    val body = response.body()
                                                    val errorText = body?.msg ?: runCatching { response.errorBody()?.string() }.getOrNull()
                                                    message = body?.msg ?: "验证码发送请求失败"
                                                    codeCooldown = when {
                                                        response.isSuccessful && body?.code == 1 -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                                        (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                                        else -> serverSendRateLimitCooldown(errorText, wait)
                                                    }
                                                }
                                                .onFailure { message = it.message ?: "验证码发送失败" }
                                            sendingCode = false
                                        }
                                    }
                                },
                                enabled = !sendingCode && codeCooldown == 0 && !loading,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color(0xFF315E8A),
                                    disabledContentColor = Color(0xFF52647A),
                                    containerColor = Color(0xFFEAF1FA)
                                )
                            ) {
                                Text(when { sendingCode -> "发送中"; codeCooldown > 0 -> "${codeCooldown}s"; else -> "获取验证码" },
                                    color = Color(0xFF315E8A), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (!register && appConfig?.passwordResetEnabled != 0) {
                    TextButton(onClick = { forgotPassword = true; resetAccount = name; resetCode = ""; resetNewPassword = ""; resetConfirmPassword = ""; message = "" },
                        modifier = Modifier.align(Alignment.End), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                        Text("忘记密码？", color = Color(0xFF666666), fontWeight = FontWeight.Medium)
                    }
                }
                Button(onClick = {
                    if (name.isBlank() || password.isBlank() || (register && password != confirm)) message = "请检查账号和密码"
                    else if (register && !registrationAvailable) message = "当前暂不支持注册"
                    else if (register && emailRegister && (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() || emailCode.isBlank())) message = "请填写邮箱和验证码"
                    else {
                        loading = true
                        scope.launch {
                            runCatching {
                                if (register) {
                                    val gate = CmsClient.api.checkRegistration(deviceKey, if (emailRegister) "email" else "username")
                                    if (!gate.isSuccessful || gate.body()?.code != 1) {
                                        val gateErrorBody = runCatching { gate.errorBody()?.string() }.getOrNull()
                                        val gateMessage = gate.body()?.msg
                                            ?: safeRegistrationErrorMessage(gateErrorBody)
                                            ?: "当前设备暂不能注册"
                                        throw IllegalStateException(gateMessage)
                                    }
                                }
                                if (register && emailRegister) CmsClient.api.registerByEmail(name.trim(), password, confirm, email.trim(), emailCode.trim(), deviceKey)
                                else if (register) CmsClient.api.register(name.trim(), password, confirm, deviceKey)
                                else CmsClient.api.login(name.trim(), password)
                            }.onSuccess { response ->
                                val body = response.body()
                                if (response.isSuccessful && body?.code == 1) {
                                    if (register) {
                                        val loginResult = runCatching { CmsClient.api.login(name.trim(), password) }.getOrNull()
                                        if (loginResult?.isSuccessful == true && loginResult.body()?.code == 1) {
                                            val sessionResult = runCatching { CmsClient.api.sessionStart(android.os.Build.MODEL) }.getOrNull()
                                            val sessionToken = sessionResult?.body()?.data?.token.orEmpty()
                                            if (sessionResult?.isSuccessful != true || sessionResult?.body()?.code != 1 || sessionToken.isBlank()) {
                                                message = sessionResult?.body()?.msg ?: "登录会话创建失败，请重试"
                                            } else {
                                                SecureSessionStore.put(context, "session_token", sessionToken)
                                            runCatching { CmsClient.api.trackEvent("active") }
                                                StartupDataCache.clearMemberInfo(context)
                                                val registeredProfile = runCatching { CmsClient.api.memberInfo(System.currentTimeMillis()).data }.getOrNull()
                                                prefs.edit()
                                                    .putString("username", registeredProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim())
                                                    .putString("nickname", registeredProfile?.nickname.orEmpty())
                                                    .apply()
                                                user = registeredProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim()
                                                val complete = runCatching { CmsClient.api.registrationComplete(deviceKey, android.os.Build.MODEL) }.getOrNull()
                                                val completeBody = complete?.body()
                                                message = if (complete?.isSuccessful == true && completeBody?.code == 1) {
                                                    completeBody.msg ?: "注册成功，已自动登录"
                                                } else "注册成功，已自动登录；设备或奖励信息同步失败，请重新进入会员中心"
                                                password = ""; confirm = ""; emailCode = ""
                                            }
                                        } else message = "注册成功，请使用新账号登录"
                                    } else {
                                        // Create the independent server session after AppleCMS validates the password.
                                        val sessionResult = runCatching { CmsClient.api.sessionStart(android.os.Build.MODEL) }.getOrNull()
                                        val sessionToken = sessionResult?.body()?.data?.token.orEmpty()
                                        if (sessionResult?.isSuccessful != true || sessionResult?.body()?.code != 1 || sessionToken.isBlank()) {
                                            message = sessionResult?.body()?.msg ?: "登录会话创建失败，请重试"
                                        } else {
                                            SecureSessionStore.put(context, "session_token", sessionToken)
                                            runCatching { CmsClient.api.trackEvent("active") }
                                                StartupDataCache.clearMemberInfo(context)
                                            val loginProfile = runCatching { CmsClient.api.memberInfo(System.currentTimeMillis()).data }.getOrNull()
                                            val canonicalUsername = loginProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim()
                                            prefs.edit()
                                                .putString("username", canonicalUsername)
                                                .putString("nickname", loginProfile?.nickname.orEmpty())
                                                .apply()
                                            user = canonicalUsername
                                            message = "登录成功"
                                            password = ""
                                        }
                                    }
                                } else if (!register && response.isSuccessful) {
                                    // 登录凭据错误统一提示，避免暴露账号是否存在，也不直接透传 CMS 的内部错误文案。
                                    message = "账号或密码不正确，请重新输入。"
                                } else if (!response.isSuccessful) {
                                    val registrationError = if (register && emailRegister) {
                                        safeRegistrationErrorMessage(
                                            runCatching { response.errorBody()?.string() }.getOrNull()
                                        )
                                    } else null
                                    message = when {
                                        !register -> "账号或密码不正确，请重新输入。"
                                        registrationError != null -> registrationError
                                        response.code() in 400..499 -> "注册信息无效，请检查邮箱、验证码和账号信息。"
                                        else -> "服务器暂时无法响应，请稍后再试。"
                                    }
                                } else {
                                    message = body?.msg ?: "服务器暂时无法响应，请稍后再试。"
                                }
                            }.onFailure { error ->
                                val detail = error.message?.trim()
                                message = when {
                                    error is java.net.SocketTimeoutException ||
                                        error is java.net.UnknownHostException ||
                                        error is java.io.IOException -> "网络连接较慢，请稍后重试。"
                                    register && !detail.isNullOrBlank() -> {
                                        val safeDetail = safeRegistrationErrorMessage(
                                            runCatching { org.json.JSONObject().put("msg", detail).toString() }.getOrNull()
                                        )
                                        safeDetail ?: "服务器暂时无法响应，请稍后再试。"
                                    }
                                    else -> "服务器暂时无法响应，请稍后再试。"
                                }
                            }
                            loading = false
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !loading, shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF242424), contentColor = Color.White)) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text(if (register) "注册" else "登录")
                }
                // All account-flow feedback uses one floating bottom toast instead of inline text.
                if (message.isNotBlank()) {
                    val isSuccess = listOf("成功", "已发送", "请查收").any { message.contains(it) }
                    val isWarning = listOf("频繁", "请先", "请填写", "不正确", "至少", "不一致").any { message.contains(it) }
                    Popup(alignment = Alignment.BottomCenter, properties = androidx.compose.ui.window.PopupProperties(focusable = false)) {
                        AnimatedVisibility(
                            visible = message.isNotBlank(),
                            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 2 }
                        ) {
                            Row(
                                Modifier.padding(horizontal = 22.dp, vertical = 28.dp)
                                    .shadow(14.dp, RoundedCornerShape(18.dp))
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color(0xFFE9EDF3), RoundedCornerShape(18.dp))
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    Modifier.size(28.dp).clip(RoundedCornerShape(50))
                                        .background(if (isSuccess) Color(0xFFE8F7EF) else if (isWarning) Color(0xFFFFF4E5) else Color(0xFFFFECEC)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (isSuccess) Icons.Default.Check else if (isWarning) Icons.Default.Info else Icons.Default.ErrorOutline,
                                        null,
                                        tint = if (isSuccess) Color(0xFF239B62) else if (isWarning) Color(0xFFCE8A28) else Color(0xFFD65353),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Text(message, color = Color(0xFF263445), style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium, modifier = Modifier.widthIn(max = 290.dp))
                            }
                        }
                    }
                }
                }
            }
        }
    }

@Composable
private fun ModernMemberPage(scrollState: androidx.compose.foundation.ScrollState, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val user = prefs.getString("username", "").orEmpty()
    val memberPrefs = remember(context) { context.getSharedPreferences("member_cache", Context.MODE_PRIVATE) }
    var memberVip by remember { mutableStateOf(memberPrefs.getBoolean("vip_$user", false)) }
    var memberGroup by remember { mutableStateOf(memberPrefs.getString("group_$user", "").orEmpty()) }
    var memberType by remember { mutableStateOf(memberPrefs.getString("type_$user", "").orEmpty()) }
    var memberExpires by remember { mutableLongStateOf(memberPrefs.getLong("expires_$user", 0L)) }
    var memberVipExpires by remember { mutableLongStateOf(memberPrefs.getLong("vip_expires_$user", 0L)) }
    var memberExperienceExpires by remember { mutableLongStateOf(memberPrefs.getLong("experience_expires_$user", 0L)) }
    var memberLoading by remember { mutableStateOf(true) }
    var cardCode by remember { mutableStateOf("") }
    var redeemMessage by remember { mutableStateOf("") }
    var redeemLoading by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf<List<RedeemRecord>>(emptyList()) }
    val scope = rememberCoroutineScope()
    fun cacheMember() {
        memberPrefs.edit().putBoolean("vip_$user", memberVip).putString("group_$user", memberGroup)
            .putString("type_$user", memberType).putLong("expires_$user", memberExpires)
            .putLong("vip_expires_$user", memberVipExpires).putLong("experience_expires_$user", memberExperienceExpires)
            .putLong("sync_$user", System.currentTimeMillis()).apply()
    }
    LaunchedEffect(Unit) {
        memberLoading = true
        val member = StartupDataCache.loadMemberInfo(context, user)
        if (member != null) {
            memberVip = member.isVip
            memberGroup = member.groupName
            memberType = member.memberType
            memberExpires = member.expiresAt
            memberVipExpires = member.vipExpiresAt
            memberExperienceExpires = member.experienceExpiresAt
            cacheMember()
        }
        runCatching { CmsClient.api.redeemHistory() }.onSuccess { records = it.data }
        memberLoading = false
    }
    Column(
        Modifier.fillMaxSize().background(ModernBg).verticalScroll(scrollState).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF20242B)) }
            Text("会员中心", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        val memberCardSweep = rememberInfiniteTransition(label = "premium-member-card")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 5200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "premium-member-card-sweep"
            ).value
        val isExperienceMember = memberType == "experience"
        val hasPremiumMembership = memberVip || isExperienceMember
        val memberCardColors = when {
            isExperienceMember -> listOf(Color(0xFF49300F), Color(0xFF9D6C20), Color(0xFF5A3B13))
            memberVip -> listOf(
                Color(0xFF102D29), Color(0xFF17665B), Color(0xFF388A83),
                Color(0xFF6C9E9A), Color(0xFF23483F)
            )
            else -> listOf(Color(0xFF17304A), Color(0xFF2C5278))
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(memberCardColors))
                .then(if (hasPremiumMembership) Modifier.background(
                    Brush.linearGradient(
                        colors = if (memberType == "experience") listOf(
                            Color.Transparent, Color(0x55FFF0B8), Color.Transparent
                        ) else listOf(
                            Color.Transparent, Color(0x558CCFC0), Color(0x338CCFC0), Color.Transparent
                        ),
                        start = androidx.compose.ui.geometry.Offset(-620f + 1320f * memberCardSweep, 0f),
                        end = androidx.compose.ui.geometry.Offset(-180f + 1320f * memberCardSweep, 520f)
                    )
                ) else Modifier)
                .then(if (hasPremiumMembership) Modifier.border(
                    1.5.dp,
                    Brush.linearGradient(
                        if (memberType == "experience") listOf(Color(0xFFFFE7A6), Color(0xFFB77B1C), Color(0xFFFFE7A6))
                        else listOf(Color(0xFFBCE8D8), Color(0xFF4F9D89), Color(0xFF8CCFC0), Color(0xFF397A67), Color(0xFFBCE8D8))
                    ),
                    RoundedCornerShape(22.dp)
                ) else Modifier)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                if (hasPremiumMembership) {
                    Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                        MemberAppIconAvatar(
                            isVip = true,
                            isSvip = !isExperienceMember,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(when {
                        memberLoading -> "正在同步"
                        memberType == "experience" -> "VIP会员"
                        memberVip -> "SVIP会员"
                        memberType == "expired" -> "会员已过期"
                        else -> "普通用户"
                    }, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
                    if (hasPremiumMembership) Text(if (isExperienceMember) "ROYAL GOLD  ·  PREMIUM" else "AURORA  ·  ELITE",
                        color = if (isExperienceMember) Color(0xFFFFD77D) else Color(0xFFC5E8D9),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            Text(when {
                memberLoading -> "正在获取会员信息"
                memberType == "experience" -> "VIP 会员权益已生效"
                memberVip -> "SVIP 高级会员权益已生效"
                memberType == "expired" -> "会员已过期"
                else -> "普通用户 · 兑换卡密后可开通会员"
            }, color = Color(0xFFD5F0E6), style = MaterialTheme.typography.bodySmall)
            if (memberType == "vip" && memberVipExpires > 0L) Text("SVIP 有效期至 " + formatEpochDate(memberVipExpires), color = Color(0xFFC5E8D9), style = MaterialTheme.typography.bodySmall)
            if (memberType == "experience" && memberExperienceExpires > 0L) Text("VIP 有效期至 " + formatEpochDate(memberExperienceExpires), color = Color(0xFFE7C77F), style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("卡密兑换", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = cardCode,
                onValueChange = { cardCode = it.uppercase() },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = Color(0xFF17243A),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                ),
                label = {
                    Text("会员卡密 / VIP 体验卡密", color = Color(0xFF52647B), fontWeight = FontWeight.Medium)
                },
                placeholder = { Text("请输入卡密", color = Color(0xFF9AA6B5)) },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF5279D8))
                },
                trailingIcon = {
                    if (cardCode.isNotEmpty()) {
                        IconButton(onClick = { cardCode = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "清空卡密", tint = Color(0xFF7B8798))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color(0xFF17243A),
                    unfocusedTextColor = Color(0xFF17243A),
                    cursorColor = Color(0xFF5279D8),
                    focusedBorderColor = Color(0xFF5279D8),
                    unfocusedBorderColor = Color(0xFFD8E0EA),
                    focusedLabelColor = Color(0xFF5279D8),
                    unfocusedLabelColor = Color(0xFF718096),
                    focusedContainerColor = Color(0xFFF9FBFF),
                    unfocusedContainerColor = Color(0xFFF9FBFF)
                )
            )
            Button(onClick = {
                if (cardCode.isBlank()) redeemMessage = "请先输入卡密" else {
                    redeemLoading = true
                    scope.launch {
                        runCatching { CmsClient.api.redeemCard(cardCode.trim()) }.onSuccess { response ->
                            val body = response.body()
                            if (response.isSuccessful && body?.code == 1) {
                                redeemMessage = body.msg ?: "兑换成功"
                                cardCode = ""
                                runCatching { StartupDataCache.loadMemberInfo(context, user, force = true) }.onSuccess { member ->
                                    if (member != null) {
                                        memberVip = member.isVip
                                        memberGroup = member.groupName
                                        memberType = member.memberType
                                        memberExpires = member.expiresAt
                                        memberVipExpires = member.vipExpiresAt
                                        memberExperienceExpires = member.experienceExpiresAt
                                        cacheMember()
                                    }
                                }
                                runCatching { CmsClient.api.redeemHistory() }.onSuccess { records = it.data }
                            } else redeemMessage = body?.msg ?: "兑换失败"
                        }.onFailure { redeemMessage = it.message ?: "网络请求失败" }
                        redeemLoading = false
                    }
                }
            }, modifier = Modifier.fillMaxWidth().height(48.dp), enabled = !redeemLoading, shape = RoundedCornerShape(12.dp)) {
                if (redeemLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("立即兑换")
            }
            if (redeemMessage.isNotBlank()) Text(redeemMessage, color = ModernAccent, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("兑换记录", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            if (records.isEmpty()) Text(if (memberLoading) "正在读取" else "暂无兑换记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            records.take(8).forEach { record ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text((if (record.cardType == "experience") "VIP 体验卡" else "SVIP 卡") + " · " + record.days + " 天", color = Color(0xFF34465C), style = MaterialTheme.typography.bodySmall)
                    Text(formatEpochDate(record.createdAt), color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ModernFavoritesPage(listState: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit, onOpen: (Movie) -> Unit) {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(readFavoriteSnapshots(context)) }
    var loadingIds by remember { mutableStateOf(saved.filter { it.name.isBlank() }.map { it.id }.toSet()) }
    LaunchedEffect(Unit) {
        saved.filter { it.name.isBlank() }.forEach { snapshot ->
            val movie = runCatching { CmsClient.api.detail(ids = snapshot.id).list.firstOrNull() }.getOrNull()
            if (movie != null) writeFavorite(context, movie, true)
            loadingIds = loadingIds - snapshot.id
        }
        saved = readFavoriteSnapshots(context)
        loadingIds = emptySet()
    }
    Column(Modifier.fillMaxSize().background(ModernBg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF20242B)) }
            Text("我的收藏", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color.White).padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = ModernAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "每个账号最多收藏 200 部影片。超过 200 部时，系统将自动删除收藏时间最早的一部，为新收藏腾出位置。",
                color = ModernMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (saved.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("还没有收藏", color = ModernMuted) }
        } else {
            LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(saved, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                            .clickable {
                                onOpen(Movie(vodId = item.id, vodName = item.name.ifBlank { "影片" }, vodPic = item.poster.ifBlank { null }, vodRemarks = item.remarks.ifBlank { null }))
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(posterUrl(item.poster), item.name, Modifier.size(58.dp, 78.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.name.ifBlank { if (item.id in loadingIds) "正在读取" else "影片 " + item.id }, color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (item.remarks.isNotBlank()) Text(item.remarks, color = ModernMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            writeFavorite(context, Movie(vodId = item.id, vodName = item.name, vodPic = item.poster), false)
                            saved = readFavoriteSnapshots(context)
                        }) { Icon(Icons.Default.DeleteOutline, "取消收藏", tint = ModernMuted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernAboutPage(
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
 
@Composable
private fun ModernHistoryPage(listState: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit, onPlay: (WatchHistoryEntry) -> Unit) {
    val context = LocalContext.current
    val history = remember(context) { context.getSharedPreferences("play_history", Context.MODE_PRIVATE) }
    val progress = remember(context) { context.getSharedPreferences("play_progress", Context.MODE_PRIVATE) }
    var refresh by remember { mutableIntStateOf(0) }
    val records = remember(refresh) { readWatchHistory(context) }
    Column(Modifier.fillMaxSize().background(ModernBg).padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
            Text("观看历史", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (records.isNotEmpty()) TextButton(onClick = {
                history.edit().remove("items").remove("name").remove("url").apply()
                refresh++
            }) { Text("清空", color = ModernMuted) }
        }
        if (records.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无观看记录", color = ModernMuted)
        } else LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
            items(records, key = { it.url }) { record ->
                val watched = progress.getLong("progress_" + record.url, 0L)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                    .clickable { onPlay(record) }.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(posterUrl(record.poster), record.title, Modifier.size(62.dp, 86.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(record.title, color = Color(0xFF20242B), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(record.episode, color = ModernAccent, style = MaterialTheme.typography.labelMedium)
                        Text(if (watched > 0L) "已观看 ${formatPlaybackTime(watched)} · 点击续播" else "点击继续观看",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = {
                        val kept = records.filterNot { it.url == record.url }
                        history.edit().putString("items", kept.joinToString("\n") {
                            listOf(it.title, it.poster, it.episode, it.url, it.timestamp.toString(), it.movieId.toString()).joinToString("\t")
                        }).apply()
                        progress.edit().remove("progress_" + record.url).apply()
                        refresh++
                    }) { Icon(Icons.Default.DeleteOutline, "删除记录", tint = ModernMuted) }
                }
            }
        }
    }
}

@Composable
private fun ModernDownloads(listState: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit, onRetry: (DownloadEntry) -> Unit, onPlay: (PlayEpisode) -> Unit) {
    val context = LocalContext.current
    val entries = OfflineDownloads.entries
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var manageMode by remember { mutableStateOf(false) }
    var confirmDeleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var storageBytes by remember { mutableStateOf(OfflineDownloads.storageBytes()) }
    var downloadsPaused by remember { mutableStateOf(OfflineDownloads.isPausedByUser) }
    var parallelMenuExpanded by remember { mutableStateOf(false) }
    var maxParallelDownloads by remember { mutableIntStateOf(OfflineDownloads.maxParallelDownloads()) }
    LaunchedEffect(Unit) {
        var refreshCount = 0
        while (true) {
            OfflineDownloads.refreshProgress()
            if (refreshCount % 5 == 0) storageBytes = OfflineDownloads.storageBytes()
            refreshCount++
            delay(1000)
        }
    }
    LaunchedEffect(entries.map { it.id to it.state }) { storageBytes = OfflineDownloads.storageBytes() }
    Column(Modifier.fillMaxSize().background(ModernBg).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
            Text("离线下载", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(
                    onClick = { parallelMenuExpanded = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("同时下载", color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(3.dp))
                    Text(if (maxParallelDownloads < 0) "全部" else "$maxParallelDownloads", color = ModernAccent,
                        fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.ArrowDropDown, null, tint = ModernMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = parallelMenuExpanded,
                    onDismissRequest = { parallelMenuExpanded = false }
                ) {
                    listOf(1, 2, 3, 4, -1).forEach { count ->
                        DropdownMenuItem(
                            text = { Text(if (count < 0) "全部" else "$count 个") },
                            onClick = {
                                OfflineDownloads.setMaxParallelDownloads(context, count)
                                maxParallelDownloads = count
                                parallelMenuExpanded = false
                            },
                            trailingIcon = {
                                if (maxParallelDownloads == count) Icon(Icons.Default.Check, null, tint = ModernAccent)
                            }
                        )
                    }
                }
            }
            TextButton(onClick = {
                manageMode = !manageMode
                selectedIds = emptySet()
            }) { Text(if (manageMode) "完成" else "管理", color = ModernAccent) }
        }
        if (manageMode) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { selectedIds = entries.map { it.id }.toSet() }) { Text("全选") }
                TextButton(onClick = {
                    selectedIds = entries.map { it.id }.filterNot { it in selectedIds }.toSet()
                }) { Text("反选") }
                Text("已选 ${selectedIds.size} 项", color = ModernMuted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = { confirmDeleteIds = selectedIds }) {
                    Text("删除", color = Color(0xFFD14D54))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("下载完成后可直接离线观看", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                Text("本地占用约 " + OfflineDownloads.formatBytes(storageBytes),
                    color = ModernMuted, style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = {
                if (downloadsPaused) {
                    OfflineDownloads.resumeAll()
                } else {
                    OfflineDownloads.pauseAll()
                }
                downloadsPaused = OfflineDownloads.isPausedByUser
            }) {
                Icon(if (downloadsPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, modifier = Modifier.size(17.dp))
                Text(if (downloadsPaused) "全部继续" else "全部暂停")
            }
        }
        Spacer(Modifier.height(12.dp))
        if (entries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无下载任务", color = ModernMuted)
        } else LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.id }) { entry ->
                val completed = entry.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
                val failed = entry.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED
                val percentKnown = entry.percent >= 0f && entry.percent.isFinite()
                val percent = if (completed) 100f else entry.percent.coerceIn(0f, 100f)
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.Top) {
                    if (manageMode) {
                        Box(Modifier.width(30.dp).height(128.dp), contentAlignment = Alignment.Center) {
                            Checkbox(checked = entry.id in selectedIds, onCheckedChange = { checked ->
                                selectedIds = if (checked) selectedIds + entry.id else selectedIds - entry.id
                            }, modifier = Modifier.size(28.dp))
                        }
                    }
                    AsyncImage(posterUrl(entry.poster), entry.movieName.ifBlank { entry.name },
                        Modifier.size(92.dp, 128.dp).clip(RoundedCornerShape(11.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(entry.movieName.ifBlank { entry.name },
                            color = Color(0xFF20242B), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        if (entry.movieName.isNotBlank() && entry.name != entry.movieName) {
                            Text(entry.name, color = Color(0xFF718096),
                                style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                        Text(when (entry.state) {
                            androidx.media3.exoplayer.offline.Download.STATE_COMPLETED -> "下载完成 · 可离线观看"
                            androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING -> "正在下载"
                            androidx.media3.exoplayer.offline.Download.STATE_QUEUED -> "等待下载"
                            androidx.media3.exoplayer.offline.Download.STATE_STOPPED -> "已暂停"
                            androidx.media3.exoplayer.offline.Download.STATE_FAILED -> "下载失败"
                            else -> "下载任务已创建"
                        }, color = if (completed) Color(0xFF249B69) else if (failed) Color(0xFFB54747) else ModernMuted,
                            style = MaterialTheme.typography.labelSmall)
                        val downloaded = OfflineDownloads.formatBytes(entry.bytesDownloaded)
                        val total = OfflineDownloads.formatBytes(entry.contentLength)
                        val isHls = entry.url.contains(".m3u8", ignoreCase = true)
                        val segmentProgressKnown = isHls && entry.hlsSegmentsTotal > 0
                        val segmentFraction = if (segmentProgressKnown)
                            (entry.hlsSegmentsCompleted.toFloat() / entry.hlsSegmentsTotal.toFloat()).coerceIn(0f, 1f) else 0f
                        Text(
                            if (isHls && entry.hlsSegmentsTotal > 0)
                                "分片完成 ${entry.hlsSegmentsCompleted}/${entry.hlsSegmentsTotal} · 已缓存 $downloaded" +
                                    (if (segmentProgressKnown) " · ${(segmentFraction * 100f).toInt()}%" else "")
                            else if (isHls) "已缓存 $downloaded · 正在解析 M3U8 分片列表"
                            else if (entry.contentLength > 0L) downloaded + " / " + total +
                                (if (percentKnown || completed) " · " + percent.toInt() + "%" else "")
                            else "已下载 " + downloaded + " · 总大小未知",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall
                        )
                        if (entry.state == androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING) {
                            when {
                                segmentProgressKnown -> LinearProgressIndicator(progress = { segmentFraction }, modifier = Modifier.fillMaxWidth())
                                percentKnown -> LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                                else -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Text(if (entry.speedBytesPerSecond > 0L)
                                "实时速度 " + OfflineDownloads.formatBytes(entry.speedBytesPerSecond) + "/s"
                                else "正在连接或等待下一个 M3U8 分片…",
                                color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        } else if (completed) {
                            LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
                        }
                        if (failed) Text("网络异常或播放源暂不支持下载，可尝试重试",
                            color = Color(0xFFB54747), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!completed && !failed && entry.state == androidx.media3.exoplayer.offline.Download.STATE_STOPPED) {
                                TextButton(
                                    onClick = { OfflineDownloads.resume(entry) },
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(17.dp), tint = ModernAccent)
                                    Text("继续")
                                }
                            } else if (!completed && !failed &&
                                (entry.state == androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING ||
                                 entry.state == androidx.media3.exoplayer.offline.Download.STATE_QUEUED)) {
                                TextButton(
                                    onClick = { OfflineDownloads.pause(entry) },
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) {
                                    Icon(Icons.Default.Pause, null, modifier = Modifier.size(17.dp), tint = ModernAccent)
                                    Text("暂停")
                                }
                            }
                            if (completed) TextButton(onClick = {
                                onPlay(PlayEpisode(entry.name, entry.url, entry.movieName, entry.poster, entry.episodeNumber))
                            }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                                Icon(Icons.Default.PlayCircleFilled, null, modifier = Modifier.size(17.dp), tint = ModernAccent)
                                Text("离线播放")
                            }
                            if (failed) TextButton(onClick = { onRetry(entry) },
                                contentPadding = PaddingValues(horizontal = 4.dp)) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(17.dp))
                                Text("重试")
                            }
                            if (!manageMode) TextButton(onClick = { confirmDeleteIds = setOf(entry.id) },
                                contentPadding = PaddingValues(horizontal = 4.dp)) {
                                Icon(Icons.Default.DeleteOutline, null, modifier = Modifier.size(17.dp), tint = Color(0xFFD14D54))
                                Text("删除", color = Color(0xFFD14D54))
                            }
                        }
                    }
                }
            }
        }
    }
    val deleteIds = confirmDeleteIds
    if (deleteIds != null) {
        val bytes = entries.filter { it.id in deleteIds }.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
        AlertDialog(
            onDismissRequest = { confirmDeleteIds = null },
            title = { Text("删除下载内容？") },
            text = { Text("将删除所选 " + deleteIds.size + " 个下载任务及其对应本地缓存。已下载约 " +
                OfflineDownloads.formatBytes(bytes) + "，实际释放空间以缓存清理结果为准。") },
            confirmButton = { TextButton(onClick = {
                OfflineDownloads.removeMany(context, deleteIds)
                selectedIds = selectedIds - deleteIds
                confirmDeleteIds = null
            }) { Text("确认删除", color = Color(0xFFD14D54)) } },
            dismissButton = { TextButton(onClick = { confirmDeleteIds = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ModernAnnouncementsPage(listState: androidx.compose.foundation.lazy.LazyListState, onBack: () -> Unit) {
    val context = LocalContext.current
    var notices by remember { mutableStateOf(StartupDataCache.cachedAnnouncements(context)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<CmsAnnouncement?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshKey) {
        loading = notices.isEmpty()
        error = ""
        val data = StartupDataCache.loadAnnouncements(context, force = refreshKey > 0)
        notices = data
        if (data.isEmpty()) error = "暂无公告或网络暂不可用"
        loading = false
    }
    Column(Modifier.fillMaxSize().background(ModernBg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color(0xFF20242B)) }
            Text("公告中心", color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { refreshKey++ }, enabled = !loading) { Text("刷新", color = ModernAccent) }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ModernAccent) }
            notices.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error.ifBlank { "暂无公告" }, color = ModernMuted)
            }
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notices, key = { it.id }) { notice ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White)
                        .clickable { selected = notice }.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(when (notice.type) { "card" -> "卡密福利"; "important" -> "重要"; "maintenance" -> "维护"; "activity" -> "活动"; else -> "公告" },
                                color = ModernAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Text(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(notice.createdAt * 1000L)),
                                color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(notice.title, color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold)
                        Text(notice.content, color = ModernMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if (selected != null) ModernAnnouncementDialog(
        notice = selected!!,
        forced = false,
        onDismiss = { selected = null },
        onConfirm = { selected = null }
    )
}

@Composable
private fun ProfileStat(value: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(value, color = Color(0xFF25364A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Text(label, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
    }
}
@Composable
private fun ProfileTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconTint = when (label) {
        "历史" -> Color(0xFF6485B0)
        "收藏" -> Color(0xFFD8798C)
        "下载" -> Color(0xFF57977B)
        else -> Color(0xFF8A72C5)
    }
    val iconBackground = when (label) {
        "历史" -> Color(0xFFEDF3FF)
        "收藏" -> Color(0xFFFFF0F2)
        "下载" -> Color(0xFFEDF7F2)
        else -> Color(0xFFF2EEFF)
    }
    Column(
        modifier = modifier.height(108.dp).clip(RoundedCornerShape(16.dp))
            .background(Color.White).clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Text(
            label,
            color = Color(0xFF526071),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
        Text(
            value,
            color = Color(0xFF25364A),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1
        )
    }
}

@Composable
private fun ProfileService(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.width(66.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFFF0F4F9)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color(0xFF5C789A), modifier = Modifier.size(23.dp))
        }
        Text(label, color = Color(0xFF354255), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
@Composable
private fun ProfileSettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color(0xFF7188A3), modifier = Modifier.size(22.dp)); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color(0xFF263446), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3))
    }
}


@Composable
private fun PlayerWindowMode(fullScreen: Boolean, landscapeMode: Boolean) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val window = activity?.window
    val originalOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    val controller = remember(window) { window?.let { WindowInsetsControllerCompat(it, it.decorView) } }
    val originalBarsBehavior = remember(window) {
        controller?.systemBarsBehavior ?: WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    }
    SideEffect {
        activity?.requestedOrientation = when {
            fullScreen && landscapeMode -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            fullScreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> originalOrientation
        }
        if (fullScreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.systemBarsBehavior = originalBarsBehavior
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = originalOrientation
            controller?.systemBarsBehavior = originalBarsBehavior
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernDetail(
    movie: Movie, vm: MovieViewModel, permissionGranted: Boolean? = null, offlineEpisode: PlayEpisode? = null,
    onBack: () -> Unit, onDownload: (PlayEpisode) -> Unit,
    resumeHistory: WatchHistoryEntry? = null,
    onResumeHistoryHandled: () -> Unit = {},
    onLogin: () -> Unit
) {
    val detail by vm.detail.collectAsState()
    val homeState by vm.state.collectAsState()
    LaunchedEffect(movie.vodId, movie.vodName, offlineEpisode?.url, permissionGranted) {
        if (offlineEpisode == null) {
            vm.loadDetail(movie.vodId, movie.vodName, includePlaybackData = permissionGranted == true)
        }
    }
    // A shared ViewModel can briefly expose the previous movie while the next detail request starts.
    // Never let another movie's detail payload drive this page or its player lifecycle.
    val data = detail.movie?.takeIf { it.vodId == movie.vodId } ?: movie
    val context = LocalContext.current
    val detailListState = rememberLazyListState()
    val episodeGridState = rememberLazyGridState()
    val prefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorite by remember(data.vodId) { mutableStateOf(prefs.getBoolean(data.vodId.toString(), false)) }
    var sourceIndex by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableIntStateOf(0) }
    var descending by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var expanded by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var showMovieInfo by remember(data.vodId) { mutableStateOf(false) }
    var showSourceMismatch by remember { mutableStateOf(false) }
    var sourceMismatchMessage by remember { mutableStateOf("") }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadSelection by remember { mutableStateOf(setOf<String>()) }
    var loginPrompt by remember { mutableStateOf(false) }
    val sources = remember(data.vodPlayFrom, data.vodPlayUrl, CmsClient.playerRemarks, offlineEpisode?.url) {
        offlineEpisode?.let { listOf(PlaySource("离线缓存", listOf(it))) }
            ?: parsePlaySources(data, CmsClient.playerRemarks)
    }
    val eps = sources.getOrNull(sourceIndex)?.episodes.orEmpty()
    var selectedEpisodeIndex by remember(data.vodId) { mutableIntStateOf(0) }
    var awaitingManualEpisodeSelection by remember(data.vodId) { mutableStateOf(false) }
    LaunchedEffect(sourceIndex, descending, selectedEpisodeIndex, eps.size) {
        if (eps.isNotEmpty()) {
            val orderedIndex = if (descending) eps.lastIndex - selectedEpisodeIndex else selectedEpisodeIndex
            if (orderedIndex >= 15) expanded = true
            val targetIndex = orderedIndex.coerceIn(0, eps.lastIndex)
            kotlinx.coroutines.yield()
            episodeGridState.animateScrollToItem((targetIndex - 4).coerceAtLeast(0))
        }
    }
    fun switchPlaybackSource(newIndex: Int) {
        if (newIndex !in sources.indices || newIndex == sourceIndex) return
        val currentEpisode = eps.getOrNull(selectedEpisodeIndex)
        val targetEpisodes = sources[newIndex].episodes
        if (currentEpisode == null) {
            sourceIndex = newIndex
            selectedEpisodeIndex = -1
            awaitingManualEpisodeSelection = true
            descending = false
            expanded = false
            sourceMismatchMessage = "已切换到「${sources[newIndex].name}」，请选择要播放的集数。"
            showSourceMismatch = true
            return
        }
        val matchedIndex = matchEpisodeIndex(currentEpisode, targetEpisodes)
        sourceIndex = newIndex
        descending = false
        expanded = false
        if (matchedIndex >= 0) {
            awaitingManualEpisodeSelection = false
            showSourceMismatch = false
            selectedEpisodeIndex = matchedIndex
        } else {
            // A different remark format must never block source switching or guess an episode.
            // Stop playback until the user explicitly chooses an episode from this source.
            awaitingManualEpisodeSelection = true
            selectedEpisodeIndex = -1
            sourceMismatchMessage = "新线路「${sources[newIndex].name}」共有 ${targetEpisodes.size} 集，与上一条线路的集数备注不同。请选择要播放的集数。"
            showSourceMismatch = true
        }
    }
    val adConfig = homeState.adConfig
    val detailSessionPrefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val detailUsername = detailSessionPrefs.getString("username", "").orEmpty()
    var detailIsVip by remember(detailUsername) { mutableStateOf(false) }
    LaunchedEffect(detailUsername) {
        detailIsVip = if (detailUsername.isBlank()) false
            else StartupDataCache.loadMemberInfo(context, detailUsername)?.isVip == true
    }
    var lastConfirmedEpisodeIndex by remember(data.vodId) { mutableIntStateOf(0) }
    LaunchedEffect(selectedEpisodeIndex, awaitingManualEpisodeSelection) {
        if (!awaitingManualEpisodeSelection && selectedEpisodeIndex >= 0) {
            lastConfirmedEpisodeIndex = selectedEpisodeIndex
        }
    }
    // A pending manual selection is not an episode change. Keep the last confirmed
    // ad/player key stable until the user actually chooses an episode.
    val adEpisodeKey = if (adConfig?.prerollEachEpisode == 1) {
        if (awaitingManualEpisodeSelection || selectedEpisodeIndex < 0) lastConfirmedEpisodeIndex
        else selectedEpisodeIndex
    } else 0
    var preRollComplete by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) {
        mutableStateOf(offlineEpisode != null)
    }
    var preRollStarted by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) { mutableStateOf(false) }
    var preRollReleasePending by remember(data.vodId, offlineEpisode?.url, adEpisodeKey) { mutableStateOf(false) }
    var memberIsVip by remember(data.vodId) { mutableStateOf(false) }
    var vipStatusLoaded by remember(data.vodId) { mutableStateOf(false) }
    LaunchedEffect(adConfig?.prerollVipFree, adConfig?.splashVipFree, adConfig?.pauseAdVipFree) {
        val needsVipCheck = adConfig?.prerollVipFree == 1 || adConfig?.splashVipFree == 1 || adConfig?.pauseAdVipFree == 1
        vipStatusLoaded = !needsVipCheck
        if (needsVipCheck) {
            val sessionPrefs = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            val username = sessionPrefs.getString("username", "").orEmpty()
            memberIsVip = StartupDataCache.loadMemberInfo(context, username)?.isVip == true
            vipStatusLoaded = true
        }
    }
    LaunchedEffect(preRollReleasePending) {
        if (preRollReleasePending) {
            // Let Compose dispose and release the ad player before constructing the main player.
            delay(180L)
            preRollComplete = true
            preRollReleasePending = false
        }
    }
    LaunchedEffect(eps.firstOrNull()?.url, adEpisodeKey, permissionGranted, offlineEpisode?.url, adConfig, memberIsVip, vipStatusLoaded) {
        if (offlineEpisode != null) {
            preRollComplete = true
            preRollStarted = false
        } else if (permissionGranted == true && !preRollComplete) {
            val cfg = adConfig
            if (cfg == null) {
                preRollComplete = true
            } else if (cfg.prerollVipFree == 1 && !vipStatusLoaded) {
                // Wait for membership verification before deciding whether to show a paid ad.
            } else {
                val needsAd = cfg.prerollEnabled == 1 && (cfg.prerollExpiresAt <= 0L || System.currentTimeMillis() / 1000L < cfg.prerollExpiresAt) && cfg.prerollMediaUrl.isNotBlank() &&
                    !(cfg.prerollVipFree == 1 && memberIsVip)
                if (needsAd) preRollStarted = true
                else { preRollComplete = true; preRollStarted = false }
            }
        }
    }
    LaunchedEffect(sources, resumeHistory?.url, resumeHistory?.episode, detail.loading, detail.error, offlineEpisode?.url) {
        if (offlineEpisode != null) return@LaunchedEffect
        val target = resumeHistory ?: return@LaunchedEffect
        if (detail.loading) return@LaunchedEffect
        if (sources.isEmpty()) {
            if (detail.error != null || detail.movie?.vodName == movie.vodName) onResumeHistoryHandled()
            return@LaunchedEffect
        }
        val exactSource = sources.indexOfFirst { source -> source.episodes.any { it.url == target.url } }
        val matchedSource = if (exactSource >= 0) exactSource else
            sources.indexOfFirst { source -> source.episodes.any { it.name.equals(target.episode, true) } }
        if (matchedSource >= 0) {
            sourceIndex = matchedSource
            val targetEpisodes = sources[matchedSource].episodes
            selectedEpisodeIndex = targetEpisodes.indexOfFirst { it.url == target.url }.takeIf { it >= 0 }
                ?: targetEpisodes.indexOfFirst { it.name.equals(target.episode, true) }.coerceAtLeast(0)
            onResumeHistoryHandled()
        } else if (detail.movie?.vodId == movie.vodId || detail.error != null) {
            onResumeHistoryHandled()
        }
    }
    var fullScreen by remember(offlineEpisode?.url) { mutableStateOf(offlineEpisode != null) }
    var landscapeMode by remember { mutableStateOf(true) }
    BackHandler(fullScreen && offlineEpisode == null) { fullScreen = false }
    PlayerWindowMode(fullScreen = fullScreen, landscapeMode = landscapeMode)
    val player: ExoPlayer? = remember(data.vodId, offlineEpisode?.url, adEpisodeKey, preRollComplete) {
        if (!preRollComplete) null else {
            val renderersFactory = DefaultRenderersFactory(context.applicationContext)
                .setEnableDecoderFallback(true)
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 90_000, 3_000, 6_000)
                .build()
            ExoPlayer.Builder(context.applicationContext, renderersFactory)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, offlineEpisode != null))
                .build()
        }
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    val ordered = if (descending) eps.asReversed() else eps
    val shown = if (expanded) ordered else ordered.take(15)
    Scaffold(
        containerColor = Color(0xFFF5F5F3),
        topBar = {
            if (!fullScreen) TopAppBar(
                title = { Text(data.vodName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF1D1D1F)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF5F5F3),
                    titleContentColor = Color(0xFF1D1D1F), navigationIconContentColor = Color(0xFF1D1D1F))
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().background(if (fullScreen) Color.Black else Color(0xFFF5F5F3))) {
            if (!fullScreen) {
                LazyColumn(
            state = detailListState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (eps.isNotEmpty()) item {
                Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .clickable { showMovieInfo = true }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                            .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "影片信息" },
                            modifier = Modifier.weight(1f), color = Color(0xFF858585),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        if (data.vodId > 0) {
                            IconButton(onClick = {
                                val loggedIn = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
                                    .getString("username", "").orEmpty().isNotBlank()
                                if (!loggedIn) loginPrompt = true else {
                                    val nextSaved = !favorite
                                    favorite = nextSaved
                                    writeFavorite(context, data, nextSaved)
                                }
                            }, modifier = Modifier.size(30.dp)) {
                                Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = if (favorite) "取消收藏" else "收藏",
                                    tint = if (favorite) Color(0xFFE45B78) else Color(0xFF858585),
                                    modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!data.vodRemarks.isNullOrBlank()) {
                            Surface(color = Color(0xFFEAF3FF), shape = RoundedCornerShape(7.dp)) {
                                Text("更新状态：${data.vodRemarks}", color = Color(0xFF2878D0),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        data.vodTime?.take(10)?.takeIf { it.isNotBlank() }?.let { updateDate ->
                            Surface(color = Color(0xFFF4F5F7), shape = RoundedCornerShape(7.dp)) {
                                Text("最近更新：$updateDate", color = Color(0xFF6F7782),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "查看影片详情 / 了解更多",
                            color = Color(0xFF8A8F98),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xFF8A8F98),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (adConfig != null && adConfig.detailBannerEnabled == 1 &&
                (adConfig.detailBannerExpiresAt <= 0L || System.currentTimeMillis() / 1000L < adConfig.detailBannerExpiresAt) &&
                adConfig.detailBannerImage.isNotBlank() && !(adConfig.detailBannerVipFree == 1 && detailIsVip)) {
                item {
                    ModernImageAd(adConfig.detailBannerImage, adConfig.detailBannerLink,
                        "详情页横幅广告", Modifier.padding(horizontal = 16.dp), heightDp = 96f)
                }
            }
            if (sources.isNotEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("选集播放", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium)
                             Spacer(Modifier.weight(1f))
                            data.vodRemarks?.trim()?.takeIf { it.isNotBlank() }?.let { latestRemark ->
                                Text(latestRemark, color = Color(0xFF536477),
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(sources.size) { idx ->
                                val src = sources[idx]
                                Surface(
                                    modifier = Modifier.height(36.dp).clickable { switchPlaybackSource(idx) },
                                    shape = RoundedCornerShape(50),
                                    color = if (idx == sourceIndex) Color(0xFF2878D0) else Color(0xFFF1F3F6),
                                    border = if (idx == sourceIndex)
                                        androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2878D0)) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (idx == sourceIndex) Icon(Icons.Default.Check, null,
                                            tint = Color.White, modifier = Modifier.size(14.dp))
                                        Text(src.name, color = if (idx == sourceIndex) Color.White else Color(0xFF536174),
                                            maxLines = 1, style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (idx == sourceIndex) FontWeight.SemiBold else FontWeight.Medium)
                                    }
                                }
                            }
                        }
                        Divider(color = Color(0xFFEBEBE8))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("全部剧集", color = Color(0xFF303030), fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { descending = !descending }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Icon(Icons.Default.SwapVert, null, modifier = Modifier.size(17.dp))
                                Text(if (descending) "倒序" else "正序")
                            }
                            TextButton(onClick = { downloadSelection = emptySet(); showDownloads = true },
                                contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp)); Text("下载")
                            }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            state = episodeGridState,
                            modifier = Modifier.fillMaxWidth()
                                .height(if (expanded) 252.dp else (((shown.size + 3) / 4).coerceAtMost(3) * 46 + 4).dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentPadding = PaddingValues(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gridItems(shown, key = { it.url }) { ep ->
                                val episodePosition = eps.indexOf(ep)
                                val isCurrentEpisode = episodePosition == selectedEpisodeIndex
                                Surface(
                                    modifier = Modifier.fillMaxWidth().height(42.dp)
                                        .clickable {
                                            selectedEpisodeIndex = episodePosition
                                            awaitingManualEpisodeSelection = false
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrentEpisode) Color(0xFFE8F2FF) else Color(0xFFF3F5F8),
                                    border = if (isCurrentEpisode)
                                        androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2878D0))
                                    else null
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(ep.name,
                                            modifier = Modifier.fillMaxWidth().then(
                                                if (isCurrentEpisode) Modifier.basicMarquee(
                                                    iterations = Int.MAX_VALUE,
                                                    initialDelayMillis = 900,
                                                    repeatDelayMillis = 900
                                                ) else Modifier
                                            ),
                                            color = if (isCurrentEpisode) Color(0xFF1768B5) else Color(0xFF465264),
                                            fontWeight = if (isCurrentEpisode) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1, softWrap = false,
                                            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                        if (eps.size > 12) {
                            Row(modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { expanded = !expanded },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                                    Text(if (expanded) "收起剧集" else "展开全部 ${eps.size} 集",
                                        color = Color(0xFF2878D0), fontWeight = FontWeight.SemiBold)
                                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null, tint = Color(0xFF2878D0),
                                        modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp),
                        contentAlignment = Alignment.Center) {
                        Text(if (detail.loading) "正在加载播放线路…" else "暂无可播放内容", color = Color(0xFF858585))
                    }
                }
            }
        }
            }
            if (eps.isNotEmpty()) {
                val playbackSurfaceModifier = if (fullScreen) Modifier.fillMaxSize().background(Color.Black)
                    else Modifier.align(Alignment.TopCenter)
                        .padding(top = padding.calculateTopPadding() + 10.dp, start = 14.dp, end = 14.dp)
                        .fillMaxWidth().aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp)).background(Color.Black)
                if (player == null && preRollStarted && adConfig != null) {
                    ModernAdPlayback(
                        modifier = playbackSurfaceModifier,
                        mediaType = adConfig.prerollMediaType,
                        mediaUrl = adConfig.prerollMediaUrl,
                        durationSeconds = adConfig.prerollDuration,
                        skipEnabled = adConfig.prerollSkipEnabled == 1,
                        skipAfterSeconds = adConfig.prerollSkipAfter,
                        clickUrl = adConfig.prerollClickUrl,
                        statSlot = "preroll",
                        onFinished = { preRollStarted = false; preRollReleasePending = true }
                    )
                } else if (player != null) {
                ModernPlayer(
                    modifier = playbackSurfaceModifier,
                    episodes = eps, vodId = data.vodId, initialIndex = selectedEpisodeIndex, selectedIndex = selectedEpisodeIndex,
                    player = player, permissionGranted = if (offlineEpisode != null) true else permissionGranted,
                    adConfig = adConfig, isVip = memberIsVip,
                    onEpisodeSelected = {
                        selectedEpisodeIndex = it
                        awaitingManualEpisodeSelection = false
                    },
                    manualSelectionRequired = awaitingManualEpisodeSelection,
                    offlineOnly = offlineEpisode != null,
                    onBack = {
                        if (offlineEpisode != null) onBack()
                        else if (fullScreen) fullScreen = false else onBack()
                    },
                    onDownload = onDownload,
                    embedded = !fullScreen,
                    sourceOptions = sources, selectedSourceIndex = sourceIndex,
                    onSourceSelected = { newSourceIndex -> switchPlaybackSource(newSourceIndex) },
                    onToggleFullscreen = { videoLandscape ->
                        if (offlineEpisode == null) {
                            if (fullScreen) fullScreen = false else {
                                fullScreen = true
                                landscapeMode = videoLandscape
                            }
                        }
                    },
                    onToggleOrientation = {
                        if (!fullScreen) { fullScreen = true; landscapeMode = true }
                        else landscapeMode = !landscapeMode
                    },
                )
                } else {
                    Box(playbackSurfaceModifier, contentAlignment = Alignment.Center) {
                        if (permissionGranted == null || permissionGranted == true) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(color = Color.White)
                                Text(if (permissionGranted == null) "正在验证会员身份…" else "正在准备广告…", color = Color.White)
                            }
                        } else {
                            Text("当前账号暂无播放权限", color = Color.White)
                        }
                    }
                }
            }
        }
    }
    if (showDownloads) Dialog(onDismissRequest = { showDownloads = false }) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color.White,
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFEAF3FF),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Download, contentDescription = null,
                                tint = ModernAccent, modifier = Modifier.size(23.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("选择下载内容", color = Color(0xFF202833),
                            fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("选择需要离线观看的剧集", color = Color(0xFF8792A0),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { showDownloads = false }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭",
                            tint = Color(0xFF8993A0), modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("剧集列表", color = Color(0xFF303B49),
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Text("${downloadSelection.size} / ${eps.size} 已选择",
                        color = ModernAccent, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium)
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF5F8FC)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            downloadSelection = if (downloadSelection.size == eps.size && eps.isNotEmpty())
                                emptySet() else eps.map { ep -> ep.url }.toSet()
                        }.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = downloadSelection.size == eps.size && eps.isNotEmpty(),
                            onCheckedChange = {
                                downloadSelection = if (it) eps.map { ep -> ep.url }.toSet() else emptySet()
                            },
                            colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                        )
                        Text("全选全部剧集", modifier = Modifier.weight(1f),
                            color = Color(0xFF354253), style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium)
                        Text("${eps.size} 集", color = Color(0xFF8994A2),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (if (descending) eps.asReversed() else eps).forEachIndexed { index, ep ->
                        val selected = ep.url in downloadSelection
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) Color(0xFFF0F6FF) else Color.Transparent)
                                .clickable {
                                    downloadSelection = if (selected) downloadSelection - ep.url
                                        else downloadSelection + ep.url
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = {
                                    downloadSelection = if (it) downloadSelection + ep.url
                                        else downloadSelection - ep.url
                                },
                                colors = CheckboxDefaults.colors(checkedColor = ModernAccent)
                            )
                            Text(ep.name, modifier = Modifier.weight(1f),
                                color = Color(0xFF354253), style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) {
                                Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFEAF7F0)) {
                                    Text("已下载", modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        color = Color(0xFF32845B), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showDownloads = false },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF687586))
                    ) {
                        Text("取消", fontWeight = FontWeight.Medium)
                    }
                    Button(
                        enabled = downloadSelection.isNotEmpty(),
                        onClick = {
                            eps.filter { it.url in downloadSelection }.forEach(onDownload)
                            showDownloads = false
                            downloadSelection = emptySet()
                        },
                        modifier = Modifier.weight(1.7f).height(48.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ModernAccent,
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFFE5EAF0),
                            disabledContentColor = Color(0xFF9AA5B2)
                        )
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("加入下载（${downloadSelection.size}）",
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    if (showMovieInfo) Dialog(onDismissRequest = { showMovieInfo = false }) {
        Surface(Modifier.fillMaxWidth().heightIn(max = 680.dp), shape = RoundedCornerShape(24.dp), color = Color.White) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("影片详情", modifier = Modifier.weight(1f), color = Color(0xFF1D1D1F),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { showMovieInfo = false }) {
                        Icon(Icons.Default.Close, "关闭", tint = Color(0xFF858585))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                    AsyncImage(posterUrl(data.vodPic), data.vodName,
                        Modifier.width(104.dp).height(146.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(data.vodName, color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                            .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "暂无" },
                            color = Color(0xFF858585), style = MaterialTheme.typography.bodySmall)
                        Text("导演：${data.vodDirector?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                        Text("演员：${data.vodActor?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                        Text("更新：${data.vodRemarks?.takeIf { it.isNotBlank() } ?: "暂无"}",
                            color = Color(0xFF414141), style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider(color = Color(0xFFEEF0F3))
                Text("剧情简介", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Text(cleanVodDescription(data.vodContent).ifBlank { "暂无剧情简介" },
                    color = Color(0xFF59616B), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (showSourceMismatch) Dialog(onDismissRequest = { showSourceMismatch = false }) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f).widthIn(max = 330.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF20242B),
            shadowElevation = 20.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF493923),
                        modifier = Modifier.size(34.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.List, null, tint = Color(0xFFE9B45F),
                                modifier = Modifier.size(19.dp))
                        }
                    }
                    Text("无法自动匹配集数", color = Color.White,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                Text(sourceMismatchMessage, color = Color(0xFFB9C1CC),
                    fontSize = 13.sp, lineHeight = 19.sp)
                Button(
                    onClick = {
                        showSourceMismatch = false
                        // In the embedded detail player, episode selection happens in the
                        // detail-page grid; expand it so every episode is immediately available.
                        expanded = true
                        awaitingManualEpisodeSelection = true
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE0A344),
                        contentColor = Color(0xFF20242B)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Text("去选择集数", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
    if (loginPrompt) AlertDialog(
        onDismissRequest = { loginPrompt = false }, title = { Text("需要登录") },
        text = { Text("登录网站会员账号后即可收藏影片。") },
        confirmButton = { TextButton(onClick = { loginPrompt = false; onLogin() }) { Text("去登录") } },
        dismissButton = { TextButton(onClick = { loginPrompt = false }) { Text("取消") } }
    )
}
