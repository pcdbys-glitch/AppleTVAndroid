package cc.ysmao.appletv

import android.os.Bundle
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage

private val Bg = Color(0xFF090B10)
private val Panel = Color(0xFF171B24)
private val Accent = Color(0xFFE4B65C)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppleTheme { AppleTVApp() } }
    }
}

@Composable
fun AppleTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Accent,
        onBackground = Color.White, onSurface = Color.White), content = content)
}

@Composable
fun AppleTVApp(vm: MovieViewModel = viewModel()) {
    var selectedMovie by remember { mutableStateOf<Movie?>(null) }
    var playing by remember { mutableStateOf<List<PlayEpisode>?>(null) }
    BackHandlerCompat(enabled = playing != null || selectedMovie != null) {
        if (playing != null) playing = null else selectedMovie = null
    }
    when {
        playing != null -> PlayerScreen(candidates = playing!!, onBack = { playing = null })
        selectedMovie != null -> DetailScreen(movie = selectedMovie!!, vm = vm,
            onBack = { selectedMovie = null }, onPlay = { candidates -> playing = candidates })
        else -> HomeScreen(vm = vm, onMovieClick = { selectedMovie = it }, onContinuePlay = { playing = listOf(it) })
    }
}

@Composable
private fun BackHandlerCompat(enabled: Boolean, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
fun HomeScreen(vm: MovieViewModel = viewModel(), onMovieClick: (Movie) -> Unit = {}, onContinuePlay: (PlayEpisode) -> Unit = {}) {
    val state by vm.state.collectAsState()
    var keyword by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val historyPrefs = remember(context) { context.getSharedPreferences("play_history", android.content.Context.MODE_PRIVATE) }
    val recentEpisode = remember(context) {
        PlayEpisode(historyPrefs.getString("name", "").orEmpty(), historyPrefs.getString("url", "").orEmpty())
            .takeIf { it.url.isNotBlank() }
    }
    LaunchedEffect(Unit) { vm.loadHome() }
    Scaffold(containerColor = Bg) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("APPLE", color = Accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(" TV", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.Search, contentDescription = "搜索", tint = Color.White)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(value = keyword, onValueChange = { keyword = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索电影、电视剧、动漫") }, singleLine = true,
                trailingIcon = { TextButton(onClick = { vm.search(keyword) }) { Text("搜索") } },
                shape = RoundedCornerShape(14.dp))
            recentEpisode?.let { recent ->
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).clickable { onContinuePlay(recent) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("继续观看", color = Accent, fontWeight = FontWeight.Bold)
                        Text(recent.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("继续播放  ▶", color = Accent)
                }
                Spacer(Modifier.height(14.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text(if (keyword.isBlank()) "为你推荐" else "搜索结果", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            when {
                state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
                state.error != null -> Text(state.error!!, color = Color(0xFFFF8A80), modifier = Modifier.padding(vertical = 18.dp))
                state.movies.isEmpty() -> Text("暂无影片数据，请检查 CMS API 是否开放。", color = Color.LightGray)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.movies, key = { it.vodId }) { movie ->
                        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).clickable { onMovieClick(movie) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = movie.vodPic, contentDescription = movie.vodName, modifier = Modifier.size(width = 88.dp, height = 116.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(movie.vodName, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(6.dp))
                                Text(movie.vodRemarks.orEmpty(), color = Accent, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(6.dp))
                                Text(movie.typeName.orEmpty(), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                Text("查看详情  ›", color = Accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailScreen(movie: Movie, vm: MovieViewModel, onBack: () -> Unit, onPlay: (List<PlayEpisode>) -> Unit) {
    val detailState by vm.detail.collectAsState()
    LaunchedEffect(movie.vodId) { vm.loadDetail(movie.vodId, movie.vodName) }
    val fullMovie = detailState.movie ?: movie
    val context = androidx.compose.ui.platform.LocalContext.current
    val favorites = remember(context) { context.getSharedPreferences("favorites", android.content.Context.MODE_PRIVATE) }
    var isFavorite by remember(fullMovie.vodId) { mutableStateOf(false) }
    LaunchedEffect(fullMovie.vodId) { isFavorite = favorites.getBoolean(fullMovie.vodId.toString(), false) }
    val sources = remember(fullMovie.vodPlayFrom, fullMovie.vodPlayUrl) { parsePlaySources(fullMovie) }
    var sourceIndex by remember(sources) { mutableIntStateOf(0) }
    Scaffold(containerColor = Bg, topBar = {
        TopAppBarDark(title = fullMovie.vodName, onBack = onBack)
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                    AsyncImage(model = fullMovie.vodPic, contentDescription = fullMovie.vodName,
                        modifier = Modifier.size(width = 116.dp, height = 156.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(fullMovie.vodName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${fullMovie.vodYear.orEmpty()}  ${fullMovie.vodArea.orEmpty()}", color = Color.LightGray)
                        Text("${fullMovie.vodScore?.takeIf { it.isNotBlank() }?.let { "评分 $it" } ?: "暂无评分"}", color = Accent)
                        Text("导演：${fullMovie.vodDirector.orEmpty()}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        Text("主演：${fullMovie.vodActor.orEmpty()}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        OutlinedButton(onClick = {
                            isFavorite = !isFavorite
                            favorites.edit().putBoolean(fullMovie.vodId.toString(), isFavorite).apply()
                        }) {
                            Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "收藏", tint = if (isFavorite) Color(0xFFFF6B81) else Accent)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFavorite) "已收藏" else "收藏影片")
                        }
                    }
                }
            }
            item {
                Text("剧情简介", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(fullMovie.vodContent.orEmpty().ifBlank { "暂无简介" }, color = Color(0xFFB9C0CC), style = MaterialTheme.typography.bodyMedium)
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("播放列表", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    if (detailState.loading) CircularProgressIndicator(Modifier.size(18.dp), color = Accent, strokeWidth = 2.dp)
                }
                if (detailState.error != null) Text(detailState.error!!, color = Color(0xFFFF8A80))
            }
            if (sources.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                        if (detailState.loading) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = Accent)
                                Spacer(Modifier.height(12.dp))
                                Text("正在加载播放资源…", color = Color.LightGray)
                            }
                        } else {
                            Text("暂时没有可播放内容", color = Color.LightGray)
                        }
                    }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sources.forEachIndexed { index, source ->
                            FilterChip(selected = sourceIndex == index, onClick = { sourceIndex = index },
                                label = { Text(source.name) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black))
                        }
                    }
                }
                val episodes = sources.getOrNull(sourceIndex)?.episodes.orEmpty()
                item { Text("共 ${episodes.size} 集", color = Color.LightGray, style = MaterialTheme.typography.bodySmall) }
                items(episodes) { episode ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).clickable {
                        val episodeIndex = episodes.indexOf(episode)
                        val orderedSources = listOfNotNull(sources.getOrNull(sourceIndex)) + sources.filterIndexed { index, _ -> index != sourceIndex }
                        val candidates = orderedSources.mapNotNull { it.episodes.getOrNull(episodeIndex) }.distinctBy { it.url }
                        onPlay(candidates.ifEmpty { listOf(episode) })
                    }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(episode.name, modifier = Modifier.weight(1f))
                        Text("播放  ▶", color = Accent)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopAppBarDark(title: String, onBack: () -> Unit) {
    TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "返回") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, titleContentColor = Color.White, navigationIconContentColor = Color.White))
}

@Composable
private fun PlayerScreen(candidates: List<PlayEpisode>, onBack: () -> Unit) {
    if (candidates.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("播放地址暂不可用", color = Color.White)
                TextButton(onClick = onBack) { Text("返回", color = Accent) }
            }
        }
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? ComponentActivity
    val prefs = remember(context) { context.getSharedPreferences("play_progress", android.content.Context.MODE_PRIVATE) }
    var candidateIndex by remember(candidates) { mutableIntStateOf(0) }
    var switchMessage by remember(candidates) { mutableStateOf<String?>(null) }
    val episode = candidates.getOrNull(candidateIndex) ?: candidates.first()
    LaunchedEffect(episode.url) {
        context.getSharedPreferences("play_history", android.content.Context.MODE_PRIVATE).edit()
            .putString("name", episode.name).putString("url", episode.url).apply()
    }
    val player = remember(candidates) {
        runCatching {
            ExoPlayer.Builder(context.applicationContext).build().apply {
                setMediaItem(MediaItem.fromUri(candidates.first().url))
                prepare()
            }
        }.getOrNull()
    }
    if (player == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("播放器初始化失败", color = Color.White)
                TextButton(onClick = onBack) { Text("返回", color = Accent) }
            }
        }
        return
    }

    // Full-screen landscape playback; restore the previous orientation and system bars on exit.
    DisposableEffect(activity) {
        val oldOrientation = activity?.requestedOrientation
        val oldUi = activity?.window?.decorView?.systemUiVisibility ?: 0
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.window?.decorView?.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        onDispose {
            activity?.requestedOrientation = oldOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.decorView?.systemUiVisibility = oldUi
        }
    }

    DisposableEffect(player, candidates) {
        var restored = false
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!restored && playbackState == Player.STATE_READY) {
                    val activeUrl = candidates.getOrNull(candidateIndex)?.url ?: candidates.first().url
                    val saved = prefs.getLong(activeUrl.hashCode().toString(), 0L)
                    if (saved > 5_000L && saved < (player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE) - 5_000L) {
                        player.seekTo(saved)
                    }
                    restored = true
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (candidateIndex < candidates.lastIndex) {
                    val next = candidateIndex + 1
                    candidateIndex = next
                    switchMessage = "当前线路播放失败，正在切换到备用线路 ${next + 1}/${candidates.size}…"
                    player.setMediaItem(MediaItem.fromUri(candidates[next].url))
                    player.prepare()
                    player.playWhenReady = true
                } else {
                    switchMessage = "所有可用线路均播放失败，请尝试其他集数或稍后重试。"
                }
            }
        }
        player.addListener(listener)
        onDispose {
            if (player.currentPosition > 0L) prefs.edit().putLong(player.currentMediaItem?.localConfiguration?.uri.toString().hashCode().toString(), player.currentPosition).apply()
            player.removeListener(listener)
            player.release()
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().background(Bg).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(episode.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("线路 ${candidateIndex + 1}/${candidates.size}", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            AndroidView(factory = { ctx -> PlayerView(ctx).apply {
                this.player = player
                useController = true
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            } }, modifier = Modifier.fillMaxSize(), onRelease = { it.player = null })
        }
        switchMessage?.let { Text(it, color = Color(0xFFFFD180), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
    }
}
