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
    var refreshToastMessage by remember { mutableStateOf("") }
    var refreshToastSuccess by remember { mutableStateOf(true) }
    LaunchedEffect(vm) {
        vm.refreshNotices.collectLatest { notice ->
            refreshToastMessage = notice.message
            refreshToastSuccess = notice.success
        }
    }
    LaunchedEffect(refreshToastMessage, refreshToastSuccess, splashVisible, movie?.vodId) {
        val message = refreshToastMessage
        if (message.isBlank() || splashVisible || movie != null) return@LaunchedEffect
        delay(if (refreshToastSuccess) 2_000L else 3_000L)
        if (refreshToastMessage == message) refreshToastMessage = ""
    }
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
            splashMemberIsVip = StartupDataCache.loadMemberInfo(context, username)?.let { it.isVip || it.isExperience } == true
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
        var completedAwaitingInfoSince = 0L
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
                        if (completedAwaitingInfoSince == 0L) completedAwaitingInfoSince = System.currentTimeMillis()
                        if (System.currentTimeMillis() - completedAwaitingInfoSince >= 30_000L) {
                            manager.remove(id)
                            updatePrefs.edit().remove("download_id").remove("download_version")
                                .remove("download_url").remove("download_domain_retry_count").apply()
                            SecureSessionStore.remove(context, "update_download_token")
                            downloadId = null
                            downloadComplete = false
                            updateStatus = "下载已完成，但暂时无法获取校验信息。请检查网络后重新检查更新。"
                            finished = true
                        } else {
                            updateStatus = "安装包已下载，正在获取校验信息…"
                        }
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
            delay(if (downloadProgress >= 100 && !downloadComplete) 1_000L else 500L)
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
                        (context as? MainActivity)?.requestDownloadNotificationPermission()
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
                        movie = Movie(vodId = episode.movieId, vodName = episode.movieName.ifBlank { episode.name }, vodPic = episode.poster)
                    }
                    else -> when (profilePage) {
                        "favorites" -> ModernFavoritesPage(favoritesListState, onBack = { profilePage = "main" }) { movie = it }
                        "member" -> ModernMemberCenterPage(memberScrollState, onBack = { profilePage = "main" })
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
                            movie = Movie(vodId = episode.movieId, vodName = episode.movieName.ifBlank { episode.name }, vodPic = episode.poster)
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
    if (refreshToastMessage.isNotBlank() && movie == null && !splashVisible) {
        AccountToast(refreshToastMessage, refreshToastSuccess)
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
        val dialogScrollState = rememberScrollState()
        val dialogMaxHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.82f).coerceAtMost(620.dp)
        Dialog(
            onDismissRequest = { if (!forceUpdateRequired) showUpdateDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = !forceUpdateRequired,
                dismissOnClickOutside = !forceUpdateRequired
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp)
                    .heightIn(max = dialogMaxHeight),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 18.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(dialogScrollState),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    if (forceUpdateRequired) "需要更新" else if (updateAvailable) "发现新版本" else "检查更新",
                                    color = Color(0xFF202733),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    if (forceUpdateRequired) "请完成更新后继续使用" else "影视猫 · 版本更新",
                                    color = Color(0xFF8792A1),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Box(
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFF0F5FC)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    tint = ModernAccent,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                        if (updateInfo != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "v${updateInfo!!.versionName}",
                                    color = Color(0xFF202D40),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFEAF2FF))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("NEW", color = ModernAccent, fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                if (forceUpdateRequired) {
                                    Text("必须更新", color = Color(0xFFB45309),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (updateInfo!!.releaseNotes.isNotBlank()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFFF6F8FB)).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("本次更新", color = Color(0xFF344256),
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        updateInfo!!.releaseNotes.trim(),
                                        color = Color(0xFF5D6878),
                                        style = MaterialTheme.typography.bodySmall,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        }
                        if (downloadId != null && !downloadComplete) {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFF6F8FB)).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("正在下载更新", color = Color(0xFF344256),
                                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                                    Text("$downloadProgress%", color = ModernAccent,
                                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                                }
                                LinearProgressIndicator(
                                    progress = downloadProgress / 100f,
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(8.dp)),
                                    color = ModernAccent, trackColor = Color(0xFFE2E8F0)
                                )
                                if (downloadProgressDetail.isNotBlank()) {
                                    Text(downloadProgressDetail, color = ModernMuted,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (updateStatus.isNotBlank()) {
                            Text(updateStatus, color = ModernMuted,
                                style = MaterialTheme.typography.bodySmall, lineHeight = 19.sp)
                        }
                        if (forceUpdateRequired && updateInfo != null) {
                            Text("为了保证正常使用，请完成本次更新。", color = Color(0xFFB45309),
                                style = MaterialTheme.typography.labelSmall)
                        }
                        if (forceUpdateRequired && updateInfo == null) {
                            Text(
                                "当前版本必须更新。请保持网络连接并重新检查更新配置。",
                                color = Color(0xFF9A6A2B), style = MaterialTheme.typography.bodySmall,
                                lineHeight = 19.sp
                            )
                        }
                    }
                    val downloadUnavailable = forceUpdateRequired && updateInfo?.downloadEnabled != true
                    val actionLabel = when {
                        downloadComplete -> "安装更新"
                        updateDownloadStarting -> "正在准备下载…"
                        downloadId != null -> "正在下载…"
                        updateChecking -> "正在检查…"
                        downloadUnavailable -> "重新检查"
                        updateAvailable -> if (updateStatus.contains("失败") || updateStatus.contains("校验")) "重新下载" else "立即更新"
                        else -> "知道了"
                    }
                    val actionEnabled = downloadComplete || (
                        !updateDownloadStarting && downloadId == null && !updateChecking &&
                            ((updateAvailable && updateInfo?.downloadEnabled == true) ||
                                (forceUpdateRequired && downloadUnavailable) ||
                                (!forceUpdateRequired && !updateAvailable))
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (actionEnabled) ModernAccent else Color(0xFFB8C2CE))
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
                        Text(actionLabel, color = Color.White, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    if (!forceUpdateRequired && (updateInfo != null || updateChecking)) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { showUpdateDialog = false }, contentPadding = PaddingValues(vertical = 0.dp)) {
                                Text("稍后再说", color = ModernMuted)
                            }
                        }
                    } else if (forceUpdateRequired) {
                        Text(
                            if (downloadUnavailable) "后台暂未开放安装包下载，请稍后重新检查。"
                            else "强制更新完成前无法关闭此窗口。",
                            modifier = Modifier.fillMaxWidth(),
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
            if (StartupDataCache.loadMemberInfo(context, username)?.let { it.isVip || it.isExperience } == true) return@LaunchedEffect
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
