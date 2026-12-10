package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import java.io.IOException

data class HomeState(
    val loading: Boolean = false,
    val movies: List<Movie> = emptyList(),
    val searchMovies: List<Movie> = emptyList(),
    val categories: List<MovieCategory> = emptyList(),
    val categoryMovies: Map<Int, List<Movie>> = emptyMap(),
    val error: String? = null
)
data class DetailState(val loading: Boolean = false, val movie: Movie? = null, val error: String? = null)

class MovieViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state = _state.asStateFlow()
    private val _detail = MutableStateFlow(DetailState())
    val detail = _detail.asStateFlow()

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

    fun loadHome() {
        viewModelScope.launch {
            val cached = CmsClient.cachedHome()
            if (_state.value.movies.isEmpty() && cached != null) _state.value = cached.copy(loading = true, error = null)
            else _state.value = _state.value.copy(loading = true, error = null)
            try {
                // 首页只请求一次首页列表和分类目录，不再同步遍历全部分类及分页。
                // 旧逻辑可能触发数十/数百次连续请求，弱网时加载动画会持续很久。
                val first = requestWithRetry { CmsClient.api.list(page = 1, pageSize = 100) }
                if (first.code != 1) throw IllegalStateException("首页接口异常：" + (first.msg ?: "code=" + first.code))
                val cachedCategoryMovies = cached?.categoryMovies.orEmpty()
                val latest = (first.list + cachedCategoryMovies.values.flatten()).distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                        .thenByDescending { it.vodTime.orEmpty() })
                val result = HomeState(
                    loading = false,
                    movies = latest,
                    categories = first.categories,
                    categoryMovies = cachedCategoryMovies
                )
                _state.value = result
                CmsClient.saveHomeCache(result)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }

    fun loadCategory(typeId: Int) {
        viewModelScope.launch {
            val existing = _state.value.categoryMovies[typeId]
            if (!existing.isNullOrEmpty()) return@launch
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val categories = _state.value.categories
                val result = requestWithRetry { fetchCategoryTree(typeId, categories) }.distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                        .thenByDescending { it.vodTime.orEmpty() })
                _state.value = _state.value.copy(
                    loading = false,
                    categories = _state.value.categories,
                    categoryMovies = _state.value.categoryMovies + (typeId to result)
                )
                CmsClient.saveHomeCache(_state.value)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _state.value = _state.value.copy(loading = false, error = e.message ?: "分类加载失败")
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
            childrenByParent[current].orEmpty().forEach { child -> pending.add(child.typeId) }
        }
        val result = mutableListOf<Movie>()
        for (id in typeIds) {
            try {
                val firstPage = requestWithRetry { CmsClient.api.category(typeId = id, page = 1, pageSize = 100) }
                if (firstPage.code != 1) continue
                result.addAll(firstPage.list)
                // 分类首屏先显示首批数据；不在一次加载中连续拉取几十页。
                // 后续可按滚动位置再加载分页，避免弱网下长时间转圈。
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Keep the records already loaded from other categories.
            }
        }
        return result.distinctBy { it.vodId }
    }

    fun search(keyword: String) {
        if (keyword.isBlank()) return
        request {
            val response = requestWithRetry { CmsClient.api.search(keyword = keyword.trim()) }
            if (response.code != 1) throw IllegalStateException(response.msg ?: "搜索接口异常")
            response.list
        }
    }

    fun loadDetail(id: Int, name: String) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            try {
                val byId = runCatching { requestWithRetry { CmsClient.api.detail(ids = id).list.firstOrNull() } }.getOrNull()
                val completeById = byId?.takeIf { !it.vodPlayFrom.isNullOrBlank() && !it.vodPlayUrl.isNullOrBlank() }
                val byName = if (completeById == null) requestWithRetry { CmsClient.api.detailByName(keyword = name).list } else emptyList()
                val result = completeById ?: byName.firstOrNull { it.vodId == id } ?: byName.firstOrNull()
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