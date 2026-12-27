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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModernCategories(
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
                            cat.typeName.contains("综艺") -> Icons.Default.WorkspacePremium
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
        val feedStart = rememberFeedStart(state.adConfig, "$activeTypeId")
        val feedPositions = if (feedVisible(state.adConfig) && state.adConfig?.feedCategory == 1) feedPositions(categoryItems.size,state.adConfig,feedStart) else emptyList()
        val gridEntries: List<Movie?> = buildList {
            categoryItems.forEachIndexed { index, movie ->
                if (index in feedPositions) add(null)
                add(movie)
            }
        }
        val trailingCount = if (feedPositions.isNotEmpty()) gridEntries.size % 3 else 0
        val regularCount = gridEntries.size - trailingCount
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
                        gridItems(gridEntries.take(regularCount)) { movie ->
                            if (movie == null) FeedPoster(state.adConfig!!,104,"category_feed")
                            else ModernPoster(movie,104) { onMovie(movie) }
                        }
                        if (trailingCount > 0) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.Top) {
                                    gridEntries.takeLast(trailingCount).forEach { movie ->
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                            if (movie == null) Box(Modifier.fillMaxWidth()) { FeedPoster(state.adConfig!!,104,"category_feed") }
                                            else ModernPoster(movie,104) { onMovie(movie) }
                                        }
                                    }
                                }
                            }
                        }

                    }
                }
                if (categoryError != null) {
                    Text(categoryError, color = Color(0xFFD06A6A),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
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
            }
        }
    }
}
