package cc.ysmao.appletv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val loading: Boolean = false,
    val movies: List<Movie> = emptyList(),
    val error: String? = null
)

data class DetailState(
    val loading: Boolean = false,
    val movie: Movie? = null,
    val error: String? = null
)

class MovieViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state = _state.asStateFlow()
    private val _detail = MutableStateFlow(DetailState())
    val detail = _detail.asStateFlow()

    fun loadHome() = request { CmsClient.api.list().list }
    fun search(keyword: String) {
        if (keyword.isBlank()) return
        request { CmsClient.api.search(keyword = keyword).list }
    }
    fun loadDetail(id: Int) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            try {
                val result = CmsClient.api.detail(ids = id).list.firstOrNull()
                _detail.value = if (result != null) DetailState(movie = result)
                    else DetailState(error = "没有获取到影片详情")
            } catch (e: Exception) {
                _detail.value = DetailState(error = "详情加载失败：${e.message ?: "请检查网络"}")
            }
        }
    }
    private fun request(block: suspend () -> List<Movie>) {
        viewModelScope.launch {
            _state.value = HomeState(loading = true)
            try {
                _state.value = HomeState(movies = block())
            } catch (e: Exception) {
                _state.value = HomeState(error = "接口请求失败：${e.message ?: "请检查网络或 API 设置"}")
            }
        }
    }
}
