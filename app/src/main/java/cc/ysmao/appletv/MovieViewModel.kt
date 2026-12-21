package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    val categoryErrors: Map<Int, String> = emptyMap(),
    val categoryPages: Map<Int, Int> = emptyMap(),
    val categoryHasMore: Map<Int, Boolean> = emptyMap(),
    val homeLastSuccessAt: Long = 0L,
    val categoryLastSuccessAt: Map<Int, Long> = emptyMap(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchCooldownUntilMs: Long = 0L
)
data class DetailState(val loading: Boolean = false, val movie: Movie? = null, val error: String? = null)
data class RefreshNotice(val message: String, val success: Boolean)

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
    private val _refreshNotices = MutableSharedFlow<RefreshNotice>(replay = 1, extraBufferCapacity = 8)
    val refreshNotices = _refreshNotices.asSharedFlow()
    private val categorySemaphore = kotlinx.coroutines.sync.Semaphore(4)
    private var homeRefreshJob: Job? = null
    private var homeCategoryRefreshJob: Job? = null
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
                _state.value = cached.copy(
                    loading = false,
                    error = null,
                    movies = cached.movies.forHomeDisplay(),
                    featuredMovies = cached.featuredMovies.forHomeDisplay(),
                    homeLastSuccessAt = CmsClient.homeCacheUpdatedAt(),
                    categoryLastSuccessAt = cached.categoryLastSuccessAt.orEmpty().ifEmpty {
                        cached.categoryMovies.orEmpty().keys.mapNotNull { id ->
                            CmsClient.categoryCacheUpdatedAt(id).takeIf { it > 0L }?.let { id to it }
                        }.toMap()
                    }
                )
                // A recent successful snapshot is shown immediately without another
                // request. Once stale, keep rendering it while the background refresh runs.
                if (!forceRefresh && CmsClient.isHomeCacheFresh()) return@launch
            } else {
                _state.value = _state.value.copy(
                    loading = true,
                    error = null,
                    homeLastSuccessAt = CmsClient.homeCacheUpdatedAt()
                )
            }
            if (cached != null) _state.value = _state.value.copy(
                loading = true,
                error = null,
                homeLastSuccessAt = CmsClient.homeCacheUpdatedAt()
            )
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
                val currentState = _state.value
                val cachedCategoryMovies = cached?.categoryMovies.orEmpty().ifEmpty { currentState.categoryMovies }
                // Replace homepage data while preserving independent search/category request state.
                val latest = first.list.forHomeDisplay()
                val result = HomeState(
                    loading = false,
                    movies = latest,
                    categories = cached?.categories.orEmpty().ifEmpty { currentState.categories },
                    featuredMovies = cached?.featuredMovies.orEmpty().ifEmpty { currentState.featuredMovies }.forHomeDisplay(),
                    categoryLimit = cached?.categoryLimit ?: currentState.categoryLimit,
                    categoryMovies = cachedCategoryMovies,
                    loadingCategoryIds = currentState.loadingCategoryIds,
                    categoryErrors = currentState.categoryErrors,
                    categoryPages = cached?.categoryPages.orEmpty() + currentState.categoryPages,
                    categoryHasMore = cached?.categoryHasMore.orEmpty() + currentState.categoryHasMore,
                    homeLastSuccessAt = currentState.homeLastSuccessAt,
                    categoryLastSuccessAt = currentState.categoryLastSuccessAt,
                    searchMovies = currentState.searchMovies,
                    searchLoading = currentState.searchLoading,
                    searchError = currentState.searchError,
                    searchCooldownUntilMs = currentState.searchCooldownUntilMs
                )
                val homeSuccessAt = System.currentTimeMillis()
                CmsClient.markHomeCacheFresh(homeSuccessAt)
                val successfulResult = result.copy(homeLastSuccessAt = homeSuccessAt)
                _state.value = successfulResult
                CmsClient.saveHomeCache(successfulResult)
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
                    // 分类内容改为用户进入分类后按需加载，避免首页启动时遍历全部分类。
                }
                _refreshNotices.tryEmit(RefreshNotice("首页已更新", true))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
                _refreshNotices.tryEmit(RefreshNotice(
                    if (cached != null) "首页更新失败，已保留旧缓存" else "首页加载失败，请检查网络",
                    false
                ))
            }
        }
    }

    /**
     * Silently fills homepage category sections after the first screen is visible.
     * Persisted cooldowns prevent repeated home visits or app restarts causing request bursts.
     */
    fun scheduleHomeCategoryRefresh() {
        if (homeCategoryRefreshJob?.isActive == true) return
        if (_state.value.categories.isEmpty() || !CmsClient.canStartHomeCategoryRefresh()) return
        homeCategoryRefreshJob = viewModelScope.launch {
            kotlinx.coroutines.delay(4_000L)
            // Refresh every top-level category returned by the server. Do not cap this
            // list: the catalog can grow or shrink independently of app releases.
            val roots = _state.value.categories
                .asSequence()
                .filter { it.typePid == 0 }
                .distinctBy { it.typeId }
                .toList()
            if (roots.isEmpty() || !CmsClient.tryMarkHomeCategoryRefreshStarted()) return@launch

            // Homepage root categories are independent requests. Launch all eligible roots
            // together; keep categorySemaphore reserved for category-page tree loading.
            val results = coroutineScope {
                roots.map { category ->
                    async {
                        val typeId = category.typeId
                        if (CmsClient.isCategoryCacheFresh(typeId) ||
                            !CmsClient.canRetryCategoryRefresh(typeId) ||
                            typeId in _state.value.loadingCategoryIds
                        ) return@async null

                        CmsClient.markCategoryRefreshAttempt(typeId)
                        refreshHomeCategorySilently(typeId)
                    }
                }.awaitAll()
            }
            val attempted = results.filterNotNull()
            if (attempted.isNotEmpty()) {
                val succeeded = attempted.count { it }
                val total = attempted.size
                _refreshNotices.tryEmit(RefreshNotice(
                    if (succeeded == total) "首页分类已更新（$succeeded/$total）"
                    else "部分分类更新失败（$succeeded/$total），失败项已保留旧缓存",
                    succeeded == total
                ))
            }
        }
    }

    /**
     * Homepage-only refresh: query the selected root category once.
     * AppleCMS returns the root category's aggregated movie list, so child IDs are
     * deliberately not traversed here. Category pages continue using fetchCategoryTree().
     */
    private suspend fun refreshHomeCategorySilently(typeId: Int): Boolean {
        _state.update { current ->
            current.copy(
                loadingCategoryIds = current.loadingCategoryIds + typeId,
                categoryErrors = current.categoryErrors - typeId
            )
        }
        try {
            val response = withTimeout(8_500L) {
                CmsClient.api.category(
                    typeId = typeId,
                    page = 1,
                    pageSize = CATEGORY_API_PAGE_SIZE
                )
            }
            if (response.code != 1) {
                throw IllegalStateException(response.msg ?: "分类接口暂时不可用")
            }
            val result = response.list.distinctBy { it.vodId }
                .sortedWith(compareByDescending<Movie> { it.vodTime.orEmpty() }
                    .thenByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 })
            if (result.isEmpty() && !_state.value.categoryMovies[typeId].isNullOrEmpty()) {
                throw IllegalStateException("分类返回了空数据，已保留上次缓存")
            }
            val categorySuccessAt = System.currentTimeMillis()
            _state.update { current ->
                current.copy(
                    loadingCategoryIds = current.loadingCategoryIds - typeId,
                    categoryLastSuccessAt = current.categoryLastSuccessAt + (typeId to categorySuccessAt),
                    categoryMovies = current.categoryMovies + (typeId to result),
                    categoryPages = current.categoryPages + (typeId to 1),
                    categoryHasMore = current.categoryHasMore + (typeId to (response.pagecount > 1))
                )
            }
            CmsClient.saveHomeCache(_state.value)
            CmsClient.markCategoryCacheFresh(typeId, categorySuccessAt)
            return true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { current ->
                current.copy(
                    loadingCategoryIds = current.loadingCategoryIds - typeId,
                    categoryErrors = current.categoryErrors + (typeId to (e.message ?: "分类刷新失败"))
                )
            }
            return false
        }
    }

    fun loadCategory(typeId: Int, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            if (typeId in _state.value.loadingCategoryIds) return@launch
            if (!forceRefresh && typeId in _state.value.categoryPages &&
                CmsClient.isCategoryCacheFresh(typeId)) return@launch
            val categories = _state.value.categories
            _state.value = _state.value.copy(
                loadingCategoryIds = _state.value.loadingCategoryIds + typeId,
                categoryErrors = _state.value.categoryErrors - typeId
            )
            try {
                val response = withTimeout(8_500L) {
                    CmsClient.api.category(
                        typeId = typeId,
                        page = 1,
                        pageSize = CATEGORY_API_PAGE_SIZE
                    )
                }
                if (response.code != 1) {
                    throw IllegalStateException(response.msg ?: "分类接口暂时不可用")
                }
                val result = response.list.distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodTime.orEmpty() }
                        .thenByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 })
                val hasMore = response.pagecount > 1
                if (result.isEmpty() && !_state.value.categoryMovies[typeId].isNullOrEmpty()) {
                    throw IllegalStateException("分类返回了空数据，已保留上次成功缓存")
                }
                val categorySuccessAt = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryLastSuccessAt = _state.value.categoryLastSuccessAt + (typeId to categorySuccessAt),
                    categoryMovies = _state.value.categoryMovies + (typeId to result),
                    categoryPages = _state.value.categoryPages + (typeId to 1),
                    categoryHasMore = _state.value.categoryHasMore + (typeId to hasMore)
                )
                CmsClient.saveHomeCache(_state.value)
                CmsClient.markCategoryCacheFresh(typeId, categorySuccessAt)
                _refreshNotices.tryEmit(RefreshNotice("${categories.firstOrNull { it.typeId == typeId }?.typeName?.takeIf { it.isNotBlank() } ?: "分类"}已更新", true))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryErrors = _state.value.categoryErrors + (typeId to (e.message ?: "分类加载失败"))
                )
                val name = categories.firstOrNull { it.typeId == typeId }?.typeName?.takeIf { it.isNotBlank() } ?: "分类"
                _refreshNotices.tryEmit(RefreshNotice("${name}加载失败，未覆盖已有数据", false))
            }
        }
    }

    fun loadCategoryPage(typeId: Int, page: Int) {
        if (page < 1 || typeId in _state.value.loadingCategoryIds) return
        if (page > 1 && _state.value.categoryHasMore[typeId] != true) return
        viewModelScope.launch {
            val categories = _state.value.categories
            _state.value = _state.value.copy(
                loadingCategoryIds = _state.value.loadingCategoryIds + typeId,
                categoryErrors = _state.value.categoryErrors - typeId
            )
            try {
                val (pageMovies, hasMore) = fetchCategoryTree(typeId, categories, page)
                val result = pageMovies.distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodTime.orEmpty() }
                        .thenByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 })
                if (result.isEmpty()) throw IllegalStateException("这一页暂时没有影片，已保留当前页面")
                val categorySuccessAt = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryLastSuccessAt = _state.value.categoryLastSuccessAt + (typeId to categorySuccessAt),
                    categoryMovies = _state.value.categoryMovies + (typeId to result),
                    categoryPages = _state.value.categoryPages + (typeId to page),
                    categoryHasMore = _state.value.categoryHasMore + (typeId to hasMore)
                )
                CmsClient.saveHomeCache(_state.value)
                CmsClient.markCategoryCacheFresh(typeId, categorySuccessAt)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryErrors = _state.value.categoryErrors + (typeId to (e.message ?: "分类分页加载失败"))
                )
            }
        }
    }

    fun loadMoreCategory(typeId: Int) {
        if (typeId in _state.value.loadingCategoryIds || _state.value.categoryHasMore[typeId] != true) return
        viewModelScope.launch {
            val nextPage = (_state.value.categoryPages[typeId] ?: 1) + 1
            val categories = _state.value.categories
            _state.value = _state.value.copy(
                loadingCategoryIds = _state.value.loadingCategoryIds + typeId,
                categoryErrors = _state.value.categoryErrors - typeId
            )
            try {
                val (newMovies, hasMore) = fetchCategoryTree(typeId, categories, nextPage)
                val merged = (_state.value.categoryMovies[typeId].orEmpty() + newMovies)
                    .distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodTime.orEmpty() }
                        .thenByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 })
                val categorySuccessAt = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryLastSuccessAt = _state.value.categoryLastSuccessAt + (typeId to categorySuccessAt),
                    categoryMovies = _state.value.categoryMovies + (typeId to merged),
                    categoryPages = _state.value.categoryPages + (typeId to nextPage),
                    categoryHasMore = _state.value.categoryHasMore + (typeId to (hasMore && newMovies.isNotEmpty()))
                )
                CmsClient.saveHomeCache(_state.value)
                CmsClient.markCategoryCacheFresh(typeId, categorySuccessAt)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(
                    loadingCategoryIds = _state.value.loadingCategoryIds - typeId,
                    categoryErrors = _state.value.categoryErrors + (typeId to (e.message ?: "加载更多失败"))
                )
            }
        }
    }

    private companion object {
        const val CATEGORY_DISPLAY_PAGE_SIZE = 24
        // Ask AppleCMS for larger batches so distant jumps need fewer round trips.
        // The actual accepted limit is read from the API response and used below.
        const val CATEGORY_API_PAGE_SIZE = 240
    }

    private suspend fun fetchCategoryTree(rootTypeId: Int, categories: List<MovieCategory>, page: Int): Pair<List<Movie>, Boolean> {
        val childrenByParent = categories.groupBy { it.typePid }
        val typeIds = linkedSetOf<Int>()
        val pending = ArrayDeque<Int>()
        pending.add(rootTypeId)
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (!typeIds.add(current)) continue
            childrenByParent[current].orEmpty().forEach { pending.add(it.typeId) }
        }

        // A category can contain several child types. Fetching page N from every child
        // and merging those pages creates oversized pages and skips rows when moving
        // between global pages. Build enough rows from each child first, then paginate
        // the merged, de-duplicated result as one list.
        val requiredRows = page * CATEGORY_DISPLAY_PAGE_SIZE
        val apiPagesNeeded = ((requiredRows + CATEGORY_API_PAGE_SIZE - 1) / CATEGORY_API_PAGE_SIZE)
            .coerceAtLeast(1)

        return coroutineScope {
            val childResults = typeIds.map { id ->
                async {
                    val collected = mutableListOf<Movie>()
                    var lastPageCount = 1
                    var fetchedPages = 0
                    var apiPage = 1
                    var pagesNeeded = apiPagesNeeded
                    while (apiPage <= pagesNeeded && apiPage <= lastPageCount) {
                        categorySemaphore.acquire()
                        try {
                            val response = withTimeout(8_500L) {
                                CmsClient.api.category(
                                    typeId = id,
                                    page = apiPage,
                                    pageSize = CATEGORY_API_PAGE_SIZE
                                )
                            }
                            if (response.code != 1) {
                                throw IllegalStateException(response.msg ?: "分类接口暂时不可用")
                            }
                            collected += response.list
                            lastPageCount = response.pagecount.coerceAtLeast(1)
                            fetchedPages = apiPage
                            if (apiPage == 1) {
                                // Some AppleCMS servers cap pagesize. Recalculate from
                                // the effective limit so we never skip records if capped.
                                val actualPageSize = maxOf(response.limit, response.list.size, 1)
                                pagesNeeded = ((requiredRows + actualPageSize - 1) / actualPageSize)
                                    .coerceAtLeast(1)
                            }
                        } catch (e: TimeoutCancellationException) {
                            throw IllegalStateException("分类刷新超时，已保留上次缓存", e)
                        } finally {
                            categorySemaphore.release()
                        }
                        apiPage++
                    }
                    Triple(collected, lastPageCount, fetchedPages)
                }
            }.awaitAll()

            val merged = childResults.flatMap { it.first }
                .distinctBy { it.vodId }
                .sortedWith(
                    compareByDescending<Movie> { it.vodTime.orEmpty() }
                        .thenByDescending { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                )
            val start = (page - 1) * CATEGORY_DISPLAY_PAGE_SIZE
            val end = start + CATEGORY_DISPLAY_PAGE_SIZE
            val pageRows = merged.drop(start).take(CATEGORY_DISPLAY_PAGE_SIZE)
            val hasMore = merged.size > end || childResults.any { (_, pageCount, fetchedPages) ->
                pageCount > fetchedPages
            }
            pageRows to hasMore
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

    fun search(keyword: String) {
        val normalized = keyword.trim()
        if (normalized.isBlank()) return
        val current = _state.value
        if (current.searchLoading) return
        if (current.searchCooldownUntilMs > System.currentTimeMillis()) return
        if (normalized.equals(lastSearchKeyword, true) && current.searchError == null) return
        lastSearchKeyword = normalized
        searchJob?.cancel()
        _state.value = _state.value.copy(
            searchLoading = true, searchMovies = emptyList(), searchError = null,
            searchCooldownUntilMs = 0L
        )
        searchJob = viewModelScope.launch {
            var retryAfterFromServer = 0L
            try {
                // 搜索请求不做自动重试，避免超时后重复命中后台连续搜索限制。
                // Prefer the addon endpoint so backend search limits remain effective.
                // If it fails for routing/server reasons, fall back to AppleCMS native search
                // rather than leaving the app completely unable to search.
                val addonResponse = try {
                    withTimeout(9_000L) { CmsClient.api.search(keyword = normalized) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
                retryAfterFromServer = addonResponse?.headers()?.get("Retry-After")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                if (addonResponse?.code() == 429) {
                    val errorText = addonResponse.errorBody()?.string().orEmpty()
                    val errorJson = runCatching { org.json.JSONObject(errorText) }.getOrNull()
                    retryAfterFromServer = maxOf(
                        retryAfterFromServer,
                        errorJson?.optLong("retry_after", 0L)?.coerceAtLeast(0L) ?: 0L
                    )
                    val serverMessage = errorJson?.optString("msg").orEmpty()
                    throw IllegalStateException(serverMessage.ifBlank { "搜索请求过于频繁，请稍后再试" })
                }
                val addonBody = addonResponse?.takeIf { it.isSuccessful }?.body()
                val response = addonBody?.takeIf { it.code == 1 } ?: withTimeout(9_000L) {
                    CmsClient.api.searchLegacy(keyword = normalized)
                }
                retryAfterFromServer = maxOf(retryAfterFromServer, response.retryAfterSeconds.coerceAtLeast(0L))
                if (response.code != 1) throw IllegalStateException(response.msg ?: "搜索接口异常")
                _state.value = _state.value.copy(
                    searchLoading = false,
                    searchMovies = response.list.distinctBy { it.vodId },
                    searchError = null,
                    searchCooldownUntilMs = if (response.searchIntervalSeconds > 0)
                        System.currentTimeMillis() + response.searchIntervalSeconds.coerceIn(0, 3600) * 1000L
                    else 0L
                )
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                val message = if (e is TimeoutCancellationException) "搜索响应超时，请稍后重试" else (e.message ?: "网络请求失败")
                val limited = retryAfterFromServer > 0L || Regex("频繁|过快|搜索间隔|稍后再试|限制").containsMatchIn(message)
                val seconds = retryAfterFromServer.takeIf { it > 0L }
                    ?: Regex("(\\d+)\\s*(?:秒|s)").find(message)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: Regex("(\\d+)\\s*(?:分钟|分)").find(message)?.groupValues?.getOrNull(1)?.toLongOrNull()?.times(60L)
                val until = if (limited && seconds != null) System.currentTimeMillis() + seconds.coerceIn(1L, 3600L) * 1000L else 0L
                _state.value = _state.value.copy(
                    searchLoading = false,
                    searchMovies = emptyList(),
                    searchError = message,
                    searchCooldownUntilMs = until
                )
            }
        }
    }

    fun loadDetail(id: Int, name: String, includePlaybackData: Boolean = false) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            try {
                // Detail metadata must not depend on playback authorization.
                // The server may intentionally omit stream URLs while still returning
                // the title, poster, synopsis, cast and director for this account.
                val byId = if (id > 0) runCatching { requestWithRetry { CmsClient.api.detail(ids = id).list.firstOrNull() } }.getOrNull() else null
                val byName = if (byId?.vodName.isNullOrBlank()) requestWithRetry { CmsClient.api.detailByName(keyword = name).list } else emptyList()
                var result = byId?.takeIf { it.vodName.isNotBlank() }
                    ?: byName.firstOrNull { it.vodId == id }
                    ?: byName.firstOrNull()
                // AppleCMS may omit vod_play_url for accounts whose CMS group is not a VIP group.
                // When the app permission endpoint has explicitly authorized playback, obtain the
                // same movie's stream fields from the plugin's authenticated, entitlement-checked endpoint.
                if (includePlaybackData && id > 0 && result?.vodPlayUrl.isNullOrBlank()) {
                    val authorized = runCatching { requestWithRetry { CmsClient.api.playDetail(id) } }
                        .getOrNull()?.takeIf { it.code == 1 }?.list?.firstOrNull()
                    if (authorized != null && !authorized.vodPlayUrl.isNullOrBlank()) result = authorized
                }
                _detail.value = if (result != null) DetailState(movie = result) else DetailState(error = "暂时无法获取影片信息")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _detail.value = DetailState(error = e.message ?: "网络请求失败")
            }
        }
    }

}
