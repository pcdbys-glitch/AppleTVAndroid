package cc.ysmao.appletv

data class PlaySource(val name: String, val episodes: List<PlayEpisode>)
data class PlayEpisode(
    val name: String,
    val url: String,
    val movieName: String = "",
    val poster: String? = null,
    val episodeNumber: Int = 0,
    val movieId: Int = 0
)

/** Parses AppleCMS source blocks and their episode URL pairs. */
fun parsePlaySources(movie: Movie, playerRemarks: Map<String, String> = emptyMap()): List<PlaySource> {
    val rawUrls = movie.vodPlayUrl.orEmpty()
    if (rawUrls.isBlank()) return emptyList()
    val delimiter = 36.toChar().toString().repeat(3)
    val names = movie.vodPlayFrom.orEmpty().split(delimiter)
    val sourceBlocks = rawUrls.split(delimiter)
    return sourceBlocks.mapIndexedNotNull { index, sourceText ->
        val episodes = sourceText.split('#').mapIndexedNotNull { episodeIndex, item ->
            val separator = item.indexOf('$')
            if (separator <= 0 || separator == item.lastIndex) return@mapIndexedNotNull null
            val episodeName = item.substring(0, separator).trim().ifBlank { "第${index + 1}集" }
            val url = item.substring(separator + 1).trim().replace("&amp;", "&").trim('"')
            if (url.startsWith("http://", true) || url.startsWith("https://", true))
                PlayEpisode(episodeName, url, movie.vodName, movie.vodPic, episodeIndex + 1, movie.vodId) else null
        }.distinctBy { it.url }
        if (episodes.isEmpty()) null else {
            val playerKey = names.getOrNull(index)?.trim().orEmpty()
            val displayName = playerRemarks[playerKey]?.takeIf { it.isNotBlank() } ?: "线路${index + 1}"
            PlaySource(displayName, episodes)
        }
    }
}
