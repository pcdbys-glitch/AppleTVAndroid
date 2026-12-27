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
internal fun ModernSearch(
    vm: MovieViewModel, movies: List<Movie>,
    resultsGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    discoverGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onMovie: (Movie) -> Unit
) {
    val state by vm.state.collectAsState()
    val feedStart = rememberFeedStart(state.adConfig, movies.map { it.vodId })
    val searchFeedPositions = if (feedVisible(state.adConfig) && state.adConfig?.feedSearch == 1) feedPositions(movies.size,state.adConfig,feedStart) else emptyList()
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
                        gridItems((0 until (movies.size + searchFeedPositions.size)).toList()) { index ->
                            val ad = searchFeedPositions.indices.any { searchFeedPositions[it] + it == index }
                            if (ad) FeedPoster(state.adConfig!!,150,"search_feed") else {
                                val movie = movies[index - searchFeedPositions.indices.count { searchFeedPositions[it] + it < index }]
                                ModernPoster(movie,150) { onMovie(movie) }
                            }
                        }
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
