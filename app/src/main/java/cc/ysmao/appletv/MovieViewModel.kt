package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val loading: Boolean = false,
    val movies: List<Movie> = emptyList(),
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
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val first = CmsClient.api.list(page = 1, pageSize = 60)
                val pages = (2..minOf(first.pagecount.coerceAtLeast(1), 4)).map { page ->
                    runCatching { CmsClient.api.list(page = page, pageSize = 60).list }.getOrDefault(emptyList())
                }
                val rootCategories = first.categories.filter { it.typePid == 0 }.take(8)
                val categoryData = linkedMapOf<Int, List<Movie>>()
                for (category in rootCategories) {
                    val categoryFirst = runCatching { CmsClient.api.category(typeId = category.typeId, page = 1, pageSize = 60) }.getOrNull()
                    if (categoryFirst != null) {
                        val extraPages = (2..minOf(categoryFirst.pagecount.coerceAtLeast(1), 3)).map { page ->
                            runCatching { CmsClient.api.category(typeId = category.typeId, page = page, pageSize = 60).list }.getOrDefault(emptyList())
                        }
                        categoryData[category.typeId] = (categoryFirst.list + extraPages.flatten()).distinctBy { it.vodId }
                    }
                }
                val allMovies = (first.list + pages.flatten() + categoryData.values.flatten()).distinctBy { it.vodId }
                _state.value = HomeState(movies = allMovies, categories = first.categories, categoryMovies = categoryData)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }

    fun loadCategory(typeId: Int) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val first = CmsClient.api.category(typeId = typeId, page = 1, pageSize = 60)
                val pages = (2..minOf(first.pagecount.coerceAtLeast(1), 8)).map { page ->
                    runCatching { CmsClient.api.category(typeId = typeId, page = page, pageSize = 60).list }.getOrDefault(emptyList())
                }
                _state.value = _state.value.copy(loading = false, movies = (first.list + pages.flatten()).distinctBy { it.vodId }, categories = first.categories)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "分类加载失败")
            }
        }
    }
    fun search(keyword: String) {
        if (keyword.isBlank()) return
        request { CmsClient.api.search(keyword = keyword.trim()).list }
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
            try { _state.value = _state.value.copy(loading = false, movies = block().distinctBy { it.vodId }, error = null) }
            catch (e: Exception) { _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败") }
        }
    }
}
