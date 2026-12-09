package cc.ysmao.appletv

import android.content.Context
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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

private val ModernBg = Color(0xFFF6F7F9)
private val ModernCard = Color(0xFFFFFFFF)
private val ModernRaised = Color(0xFFE9EDF2)
private val ModernAccent = Color(0xFF2878D0)
private val ModernMuted = Color(0xFF687383)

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
    val state by vm.state.collectAsState()
    BackHandler(episodes.isNotEmpty() || movie != null || category != null) {
        when {
            episodes.isNotEmpty() -> episodes = emptyList()
            movie != null -> movie = null
            category != null -> category = null
        }
    }
    when {
        episodes.isNotEmpty() -> ModernPlayer(episodes, episodeIndex, { episodes = emptyList() }) {
            OfflineDownloads.enqueue(context, it)
        }
        movie != null -> ModernDetail(movie!!, vm, { movie = null }, { list, index ->
            episodes = list
            episodeIndex = index
        }) { OfflineDownloads.enqueue(context, it) }
        else -> Scaffold(
            containerColor = ModernBg,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val labels = listOf("首页", "分类", "搜索", "下载", "我的")
                    val icons = listOf(Icons.Default.Home, Icons.Default.Explore, Icons.Default.Search, Icons.Default.Download, Icons.Default.Person)
                    labels.forEachIndexed { index, label ->
                        NavigationBarItem(selected = tab == index, onClick = { tab = index; category = null },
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
                    0 -> ModernHome(vm, { movie = it }) { category = it; vm.loadCategory(it.typeId); tab = 1 }
                    1 -> ModernCategories(state, category, { category = it; vm.loadCategory(it.typeId) },
                        { category = null }, { movie = it })
                    2 -> ModernSearch(vm, state.movies) { movie = it }
                    3 -> ModernDownloads { episode -> episodes = listOf(episode); episodeIndex = 0 }
                    else -> ModernProfile()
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

@Composable
private fun ModernHome(vm: MovieViewModel, onMovie: (Movie) -> Unit, onCategory: (MovieCategory) -> Unit) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { if (state.movies.isEmpty()) vm.loadHome() }
    val categories = if (state.categories.isNotEmpty()) state.categories.filter { it.typePid == 0 }
        else state.movies.distinctBy { it.typeId }.map { MovieCategory(it.typeId, 0, it.typeName.orEmpty()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("APPLE TV", color = Color(0xFF20242B), fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
                    Text("好内容，随时看", color = ModernMuted)
                }
            }
        }
        if (state.movies.isNotEmpty()) item {
            val featured = state.movies.sortedByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }.take(6)
            val pager = rememberPagerState(pageCount = { featured.size })
            LaunchedEffect(featured.size) {
                while (featured.size > 1) {
                    delay(4500)
                    pager.animateScrollToPage((pager.currentPage + 1) % featured.size)
                }
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(220.dp)) { page ->
                val hero = featured[page]
                Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(22.dp)).background(ModernRaised).clickable { onMovie(hero) }) {
                    AsyncImage(posterUrl(hero.vodPic), hero.vodName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEEF6F7F9)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                        Text("苹果CMS · 精选", color = ModernAccent)
                        Text(hero.vodName, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                        Text("立即观看  ›", color = Color(0xFF20242B))
                    }
                }
            }
        }
        item {
            ModernSection("内容分类", "按类型探索")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(categories) { item ->
                    Column(Modifier.width(112.dp).height(84.dp).clip(RoundedCornerShape(15.dp))
                        .background(ModernRaised).clickable { onCategory(item) }.padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween) {
                        Icon(Icons.Default.Movie, contentDescription = null, tint = ModernAccent)
                        Text(item.typeName, color = Color(0xFF20242B), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (state.loading && state.movies.isEmpty()) item {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ModernAccent) }
        }
        item {
            ModernSection("正在热播", "热门影视")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(state.movies.sortedByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }.take(24), key = { it.vodId }) { ModernPoster(it) { onMovie(it) } }
            }
        }
        categories.take(8).forEach { cat ->
            val group = state.categoryMovies[cat.typeId].orEmpty().sortedByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
            if (group.isNotEmpty()) item {
                ModernSection(cat.typeName, "为你挑选", { onCategory(cat) })
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(group.take(12), key = { it.vodId }) { ModernPoster(it) { onMovie(it) } }
                }
            }
        }
        if (state.error != null && state.movies.isEmpty()) item {
            Text("加载失败，点击重试", color = ModernAccent, modifier = Modifier.clickable { vm.loadHome() }.padding(20.dp))
        }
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("全部分类", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
            items(categories.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { cat ->
                        Column(Modifier.weight(1f).height(105.dp).clip(RoundedCornerShape(18.dp))
                            .background(ModernCard).clickable { onSelect(cat) }.padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = ModernAccent)
                            Text(cat.typeName, color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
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
            if (state.loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ModernAccent) }
            else LazyVerticalGrid(columns = GridCells.Fixed(3), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                gridItems(state.categoryMovies[selected.typeId].orEmpty(), key = { it.vodId }) { ModernPoster(it, 104) { onMovie(it) } }
            }
        }
    }
}

@Composable
private fun ModernSearch(vm: MovieViewModel, movies: List<Movie>, onMovie: (Movie) -> Unit) {
    val state by vm.state.collectAsState()
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Text("搜索影片", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(18.dp))
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("输入片名或关键词") }, singleLine = true,
            trailingIcon = { IconButton(onClick = { vm.search(query) }) { Icon(Icons.Default.Search, null, tint = ModernAccent) } })
        if (state.loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ModernAccent) }
        else LazyVerticalGrid(columns = GridCells.Fixed(3), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            gridItems(movies, key = { it.vodId }) { ModernPoster(it, 104) { onMovie(it) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModernDetail(movie: Movie, vm: MovieViewModel, onBack: () -> Unit,
                         onPlay: (List<PlayEpisode>, Int) -> Unit, onDownload: (PlayEpisode) -> Unit) {
    val detail by vm.detail.collectAsState()
    LaunchedEffect(movie.vodId) { vm.loadDetail(movie.vodId, movie.vodName) }
    val data = detail.movie ?: movie
    val context = LocalContext.current
    val fav = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var favorite by remember(data.vodId) { mutableStateOf(fav.getBoolean(data.vodId.toString(), false)) }
    val sources = remember(data.vodPlayFrom, data.vodPlayUrl) { parsePlaySources(data) }
    var sourceIndex by remember(sources) { mutableIntStateOf(0) }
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
                Box(Modifier.fillMaxWidth().height(228.dp).background(ModernRaised)) {
                    AsyncImage(posterUrl(data.vodPic), data.vodName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x11FFFFFF), ModernBg))))
                    Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(data.vodName, color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                            Text(listOfNotNull(data.vodYear, data.vodArea, data.typeName).joinToString(" · "), color = Color(0xFF20242B))
                            Text("评分 " + (data.vodScore ?: "暂无"), color = ModernAccent)
                        }
                        IconButton(onClick = {
                            favorite = !favorite
                            fav.edit().putBoolean(data.vodId.toString(), favorite).apply()
                        }) { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                            tint = if (favorite) Color(0xFFFF7085) else Color(0xFF20242B)) }
                    }
                }
            }
            item {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("影片简介", color = Color(0xFF20242B), fontWeight = FontWeight.Bold)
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
                val show = if (expanded) eps else eps.take(20)
                item { Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("共 " + eps.size + " 集", color = ModernMuted)
                    Spacer(Modifier.weight(1f))
                    if (eps.isNotEmpty()) {
                        TextButton(onClick = { selectMode = !selectMode; selectedDownloadUrls = emptySet() }) {
                            Text(if (selectMode) "取消选择" else "批量选择", color = ModernAccent)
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
                                 .background(ModernCard).clickable { onPlay(eps, eps.indexOf(ep)) }.padding(4.dp),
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
}

private class ArtPlayerBridge(private val onFullscreen: (Boolean) -> Unit) {
    @JavascriptInterface fun setFullscreen(enabled: Boolean) { onFullscreen(enabled) }
}

@Composable
private fun ModernPlayer(episodes: List<PlayEpisode>, initialIndex: Int, onBack: () -> Unit, onDownload: (PlayEpisode) -> Unit) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val scope = rememberCoroutineScope()
    var index by remember(episodes) { mutableIntStateOf(initialIndex.coerceIn(0, episodes.lastIndex)) }
    var fullscreen by remember { mutableStateOf(false) }
    var chooseEpisode by remember { mutableStateOf(false) }
    var dlnaDialog by remember { mutableStateOf(false) }
    var dlnaSearching by remember { mutableStateOf(false) }
    var dlnaDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var dlnaMessage by remember { mutableStateOf("") }
    val current = episodes[index]

    DisposableEffect(activity, fullscreen) {
        val oldOrientation = activity?.requestedOrientation
        val oldUi = activity?.window?.decorView?.systemUiVisibility ?: 0
        if (fullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.decorView?.systemUiVisibility = oldUi
        }
        onDispose {
            activity?.requestedOrientation = oldOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.decorView?.systemUiVisibility = oldUi
        }
    }
    LaunchedEffect(current.url) {
        context.getSharedPreferences("play_history", Context.MODE_PRIVATE).edit()
            .putString("name", current.name).putString("url", current.url).apply()
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        if (!fullscreen) Row(Modifier.fillMaxWidth().background(Color(0xFF11151D)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(current.name, color = Color.White, maxLines = 1)
                Text("第 " + (index + 1) + " / " + episodes.size + " 集", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = {
                dlnaDialog = true; dlnaSearching = true; dlnaMessage = ""
                scope.launch {
                    runCatching { DlnaRenderer.discover(context) }
                        .onSuccess { dlnaDevices = it; if (it.isEmpty()) dlnaMessage = "未发现电视。请确认手机和电视连接同一 Wi-Fi，并开启电视DLNA功能。" }
                        .onFailure { dlnaMessage = it.message ?: "搜索电视失败" }
                    dlnaSearching = false
                }
            }) { Icon(Icons.Default.Cast, null, tint = Color(0xFF64B5F6)) }
            IconButton(onClick = { onDownload(current) }) { Icon(Icons.Default.Download, null, tint = Color(0xFF64B5F6)) }
            IconButton(onClick = { fullscreen = true }) { Icon(Icons.Default.Fullscreen, null, tint = Color.White) }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
        key(current.url) {
            AndroidView(factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(ArtPlayerBridge { enabled ->
                        activity?.runOnUiThread { fullscreen = enabled }
                    }, "NativePlayer")
                    val safeUrl = current.url.replace("&", "&amp;").replace("\"", "&quot;")
                    val html = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/artplayer@5.2.2/dist/artplayer.css">
<style>html,body,#player{margin:0;width:100%;height:100%;background:#000;overflow:hidden}.art-video-player{width:100%!important;height:100%!important}</style>
</head><body><div id="player"></div>
<script src="https://cdn.jsdelivr.net/npm/hls.js@1.5.18/dist/hls.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/artplayer@5.2.2/dist/artplayer.js"></script>
<script>
(function(){
if(!window.Artplayer){document.body.innerHTML='<div style="color:white;padding:20px">播放器组件加载失败，请检查网络后重试</div>';return;}
Artplayer.FAST_FORWARD_VALUE=3;Artplayer.FAST_FORWARD_TIME=500;
Artplayer.PLAYBACK_RATE=[0.5,0.75,1,1.25,1.5,1.75,2,2.5,3,4];
var url="$safeUrl";var isHls=/\.m3u8(\?|$)/i.test(url);
var art=new Artplayer({
container:document.getElementById('player'),url:url,type:isHls?'m3u8':'',
autoplay:true,theme:'#2878D0',lang:'zh-cn',setting:true,playbackRate:true,
fastForward:true,gesture:true,fullscreen:true,fullscreenWeb:true,autoOrientation:true,
mutex:true,playsInline:true,lock:true,
customType:{m3u8:function(video,src){
if(window.Hls&&Hls.isSupported()){var hls=new Hls({enableWorker:true,lowLatencyMode:false});hls.loadSource(src);hls.attachMedia(video);
hls.on(Hls.Events.ERROR,function(_,data){if(data.fatal){if(data.type===Hls.ErrorTypes.NETWORK_ERROR)hls.startLoad();else if(data.type===Hls.ErrorTypes.MEDIA_ERROR)hls.recoverMediaError();}});}
else{video.src=src;}
}},
controls:[{position:'right',html:'横屏',tooltip:'切换横屏',click:function(){window.NativePlayer.setFullscreen(true);}}]
});
window.artPlayer=art;
})();
</script></body></html>
                    """.trimIndent()
                    loadDataWithBaseURL("https://ysmao.cc/", html, "text/html", "UTF-8", null)
                }
            }, modifier = Modifier.fillMaxSize(),
                onRelease = { it.stopLoading(); it.loadUrl("about:blank"); it.destroy() })
        }
        if (fullscreen) {
            IconButton(onClick = { fullscreen = false }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Default.FullscreenExit, contentDescription = "退出横屏", tint = Color.White)
            }
        }
        }
        if (!fullscreen) Row(Modifier.fillMaxWidth().background(Color(0xFF11151D)), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (index > 0) index-- }, enabled = index > 0) { Text("上一集") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { chooseEpisode = true }) { Text("选集", color = Color(0xFF64B5F6)) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { if (index < episodes.lastIndex) index++ }, enabled = index < episodes.lastIndex) { Text("下一集") }
            TextButton(onClick = { fullscreen = true }) { Text("横屏", color = Color(0xFF64B5F6)) }
        }
    }
    if (dlnaDialog) AlertDialog(onDismissRequest = { dlnaDialog = false }, title = { Text("选择智能电视") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            if (dlnaSearching) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("正在搜索局域网电视…")
            }
            dlnaDevices.forEach { device ->
                TextButton(onClick = {
                    dlnaMessage = "正在连接：" + device.name
                    scope.launch { runCatching { DlnaRenderer.play(device, current.url, current.name) }
                        .onSuccess { dlnaMessage = "已发送播放指令，请查看电视。" }
                        .onFailure { dlnaMessage = it.message ?: "投屏失败" } }
                }, modifier = Modifier.fillMaxWidth()) { Text(device.name, color = ModernAccent) }
            }
            if (dlnaMessage.isNotBlank()) Text(dlnaMessage, color = ModernMuted)
        } },
        confirmButton = { TextButton(onClick = {
            dlnaSearching = true; dlnaMessage = ""
            scope.launch { runCatching { DlnaRenderer.discover(context) }
                .onSuccess { dlnaDevices = it; if (it.isEmpty()) dlnaMessage = "未发现电视，请检查同一 Wi-Fi 和电视投屏设置。" }
                .onFailure { dlnaMessage = it.message ?: "搜索失败" }; dlnaSearching = false }
        }) { Text("重新搜索") } },
        dismissButton = { TextButton(onClick = { dlnaDialog = false }) { Text("关闭") } })
    if (chooseEpisode) AlertDialog(onDismissRequest = { chooseEpisode = false }, title = { Text("选择剧集") },
        text = { Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            episodes.forEachIndexed { i, ep ->
                TextButton(onClick = { index = i; chooseEpisode = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (i == index) "✓ " + ep.name else ep.name, color = if (i == index) ModernAccent else Color.White)
                }
            }
        } }, confirmButton = { TextButton(onClick = { chooseEpisode = false }) { Text("关闭") } })
}
@Composable
private fun ModernDownloads() {
    val context = LocalContext.current
    val entries = OfflineDownloads.entries
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("离线下载", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("下载任务保存在本机", color = ModernMuted)
        Spacer(Modifier.height(16.dp))
        if (entries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无下载任务", color = ModernMuted)
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().background(ModernCard, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VideoFile, null, tint = ModernAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, color = Color(0xFF20242B), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("已加入离线下载队列", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { OfflineDownloads.remove(context, entry) }) { Icon(Icons.Default.DeleteOutline, null, tint = ModernMuted) }
                }
            }
        }
    }
}

@Composable
private fun ModernProfile() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    var user by remember { mutableStateOf(prefs.getString("username", "").orEmpty()) }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("我的", color = Color(0xFF20242B), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (user.isNotBlank()) {
            Column(Modifier.fillMaxWidth().background(ModernCard, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Icon(Icons.Default.AccountCircle, null, tint = ModernAccent, modifier = Modifier.size(52.dp))
                Text(user, color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge)
                Text("已连接网站会员账户", color = ModernMuted)
                Button(onClick = {
                    CmsClient.clearSession(context); prefs.edit().remove("username").apply()
                    user = ""; message = "已退出"
                }) { Text("退出登录") }
            }
        } else {
            Text("使用 ysmao.cc 会员账号登录", color = ModernMuted)
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("用户名") }, singleLine = true)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            if (register) OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(),
                label = { Text("确认密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Button(onClick = {
                if (name.isBlank() || password.isBlank() || (register && password != confirm)) message = "请检查账号和密码"
                else {
                    loading = true
                    scope.launch {
                        runCatching {
                            if (register) CmsClient.api.register(name.trim(), password, confirm)
                            else CmsClient.api.login(name.trim(), password)
                        }.onSuccess { response ->
                            val body = response.body()
                            if (response.isSuccessful && body?.code == 1 && !register) {
                                prefs.edit().putString("username", name.trim()).apply()
                                user = name.trim(); password = ""; message = body.msg ?: "登录成功"
                            } else message = body?.msg ?: "请求失败，请检查网站会员配置"
                        }.onFailure { message = it.message ?: "网络请求失败" }
                        loading = false
                    }
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(if (register) "注册" else "登录")
            }
            TextButton(onClick = { register = !register; message = "" }) {
                Text(if (register) "返回登录" else "没有账号？立即注册", color = ModernAccent)
            }
            if (message.isNotBlank()) Text(message, color = ModernAccent)
            Text("若网站开启图形验证码，App 登录可能无法使用；需要在苹果CMS后台按接口要求关闭登录验证码。", color = ModernMuted,
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
