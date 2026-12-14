package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlin.random.Random

data class HomeState(
    val loading: Boolean = false,
    val movies: List<Movie> = emptyList(),
    val featuredMovies: List<Movie> = emptyList(),
    val categoryLimit: Int = 12,
    val splashImageUrl: String? = null,
    val splashDuration: Int = 2200,
    val adConfig: HomePluginConfig? = null,
    val searchMovies: List<Movie> = emptyList(),
    val randomMovies: List<Movie> = emptyList(),
    val randomLoading: Boolean = false,
    val randomError: String? = null,
    val categories: List<MovieCategory> = emptyList(),
    val categoryMovies: Map<Int, List<Movie>> = emptyMap(),
    val error: String? = null,
    val loadingCategoryIds: Set<Int> = emptySet(),
    val categoryErrors: Map<Int, String> = emptyMap()
)
data class DetailState(val loading: Boolean = false, val movie: Movie? = null, val error: String? = null)

private fun Movie.releaseYearOrNull(): Int? =
    Regex("(?:19|20)\\d{2}").find(vodYear.orEmpty())?.value?.toIntOrNull()

private fun List<Movie>.forHomeDisplay(): List<Movie> {
    val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    return asSequence()
        .filter { movie -> movie.releaseYearOrNull()?.let { it <= currentYear } ?: true }
        .distinctBy { it.vodId }
        .sortedWith(
            compareByDescending<Movie> { it.releaseYearOrNull() ?: 0 }
                .thenByDescending { it.vodTime.orEmpty() }
        )
        .toList()
}

class MovieViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state = _state.asStateFlow()
    private val _detail = MutableStateFlow(DetailState())
    val detail = _detail.asStateFlow()
    private val categorySemaphore = kotlinx.coroutines.sync.Semaphore(4)
    private var homeRefreshJob: Job? = null
    private suspend fun <T> requestWithRetry(block: suspend () -> T): T {
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                return withTimeout(9_000L) { block() }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
            if (attempt == 0) kotlinx.coroutines.delay(350L)
        }
        throw IllegalStateException(
            if (lastError is TimeoutCancellationException) "网络响应超时，请检查网络后重试"
            else lastError?.message ?: "网络连接失败，请稍后重试",
            lastError
        )
    }

    fun loadHome(forceRefresh: Boolean = false) {
        if (homeRefreshJob?.isActive == true) return
        homeRefreshJob = viewModelScope.launch {
            val cached = CmsClient.cachedHome()
            if (cached != null) {
                _state.value = cached.copy(loading = false, error = null, movies = cached.movies.forHomeDisplay(), featuredMovies = cached.featuredMovies.forHomeDisplay())
                // A recent successful snapshot is shown immediately without another
                // request. Once stale, keep rendering it while the background refresh runs.
                if (!forceRefresh && CmsClient.isHomeCacheFresh()) return@launch
            } else {
                _state.value = _state.value.copy(loading = true, error = null)
            }
            if (cached != null) _state.value = _state.value.copy(loading = true, error = null)
            try {
                // 首页只请求一次首页列表和分类目录，不再同步遍历全部分类及分页。
                // 旧逻辑可能触发数十/数百次连续请求，弱网时加载动画会持续很久。
                val pluginTask = viewModelScope.async {
                    runCatching { requestWithRetry { CmsClient.api.homePlugin() } }
                }
                val first = requestWithRetry { CmsClient.api.list(page = 1, pageSize = 100) }
                if (first.code != 1) throw IllegalStateException("首页接口异常：" + (first.msg ?: "code=" + first.code))
                if (first.list.isEmpty() && !cached?.movies.isNullOrEmpty()) {
                    throw IllegalStateException("首页返回了空数据，已保留上次成功缓存")
                }
                val cachedCategoryMovies = cached?.categoryMovies.orEmpty()
                // Replace the old homepage list with the newest server response. Cache is only a
                // fast first paint and must never be merged forever into fresh results.
                val latest = first.list.forHomeDisplay()
                val result = HomeState(
                    loading = false,
                    movies = latest,
                    categories = cached?.categories.orEmpty(),
                    featuredMovies = cached?.featuredMovies.orEmpty().forHomeDisplay(),
                    categoryLimit = cached?.categoryLimit ?: 12,
                    categoryMovies = cachedCategoryMovies
                )
                _state.value = result
                CmsClient.saveHomeCache(result)
                CmsClient.markHomeCacheFresh()
                val pluginData = pluginTask.await().getOrNull()?.takeIf { it.code == 1 }
                if (pluginData != null) {
                    CmsClient.playerRemarks = pluginData.playerRemarks
                    val updated = _state.value.copy(
                        categories = pluginData.allCategories.ifEmpty { _state.value.categories },
                        featuredMovies = pluginData.featured.forHomeDisplay(),
                        categoryLimit = (pluginData.config?.categoryLimit ?: 12).coerceIn(1, 50),
                        splashImageUrl = pluginData.config?.splashImage,
                        splashDuration = (pluginData.config?.splashDuration ?: 2200).coerceIn(1000, 30000),
                        adConfig = pluginData.config,
                        loading = false
                    )
                    _state.value = updated
                    CmsClient.saveHomeCache(updated)
                } else {
                    // 兼容：插件尚未安装或接口不可用时，继续使用 AppleCMS 默认 API。
                    viewModelScope.launch {
                        runCatching {
                            (1..3).map { page -> async { requestWithRetry { CmsClient.api.list(page = page, pageSize = 100) }.list } }
                                .awaitAll().flatten().filter { it.vodLevel == 9 && !it.vodPicSlide.isNullOrBlank() }
                                .distinctBy { it.vodId }
                        }.onSuccess { slides ->
                            val updated = _state.value.copy(featuredMovies = slides.forHomeDisplay())
                            _state.value = updated
                            CmsClient.saveHomeCache(updated)
                        }
                    }
                }
                val pluginCategories = pluginData?.allCategories.orEmpty()
                // The plugin response already carries the category catalog.
                // Call the stock AppleCMS category endpoint only as a fallback.
                val fallbackCatalog = if (pluginCategories.isEmpty()) {
                    runCatching { requestWithRetry { CmsClient.api.categories() } }.getOrNull()
                } else null
                val catalog = pluginCategories.ifEmpty { fallbackCatalog?.categories.orEmpty() }
                if (catalog.isNotEmpty()) {
                    val updated = _state.value.copy(categories = catalog, loading = false)
                    _state.value = updated
                    CmsClient.saveHomeCache(updated)
                    catalog.filter { it.typePid == 0 }.forEach { root ->
                        loadCategory(root.typeId, forceRefresh = !CmsClient.isCategoryCacheFresh(root.typeId))
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }

    fun loadCategory(typeId: Int, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            if (typeId in _state.value.loadingCategoryIds) return@launch
            if (!forceRefresh && !_state.value.categoryMovies[typeId].isNullOrEmpty() &&
                CmsClient.isCategoryCacheFresh(typeId)) return@launch
            val categories = _state.value.categories
            _state.value = _state.value.copy(
                loadingCategoryIds = _state.value.loadingCategoryIds + typeId,
                categoryErrors = _state.value.categoryErrors - typeId
            )
            try {
                val result = fetchCategoryTree(typeId, categories).distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                        .thenByDescending { it.vodTime.orEmpty() })
                if (result.isEmpty() && !_state.value.categoryMovies[typeId].isNullOrEmpty()) {
                    throw IllegalStateException("分类返回了空数据，已保留上次成功缓存")
                }
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryMovies = _state.value.categoryMovies + (typeId to result)
                )
                CmsClient.saveHomeCache(_state.value)
                CmsClient.markCategoryCacheFresh(typeId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryErrors = _state.value.categoryErrors + (typeId to (e.message ?: "分类加载失败"))
                )
            }
        }
    }

    private suspend fun fetchCategoryTree(rootTypeId: Int, categories: List<MovieCategory>): List<Movie> {
        val childrenByParent = categories.groupBy { it.typePid }
        val typeIds = linkedSetOf<Int>()
        val pending = ArrayDeque<Int>()
        pending.add(rootTypeId)
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (!typeIds.add(current)) continue
            childrenByParent[current].orEmpty().forEach { pending.add(it.typeId) }
        }
        return coroutineScope {
            typeIds.map { id ->
                async {
                    categorySemaphore.acquire()
                    try {
                        withTimeout(8_500L) {
                            val response = CmsClient.api.category(typeId = id, page = 1, pageSize = 100)
                            if (response.code != 1) {
                                throw IllegalStateException(response.msg ?: "分类接口暂时不可用")
                            }
                            response.list
                        }
                    } catch (e: TimeoutCancellationException) {
                        throw IllegalStateException("分类刷新超时，已保留上次缓存", e)
                    } finally {
                        categorySemaphore.release()
                    }
                }
            }.awaitAll().flatten().distinctBy { it.vodId }
        }
    }

    fun loadRandomDiscover() {
        if (_state.value.randomLoading || _state.value.randomMovies.isNotEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(randomLoading = true, randomError = null)
            try {
                // Search discovery is sourced only from the CMS catalogue API.
                // It is cached in this ViewModel and loaded only when no cached recommendations exist.
                val firstPage = requestWithRetry { CmsClient.api.list(page = 1, pageSize = 60) }
                if (firstPage.code != 1) throw IllegalStateException(firstPage.msg ?: "获取推荐影片失败")
                val pageCount = firstPage.pagecount.coerceAtLeast(1)
                val randomPage = if (pageCount > 1) Random.nextInt(1, pageCount + 1) else 1
                val response = if (randomPage == 1) firstPage
                    else requestWithRetry { CmsClient.api.list(page = randomPage, pageSize = 60) }
                if (response.code != 1) throw IllegalStateException(response.msg ?: "获取推荐影片失败")
                val pool = response.list.asSequence()
                    .filter { it.vodId > 0 && it.vodName.isNotBlank() && !it.vodPic.isNullOrBlank() }
                    .distinctBy { it.vodId }
                    .shuffled()
                    .take(12)
                    .toList()
                _state.value = _state.value.copy(
                    randomMovies = pool,
                    randomLoading = false,
                    randomError = if (pool.isEmpty()) "暂时没有可展示的影片" else null
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(randomLoading = false, randomError = e.message ?: "推荐内容加载失败")
            }
        }
    }

    private var lastSearchKeyword: String = ""
    private var searchJob: Job? = null

    fun clearSearchResults() {
        _state.value = _state.value.copy(searchMovies = emptyList(), error = null)
    }

    fun search(keyword: String) {
        val normalized = keyword.trim()
        if (normalized.isBlank()) return
        if (normalized.equals(lastSearchKeyword, true) && _state.value.searchMovies.isNotEmpty()) return
        lastSearchKeyword = normalized
        searchJob?.cancel()
        _state.value = _state.value.copy(loading = true, searchMovies = emptyList(), error = null)
        searchJob = viewModelScope.launch {
            try {
                val response = requestWithRetry { CmsClient.api.search(keyword = normalized) }
                if (response.code != 1) throw IllegalStateException(response.msg ?: "搜索接口异常")
                _state.value = _state.value.copy(
                    loading = false,
                    searchMovies = response.list.distinctBy { it.vodId },
                    error = null
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    loading = false,
                    searchMovies = emptyList(),
                    error = e.message ?: "网络请求失败"
                )
            }
        }
    }

    fun loadDetail(id: Int, name: String) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            try {
                // Detail metadata must not depend on playback authorization.
                // The server may intentionally omit stream URLs while still returning
                // the title, poster, synopsis, cast and director for this account.
                val byId = if (id > 0) runCatching { requestWithRetry { CmsClient.api.detail(ids = id).list.firstOrNull() } }.getOrNull() else null
                val byName = if (byId?.vodName.isNullOrBlank()) requestWithRetry { CmsClient.api.detailByName(keyword = name).list } else emptyList()
                val result = byId?.takeIf { it.vodName.isNotBlank() }
                    ?: byName.firstOrNull { it.vodId == id }
                    ?: byName.firstOrNull()
                _detail.value = if (result != null) DetailState(movie = result) else DetailState(error = "暂时无法获取影片信息")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _detail.value = DetailState(error = e.message ?: "网络请求失败")
            }
        }
    }

    private fun request(block: suspend () -> List<Movie>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                _state.value = _state.value.copy(loading = false, searchMovies = requestWithRetry { block() }.distinctBy { it.vodId }, error = null)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }
}