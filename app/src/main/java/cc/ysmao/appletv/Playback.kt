package cc.ysmao.appletv

/** One parsed CMS playback source and its selectable episodes. */
data class PlaySource(val name: String, val episodes: List<PlayEpisode>)
data class PlayEpisode(val name: String, val url: String)

fun parsePlaySources(movie: Movie): List<PlaySource> {
    val names = movie.vodPlayFrom.orEmpty().split("\$\$\$")
    val urls = movie.vodPlayUrl.orEmpty().split("\$\$\$")
    return urls.mapIndexedNotNull { index, sourceText ->
        val episodes = sourceText.split('#').mapNotNull { item ->
            val pair = item.split('$', limit = 2)
            if (pair.size < 2) return@mapNotNull null
            val episodeName = pair[0].trim().ifBlank { "第${item.hashCode()}集" }
            val url = pair[1].trim()
            if (url.startsWith("http://") || url.startsWith("https://")) PlayEpisode(episodeName, url) else null
        }
        if (episodes.isEmpty()) null else PlaySource(names.getOrNull(index)?.trim().orEmpty().ifBlank { "线路${index + 1}" }, episodes)
    }
}
