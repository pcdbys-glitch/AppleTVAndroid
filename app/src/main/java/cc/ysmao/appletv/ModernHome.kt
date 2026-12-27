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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
internal fun ModernHome(vm: MovieViewModel, listState: androidx.compose.foundation.lazy.LazyListState, onMovie: (Movie) -> Unit, onCategory: (MovieCategory) -> Unit, onSearch: () -> Unit, allowAnnouncementPopup: Boolean) {
    val state by vm.state.collectAsState()
    val homeContext = LocalContext.current
    val homeSessionPrefs = remember(homeContext) { homeContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val homeUsername = homeSessionPrefs.getString("username", "").orEmpty()
    var homeIsVip by remember(homeUsername, state.adConfig) { mutableStateOf(false) }
    var homeVipChecked by remember(homeUsername, state.adConfig) { mutableStateOf(false) }
    LaunchedEffect(homeUsername, state.adConfig) {
        val cfg = state.adConfig
        homeVipChecked = false
        homeIsVip = if (homeUsername.isBlank() || cfg == null) false
            else cfg.isAdExempt(StartupDataCache.loadMemberInfo(homeContext, homeUsername))
        homeVipChecked = true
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
        val adConfig = state.adConfig
        val homeFeedStart = rememberFeedStart(adConfig, topCategories.map { it.typeId })
        val homeFeedVisible = feedVisible(adConfig) && adConfig?.feedHome == 1
        var homeFeedCount = 0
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
        if (adConfig != null && adConfig.homeBannerEnabled == 1 &&
            (adConfig.homeBannerExpiresAt <= 0L || System.currentTimeMillis() / 1000L < adConfig.homeBannerExpiresAt) &&
            adConfig.homeBannerImage.isNotBlank() &&
                (!adConfig.hasAdExemptions() || homeVipChecked) && !(adConfig.hasAdExemptions() && homeIsVip)) {
            item { ModernImageAd(adConfig.homeBannerImage, adConfig.homeBannerLink, "首页横幅广告", Modifier.padding(horizontal = 16.dp), heightDp = 96f, statSlot = "home_banner") }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(topCategories.take(8)) { item ->
                    val categoryIcon = when {
                        item.typeName.contains("电影") -> Icons.Default.Movie
                        item.typeName.contains("电视") || item.typeName.contains("剧") -> Icons.Default.LiveTv
                        item.typeName.contains("综艺") -> Icons.Default.WorkspacePremium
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
                val homeMovies = group.take(state.categoryLimit)
                val insertFeed = homeFeedVisible && homeFeedCount < (adConfig?.feedMax ?: 0) && homeFeedStart + homeFeedCount * (adConfig?.feedInterval ?: 12) < homeMovies.size
                val insertAt = homeFeedStart + homeFeedCount * (adConfig?.feedInterval ?: 12)
                if (insertFeed) homeFeedCount++
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(homeMovies.size + if (insertFeed && insertAt < homeMovies.size) 1 else 0) { index ->
                        if (insertFeed && index == insertAt) FeedPoster(adConfig!!,150) else {
                            val movie = homeMovies[index - if (insertFeed && index > insertAt) 1 else 0]
                            ModernPoster(movie) { onMovie(movie) }
                        }
                    }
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
