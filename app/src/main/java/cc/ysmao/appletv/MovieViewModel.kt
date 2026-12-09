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
                val response = CmsClient.api.list(pageSize = 60)
                _state.value = HomeState(movies = response.list.distinctBy { it.vodId }, categories = response.categories)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "网络请求失败")
            }
        }
    }

    fun loadCategory(typeId: Int) {
        request { CmsClient.api.category(typeId = typeId).list }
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
