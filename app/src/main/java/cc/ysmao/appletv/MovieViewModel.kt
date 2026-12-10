package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    fun loadHome() {
        viewModelScope.launch {
            val cached = CmsClient.cachedHome()
            if (_state.value.movies.isEmpty() && cached != null) _state.value = cached.copy(loading = true)
            else _state.value = _state.value.copy(loading = true, error = null)
            try {
                val first = CmsClient.api.list(page = 1, pageSize = 100)
                if (first.code != 1) throw IllegalStateException("首页接口异常：" + (first.msg ?: "code=" + first.code))
                val rootCategories = first.categories.filter { it.typePid == 0 }
                    .ifEmpty { first.categories }
                // Load every root branch, including nested subcategories such as short dramas.
                // Avoid firing hundreds of category/page requests at once; many AppleCMS
                // hosts rate-limit bursts and then every screen appears empty.
                val categoryData = linkedMapOf<Int, List<Movie>>()
                for (category in rootCategories) {
                    categoryData[category.typeId] = runCatching {
                        fetchCategoryTree(category.typeId, first.categories)
                    }.getOrDefault(emptyList())
                }
                val latest = (first.list + categoryData.values.flatten()).distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                        .thenByDescending { it.vodTime.orEmpty() })
                val result = HomeState(
                    loading = false,
                    movies = latest,
                    categories = first.categories,
                    categoryMovies = categoryData.mapValues { (_, list) ->
                        list.sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                            .thenByDescending { it.vodTime.orEmpty() })
                    }
                )
                _state.value = result
                CmsClient.saveHomeCache(result)
            } catch (e: Exception) {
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
                val result = fetchCategoryTree(typeId, categories).distinctBy { it.vodId }
                    .sortedWith(compareByDescending<Movie> { it.vodYear?.filter(Char::isDigit)?.toIntOrNull() ?: 0 }
                        .thenByDescending { it.vodTime.orEmpty() })
                _state.value = _state.value.copy(
                    loading = false,
                    categories = _state.value.categories,
                    categoryMovies = _state.value.categoryMovies + (typeId to result)
                )
                CmsClient.saveHomeCache(_state.value)
            } catch (e: Exception) {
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
                val firstPage = CmsClient.api.category(typeId = id, page = 1, pageSize = 100)
                if (firstPage.code != 1) continue
                result.addAll(firstPage.list)
                val lastPage = firstPage.pagecount.coerceIn(1, 30)
                for (page in 2..lastPage) {
                    val next = CmsClient.api.category(typeId = id, page = page, pageSize = 100)
                    if (next.code != 1 || next.list.isEmpty()) break
                    result.addAll(next.list)
                }
            } catch (_: Exception) {
                // Keep the records already loaded from other categories.
            }
        }
        return result.distinctBy { it.vodId }
    }

    fun search(keyword: String) {
        if (keyword.isBlank()) return
        request {
            val response = CmsClient.api.search(keyword = keyword.trim())
            if (response.code != 1) throw IllegalStateException(response.msg ?: "搜索接口异常")
            response.list
        }
    }

    fun loadDetail(id: Int, name: String) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            try {
                val byId = runCatching { CmsClient.api.detail(ids = id).list.firstOrNull() }.getOrNull()
                val completeById = byId?.takeIf { !it.vodPlayFrom.isNullOrBlank() && !it.vodPlayUrl.isNullOrBlank() }
                val byName = if (completeById == null) CmsClient.api.detailByName(keyword = name).list else emptyList()
                val result = completeById ?: byName.firstOrNull { it.vodId == id } ?: byName.firstOrNull()
                _detail.value = if (result != null) DetailState(movie = result) else DetailState(error = "暂时无法获取影片信息")
            } catch (e: Exception) {
                _detail.value = DetailState(error = e.message ?: "网络请求失败")
            }
        }
    }

    private fun request(block: suspend () -> List<Movie>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                _state.value = _state.value.copy(loading = false, searchMovies = block().distinctBy { it.vodId }, error = null)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }
}