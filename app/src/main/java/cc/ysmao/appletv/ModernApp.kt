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
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val ModernBg = Color(0xFFF6F7F9)
private val ModernCard = Color(0xFFFFFFFF)
private val ModernRaised = Color(0xFFE9EDF2)
private val ModernAccent = Color(0xFF2878D0)
private val ModernMuted = Color(0xFF687383)

private fun newestOnly(items: List<Movie>): List<Movie> {
    val years = items.mapNotNull { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() }
    if (years.isEmpty()) return items
    val newest = years.maxOrNull() ?: return items
    // Keep records with missing/invalid year; otherwise one dated item can hide
    // hundreds of valid records whose CMS year field is blank.
    val filtered = items.filter { movie ->
        val year = movie.vodYear?.filter(Char::isDigit)?.toIntOrNull()
        year == null || year >= newest - 3
    }.sortedByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
    return filtered.ifEmpty { items }
}

private fun posterUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isBlank()) return null
    return when {
        value.startsWith("//") -> "https:" + value
        value.startsWith("/") -> "https://ysmao.cc" + value
        value.startsWith("http://", true) || value.startsWith("https://", true) -> value
        else -> "https://ysmao.cc/" + value
    }
}

@Composable
fun ModernAppleTVApp(vm: MovieViewModel = viewModel()) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var movie by remember { mutableStateOf<Movie?>(null) }
    var category by remember { mutableStateOf<MovieCategory?>(null) }
    var episodes by remember { mutableStateOf<List<PlayEpisode>>(emptyList()) }
    var episodeIndex by remember { mutableIntStateOf(0) }
    var playbackSources by remember { mutableStateOf<List<PlaySource>>(emptyList()) }
    var playbackSourceIndex by remember { mutableIntStateOf(0) }
    var offlinePlayback by remember { mutableStateOf(false) }
    var profilePage by remember { mutableStateOf("main") }
    var splashVisible by remember { mutableStateOf(true) }
    var permissionMessage by remember { mutableStateOf("") }
    var playbackPermission by remember { mutableStateOf<Boolean?>(true) }
    var permissionCheckFailed by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AppUpdateData?>(null) }
    var updateAvailable by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("") }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadComplete by remember { mutableStateOf(false) }
    val permissionScope = rememberCoroutineScope()
    val updateScope = rememberCoroutineScope()

    suspend fun checkAppUpdate(showLatestMessage: Boolean) {
        updateChecking = true
        updateStatus = ""
        runCatching {
            val response = CmsClient.api.appUpdate()
            if (response.code != 1 || response.data == null) throw IllegalStateException(response.msg ?: "获取更新信息失败")
            val info = response.data
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
            updateInfo = info
            updateAvailable = info.versionCode > installedCode
            if (updateAvailable) {
                showUpdateDialog = true
            } else if (showLatestMessage) {
                updateStatus = "当前已经是最新版本（${packageInfo.versionName}）。"
                showUpdateDialog = true
            }
        }.onFailure {
            if (showLatestMessage) {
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
        if (info.apkUrl.isBlank()) { updateStatus = "安装包地址暂不可用。"; return }
        runCatching {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("影视猫 ${info.versionName}")
                .setDescription("正在下载新版本安装包")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "YSMao-${info.versionName}.apk")
            downloadId = manager.enqueue(request)
            downloadProgress = 0
            downloadComplete = false
            updateStatus = "正在下载…"
        }.onFailure { updateStatus = it.message ?: "无法开始下载。" }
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
    suspend fun checkFeaturePermission(feature: String): Boolean? = coroutineScope {
        val cfgTask = async { runCatching { CmsClient.api.appConfig() }.getOrNull() }
        val memberTask = async { runCatching { CmsClient.api.memberInfo() }.getOrNull() }
        val cfgResponse = cfgTask.await()
        val memberResponse = memberTask.await()
        val cfg = cfgResponse?.takeIf { it.code == 1 }?.data
        val member = memberResponse?.takeIf { it.code == 1 }?.data
        // Failed requests are UNKNOWN, never a negative membership decision.
        if (member == null) return@coroutineScope null
        val isMember = member.isVip
        val isExperience = member.memberType == "experience"
        when (feature) {
            "play" -> when {
                isMember && isExperience -> cfg?.allowExperiencePlay?.let { it == 1 }
                isMember -> true
                else -> cfg?.allowNonmemberPlay?.let { it == 1 }
            }
            "download" -> when {
                isMember && isExperience -> cfg?.allowExperienceDownload?.let { it == 1 }
                isMember -> true
                else -> cfg?.allowNonmemberDownload?.let { it == 1 }
            }
            "cast" -> if (isMember) true else cfg?.allowNonmemberCast?.let { it == 1 }
            else -> true
        }
    }
    val state by vm.state.collectAsState()
    LaunchedEffect(movie?.vodId) {
        if (movie != null) {
            playbackPermission = null
            permissionCheckFailed = false
            val allowed = checkFeaturePermission("play")
            playbackPermission = allowed
            permissionCheckFailed = allowed == null
            if (allowed == false) permissionMessage = "当前账号暂无在线播放权限，请前往会员中心查看会员状态或兑换会员卡。"
        }
    }
    LaunchedEffect(vm) { if (state.movies.isEmpty()) vm.loadHome() }
    LaunchedEffect(splashVisible) {
        if (!splashVisible) {
            delay(700)
            checkAppUpdate(false)
        }
    }
    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        while (true) {
            val cursor = manager.query(DownloadManager.Query().setFilterById(id))
            var finished = false
            if (cursor != null && cursor.moveToFirst()) {
                val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                if (total > 0L) downloadProgress = ((done * 100L) / total).toInt().coerceIn(0, 100)
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    downloadProgress = 100
                    val expected = updateInfo?.apkSha256.orEmpty()
                    val digestValid = if (expected.isBlank()) true else withContext(Dispatchers.IO) {
                        runCatching {
                            val uri = manager.getUriForDownloadedFile(id) ?: return@runCatching false
                            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching false
                            val digest = java.security.MessageDigest.getInstance("SHA-256")
                            input.use { stream ->
                                val buffer = ByteArray(16384)
                                while (true) {
                                    val count = stream.read(buffer)
                                    if (count < 0) break
                                    digest.update(buffer, 0, count)
                                }
                            }
                            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }.equals(expected, true)
                        }.getOrDefault(false)
                    }
                    if (digestValid) {
                        downloadComplete = true
                        updateStatus = if (expected.isBlank()) "下载完成，可以安装。" else "下载完成，SHA256 校验通过。"
                    } else {
                        manager.remove(id)
                        downloadId = null
                        downloadComplete = false
                        updateStatus = "安装包完整性校验失败，已删除文件，请重新检查更新。"
                    }
                    finished = true
                } else if (status == DownloadManager.STATUS_FAILED) {
                    updateStatus = "下载失败，请检查网络后重新下载。"
                    downloadId = null
                    finished = true
                }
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
        splashVisible = false
    }
    BackHandler(episodes.isNotEmpty() || movie != null || category != null || tab == 2 || (tab == 4 && profilePage != "main")) {
        when {
            episodes.isNotEmpty() -> { episodes = emptyList(); playbackSources = emptyList(); playbackSourceIndex = 0 }
            movie != null -> movie = null
            category != null -> category = null
            tab == 4 && profilePage != "main" -> profilePage = "main"
            tab == 2 -> tab = 0
        }
    }
    Box(Modifier.fillMaxSize()) {
    when {
        episodes.isNotEmpty() -> ModernPlaybackPage(
            episodes = episodes,
            initialIndex = episodeIndex,
            sourceOptions = playbackSources,
            initialSourceIndex = playbackSourceIndex,
            onBack = { episodes = emptyList(); playbackSources = emptyList(); playbackSourceIndex = 0; offlinePlayback = false; playbackPermission = true },
            onDownload = { episode ->
                permissionScope.launch {
                    if (checkFeaturePermission("download") == true) OfflineDownloads.enqueue(context, episode)
                    else permissionMessage = "下载权限暂不可用，请检查网络或会员状态后重试。"
                }
            },
            offlineOnly = offlinePlayback,
            permissionGranted = playbackPermission,
            permissionCheckFailed = permissionCheckFailed,
            onRetryPermission = {
                permissionScope.launch {
                    permissionCheckFailed = false
                    playbackPermission = null
                    val result = checkFeaturePermission("play")
                    playbackPermission = result
                    permissionCheckFailed = result == null
                    if (result == false) permissionMessage = "当前账号暂无在线播放权限，请前往会员中心查看会员状态或兑换会员卡。"
                }
            }
        )
        movie != null -> ModernDetail(
            movie = movie!!,
            vm = vm,
            permissionGranted = playbackPermission,
            onBack = { movie = null; playbackPermission = true },
            onDownload = { episode ->
                permissionScope.launch {
                    if (checkFeaturePermission("download") == true) OfflineDownloads.enqueue(context, episode)
                    else permissionMessage = "下载权限暂不可用，请检查网络或会员状态后重试。"
                }
            },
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
                    0 -> ModernHome(vm, { movie = it }, { category = it; vm.loadCategory(it.typeId); tab = 1 }, { tab = 2 })
                    1 -> ModernCategories(state, category, { category = it; vm.loadCategory(it.typeId) },
                        { category = null }, { movie = it })
                    2 -> ModernSearch(vm, state.searchMovies) { movie = it }
                    3 -> ModernDownloads(onBack = { tab = 4 }) { episode -> playbackSources = emptyList(); playbackSourceIndex = 0; episodes = listOf(episode); episodeIndex = 0; offlinePlayback = true }
                    else -> when (profilePage) {
                        "history" -> ModernHistoryPage(onBack = { profilePage = "main" }) { episode ->
                            playbackSources = emptyList(); playbackSourceIndex = 0; episodes = listOf(episode); episodeIndex = 0; offlinePlayback = false
                        }
                        "downloads" -> ModernDownloads(onBack = { profilePage = "main" }) { episode ->
                            episodes = listOf(episode); episodeIndex = 0; offlinePlayback = true
                        }
                        "announcements" -> ModernAnnouncementsPage(onBack = { profilePage = "main" })
                        "settings" -> ModernProfileSettings(
                            onBack = { profilePage = "main" },
                            onCheckUpdates = { updateScope.launch { checkAppUpdate(true) } },
                            onLogout = {
                                CmsClient.clearSession(context)
                                context.getSharedPreferences("cms_session", Context.MODE_PRIVATE).edit().remove("username").remove("nickname").apply()
                                profilePage = "main"
                            }
                        )
                        else -> ModernProfile(
                            onPlay = { episode, offline ->
                                permissionScope.launch {
                                    if (offline || checkFeaturePermission("play") == true) {
                                        episodes = listOf(episode); episodeIndex = 0; offlinePlayback = offline
                                    } else permissionMessage = "在线播放仅对会员开放，请前往会员中心兑换体验卡或 VIP 卡。"
                                }
                            },
                            onHistory = { profilePage = "history" },
                            onDownloads = { profilePage = "downloads" },
                            onSettings = { profilePage = "settings" },
                            onAnnouncements = { profilePage = "announcements" }
                        )
                    }
                }
            }
        }
    }
    if (permissionMessage.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { permissionMessage = ""; episodes = emptyList(); playbackPermission = true },
            title = { Text("会员权限提示", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
            text = { Text(permissionMessage, color = Color(0xFF303846)) },
            confirmButton = { TextButton(onClick = { permissionMessage = ""; episodes = emptyList(); movie = null; tab = 4; profilePage = "main" }) { Text("前往会员中心", color = ModernAccent) } },
            dismissButton = { TextButton(onClick = { permissionMessage = ""; episodes = emptyList(); playbackPermission = true }) { Text("稍后", color = ModernMuted) } },
            containerColor = Color.White
        )
    }
    if (showUpdateDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = { Text(if (updateAvailable) "发现新版本" else "检查更新", color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (updateInfo != null) {
                        Text("影视猫 v${updateInfo!!.versionName}", color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold)
                        if (updateInfo!!.releaseNotes.isNotBlank()) Text(updateInfo!!.releaseNotes.take(1200),
                            color = Color(0xFF566273), style = MaterialTheme.typography.bodySmall, maxLines = 9, overflow = TextOverflow.Ellipsis)
                    }
                    if (downloadId != null && !downloadComplete) {
                        LinearProgressIndicator(progress = downloadProgress / 100f, modifier = Modifier.fillMaxWidth(), color = ModernAccent)
                        Text("下载进度：$downloadProgress%", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (updateStatus.isNotBlank()) Text(updateStatus, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                when {
                    downloadComplete -> TextButton(onClick = { installDownloadedApk() }) { Text("安装更新", color = ModernAccent) }
                    updateAvailable && updateInfo != null && downloadId == null -> TextButton(onClick = { startApkDownload() }) { Text("下载更新", color = ModernAccent) }
                    updateChecking -> TextButton(onClick = {}, enabled = false) { Text("检查中…") }
                    else -> TextButton(onClick = { showUpdateDialog = false }) { Text("知道了", color = ModernAccent) }
                }
            },
            dismissButton = {
                if (updateInfo != null || updateChecking) TextButton(onClick = { showUpdateDialog = false }) { Text("稍后", color = ModernMuted) }
            },
            containerColor = Color.White
        )
    }
    if (splashVisible) {
        Box(Modifier.fillMaxSize().background(Color(0xFFF6F7F9))) {
            val splash = posterUrl(state.splashImageUrl)
            if (!splash.isNullOrBlank()) {
                AsyncImage(splash, "影视猫开屏图片", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0xAA17202B)))))
            } else {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFEAF3FF), Color.White, Color(0xFFEAFBFC)))))
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(model = R.drawable.ic_ysmao_launcher, contentDescription = "影视猫图标",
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
private fun ModernSection(title: String, subtitle: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        if (action != null) TextButton(onClick = action) { Text("全部", color = ModernAccent) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernHome(vm: MovieViewModel, onMovie: (Movie) -> Unit, onCategory: (MovieCategory) -> Unit, onSearch: () -> Unit) {
    val state by vm.state.collectAsState()
    var notices by remember { mutableStateOf<List<CmsAnnouncement>>(emptyList()) }
    var selectedNotice by remember { mutableStateOf<CmsAnnouncement?>(null) }
    LaunchedEffect(Unit) {
        runCatching { CmsClient.api.announcements() }.onSuccess { if (it.code == 1) notices = it.data }
    }
    val categories = if (state.categories.isNotEmpty()) state.categories.distinctBy { it.typeId }
        .sortedWith(compareBy<MovieCategory> { it.typePid }.thenBy { it.typeId })
        else state.movies.distinctBy { it.typeId }.map { MovieCategory(it.typeId, 0, it.typeName.orEmpty()) }
    val topCategories = categories.filter { it.typePid == 0 }.ifEmpty { categories }
    PullToRefreshBox(
        isRefreshing = state.loading,
        onRefresh = { vm.loadHome() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = R.drawable.ic_ysmao_launcher, contentDescription = "影视猫图标",
                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)))
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("影视猫", color = Color(0xFF17202D), fontWeight = FontWeight.Black,
                            style = MaterialTheme.typography.headlineSmall)
                        Text("发现好片 · 享受每一刻", color = Color(0xFF8993A2),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = { vm.loadHome() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新首页", tint = ModernMuted)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .clickable(onClick = onSearch).padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF8993A2))
                    Spacer(Modifier.width(10.dp))
                    Text("搜索电影、电视剧、综艺…", color = Color(0xFF9AA3AF),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("搜索", color = ModernAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (notices.isNotEmpty()) item {
            val notice = notices.first()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(13.dp))
                .background(ModernCard).clickable { selectedNotice = notice }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Campaign, null, tint = ModernAccent)
                Spacer(Modifier.width(9.dp))
                Text(if (notice.type == "maintenance") "维护通知" else if (notice.type == "important") "重要公告" else "公告",
                    color = ModernAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(9.dp))
                Text(notice.title, modifier = Modifier.weight(1f), color = Color(0xFF20242B),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Icon(Icons.Default.ChevronRight, null, tint = ModernMuted)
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
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(258.dp)) { page ->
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
        if (state.error != null && state.movies.isEmpty()) item {
            Text("加载失败，点击重试", color = ModernAccent, modifier = Modifier.clickable { vm.loadHome() }.padding(20.dp))
        }
        }
    }
    if (selectedNotice != null) {
        AlertDialog(
            onDismissRequest = { selectedNotice = null },
            title = { Text(selectedNotice?.title.orEmpty(), color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
            text = { Text(selectedNotice?.content.orEmpty(), color = Color(0xFF303846)) },
            confirmButton = { TextButton(onClick = { selectedNotice = null }) { Text("我知道了", color = ModernAccent) } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun ModernCategories(
    state: HomeState, selected: MovieCategory?, onSelect: (MovieCategory) -> Unit,
    onBack: () -> Unit, onMovie: (Movie) -> Unit
) {
    val categories = if (state.categories.isNotEmpty()) state.categories.filter { it.typePid == 0 }
        else state.movies.distinctBy { it.typeId }.map { MovieCategory(it.typeId, 0, it.typeName.orEmpty()) }
    if (selected == null) {
        LazyColumn(Modifier.fillMaxSize().background(ModernBg),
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
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "返回") }
                Text(selected.typeName, color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge)
            }
            val categoryItems = state.categoryMovies[selected.typeId].orEmpty()
            val isLoading = selected.typeId in state.loadingCategoryIds
            val categoryError = state.categoryErrors[selected.typeId]
            if (categoryItems.isEmpty() && isLoading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ModernAccent)
                    Spacer(Modifier.height(12.dp))
                    Text("正在加载分类内容…", color = ModernMuted)
                }
            } else if (categoryItems.isEmpty() && categoryError != null) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("分类内容加载失败", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                    Text(categoryError, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onSelect(selected) }) { Text("重新加载", color = ModernAccent) }
                }
            } else if (categoryItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("暂无影片数据", color = ModernMuted) }
            } else {
                if (isLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyVerticalGrid(columns = GridCells.Fixed(3), contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    gridItems(categoryItems, key = { it.vodId }) { ModernPoster(it, 104) { onMovie(it) } }
                }
            }
        }
    }
}

@Composable
private fun ModernSearch(vm: MovieViewModel, movies: List<Movie>, onMovie: (Movie) -> Unit) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.clearSearchResults() }
    val context = LocalContext.current
    val historyPrefs = remember(context) { context.getSharedPreferences("search_history", Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf("") }
    var history by remember {
        mutableStateOf(historyPrefs.getString("items", "").orEmpty().split("\n").filter { it.isNotBlank() }.take(10))
    }
    fun submitSearch(value: String) {
        val keyword = value.trim()
        if (keyword.isBlank()) return
        query = keyword
        history = (listOf(keyword) + history.filterNot { it.equals(keyword, true) }).take(10)
        historyPrefs.edit().putString("items", history.joinToString("\n")).apply()
        vm.search(keyword)
    }
    Column(Modifier.fillMaxSize().background(ModernBg)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("发现好内容", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black)
            Text("搜索你想看的电影、剧集与综艺", color = ModernMuted, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                .padding(horizontal = 7.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索电影、电视剧或关键词", color = Color(0xFF8993A2)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFF20242B), unfocusedTextColor = Color(0xFF20242B),
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        cursorColor = ModernAccent, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
                    )
                )
                IconButton(onClick = { submitSearch(query) }) {
                    Icon(Icons.Default.Search, contentDescription = "搜索", tint = ModernAccent,
                        modifier = Modifier.size(26.dp))
                }
            }
            if (history.isNotEmpty() && query.isBlank()) {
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
        when {
            query.isNotBlank() && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ModernAccent)
            }
            query.isNotBlank() && state.error != null -> Column(Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("搜索暂时失败", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                Text(state.error.orEmpty(), color = ModernMuted)
                TextButton(onClick = { submitSearch(query) }) { Text("重新搜索", color = ModernAccent) }
            }
            query.isNotBlank() && movies.isNotEmpty() -> {
                Text("找到 ${movies.size} 部影片", color = Color(0xFF303844),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
                LazyVerticalGrid(columns = GridCells.Fixed(2), contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    gridItems(movies, key = { it.vodId }) { ModernPoster(it, 150) { onMovie(it) } }
                }
            }
            query.isNotBlank() && !state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有找到相关影片，试试其他关键词", color = Color(0xFF687383))
            }
            query.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Text("输入影片名称或关键词开始搜索", color = ModernMuted, modifier = Modifier.padding(top = 28.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernDetailLegacy(movie: Movie, vm: MovieViewModel, onBack: () -> Unit,
                         onPlay: (List<PlayEpisode>, Int) -> Unit, onDownload: (PlayEpisode) -> Unit,
                         onLogin: () -> Unit) {
    val detail by vm.detail.collectAsState()
    LaunchedEffect(movie.vodId) { vm.loadDetail(movie.vodId, movie.vodName) }
    val data = detail.movie?.takeIf { it.vodId == movie.vodId } ?: movie
    val context = LocalContext.current
    val fav = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorite by remember(data.vodId) { mutableStateOf(fav.getBoolean(data.vodId.toString(), false)) }
    var showLoginPrompt by remember { mutableStateOf(false) }
    var favoriteChecking by remember { mutableStateOf(false) }
    val favoriteScope = rememberCoroutineScope()
    val sources = remember(data.vodPlayFrom, data.vodPlayUrl, CmsClient.playerRemarks) { parsePlaySources(data, CmsClient.playerRemarks) }
    var sourceIndex by remember(sources) { mutableIntStateOf(0) }
    var episodeDescending by remember(sources) { mutableStateOf(false) }
    var expanded by remember(sources, sourceIndex) { mutableStateOf(false) }
    var selectMode by remember(sources, sourceIndex) { mutableStateOf(false) }
    var selectedDownloadUrls by remember(sources, sourceIndex) { mutableStateOf(setOf<String>()) }
    Scaffold(containerColor = ModernBg, topBar = {
        TopAppBar(title = { Text(data.vodName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = ModernBg, titleContentColor = Color(0xFF20242B)))
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 26.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.width(112.dp).height(164.dp)
                            .clip(RoundedCornerShape(12.dp)).background(ModernRaised),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = posterUrl(data.vodPic),
                            contentDescription = data.vodName,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            data.vodName,
                            color = Color(0xFF20242B),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                                .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "影视作品" },
                            color = ModernMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("评分 " + (data.vodScore ?: "暂无"), color = ModernAccent,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("影片海报", color = ModernMuted, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f))
                            IconButton(enabled = !favoriteChecking, onClick = {
                                favoriteScope.launch {
                                    favoriteChecking = true
                                    val session = runCatching { CmsClient.api.memberInfo() }.getOrNull()
                                    if (session?.code == 1 && session.data?.isLogin == true) {
                                        favorite = !favorite
                                        fav.edit().putBoolean(data.vodId.toString(), favorite).apply()
                                    } else {
                                        showLoginPrompt = true
                                    }
                                    favoriteChecking = false
                                }
                            }) {
                                Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                                    tint = if (favorite) Color(0xFFFF7085) else Color(0xFF687383))
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)
                    .clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("影片信息", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium)
                    Text("导演：" + (data.vodDirector ?: "未知"), color = ModernMuted)
                    Text("主演：" + (data.vodActor ?: "未知"), color = ModernMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    var synopsisExpanded by remember(data.vodId) { mutableStateOf(false) }
                    val synopsis = data.vodContent.orEmpty().ifBlank { "暂无简介" }
                    Text(synopsis, color = ModernMuted, maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                    if (synopsis.length > 90) TextButton(onClick = { synopsisExpanded = !synopsisExpanded }) {
                        Text(if (synopsisExpanded) "收起简介" else "展开全部", color = ModernAccent)
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("选集", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    if (detail.loading) CircularProgressIndicator(Modifier.size(18.dp), color = ModernAccent, strokeWidth = 2.dp)
                }
            }
            if (sources.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    if (detail.loading) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ModernAccent); Text("正在加载线路…", color = ModernMuted)
                    } else Text("暂无可播放内容", color = ModernMuted)
                }
            } else {
                item {
                    LazyRow(contentPadding = PaddingValues(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(sources) { src ->
                            val idx = sources.indexOf(src)
                            FilterChip(selected = idx == sourceIndex, onClick = { sourceIndex = idx; expanded = false }, label = { Text(src.name) })
                        }
                    }
                }
                val eps = sources[sourceIndex].episodes
                val orderedEpisodes = if (episodeDescending) eps.reversed() else eps
                val show = if (expanded) orderedEpisodes else orderedEpisodes.take(20)
                item { Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("共 " + eps.size + " 集", color = ModernMuted)
                    TextButton(onClick = { episodeDescending = !episodeDescending }) {
                        Text(if (episodeDescending) "倒序 ↓" else "正序 ↑", color = ModernAccent)
                    }
                    Spacer(Modifier.weight(1f))
                    if (eps.isNotEmpty()) {
                        TextButton(onClick = { selectMode = !selectMode; selectedDownloadUrls = emptySet() }) {
                            Text(if (selectMode) "取消选择" else "批量下载", color = ModernAccent)
                        }
                        if (selectMode) TextButton(onClick = {
                            selectedDownloadUrls = if (selectedDownloadUrls.size == eps.size) emptySet() else eps.map { it.url }.toSet()
                        }) { Text(if (selectedDownloadUrls.size == eps.size) "取消全选" else "全选", color = ModernAccent) }
                        if (selectMode && selectedDownloadUrls.isNotEmpty()) TextButton(onClick = {
                            eps.filter { it.url in selectedDownloadUrls }.forEach(onDownload)
                            selectMode = false; selectedDownloadUrls = emptySet()
                        }) { Text("下载 ${selectedDownloadUrls.size} 集", color = ModernAccent) }
                    }
                } }
                items(show.chunked(4)) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { ep ->
                            Box(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(10.dp))
                                 .background(ModernCard).clickable { onPlay(orderedEpisodes, orderedEpisodes.indexOf(ep)) }.padding(4.dp),
                                contentAlignment = Alignment.Center) {
                                Text(ep.name, color = Color(0xFF20242B), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = if (selectMode) 18.dp else 0.dp))
                                if (selectMode) Checkbox(checked = ep.url in selectedDownloadUrls,
                                    onCheckedChange = { checked -> selectedDownloadUrls = if (checked) selectedDownloadUrls + ep.url else selectedDownloadUrls - ep.url },
                                    modifier = Modifier.align(Alignment.TopEnd).size(22.dp))

                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (eps.size > 20) item {
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (expanded) "收起集数 ▲" else "展开剩余 " + (eps.size - 20) + " 集 ▼", color = ModernAccent)
                    }
                }
            }
        }
    }
    if (showLoginPrompt) AlertDialog(
        onDismissRequest = { showLoginPrompt = false },
        title = { Text("需要登录") },
        text = { Text("登录网站会员账号后才能使用收藏功能。") },
        confirmButton = {
            TextButton(onClick = { showLoginPrompt = false; onLogin() }) { Text("去登录") }
        },
        dismissButton = { TextButton(onClick = { showLoginPrompt = false }) { Text("取消") } }
    )
}

private fun formatPlaybackTime(value: Long): String {
    val total = (value / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(total / 60L, total % 60L)
}

private fun parsePlayerTime(value: String): Long? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val minutes = parts[0].toLongOrNull() ?: return null
    val seconds = parts[1].toLongOrNull() ?: return null
    if (minutes < 0 || seconds !in 0..59) return null
    if (minutes > Long.MAX_VALUE / 60_000L) return null
    return minutes * 60_000L + seconds * 1_000L
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernPlaybackPageLegacy(
    episodes: List<PlayEpisode>,
    initialIndex: Int,
    onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit,
    offlineOnly: Boolean = false,
    permissionGranted: Boolean? = true
) {
    if (episodes.isEmpty()) return
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    var selectedIndex by remember(episodes) { mutableIntStateOf(initialIndex.coerceIn(0, episodes.lastIndex)) }
    var fullScreen by remember { mutableStateOf(false) }
    val current = episodes[selectedIndex.coerceIn(0, episodes.lastIndex)]
    // Keep one ExoPlayer instance alive while the playback page moves between
    // embedded and landscape layouts.
    val player = remember(episodes, offlineOnly) {
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, offlineOnly))
            .build()
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    BackHandler(fullScreen) { fullScreen = false }
    DisposableEffect(activity, fullScreen) {
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val window = activity?.window
        val insets = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (fullScreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            insets?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = previous
        }
    }

    if (fullScreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            ModernPlayer(
                episodes = episodes, initialIndex = selectedIndex, selectedIndex = selectedIndex, player = player,
                onEpisodeSelected = { selectedIndex = it }, onBack = { fullScreen = false },
                onDownload = onDownload, offlineOnly = offlineOnly,
                permissionGranted = permissionGranted, embedded = false,
                onToggleFullscreen = { fullScreen = false }
            )
        }
    } else {
        Scaffold(
            containerColor = ModernBg,
            topBar = {
                TopAppBar(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(current.movieName.ifBlank { current.name }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (offlineOnly) "离线观看" else "正在播放 · " + current.name,
                                style = MaterialTheme.typography.labelSmall, color = ModernMuted)
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White,
                        titleContentColor = Color(0xFF20242B))
                )
            }
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                        ModernPlayer(
                            episodes = episodes, initialIndex = selectedIndex, selectedIndex = selectedIndex, player = player,
                            onEpisodeSelected = { selectedIndex = it }, onBack = onBack,
                            onDownload = onDownload, offlineOnly = offlineOnly,
                            permissionGranted = permissionGranted, embedded = true,
                            onToggleFullscreen = { fullScreen = true }
                        )
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(current.movieName.ifBlank { "正在播放" }, color = Color(0xFF20242B),
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        Text("当前播放：" + current.name + "    ·    共 " + episodes.size + " 集",
                            color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { if (selectedIndex > 0) selectedIndex-- },
                                enabled = selectedIndex > 0, modifier = Modifier.weight(1f)
                            ) { Icon(Icons.Default.SkipPrevious, null); Spacer(Modifier.width(4.dp)); Text("上一集") }
                            Button(
                                onClick = { onDownload(current) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = ModernAccent)
                            ) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(4.dp)); Text("下载本集") }
                            OutlinedButton(
                                onClick = { if (selectedIndex < episodes.lastIndex) selectedIndex++ },
                                enabled = selectedIndex < episodes.lastIndex, modifier = Modifier.weight(1f)
                            ) { Text("下一集"); Spacer(Modifier.width(4.dp)); Icon(Icons.Default.SkipNext, null) }
                        }
                        Text("倍速、投屏、全屏和选集等播放控制，可在视频画面控制栏中使用。",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("选集", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.weight(1f))
                        Text("共 " + episodes.size + " 集", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                items(episodes.chunked(4)) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { ep ->
                            val idx = episodes.indexOf(ep)
                            val active = idx == selectedIndex
                            Surface(
                                modifier = Modifier.weight(1f).height(46.dp).clickable { selectedIndex = idx },
                                shape = RoundedCornerShape(11.dp),
                                color = if (active) Color(0xFFEAF3FF) else Color.White,
                                border = if (active) androidx.compose.foundation.BorderStroke(1.dp, ModernAccent) else null
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(ep.name, color = if (active) ModernAccent else Color(0xFF303844),
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelMedium)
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

@Composable
private fun ModernPlayer(
    modifier: Modifier = Modifier,
    episodes: List<PlayEpisode>,
    initialIndex: Int,
    player: ExoPlayer,
    onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit,
    offlineOnly: Boolean = false,
    permissionGranted: Boolean? = true,
    selectedIndex: Int = initialIndex,
    onEpisodeSelected: (Int) -> Unit = {},
    embedded: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onToggleOrientation: () -> Unit = {},
    onSetOrientation: (Boolean) -> Unit = {},
    sourceOptions: List<PlaySource> = emptyList(),
    selectedSourceIndex: Int = 0,
    onSourceSelected: (Int) -> Unit = {},
    permissionCheckFailed: Boolean = false,
    onRetryPermission: () -> Unit = {}
) {
    if (episodes.isEmpty()) return
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val originalScreenBrightness = remember(activity) { activity?.window?.attributes?.screenBrightness ?: -1f }
    val scope = rememberCoroutineScope()
    var index by remember(episodes, selectedIndex) { mutableIntStateOf(selectedIndex.coerceIn(0, episodes.lastIndex)) }
    var playerPanel by remember { mutableStateOf("") }
    var downloadDialog by remember { mutableStateOf(false) }
    var selectedDownloadUrls by remember(episodes) { mutableStateOf(setOf(episodes.getOrNull(initialIndex.coerceIn(0, episodes.lastIndex))?.url.orEmpty())) }
    var episodeDescending by remember { mutableStateOf(false) }
    var speedDialog by remember { mutableStateOf(false) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var playbackError by remember { mutableStateOf("") }
    var dlnaDialog by remember { mutableStateOf(false) }
    var dlnaSearching by remember { mutableStateOf(false) }
    var dlnaDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var dlnaMessage by remember { mutableStateOf("") }
    var speed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("speed", 1f))
    }
    var boostSpeed by remember(context) {
        mutableFloatStateOf(context.getSharedPreferences("player_settings", Context.MODE_PRIVATE).getFloat("boost_speed", 3f))
    }
    var skipSettingsDialog by remember { mutableStateOf(false) }
    var playerSettingsMenu by remember { mutableStateOf(false) }
    var customSkipForMovie by remember { mutableStateOf(false) }
    var skipIntroEnabled by remember { mutableStateOf(false) }
    var skipOutroEnabled by remember { mutableStateOf(false) }
    var introDurationText by remember { mutableStateOf("00:00") }
    var outroDurationText by remember { mutableStateOf("00:00") }
    var skipSettingsVersion by remember { mutableIntStateOf(0) }
    var skipValidationError by remember { mutableStateOf("") }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var gestureSeeking by remember { mutableStateOf(false) }
    var seekFeedbackVisible by remember { mutableStateOf(false) }
    var gestureOffsetMs by remember { mutableLongStateOf(0L) }
    var temporaryBoost by remember { mutableStateOf(false) }
    var controlsLocked by remember { mutableStateOf(false) }
    var gestureHint by remember { mutableStateOf("") }
    val playerPrefs = remember(context) { context.getSharedPreferences("player_settings", Context.MODE_PRIVATE) }
    var autoNextEnabled by remember(context) { mutableStateOf(playerPrefs.getBoolean("auto_next", true)) }
    var autoNextCountdown by remember { mutableIntStateOf(0) }
    var autoNextCancelled by remember { mutableStateOf(false) }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val current = episodes[index]
    val skipPrefs = remember(context) { context.getSharedPreferences("player_skip_settings", Context.MODE_PRIVATE) }
    val movieSkipPrefix = "movie_${current.movieName.ifBlank { current.name }.hashCode()}_"
    val useMovieSkip = skipPrefs.getBoolean("custom_${current.movieName.ifBlank { current.name }.hashCode()}", false)
    val skipPrefix = if (useMovieSkip) movieSkipPrefix else ""
    val effectiveIntroEnabled = skipPrefs.getBoolean(skipPrefix + "intro_enabled", false)
    val effectiveOutroEnabled = skipPrefs.getBoolean(skipPrefix + "outro_enabled", false)
    val effectiveIntroMs = parsePlayerTime(skipPrefs.getString(skipPrefix + "intro_time", "00:00").orEmpty()) ?: 0L
    val effectiveOutroMs = parsePlayerTime(skipPrefs.getString(skipPrefix + "outro_time", "00:00").orEmpty()) ?: 0L
    var introSkipDoneUrl by remember { mutableStateOf("") }
    var outroSkipDoneUrl by remember { mutableStateOf("") }
    val progressPrefs = remember(context) { context.getSharedPreferences("play_progress", Context.MODE_PRIVATE) }
    var pendingResumePosition by remember(current.url) { mutableLongStateOf(0L) }
    var showResumeDialog by remember(current.url) { mutableStateOf(false) }
    LaunchedEffect(current.url) {
        val history = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
        val safeTitle = current.movieName.ifBlank { current.name }.replace("\t", " ")
        val safePoster = current.poster.orEmpty().replace("\t", " ")
        val safeEpisode = current.name.replace("\t", " ")
        val record = listOf(safeTitle, safePoster, safeEpisode, current.url, System.currentTimeMillis().toString()).joinToString("\t")
        val previous = history.getString("items", "").orEmpty().lineSequence()
            .filter { it.isNotBlank() && !it.contains("\t" + current.url + "\t") }.toList()
        history.edit().putString("items", (listOf(record) + previous).take(30).joinToString("\n"))
            .putString("name", current.name).putString("url", current.url).apply()
    }
    LaunchedEffect(current.url, player, permissionGranted) {
        playbackError = ""
        if (permissionGranted == false) {
            player.pause()
            showResumeDialog = false
            return@LaunchedEffect
        }
        val loadedUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val sameMediaAlreadyLoaded = loadedUri == current.url
        player.setPlaybackSpeed(speed)
        if (!sameMediaAlreadyLoaded) {
            player.setMediaItem(MediaItem.fromUri(current.url))
            player.prepare()
            val savedPosition = progressPrefs.getLong("progress_" + current.url, 0L)
            pendingResumePosition = if (savedPosition > 15_000L) savedPosition else 0L
            if (pendingResumePosition > 0L && !offlineOnly && permissionGranted == true) {
                player.playWhenReady = false
                player.seekTo(pendingResumePosition)
                showResumeDialog = true
            } else {
                player.playWhenReady = permissionGranted != false
                showResumeDialog = false
            }
        } else {
            pendingResumePosition = 0L
            showResumeDialog = false
        }
        controlsVisible = true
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
    LaunchedEffect(index) {
        autoNextCancelled = false
        autoNextCountdown = 0
        onEpisodeSelected(index)
    }
    LaunchedEffect(playbackState, index, autoNextEnabled, autoNextCancelled) {
        if (playbackState == Player.STATE_ENDED && index < episodes.lastIndex && autoNextEnabled && !autoNextCancelled) {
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
        // A temporary boost must never leak into the next episode.
        temporaryBoost = false
        gestureHint = ""
        player.setPlaybackSpeed(speed)
    }
    LaunchedEffect(current.url, playbackState, effectiveIntroEnabled, effectiveIntroMs, skipSettingsVersion) {
        if (playbackState == Player.STATE_READY && effectiveIntroEnabled && effectiveIntroMs > 0L && introSkipDoneUrl != current.url) {
            introSkipDoneUrl = current.url
            val mediaDuration = player.duration.takeIf { it > 0L } ?: 0L
            val target = if (mediaDuration > 0L) {
                effectiveIntroMs.coerceAtMost((mediaDuration - 1_000L).coerceAtLeast(0L))
            } else {
                effectiveIntroMs
            }
            if (target > 0L && player.currentPosition < target) {
                runCatching { player.seekTo(target) }.onSuccess {
                    gestureHint = "已自动跳过片头"
                    delay(1_200L)
                    if (gestureHint == "已自动跳过片头") gestureHint = ""
                }
            }
        }
    }
    LaunchedEffect(current.url, position, duration, playbackState, effectiveOutroEnabled, effectiveOutroMs, skipSettingsVersion) {
        if (playbackState == Player.STATE_READY && effectiveOutroEnabled && effectiveOutroMs > 0L &&
            duration > effectiveOutroMs && position >= duration - effectiveOutroMs &&
            position < duration - 1_500L && outroSkipDoneUrl != current.url) {
            outroSkipDoneUrl = current.url
            // Do not seek to the exact duration boundary; some streams fail during terminal transitions.
            val target = (duration - 1_000L).coerceAtLeast(0L)
            runCatching { player.seekTo(target) }.onSuccess {
                gestureHint = "已自动跳过片尾"
                delay(1_200L)
                if (gestureHint == "已自动跳过片尾") gestureHint = ""
            }
        }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: 1L
            delay(400)
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, index, playerPanel) {
        if (controlsVisible && isPlaying && playerPanel.isBlank()) {
            delay(3500)
            if (playerPanel.isBlank()) controlsVisible = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                // Do not resume automatically when the app returns to foreground.
                if (player.isPlaying || player.playWhenReady) player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(activity, player) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) { playbackState = state }
            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.message ?: "视频加载失败，请重试或返回详情页更换线路。"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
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

    Box(modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            modifier = Modifier.fillMaxSize()
                .pointerInput(player, controlsLocked, boostSpeed, speed) {
                    detectTapGestures(
                        onTap = { if (!controlsLocked) controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (!controlsLocked) {
                                when {
                                    offset.x < size.width * 0.35f -> player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
                                    offset.x > size.width * 0.65f -> player.seekTo((player.currentPosition + 10_000L).coerceAtMost(player.duration.coerceAtLeast(0L)))
                                    player.isPlaying -> player.pause()
                                    else -> player.play()
                                }
                                controlsVisible = true
                            }
                        },
                        onLongPress = {
                            if (!controlsLocked) {
                                temporaryBoost = true
                                player.setPlaybackSpeed(boostSpeed)
                                // Long-press boost must not reveal the transport controls or timeline.
                                gestureHint = "${boostSpeed} 倍速播放中"
                            }
                        },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                // detectTapGestures can be cancelled when the pointer sequence is interrupted.
                                // Always restore the user's selected speed, whether released or cancelled.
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
                .pointerInput(controlsLocked) {
                    var adjustSide = 0
                    detectVerticalDragGestures(
                        onDragStart = { offset -> adjustSide = if (offset.x < size.width / 2f) -1 else 1 },
                        onVerticalDrag = { change, dragAmount ->
                            if (!controlsLocked) {
                                if (adjustSide < 0) {
                                    val attrs = activity?.window?.attributes
                                    if (attrs != null) {
                                        val currentBrightness = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                        attrs.screenBrightness = (currentBrightness - dragAmount / size.height.toFloat()).coerceIn(0.05f, 1f)
                                        activity.window.attributes = attrs
                                        gestureHint = "亮度 " + (attrs.screenBrightness * 100).toInt() + "%"
                                    }
                                } else {
                                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    val nextVolume = (currentVolume - (dragAmount / size.height * maxVolume).toInt()).coerceIn(0, maxVolume)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                    gestureHint = "音量 " + ((nextVolume * 100) / maxVolume) + "%"
                                }
                                change.consume()
                            }
                        },
                        onDragEnd = { scope.launch { delay(700); gestureHint = "" } },
                        onDragCancel = { gestureHint = "" }
                    )
                },
            onRelease = { it.player = null }
        )

        if (playbackError.isNotBlank()) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp))
                .background(Color(0xE6222933)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ErrorOutline, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Text("视频加载失败", color = Color.White, fontWeight = FontWeight.Bold)
                Text(playbackError, color = Color(0xFFE3E8EF), style = MaterialTheme.typography.bodySmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = {
                    playbackError = ""
                    player.prepare()
                    player.playWhenReady = permissionGranted != false
                }) { Text("重试", color = Color.White) }
            }
        } else if (permissionGranted == null && !isPlaying) {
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
        } else if (permissionGranted == true && playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp))
                .background(Color(0xC9222933)).padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(25.dp), color = Color.White, strokeWidth = 2.dp)
                Text("正在加载视频…", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (gestureSeeking || seekFeedbackVisible) {
            Row(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF2FFFFFF)).padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (gestureOffsetMs >= 0) Icons.Default.FastForward else Icons.Default.FastRewind,
                    contentDescription = null, tint = Color(0xFF263248)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    (if (gestureOffsetMs >= 0) "快进 " else "后退 ") +
                        "${(abs(gestureOffsetMs) / 1000L)} 秒",
                    color = Color(0xFF263248), fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (controlsLocked) {
            // Keep the unlock action on the right edge, inside the display-cutout safe area.
            IconButton(
                onClick = { controlsLocked = false; controlsVisible = true },
                modifier = Modifier.align(Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(end = 12.dp)
                    .size(if (embedded) 38.dp else 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99000000))
            ) {
                Icon(Icons.Default.Lock, contentDescription = "已锁定，点击解锁", tint = Color.White)
            }
        }
        if (gestureHint.isNotBlank()) {
            Text(gestureHint,
                Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC17191D))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        if (playbackState == Player.STATE_ENDED) {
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
        if (controlsVisible && !controlsLocked) {
            // Keep the overlay on the exact video bounds. Only edge controls avoid the cutout;
            // the center transport controls must remain centered on the actual video surface.
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent, Color.Transparent, Color(0xC9000000)))
            )) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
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
                        if (offlineOnly) "离线观看 · ${current.name}" else if (current.episodeNumber > 0)
                            "第 ${current.episodeNumber} 集" else "第 ${index + 1} / ${episodes.size} 集",
                        color = Color(0xFFD6DCE5), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (!embedded && !offlineOnly) {
                        IconButton(onClick = {
                            scope.launch {
                                val cfg = runCatching { CmsClient.api.appConfig().data }.getOrNull()
                                val member = runCatching { CmsClient.api.memberInfo().data }.getOrNull()
                                val allowed = member?.isVip == true || cfg?.allowNonmemberCast != 0
                                dlnaDialog = true
                                dlnaSearching = allowed
                                dlnaMessage = if (allowed) "" else "投屏功能当前仅对会员开放。"
                                if (allowed) {
                                    runCatching { DlnaRenderer.discover(context) }
                                        .onSuccess { dlnaDevices = it; if (it.isEmpty()) dlnaMessage = "未发现电视，请确认手机和电视连接同一 Wi-Fi。" }
                                        .onFailure { dlnaMessage = it.message ?: "搜索电视失败" }
                                    dlnaSearching = false
                                }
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
                            .windowInsetsPadding(WindowInsets.displayCutout)
                            .padding(end = 12.dp)
                            .size(if (embedded) 38.dp else 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x99000000))
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = "未锁定，点击锁定", tint = Color.White)
                    }
                }
                Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() },
                        modifier = Modifier.size(if (embedded) 48.dp else 64.dp)) {
                        Icon(if (isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                            contentDescription = if (isPlaying) "暂停" else "播放", tint = Color.White,
                            modifier = Modifier.size(if (embedded) 42.dp else 58.dp))
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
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
                                            position = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            position = (duration.coerceAtLeast(1L) * fraction).toLong()
                                        },
                                        onDragEnd = { player.seekTo(position) }
                                    )
                                }
                        ) {
                            val trackY = size.height / 2f
                            val progressX = (position.toFloat() / duration.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f) * size.width
                            drawLine(
                                color = Color(0x668B96A5),
                                start = androidx.compose.ui.geometry.Offset(0f, trackY),
                                end = androidx.compose.ui.geometry.Offset(size.width, trackY),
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
                        Text(formatPlaybackTime(duration), color = Color.White,
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Secondary play/pause control occupies the former bottom-left lock position.
                            IconButton(
                                onClick = { if (player.isPlaying) player.pause() else player.play() },
                                modifier = Modifier.size(if (embedded) 34.dp else 40.dp)
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "暂停" else "播放",
                                    tint = Color.White
                                )
                            }
                            if (!embedded) {
                            Box {
                                TextButton(onClick = { playerPanel = if (playerPanel == "episodes") "" else "episodes" },
                                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                                    Icon(Icons.Default.VideoLibrary, null, tint = Color.White,
                                        modifier = Modifier.size(if (embedded) 17.dp else 20.dp))
                                    Text("选集", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = playerPanel == "episodes",
                                    onDismissRequest = { playerPanel = "" },
                                    modifier = Modifier.background(Color(0xFF18212C)).heightIn(max = 300.dp)) {
                                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text("选择集数", color = Color.White, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { episodeDescending = !episodeDescending }) {
                                            Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                                        }
                                    }
                                    (if (episodeDescending) episodes.reversed() else episodes).chunked(4).forEach { row ->
                                        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            row.forEach { ep ->
                                                val epIndex = episodes.indexOf(ep)
                                                val selected = epIndex == index
                                                Surface(Modifier.weight(1f).padding(vertical = 3.dp).height(38.dp).clickable {
                                                    index = epIndex
                                                    onEpisodeSelected(epIndex)
                                                    playerPanel = ""
                                                    controlsVisible = true
                                                }, shape = RoundedCornerShape(9.dp),
                                                    color = if (selected) Color(0xFF183B59) else Color(0xFF252D38)) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(ep.name, color = if (selected) ModernAccent else Color.White,
                                                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                                    }
                                                }
                                            }
                                            repeat(4-row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                            if (sourceOptions.size > 1) Box {
                                TextButton(onClick = { playerPanel = if (playerPanel == "source") "" else "source" },
                                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                                    Text("线路", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                                DropdownMenu(expanded = playerPanel == "source",
                                    onDismissRequest = { playerPanel = "" },
                                    modifier = Modifier.background(Color(0xFF18212C))) {
                                    sourceOptions.forEachIndexed { sourceIndex, source ->
                                        DropdownMenuItem(
                                            text = { Text(source.name, color = if (sourceIndex == selectedSourceIndex) ModernAccent else Color.White) },
                                            trailingIcon = { if (sourceIndex == selectedSourceIndex) Icon(Icons.Default.Check, null, tint = ModernAccent) },
                                            onClick = { onSourceSelected(sourceIndex); playerPanel = ""; controlsVisible = true }
                                        )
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
                                DropdownMenu(
                                    expanded = playerPanel == "more",
                                    onDismissRequest = { playerPanel = "" },
                                    modifier = Modifier.background(Color(0xFF18212C))
                                        .widthIn(max = 286.dp).heightIn(max = 390.dp)
                                ) {
                                    if (playerPanel == "more") {
                                        DropdownMenuItem(
                                            text = { Text("跳过片头 / 片尾", color = Color.White) },
                                            leadingIcon = { Icon(Icons.Default.FastForward, null, tint = Color.White) },
                                            onClick = {
                                                val key = current.movieName.ifBlank { current.name }.hashCode()
                                                customSkipForMovie = skipPrefs.getBoolean("custom_" + key, false)
                                                val prefix = if (customSkipForMovie) "movie_" + key + "_" else ""
                                                skipIntroEnabled = skipPrefs.getBoolean(prefix + "intro_enabled", false)
                                                skipOutroEnabled = skipPrefs.getBoolean(prefix + "outro_enabled", false)
                                                introDurationText = skipPrefs.getString(prefix + "intro_time", "00:00") ?: "00:00"
                                                outroDurationText = skipPrefs.getString(prefix + "outro_time", "00:00") ?: "00:00"
                                                skipValidationError = ""
                                                // Close the menu first; show the editable settings in a separate dialog.
                                                playerPanel = ""
                                                skipSettingsDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (autoNextEnabled) "关闭自动连播" else "开启自动连播", color = Color.White) },
                                            onClick = {
                                                autoNextEnabled = !autoNextEnabled
                                                playerPrefs.edit().putBoolean("auto_next", autoNextEnabled).apply()
                                                if (!autoNextEnabled) { autoNextCancelled = true; autoNextCountdown = 0 }
                                                playerPanel = ""
                                            }
                                        )
                                    } else {
                                        Column(
                                            Modifier.width(260.dp).padding(12.dp).verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("跳过片头 / 片尾", color = Color.White, fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f))
                                                Switch(checked = customSkipForMovie, onCheckedChange = { customSkipForMovie = it })
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("自动跳过片头", color = Color.White, modifier = Modifier.weight(1f),
                                                    style = MaterialTheme.typography.bodySmall)
                                                Switch(checked = skipIntroEnabled, onCheckedChange = { skipIntroEnabled = it })
                                            }
                                            OutlinedTextField(value = introDurationText, onValueChange = { introDurationText = it },
                                                label = { Text("片头时长 mm:ss") }, singleLine = true)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("自动跳过片尾", color = Color.White, modifier = Modifier.weight(1f),
                                                    style = MaterialTheme.typography.bodySmall)
                                                Switch(checked = skipOutroEnabled, onCheckedChange = { skipOutroEnabled = it })
                                            }
                                            OutlinedTextField(value = outroDurationText, onValueChange = { outroDurationText = it },
                                                label = { Text("片尾提前跳过 mm:ss") }, singleLine = true)
                                            if (skipValidationError.isNotBlank()) Text(skipValidationError,
                                                color = Color(0xFFFF7777), style = MaterialTheme.typography.labelSmall)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                TextButton(onClick = { playerPanel = "" }) { Text("取消") }
                                                TextButton(onClick = {
                                                    val introMs = parsePlayerTime(introDurationText)
                                                    val outroMs = parsePlayerTime(outroDurationText)
                                                    if (introMs == null || outroMs == null) {
                                                        skipValidationError = "时间格式应为 mm:ss，秒数需为 00–59。"
                                                    } else {
                                                        val key = current.movieName.ifBlank { current.name }.hashCode()
                                                        val prefix = if (customSkipForMovie) "movie_" + key + "_" else ""
                                                        skipPrefs.edit().putBoolean("custom_" + key, customSkipForMovie)
                                                            .putBoolean(prefix + "intro_enabled", skipIntroEnabled)
                                                            .putString(prefix + "intro_time", introDurationText)
                                                            .putBoolean(prefix + "outro_enabled", skipOutroEnabled)
                                                            .putString(prefix + "outro_time", outroDurationText).apply()
                                                        skipSettingsVersion += 1
                                                        playerPanel = ""
                                                    }
                                                }) { Text("保存", color = ModernAccent) }
                                            }
                                        }
                                    }
                                }
                            }
                            }
                            if (embedded) {
                                // Keep both orientation actions clearly visible on the compact player.
                                TextButton(onClick = { onSetOrientation(false) },
                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)) {
                                    Icon(Icons.Default.StayCurrentPortrait, contentDescription = "竖屏",
                                        tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("竖屏", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(onClick = { onSetOrientation(true) },
                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)) {
                                    Icon(Icons.Default.StayCurrentLandscape, contentDescription = "横屏",
                                        tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("横屏", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                IconButton(onClick = onToggleOrientation, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "切换横竖屏", tint = Color.White)
                                }
                            }
                            IconButton(
                                onClick = onToggleFullscreen,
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

    if (skipSettingsDialog) {
        AlertDialog(
            onDismissRequest = { skipSettingsDialog = false },
            title = { Text("跳过片头 / 片尾") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("仅对当前影片生效", modifier = Modifier.weight(1f))
                        Switch(checked = customSkipForMovie, onCheckedChange = { customSkipForMovie = it })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("自动跳过片头", modifier = Modifier.weight(1f))
                        Switch(checked = skipIntroEnabled, onCheckedChange = { skipIntroEnabled = it })
                    }
                    OutlinedTextField(
                        value = introDurationText,
                        onValueChange = { introDurationText = it.filter { ch -> ch.isDigit() || ch == ':' }.take(8) },
                        label = { Text("片头时长 mm:ss") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("自动跳过片尾", modifier = Modifier.weight(1f))
                        Switch(checked = skipOutroEnabled, onCheckedChange = { skipOutroEnabled = it })
                    }
                    OutlinedTextField(
                        value = outroDurationText,
                        onValueChange = { outroDurationText = it.filter { ch -> ch.isDigit() || ch == ':' }.take(8) },
                        label = { Text("片尾提前跳过 mm:ss") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (skipValidationError.isNotBlank()) {
                        Text(skipValidationError, color = Color(0xFFFF7777), style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val introMs = parsePlayerTime(introDurationText)
                    val outroMs = parsePlayerTime(outroDurationText)
                    if (introMs == null || outroMs == null) {
                        skipValidationError = "时间格式应为 mm:ss，秒数需为 00–59。"
                    } else {
                        val key = current.movieName.ifBlank { current.name }.hashCode()
                        val prefix = if (customSkipForMovie) "movie_" + key + "_" else ""
                        skipPrefs.edit()
                            .putBoolean("custom_" + key, customSkipForMovie)
                            .putBoolean(prefix + "intro_enabled", skipIntroEnabled)
                            .putString(prefix + "intro_time", introDurationText)
                            .putBoolean(prefix + "outro_enabled", skipOutroEnabled)
                            .putString(prefix + "outro_time", outroDurationText)
                            .apply()
                        skipSettingsVersion += 1
                        skipValidationError = ""
                        skipSettingsDialog = false
                    }
                }) { Text("保存", color = ModernAccent) }
            },
            dismissButton = {
                TextButton(onClick = { skipSettingsDialog = false }) { Text("取消") }
            }
        )
    }

    if (showResumeDialog && pendingResumePosition > 0L) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("继续上次播放？") },
            text = { Text("上次看到 ${formatPlaybackTime(pendingResumePosition)}，要从这里继续吗？") },
            confirmButton = {
                TextButton(onClick = {
                    player.seekTo(pendingResumePosition)
                    player.play()
                    showResumeDialog = false
                    controlsVisible = true
                }) { Text("继续播放") }
            },
            dismissButton = {
                TextButton(onClick = {
                    player.seekTo(0L)
                    progressPrefs.edit().remove("progress_" + current.url).apply()
                    player.play()
                    showResumeDialog = false
                    controlsVisible = true
                }) { Text("从头播放") }
            }
        )
    }

    if (downloadDialog && !offlineOnly) AlertDialog(
        onDismissRequest = { downloadDialog = false },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("选择下载集数", color = Color(0xFF20242B), modifier = Modifier.weight(1f))
                TextButton(onClick = { episodeDescending = !episodeDescending }) {
                    Text(if (episodeDescending) "倒序 ↓" else "正序 ↑", color = ModernAccent)
                }
            }
        },
        text = {
            val orderedEpisodes = if (episodeDescending) episodes.reversed() else episodes
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().clickable {
                    selectedDownloadUrls = if (selectedDownloadUrls.size == episodes.size) emptySet()
                        else episodes.map { it.url }.toSet()
                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = selectedDownloadUrls.size == episodes.size,
                        onCheckedChange = {
                            selectedDownloadUrls = if (it) episodes.map { ep -> ep.url }.toSet() else emptySet()
                        })
                    Text("全选（${episodes.size} 集）", color = Color(0xFF303844))
                }
                orderedEpisodes.forEach { ep ->
                    Row(Modifier.fillMaxWidth().clickable {
                        selectedDownloadUrls = if (ep.url in selectedDownloadUrls) selectedDownloadUrls - ep.url
                            else selectedDownloadUrls + ep.url
                    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ep.url in selectedDownloadUrls,
                            onCheckedChange = { checked ->
                                selectedDownloadUrls = if (checked) selectedDownloadUrls + ep.url else selectedDownloadUrls - ep.url
                            })
                        Text(ep.name, color = Color(0xFF303844), modifier = Modifier.weight(1f))
                        if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) {
                            Text("已下载", color = Color(0xFF249B69), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val orderedEpisodes = if (episodeDescending) episodes.reversed() else episodes
                orderedEpisodes.filter { it.url in selectedDownloadUrls }.forEach(onDownload)
                downloadDialog = false
                selectedDownloadUrls = emptySet()
            }, enabled = selectedDownloadUrls.isNotEmpty()) {
                Text("下载 ${selectedDownloadUrls.size} 集")
            }
        },
        dismissButton = { TextButton(onClick = { downloadDialog = false }) { Text("取消") } }
    )
    if (dlnaDialog) AlertDialog(
        onDismissRequest = { dlnaDialog = false },
        title = { Text("选择智能电视") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (dlnaSearching) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp)); Text("正在搜索局域网电视…")
            }
            dlnaDevices.forEach { device ->
                TextButton(onClick = {
                    dlnaMessage = "正在连接：${device.name}"
                    scope.launch {
                        runCatching { DlnaRenderer.play(device, current.url, current.name) }
                            .onSuccess { dlnaMessage = "已发送播放指令，请查看电视。" }
                            .onFailure { dlnaMessage = it.message ?: "投屏失败" }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(device.name, color = ModernAccent) }
            }
            if (dlnaMessage.isNotBlank()) Text(dlnaMessage, color = ModernMuted)
        } },
        confirmButton = { TextButton(onClick = {
            dlnaSearching = true
            scope.launch {
                runCatching { DlnaRenderer.discover(context) }
                    .onSuccess { dlnaDevices = it; if (it.isEmpty()) dlnaMessage = "未发现电视，请检查同一 Wi-Fi。" }
                    .onFailure { dlnaMessage = it.message ?: "搜索失败" }
                dlnaSearching = false
            }
        }) { Text("重新搜索") } },
        dismissButton = { TextButton(onClick = { dlnaDialog = false }) { Text("关闭") } }
    )
}

private data class WatchHistoryEntry(val title: String, val poster: String, val episode: String, val url: String, val timestamp: Long)

private fun readWatchHistory(context: Context): List<WatchHistoryEntry> {
    val history = context.getSharedPreferences("play_history", Context.MODE_PRIVATE)
    return history.getString("items", "").orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        when {
            parts.size >= 5 -> WatchHistoryEntry(parts[0], parts[1], parts[2], parts[3], parts[4].toLongOrNull() ?: 0L)
            parts.size >= 3 -> WatchHistoryEntry(parts[0], "", parts[0], parts[1], parts[2].toLongOrNull() ?: 0L)
            else -> null
        }
    }.toList()
}

@Composable
private fun ModernProfile(
    onPlay: (PlayEpisode, Boolean) -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onAnnouncements: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val favoritePrefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var user by remember(context) { mutableStateOf(prefs.getString("username", "").orEmpty()) }
    val memberPrefs = remember(context, user) { context.getSharedPreferences("member_cache", Context.MODE_PRIVATE) }
    var memberVip by remember(user) { mutableStateOf(memberPrefs.getBoolean("vip_$user", false)) }
    var memberGroup by remember(user) { mutableStateOf(memberPrefs.getString("group_$user", "").orEmpty()) }
    var memberType by remember(user) { mutableStateOf(memberPrefs.getString("type_$user", "vip").orEmpty()) }
    var memberExpires by remember(user) { mutableLongStateOf(memberPrefs.getLong("expires_$user", 0L)) }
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
        runCatching { CmsClient.api.appConfig() }.onSuccess {
            if (it.code == 1) {
                appConfig = it.data
                emailRegister = it.data?.registrationEmailEnabled == 1 && it.data?.cmsEmailRegistration == 1 && it.data?.cmsPhoneRegistration != 1
            }
        }
    }
    LaunchedEffect(user) {
        noticeCount = runCatching { CmsClient.api.announcements().data.size }.getOrDefault(0)
        if (user.isNotBlank()) {
            memberLoading = true
            runCatching { CmsClient.api.memberInfo() }.onSuccess { response ->
                if (response.code == 1 && response.data != null) {
                    memberVip = response.data.isVip
                    memberGroup = response.data.groupName.orEmpty()
                    memberType = response.data.memberType
                    memberExpires = response.data.expiresAt
                    memberPrefs.edit().putBoolean("vip_$user", memberVip).putString("group_$user", memberGroup)
                        .putString("type_$user", memberType).putLong("expires_$user", memberExpires)
                        .putLong("sync_$user", System.currentTimeMillis()).apply()
                }
            }
            memberLoading = false
        }
    }
    var historyRefresh by remember { mutableIntStateOf(0) }
    val historyCount = remember(historyRefresh) { readWatchHistory(context).size }
    val downloads = OfflineDownloads.entries
    val completed = downloads.count { it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED }
    val favoriteCount = favoritePrefs.all.values.count { it == true }
    var cardCode by remember { mutableStateOf("") }
    var redeemMessage by remember { mutableStateOf("") }
    var redeemLoading by remember { mutableStateOf(false) }
    var showRedeemHistory by remember { mutableStateOf(false) }
    var redeemRecords by remember { mutableStateOf<List<RedeemRecord>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var sendingCode by remember { mutableStateOf(false) }
    val registrationCooldownPrefs = remember { context.getSharedPreferences("registration_cooldown", Context.MODE_PRIVATE) }
    fun remainingRegistrationCooldown(): Int {
        val deadline = registrationCooldownPrefs.getLong("email_deadline", 0L)
        return (((deadline - System.currentTimeMillis()).coerceAtLeast(0L) + 999L) / 1000L).toInt()
    }
    var codeCooldown by remember { mutableIntStateOf(remainingRegistrationCooldown()) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(codeCooldown) {
        if (codeCooldown > 0) {
            delay(1000)
            codeCooldown = remainingRegistrationCooldown()
        }
    }
    var showMemberCenter by remember { mutableStateOf(false) }
    if (user.isNotBlank()) {
    val recentWatch = remember(historyRefresh) { readWatchHistory(context).firstOrNull() }
    val recentProgress = remember(recentWatch, historyRefresh) { recentWatch?.let { context.getSharedPreferences("play_progress", Context.MODE_PRIVATE).getLong("progress_" + it.url, 0L) } ?: 0L }
    Column(Modifier.fillMaxSize().background(Color(0xFFF5F7FA)).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("个人中心", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("管理账号，继续你的观影旅程", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "账号设置", tint = Color(0xFF52647A), modifier = Modifier.size(25.dp)) }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).clickable(onClick = onSettings).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).clip(RoundedCornerShape(50)).background(Color(0xFFEAF1FA)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Person, null, tint = Color(0xFF52749D), modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (user.isNotBlank()) (prefs.getString("nickname", "").takeUnless { it.isNullOrBlank() } ?: user) else "欢迎来到影视猫",
                    color = Color(0xFF1D2735), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (user.isNotBlank()) "账号：" + user else "登录后同步会员权益与观影记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(if (user.isNotBlank()) Color(0xFF35A879) else Color(0xFF9AA5B3)))
                    Text(if (user.isNotBlank()) "已登录" else "未登录", color = if (user.isNotBlank()) Color(0xFF278A64) else ModernMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3))
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            ProfileStat(historyCount.toString(), "观看历史", onHistory, Modifier.weight(1f))
            ProfileStat(favoriteCount.toString(), "我的收藏", {}, Modifier.weight(1f))
            ProfileStat(downloads.size.toString(), "离线下载", onDownloads, Modifier.weight(1f))
        }
        if (user.isNotBlank()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF172B43), Color(0xFF304966))))
                .clickable { showMemberCenter = true }.padding(19.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Star, null, tint = Color(0xFFE7C77F), modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("会员中心", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(when { memberLoading -> "同步中"; memberVip -> "权益生效中"; memberType == "expired" -> "会员已过期"; else -> "尚未开通" },
                        color = Color(0xFFE7D6AD), style = MaterialTheme.typography.labelSmall)
                }
                Text(when {
                    memberLoading -> "正在获取会员信息…"
                    memberVip -> (if (memberType == "experience") "体验会员" else "VIP 会员") + " · " + memberGroup
                    memberType == "expired" -> "会员已到期，兑换卡密可重新开通"
                    else -> "开通会员，解锁更多观影权益"
                }, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (memberVip && memberExpires > 0L) "有效期至 " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(memberExpires * 1000L))
                        else "查看会员权益与卡密兑换", color = Color(0xFFCBD6E2), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("进入会员中心  ›", color = Color(0xFFE7C77F), fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF1FA)).clickable(onClick = onSettings).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, null, tint = Color(0xFF52749D)); Spacer(Modifier.width(10.dp))
                Text("登录后查看会员状态与专属权益", color = Color(0xFF34465C), modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF71839A))
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("我的服务", color = Color(0xFF202B39), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ProfileService(Icons.Default.History, "观看历史", onHistory)
                ProfileService(Icons.Default.FavoriteBorder, "我的收藏", {})
                ProfileService(Icons.Default.Download, "离线下载", onDownloads)
                ProfileService(Icons.Default.CardGiftcard, "卡密兑换") { if (user.isNotBlank()) showMemberCenter = true else onSettings() }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("最近观看", color = Color(0xFF202B39), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onHistory, contentPadding = PaddingValues(0.dp)) { Text("全部记录  ›", color = Color(0xFF6684A8)) }
            }
            if (recentWatch == null) {
                Box(Modifier.fillMaxWidth().height(86.dp), contentAlignment = Alignment.Center) { Text("还没有观看记录，去发现喜欢的影片吧", color = ModernMuted, style = MaterialTheme.typography.bodySmall) }
            } else {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable {
                    onPlay(PlayEpisode(recentWatch.episode, recentWatch.url, recentWatch.title, recentWatch.poster,
                        recentWatch.episode.filter(Char::isDigit).toIntOrNull() ?: 0), false)
                }, verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(posterUrl(recentWatch.poster), recentWatch.title, Modifier.size(76.dp, 102.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(recentWatch.title, color = Color(0xFF202B39), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("看到：" + recentWatch.episode, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { (recentProgress.toFloat() / 3600000f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)), color = Color(0xFF6C91BA), trackColor = Color(0xFFE9EEF4))
                        Text("点击继续播放", color = Color(0xFF6684A8), style = MaterialTheme.typography.labelSmall)
                    }
                    Icon(Icons.Default.PlayCircle, null, tint = Color(0xFF6684A8), modifier = Modifier.size(28.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 7.dp)) {
            Text("其他功能", color = Color(0xFF202B39), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 2.dp, top = 10.dp, bottom = 7.dp))
            ProfileSettingRow(Icons.Default.Campaign, "公告中心", if (noticeCount > 0) "有 $noticeCount 条可查看公告" else "查看站点公告", onAnnouncements)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Security, "账号与安全", "个人资料、密码与登录管理", onSettings)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Info, "关于影视猫", "版本信息与应用说明", onSettings)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (showMemberCenter) {
        AlertDialog(onDismissRequest = { showMemberCenter = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            title = { Text("会员中心", color = Color(0xFF202B39), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(when { memberLoading -> "会员状态同步中"; memberVip -> (if (memberType == "experience") "体验会员" else "VIP 会员") + " · " + memberGroup; memberType == "expired" -> "会员已过期"; else -> "当前为普通用户" },
                        color = Color(0xFF34465C), fontWeight = FontWeight.SemiBold)
                    if (memberVip && memberExpires > 0L) Text("有效期至 " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(memberExpires * 1000L)), color = ModernMuted)
                    OutlinedTextField(cardCode, { cardCode = it.uppercase() }, Modifier.fillMaxWidth(),
                        label = { Text("会员卡密 / 体验卡密") }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color(0xFF20242B), unfocusedTextColor = Color(0xFF20242B),
                            focusedLabelColor = ModernAccent, unfocusedLabelColor = ModernMuted,
                            focusedBorderColor = ModernAccent, unfocusedBorderColor = Color(0xFFD8DEE8),
                            cursorColor = ModernAccent, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
                        ))
                    if (redeemMessage.isNotBlank()) Text(redeemMessage, color = ModernAccent, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { scope.launch {
                        runCatching { CmsClient.api.redeemHistory() }.onSuccess { redeemRecords = it.data; showRedeemHistory = true }
                            .onFailure { redeemMessage = it.message ?: "读取兑换记录失败" }
                    } }) { Text("查看 / 刷新兑换记录", color = ModernAccent) }
                    if (showRedeemHistory) {
                        if (redeemRecords.isEmpty()) Text("暂无兑换记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                        redeemRecords.take(5).forEach { record ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text((if (record.cardType == "experience") "体验卡" else "VIP 卡") + " · " + record.days + " 天", color = Color(0xFF34465C), style = MaterialTheme.typography.bodySmall)
                                Text(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(record.createdAt * 1000L)), color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = {
                if (cardCode.isBlank()) redeemMessage = "请先输入卡密" else {
                    redeemLoading = true
                    scope.launch {
                        runCatching { CmsClient.api.redeemCard(cardCode.trim()) }.onSuccess { response ->
                            val body = response.body()
                            if (response.isSuccessful && body?.code == 1) {
                                redeemMessage = body.msg ?: "兑换成功"; cardCode = ""
                                runCatching { CmsClient.api.memberInfo() }.onSuccess { member ->
                                    if (member.code == 1 && member.data != null) {
                                        memberVip = member.data.isVip; memberGroup = member.data.groupName
                                        memberType = member.data.memberType; memberExpires = member.data.expiresAt
                                        memberPrefs.edit().putBoolean("vip_" + user, memberVip).putString("group_" + user, memberGroup)
                                            .putString("type_" + user, memberType).putLong("expires_" + user, memberExpires)
                                            .putLong("sync_" + user, System.currentTimeMillis()).apply()
                                    }
                                }
                                showRedeemHistory = false
                            } else redeemMessage = body?.msg ?: "兑换失败"
                        }.onFailure { redeemMessage = it.message ?: "网络请求失败" }
                        redeemLoading = false
                    }
                }
            }, enabled = !redeemLoading,
                colors = ButtonDefaults.buttonColors(containerColor = ModernAccent, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp)) {
                if (redeemLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                else Text("立即兑换")
            } },
            dismissButton = { TextButton(onClick = { showMemberCenter = false }) { Text("关闭") } })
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountCircle, null, tint = ModernAccent, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(if (register) "创建会员账号" else "欢迎回来", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
                        Text("登录网站会员，管理你的账号", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("用户名") }, singleLine = true, colors = fieldColors)
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), colors = fieldColors)
                if (register) OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(),
                    label = { Text("确认密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), colors = fieldColors)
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
                            singleLine = true, colors = fieldColors)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(emailCode, { emailCode = it }, Modifier.weight(1f), label = { Text("邮箱验证码") },
                                singleLine = true, colors = fieldColors)
                            OutlinedButton(
                                onClick = {
                                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) message = "请输入正确的邮箱地址"
                                    else {
                                        sendingCode = true
                                        scope.launch {
                                            runCatching { CmsClient.api.sendRegistrationCode("email", email.trim()) }
                                                .onSuccess { response ->
                                                    val body = response.body()
                                                    message = body?.msg ?: "验证码发送请求失败"
                                                    if (response.isSuccessful && body?.code == 1) {
                                                        val interval = (appConfig?.emailSendInterval ?: 60).coerceIn(30, 600)
                                                        registrationCooldownPrefs.edit().putLong("email_deadline", System.currentTimeMillis() + interval * 1000L).apply()
                                                        codeCooldown = interval
                                                    } else if ((body?.msg ?: "").contains("频繁") || (body?.msg ?: "").contains("过快")) {
                                                        val interval = (appConfig?.emailSendInterval ?: 60).coerceIn(30, 600)
                                                        registrationCooldownPrefs.edit().putLong("email_deadline", System.currentTimeMillis() + interval * 1000L).apply()
                                                        codeCooldown = interval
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
                Button(onClick = {
                    if (name.isBlank() || password.isBlank() || (register && password != confirm)) message = "请检查账号和密码"
                    else if (register && emailRegister && (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() || emailCode.isBlank())) message = "请填写邮箱和验证码"
                    else {
                        loading = true
                        scope.launch {
                            runCatching {
                                if (register) {
                                    val gate = CmsClient.api.checkRegistration(deviceKey, if (emailRegister) "email" else "username")
                                    if (!gate.isSuccessful || gate.body()?.code != 1) {
                                        throw IllegalStateException(gate.body()?.msg ?: "当前设备暂不能注册")
                                    }
                                }
                                if (register && emailRegister) CmsClient.api.registerByEmail(name.trim(), password, confirm, email.trim(), emailCode.trim())
                                else if (register) CmsClient.api.register(name.trim(), password, confirm)
                                else CmsClient.api.login(name.trim(), password)
                            }.onSuccess { response ->
                                val body = response.body()
                                if (response.isSuccessful && body?.code == 1) {
                                    if (register) {
                                        val loginResult = runCatching { CmsClient.api.login(name.trim(), password) }.getOrNull()
                                        if (loginResult?.isSuccessful == true && loginResult.body()?.code == 1) {
                                            prefs.edit().putString("username", name.trim()).apply()
                                            user = name.trim()
                                            val complete = runCatching { CmsClient.api.registrationComplete(deviceKey, android.os.Build.MODEL) }.getOrNull()
                                            val completeBody = complete?.body()
                                            message = if (complete?.isSuccessful == true && completeBody?.code == 1) {
                                                completeBody.msg ?: "注册成功，已自动登录"
                                            } else "注册成功，已自动登录；设备或奖励信息同步失败，请重新进入会员中心"
                                            password = ""; confirm = ""; emailCode = ""
                                        } else message = "注册成功，请使用新账号登录"
                                    } else {
                                        // 账号设备数量限制已停用：密码验证成功后直接登录，不再依赖设备绑定接口。
                                        prefs.edit().putString("username", name.trim()).apply()
                                        user = name.trim()
                                        message = "登录成功"
                                        password = ""
                                    }
                                } else message = body?.msg ?: "请求失败，请检查网站会员配置"
                            }.onFailure { message = it.message ?: "网络请求失败" }
                            loading = false
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !loading, shape = RoundedCornerShape(13.dp)) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(if (register) "注册" else "登录")
                }
                if (appConfig?.registrationEnabled != 0 && appConfig?.cmsRegistrationOpen != 0 && appConfig?.cmsUserStatus != 0 && (appConfig?.registrationEmailEnabled == 1 || appConfig?.registrationUsernameEnabled == 1)) {
                    TextButton(onClick = { register = !register; if (register) emailRegister = appConfig?.registrationEmailEnabled == 1 && appConfig?.cmsEmailRegistration == 1 && appConfig?.cmsPhoneRegistration != 1; message = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(if (register) "已有账号？返回登录" else "没有账号？立即注册", color = ModernAccent)
                    }
                } else {
                    Text("暂未开放注册", color = ModernMuted, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
                if (message.isNotBlank()) Text(message, color = ModernAccent)
            }
        }
    }

@Composable
private fun ProfileEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(ModernCard)
        .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(ModernRaised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = ModernAccent)
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Default.ChevronRight, null, tint = ModernMuted)
    }
}


@Composable
private fun ProfileQuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .clickable(onClick = onClick).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFEAF3FF)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = ModernAccent, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ModernHistoryPage(onBack: () -> Unit, onPlay: (PlayEpisode) -> Unit) {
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
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
            items(records, key = { it.url }) { record ->
                val watched = progress.getLong("progress_" + record.url, 0L)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                    .clickable { onPlay(PlayEpisode(record.episode, record.url, record.title, record.poster,
                        record.episode.filter(Char::isDigit).toIntOrNull() ?: 0)) }.padding(13.dp),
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
                            listOf(it.title, it.poster, it.episode, it.url, it.timestamp.toString()).joinToString("\t")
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
private fun ModernDownloads(onBack: () -> Unit, onPlay: (PlayEpisode) -> Unit) {
    val context = LocalContext.current
    val entries = OfflineDownloads.entries
    Column(Modifier.fillMaxSize().background(ModernBg).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
            Text("离线下载", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text("下载完成后可直接离线观看", color = ModernMuted)
        Spacer(Modifier.height(16.dp))
        if (entries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无下载任务", color = ModernMuted)
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.id }) { entry ->
                val completed = entry.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
                val percent = entry.percent.coerceIn(0f, 100f)
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(18.dp)).padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(posterUrl(entry.poster), entry.movieName.ifBlank { entry.name },
                        Modifier.size(58.dp, 78.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(listOf(entry.movieName.ifBlank { entry.name }, entry.name).distinct().joinToString(" · "),
                            color = Color(0xFF20242B), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(when (entry.state) {
                            androidx.media3.exoplayer.offline.Download.STATE_COMPLETED -> "下载完成 · 可离线观看"
                            androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING -> if (percent > 0f) "正在下载 · ${percent.toInt()}%" else "正在下载 · ${entry.bytesDownloaded / (1024 * 1024)} MB"
                            androidx.media3.exoplayer.offline.Download.STATE_QUEUED -> "等待下载"
                            androidx.media3.exoplayer.offline.Download.STATE_STOPPED -> "已暂停"
                            androidx.media3.exoplayer.offline.Download.STATE_FAILED -> "下载失败：" + (entry.errorMessage ?: "网络或播放源不支持下载")
                            else -> "下载任务已创建"
                        }, color = if (completed) Color(0xFF249B69) else ModernMuted, style = MaterialTheme.typography.labelSmall)
                        if (!completed && entry.state != androidx.media3.exoplayer.offline.Download.STATE_FAILED) {
                            if (percent > 0f) LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (entry.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED && !entry.errorMessage.isNullOrBlank()) {
                            Text(entry.errorMessage.orEmpty(), color = Color(0xFFB54747), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                        }
                    }
                    if (completed) IconButton(onClick = {
                        onPlay(PlayEpisode(entry.name, entry.url, entry.movieName, entry.poster, entry.episodeNumber))
                    }) { Icon(Icons.Default.PlayCircleFilled, "离线播放", tint = ModernAccent) }
                    IconButton(onClick = { OfflineDownloads.remove(context, entry) }) {
                        Icon(Icons.Default.DeleteOutline, "删除下载文件", tint = ModernMuted)
                    }
                }
            }
        }
    }
}


@Composable
private fun ModernAnnouncementsPage(onBack: () -> Unit) {
    var notices by remember { mutableStateOf<List<CmsAnnouncement>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<CmsAnnouncement?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshKey) {
        loading = true
        error = ""
        runCatching { CmsClient.api.announcements() }.onSuccess {
            if (it.code == 1) notices = it.data else { notices = emptyList(); error = it.msg ?: "公告读取失败" }
        }.onFailure { notices = emptyList(); error = it.message ?: "网络请求失败" }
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
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notices, key = { it.id }) { notice ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White)
                        .clickable { selected = notice }.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(when (notice.type) { "important" -> "重要"; "maintenance" -> "维护"; "activity" -> "活动"; else -> "公告" },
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
    if (selected != null) AlertDialog(
        onDismissRequest = { selected = null },
        title = { Text(selected?.title.orEmpty(), color = Color(0xFF20242B), fontWeight = FontWeight.Bold) },
        text = { Text(selected?.content.orEmpty(), color = Color(0xFF303846)) },
        confirmButton = { TextButton(onClick = { selected = null }) { Text("我知道了", color = ModernAccent) } },
        containerColor = Color.White
    )
}

@Composable
private fun ModernProfileSettings(onBack: () -> Unit, onLogout: () -> Unit, onCheckUpdates: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val username = prefs.getString("username", "").orEmpty()
    var nickname by remember { mutableStateOf(prefs.getString("nickname", "").orEmpty()) }
    var currentEmail by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var emailVerifyCode by remember { mutableStateOf("") }
    var emailCooldown by remember { mutableIntStateOf(0) }
    var sendingEmailCode by remember { mutableStateOf(false) }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVerifyMode by remember { mutableStateOf("old") }
    var passwordEmailCode by remember { mutableStateOf("") }
    var passwordCodeCooldown by remember { mutableIntStateOf(0) }
    var sendingPasswordCode by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        runCatching { CmsClient.api.memberInfo() }.onSuccess { if (it.code == 1) currentEmail = it.data?.userEmail.orEmpty() }
        runCatching { CmsClient.api.appConfig() }.onSuccess {
            if (it.code == 1) passwordVerifyMode = it.data?.passwordChangeVerifyMode ?: "old"
        }
    }
    LaunchedEffect(emailCooldown) { if (emailCooldown > 0) { delay(1000); emailCooldown-- } }
    LaunchedEffect(passwordCodeCooldown) { if (passwordCodeCooldown > 0) { delay(1000); passwordCodeCooldown-- } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回") }
            Text("个人信息设置", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(ModernCard).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AccountCircle, null, tint = ModernAccent, modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(nickname.ifBlank { username }, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text("账号：$username", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
        OutlinedButton(onClick = onCheckUpdates, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Update, null); Spacer(Modifier.width(8.dp)); Text("检查应用更新")
        }
        OutlinedTextField(nickname, { nickname = it }, Modifier.fillMaxWidth(), label = { Text("会员昵称（可选）") }, singleLine = true)
        Text("邮箱绑定", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
        Text(if (currentEmail.isBlank()) "当前尚未绑定邮箱" else "当前邮箱：${currentEmail.take(1)}****${currentEmail.substringAfter("@", "")}",
            color = ModernMuted, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(newEmail, { newEmail = it }, Modifier.fillMaxWidth(), label = { Text("新邮箱地址") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(emailVerifyCode, { emailVerifyCode = it }, Modifier.weight(1f), label = { Text("邮箱验证码") }, singleLine = true)
            OutlinedButton(onClick = {
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(newEmail.trim()).matches()) message = "请输入正确的新邮箱"
                else {
                    sendingEmailCode = true
                    scope.launch {
                        runCatching { CmsClient.api.sendBindEmailCode("email", newEmail.trim()) }.onSuccess { response ->
                            val body = response.body()
                            message = body?.msg ?: "验证码发送失败"
                            if (response.isSuccessful && body?.code == 1) {
                                val wait = runCatching { CmsClient.api.appConfig().data?.emailSendInterval ?: 60 }.getOrDefault(60)
                                emailCooldown = wait.coerceIn(30, 600)
                            }
                        }.onFailure { message = it.message ?: "验证码发送失败" }
                        sendingEmailCode = false
                    }
                }
            }, enabled = !sendingEmailCode && emailCooldown == 0 && !loading) {
                Text(when { sendingEmailCode -> "发送中"; emailCooldown > 0 -> "${emailCooldown}s"; else -> "获取验证码" })
            }
        }
        Button(onClick = {
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(newEmail.trim()).matches() || emailVerifyCode.isBlank()) message = "请填写正确的新邮箱和验证码"
            else {
                loading = true
                scope.launch {
                    runCatching { CmsClient.api.bindEmail("email", newEmail.trim(), emailVerifyCode.trim()) }.onSuccess { response ->
                        val body = response.body()
                        if (response.isSuccessful && body?.code == 1) {
                            currentEmail = newEmail.trim()
                            newEmail = ""; emailVerifyCode = ""
                            message = body.msg ?: "邮箱更换成功"
                        } else message = body?.msg ?: "邮箱更换失败"
                    }.onFailure { message = it.message ?: "网络请求失败" }
                    loading = false
                }
            }
        }, modifier = Modifier.fillMaxWidth(), enabled = !loading && newEmail.isNotBlank() && emailVerifyCode.isNotBlank()) { Text("验证并更换邮箱") }
        Text("修改密码", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
        Text(if (passwordVerifyMode == "email") "验证方式由后台设置：绑定邮箱验证码" else "验证方式由后台设置：旧密码",
            color = ModernMuted, style = MaterialTheme.typography.bodySmall)
        if (passwordVerifyMode == "old") {
            OutlinedTextField(oldPassword, { oldPassword = it }, Modifier.fillMaxWidth(), label = { Text("当前密码") },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
        } else {
            Text(if (currentEmail.isBlank()) "账号尚未绑定邮箱，请先完成邮箱绑定。" else "验证码将发送至：${currentEmail.take(1)}****${currentEmail.substringAfter("@", "")}",
                color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(passwordEmailCode, { passwordEmailCode = it }, Modifier.weight(1f),
                    label = { Text("邮箱验证码") }, singleLine = true)
                OutlinedButton(onClick = {
                    if (currentEmail.isBlank()) message = "请先绑定邮箱"
                    else {
                        sendingPasswordCode = true
                        scope.launch {
                            runCatching { CmsClient.api.sendPasswordCode() }.onSuccess { response ->
                                val body = response.body()
                                message = body?.msg ?: "验证码发送失败"
                                if (response.isSuccessful && body?.code == 1) {
                                    val wait = runCatching { CmsClient.api.appConfig().data?.emailSendInterval ?: 60 }.getOrDefault(60)
                                    passwordCodeCooldown = wait.coerceIn(30, 600)
                                }
                            }.onFailure { message = it.message ?: "验证码发送失败" }
                            sendingPasswordCode = false
                        }
                    }
                }, enabled = !sendingPasswordCode && passwordCodeCooldown == 0 && !loading) {
                    Text(when { sendingPasswordCode -> "发送中"; passwordCodeCooldown > 0 -> "${passwordCodeCooldown}s"; else -> "获取验证码" })
                }
            }
        }
        OutlinedTextField(newPassword, { newPassword = it }, Modifier.fillMaxWidth(), label = { Text("新密码（至少6位）") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(confirmPassword, { confirmPassword = it }, Modifier.fillMaxWidth(), label = { Text("确认新密码") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(onClick = {
            if (nickname.isBlank()) message = "昵称不能为空"
            else if (newPassword.isNotBlank() && newPassword.length < 6) message = "新密码至少需要6位"
            else if (newPassword.isNotBlank() && newPassword != confirmPassword) message = "两次新密码不一致"
            else if (newPassword.isNotBlank() && passwordVerifyMode == "old" && oldPassword.isBlank()) message = "请输入当前密码"
            else if (newPassword.isNotBlank() && passwordVerifyMode == "email" && passwordEmailCode.isBlank()) message = "请输入邮箱验证码"
            else {
                loading = true
                scope.launch {
                    try {
                        if (newPassword.isNotBlank()) {
                            val response = CmsClient.api.changePassword(
                                passwordVerifyMode, oldPassword, passwordEmailCode, newPassword, confirmPassword
                            )
                            val body = response.body()
                            if (response.isSuccessful && body?.code == 1) {
                                message = body.msg ?: "密码修改成功"
                                oldPassword = ""; passwordEmailCode = ""; newPassword = ""; confirmPassword = ""
                            } else message = body?.msg ?: "密码修改失败"
                        }
                        val profileResponse = CmsClient.api.updateInfo(nickname.trim().takeIf { it.isNotBlank() }, "", "", "")
                        val profileBody = profileResponse.body()
                        if (profileResponse.isSuccessful && profileBody?.code == 1) {
                            if (nickname.isNotBlank()) prefs.edit().putString("nickname", nickname.trim()).apply()
                            if (newPassword.isBlank()) message = profileBody.msg ?: "资料已更新"
                        } else if (newPassword.isBlank()) message = profileBody?.msg ?: "资料保存失败"
                    } catch (e: Exception) {
                        message = e.message ?: "网络请求失败"
                    }
                    loading = false
                }
            }
        }, modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !loading, shape = RoundedCornerShape(13.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("保存资料与密码")
        }
        if (message.isNotBlank()) Text(message, color = ModernAccent)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Icon(Icons.Default.Logout, null)
            Spacer(Modifier.width(8.dp))
            Text("退出登录")
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(value, color = Color(0xFF25364A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Text(label, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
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
    movie: Movie, vm: MovieViewModel, permissionGranted: Boolean? = true, onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit,
    onLogin: () -> Unit
) {
    val detail by vm.detail.collectAsState()
    LaunchedEffect(movie.vodId) { vm.loadDetail(movie.vodId, movie.vodName) }
    val data = detail.movie ?: movie
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorite by remember(data.vodId) { mutableStateOf(prefs.getBoolean(data.vodId.toString(), false)) }
    var sourceIndex by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableIntStateOf(0) }
    var descending by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var expanded by remember(data.vodPlayFrom, data.vodPlayUrl) { mutableStateOf(false) }
    var synopsisExpanded by remember(data.vodId) { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadSelection by remember { mutableStateOf(setOf<String>()) }
    var loginPrompt by remember { mutableStateOf(false) }
    val sources = remember(data.vodPlayFrom, data.vodPlayUrl, CmsClient.playerRemarks) {
        parsePlaySources(data, CmsClient.playerRemarks)
    }
    val eps = sources.getOrNull(sourceIndex)?.episodes.orEmpty()
    var selectedEpisodeIndex by remember(data.vodId, sourceIndex) { mutableIntStateOf(0) }
    var fullScreen by remember { mutableStateOf(false) }
    var landscapeMode by remember { mutableStateOf(true) }
    BackHandler(fullScreen) { fullScreen = false }
    PlayerWindowMode(fullScreen = fullScreen, landscapeMode = landscapeMode)
    val player = remember(data.vodId) {
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, false)).build()
    }
    DisposableEffect(player) { onDispose { player.release() } }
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
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (eps.isNotEmpty()) item {
                Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            data.vodName,
                            modifier = Modifier.weight(1f),
                            color = Color(0xFF1D1D1F),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (eps.isNotEmpty()) {
                            IconButton(
                                onClick = { if (selectedEpisodeIndex > 0) selectedEpisodeIndex-- },
                                enabled = selectedEpisodeIndex > 0,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.SkipPrevious, "上一集", modifier = Modifier.size(21.dp),
                                    tint = if (selectedEpisodeIndex > 0) Color(0xFF303030) else Color(0xFFBDBDBD))
                            }
                            IconButton(
                                onClick = { if (selectedEpisodeIndex < eps.lastIndex) selectedEpisodeIndex++ },
                                enabled = selectedEpisodeIndex < eps.lastIndex,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.SkipNext, "下一集", modifier = Modifier.size(21.dp),
                                    tint = if (selectedEpisodeIndex < eps.lastIndex) Color(0xFF303030) else Color(0xFFBDBDBD))
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            Modifier.weight(1.35f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("导演", color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                            Text(
                                data.vodDirector?.takeIf { it.isNotBlank() } ?: "暂无",
                                color = Color(0xFF414141),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("演员", color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                            Text(
                                data.vodActor?.takeIf { it.isNotBlank() } ?: "暂无",
                                color = Color(0xFF414141),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            Modifier.weight(0.85f),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                listOfNotNull(data.vodYear, data.vodArea, data.typeName)
                                    .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { " " },
                                color = Color(0xFF858585),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End
                            )
                            Text(
                                data.vodRemarks?.takeIf { it.isNotBlank() }
                                    ?: if (eps.isNotEmpty()) "共 " + eps.size + " 集" else "暂无播放信息",
                                color = Color(0xFF414141),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End
                            )
                        }
                    }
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
                            Text(eps.size.toString() + " 集", color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            sources.forEachIndexed { idx, src ->
                                FilterChip(selected = idx == sourceIndex, onClick = {
                                    sourceIndex = idx; selectedEpisodeIndex = 0; descending = false; expanded = false
                                }, colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF1D1D1F), selectedLabelColor = Color.White,
                                    containerColor = Color(0xFFF1F1EF), labelColor = Color(0xFF555555)
                                ), label = { Text(src.name, maxLines = 1) })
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
                        shown.chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { ep ->
                                    val episodePosition = eps.indexOf(ep)
                                    val isCurrentEpisode = episodePosition == selectedEpisodeIndex
                                    Surface(
                                        modifier = Modifier.weight(1f).height(40.dp).clickable {
                                            selectedEpisodeIndex = episodePosition
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (isCurrentEpisode) Color(0xFF1D1D1F) else Color(0xFFF1F1EF)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(ep.name, color = if (isCurrentEpisode) Color.White else Color(0xFF414141),
                                                fontWeight = if (isCurrentEpisode) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (eps.size > 15) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (expanded) "收起集数" else "查看全部 " + eps.size + " 集", color = Color(0xFF1D1D1F))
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
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("剧情简介", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    val synopsis = data.vodContent.orEmpty().ifBlank { "暂无剧情简介" }
                    Text(synopsis, color = Color(0xFF858585), maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (synopsis.length > 80) TextButton(onClick = { synopsisExpanded = !synopsisExpanded }) {
                        Text(if (synopsisExpanded) "收起简介" else "展开简介", color = Color(0xFF1D1D1F))
                    }
                }
        }
            }
            }
            if (eps.isNotEmpty()) {
                ModernPlayer(
                    modifier = if (fullScreen) Modifier.fillMaxSize().background(Color.Black)
                        else Modifier.align(Alignment.TopCenter)
                            .padding(top = padding.calculateTopPadding() + 10.dp, start = 14.dp, end = 14.dp)
                            .fillMaxWidth().aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(20.dp)).background(Color.Black),
                    episodes = eps, initialIndex = selectedEpisodeIndex, selectedIndex = selectedEpisodeIndex,
                    player = player, onEpisodeSelected = { selectedEpisodeIndex = it },
                    onBack = { if (fullScreen) fullScreen = false else onBack() },
                    onDownload = onDownload, permissionGranted = permissionGranted,
                    embedded = !fullScreen,
                    sourceOptions = sources, selectedSourceIndex = sourceIndex,
                    onSourceSelected = { newIndex -> sourceIndex = newIndex; selectedEpisodeIndex = 0 },
                    onToggleFullscreen = {
                        if (fullScreen) fullScreen = false else { fullScreen = true; landscapeMode = true }
                    },
                    onToggleOrientation = {
                        if (!fullScreen) { fullScreen = true; landscapeMode = true }
                        else landscapeMode = !landscapeMode
                    },
                    onSetOrientation = { landscape ->
                        fullScreen = true
                        landscapeMode = landscape
                    }
                )
            }
        }
    }
    if (showDownloads) AlertDialog(
        onDismissRequest = { showDownloads = false },
        title = { Text("选择下载的视频") },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = downloadSelection.size == eps.size && eps.isNotEmpty(), onCheckedChange = {
                        downloadSelection = if (it) eps.map { ep -> ep.url }.toSet() else emptySet()
                    })
                    Text("全选（" + eps.size + " 集）")
                }
                (if (descending) eps.asReversed() else eps).forEach { ep ->
                    Row(Modifier.fillMaxWidth().clickable {
                        downloadSelection = if (ep.url in downloadSelection) downloadSelection - ep.url else downloadSelection + ep.url
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ep.url in downloadSelection, onCheckedChange = {
                            downloadSelection = if (it) downloadSelection + ep.url else downloadSelection - ep.url
                        })
                        Text(ep.name, modifier = Modifier.weight(1f))
                        if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) Text("已下载", color = Color(0xFF777777))
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = downloadSelection.isNotEmpty(), onClick = {
            eps.filter { it.url in downloadSelection }.forEach(onDownload)
            showDownloads = false; downloadSelection = emptySet()
        }) { Text("加入下载 " + downloadSelection.size + " 集") } },
        dismissButton = { TextButton(onClick = { showDownloads = false }) { Text("取消") } }
    )
    if (loginPrompt) AlertDialog(
        onDismissRequest = { loginPrompt = false }, title = { Text("需要登录") },
        text = { Text("登录网站会员账号后即可收藏影片。") },
        confirmButton = { TextButton(onClick = { loginPrompt = false; onLogin() }) { Text("去登录") } },
        dismissButton = { TextButton(onClick = { loginPrompt = false }) { Text("取消") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernPlaybackPage(
    episodes: List<PlayEpisode>, initialIndex: Int, onBack: () -> Unit,
    onDownload: (PlayEpisode) -> Unit, offlineOnly: Boolean = false,
    permissionGranted: Boolean? = true,
    permissionCheckFailed: Boolean = false,
    onRetryPermission: () -> Unit = {},
    sourceOptions: List<PlaySource> = emptyList(),
    initialSourceIndex: Int = 0
) {
    if (episodes.isEmpty()) return
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val availableSources = remember(sourceOptions, episodes) {
        sourceOptions.ifEmpty { listOf(PlaySource("当前线路", episodes)) }
    }
    var activeSourceIndex by remember(availableSources) { mutableIntStateOf(initialSourceIndex.coerceIn(0, availableSources.lastIndex)) }
    val activeEpisodes = availableSources[activeSourceIndex].episodes.ifEmpty { episodes }
    var selectedIndex by remember { mutableIntStateOf(initialIndex.coerceIn(0, activeEpisodes.lastIndex)) }
    LaunchedEffect(activeEpisodes) { selectedIndex = selectedIndex.coerceIn(0, activeEpisodes.lastIndex) }
    var fullScreen by remember { mutableStateOf(false) }
    var landscapeMode by remember { mutableStateOf(false) }
    var descending by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var selectedDownloads by remember(activeEpisodes) { mutableStateOf(setOf(activeEpisodes.getOrNull(initialIndex.coerceIn(0, activeEpisodes.lastIndex))?.url.orEmpty())) }
    val current = activeEpisodes[selectedIndex.coerceIn(0, activeEpisodes.lastIndex)]
    val player = remember(offlineOnly) {
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(OfflineDownloads.mediaSourceFactory(context, offlineOnly)).build()
    }
    DisposableEffect(player) { onDispose { player.release() } }
    BackHandler(fullScreen) { fullScreen = false }
    PlayerWindowMode(fullScreen = fullScreen, landscapeMode = landscapeMode)
    Scaffold(containerColor = Color(0xFFF5F5F3), topBar = {
        if (!fullScreen) {
            TopAppBar(
                title = { Column {
                    Text(current.movieName.ifBlank { current.name }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (offlineOnly) "离线观看" else "正在播放 · " + current.name,
                        color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                } },
                navigationIcon = { IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color(0xFF1D1D1F))
                } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFFF5F5F3),
                    titleContentColor = Color(0xFF1D1D1F),
                    navigationIconContentColor = Color(0xFF1D1D1F)
                )
            )
        }
    }) { padding ->
        Box(Modifier.fillMaxSize()) {
            if (!fullScreen) {
                LazyColumn(Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) }
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { if (selectedIndex > 0) selectedIndex-- }, enabled = selectedIndex > 0,
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                            Icon(Icons.Default.SkipPrevious, null); Spacer(Modifier.width(3.dp)); Text("上一集")
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(current.name, color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text("正在播放", color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                        }
                        Button(onClick = { if (selectedIndex < activeEpisodes.lastIndex) selectedIndex++ },
                            enabled = selectedIndex < activeEpisodes.lastIndex, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D1D1F))) {
                            Text("下一集"); Spacer(Modifier.width(3.dp)); Icon(Icons.Default.SkipNext, null)
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("选集播放", color = Color(0xFF1D1D1F), fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium)
                                Text("共 " + activeEpisodes.size + " 集", color = Color(0xFF858585), style = MaterialTheme.typography.labelSmall)
                            }
                        if (availableSources.size > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                availableSources.forEachIndexed { idx, src ->
                                    FilterChip(selected = idx == activeSourceIndex, onClick = {
                                        activeSourceIndex = idx
                                        selectedIndex = 0
                                        selectedDownloads = setOf(availableSources[idx].episodes.firstOrNull()?.url.orEmpty())
                                        descending = false
                                        expanded = false
                                    }, colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF1D1D1F), selectedLabelColor = Color.White,
                                        containerColor = Color(0xFFF1F1EF), labelColor = Color(0xFF414141)
                                    ), label = { Text(src.name, maxLines = 1) })
                                }
                            }
                        }
                            TextButton(onClick = { descending = !descending }) {
                                Icon(Icons.Default.SwapVert, null, modifier = Modifier.size(17.dp))
                                Text(if (descending) "倒序" else "正序")
                            }
                            if (!offlineOnly) TextButton(onClick = {
                                selectedDownloads = setOf(current.url); showDownloads = true
                            }) {
                                Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp)); Text("下载")
                            }
                        }
                        val ordered = if (descending) activeEpisodes.asReversed() else activeEpisodes
                        val shown = if (expanded) ordered else ordered.take(15)
                        shown.chunked(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { ep ->
                                    val index = activeEpisodes.indexOf(ep)
                                    val active = index == selectedIndex
                                    Surface(
                                        modifier = Modifier.weight(1f).height(44.dp).clickable { selectedIndex = index },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (active) Color(0xFF1D1D1F) else Color(0xFFF1F1EF),
                                        border = null
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(ep.name, color = if (active) Color.White else Color(0xFF414141),
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (activeEpisodes.size > 15) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (expanded) "收起集数" else "查看全部 " + activeEpisodes.size + " 集", color = Color(0xFF1D1D1F))
                        }
                    }
                }

                }
            }
            ModernPlayer(
                modifier = if (fullScreen) Modifier.fillMaxSize().background(Color.Black)
                    else Modifier.align(Alignment.TopCenter)
                        .padding(top = padding.calculateTopPadding() + 10.dp, start = 14.dp, end = 14.dp)
                        .fillMaxWidth().aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp)).background(Color.Black),
                episodes = activeEpisodes, initialIndex = selectedIndex, selectedIndex = selectedIndex, player = player,
                onEpisodeSelected = { selectedIndex = it }, onBack = { if (fullScreen) fullScreen = false else onBack() },
                onDownload = onDownload, offlineOnly = offlineOnly, permissionGranted = permissionGranted,
                sourceOptions = availableSources, selectedSourceIndex = activeSourceIndex,
                onSourceSelected = { newSource ->
                    val episodeName = activeEpisodes.getOrNull(selectedIndex)?.name
                    val nextEpisodes = availableSources[newSource].episodes.ifEmpty { episodes }
                    activeSourceIndex = newSource
                    selectedIndex = nextEpisodes.indexOfFirst { it.name == episodeName }.takeIf { it >= 0 }
                        ?: selectedIndex.coerceIn(0, nextEpisodes.lastIndex)
                },
                embedded = !fullScreen, onToggleFullscreen = {
                    if (fullScreen) fullScreen = false else { fullScreen = true; landscapeMode = true }
                },
                onToggleOrientation = {
                    if (!fullScreen) { fullScreen = true; landscapeMode = true }
                    else landscapeMode = !landscapeMode
                },
                onSetOrientation = { landscape ->
                    fullScreen = true
                    landscapeMode = landscape
                },
                permissionCheckFailed = permissionCheckFailed, onRetryPermission = onRetryPermission
            )
        }
    }
    if (showDownloads && !offlineOnly) AlertDialog(
        onDismissRequest = { showDownloads = false }, title = { Text("选择下载的视频") },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = selectedDownloads.size == activeEpisodes.size, onCheckedChange = {
                        selectedDownloads = if (it) activeEpisodes.map { ep -> ep.url }.toSet() else emptySet()
                    })
                    Text("全选（" + activeEpisodes.size + " 集）")
                }
                (if (descending) activeEpisodes.asReversed() else activeEpisodes).forEach { ep ->
                    Row(Modifier.fillMaxWidth().clickable {
                        selectedDownloads = if (ep.url in selectedDownloads) selectedDownloads - ep.url else selectedDownloads + ep.url
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ep.url in selectedDownloads, onCheckedChange = {
                            selectedDownloads = if (it) selectedDownloads + ep.url else selectedDownloads - ep.url
                        })
                        Text(ep.name, modifier = Modifier.weight(1f))
                        if (OfflineDownloads.isCompleted(ep.url.hashCode().toString())) Text("已下载", color = Color(0xFF777777))
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = selectedDownloads.isNotEmpty(), onClick = {
            activeEpisodes.filter { it.url in selectedDownloads }.forEach(onDownload)
            showDownloads = false; selectedDownloads = emptySet()
        }) { Text("加入下载 " + selectedDownloads.size + " 集") } },
        dismissButton = { TextButton(onClick = { showDownloads = false }) { Text("取消") } }
    )
}
