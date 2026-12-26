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

internal class AppUpdateController(
    private val context: Context,
    private val updateScope: kotlinx.coroutines.CoroutineScope
) {
    // Persist a mandatory update lock so force-update prompts survive process death/relaunch.
    val updatePrefs = context.getSharedPreferences("app_update_state", Context.MODE_PRIVATE)
    private val cachedForceUpdate = run {
        val prefs = updatePrefs
        val requiredVersion = prefs.getLong("force_version_code", 0L)
        val installedVersion = runCatching {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
        }.getOrDefault(Long.MAX_VALUE)
        prefs.getBoolean("force_required", false) && installedVersion < requiredVersion
    }
    var updateInfo by mutableStateOf<AppUpdateData?>(null) }
    var updateAvailable by mutableStateOf(cachedForceUpdate) }
    var showUpdateDialog by mutableStateOf(cachedForceUpdate) }
    var updateChecking by mutableStateOf(false) }
    var updateStatus by mutableStateOf("") }
    var downloadId by run {
        mutableStateOf(updatePrefs.getLong("download_id", -1L).takeIf { it >= 0L })
    }
    var downloadProgress by mutableIntStateOf(0) }
    var downloadProgressDetail by mutableStateOf("") }
    var downloadComplete by mutableStateOf(false) }
    var forceUpdateRequired by mutableStateOf(cachedForceUpdate) }
    var updateDownloadStarting by mutableStateOf(false) }
    val updateDeviceKey = appUpdateDeviceKey(context)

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

}
