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

/** Extract a stable episode number from common AppleCMS labels such as 第05集、05、EP05. */
private fun episodeNumberFromLabel(label: String): Int? {
    val text = label.trim()
    val patterns = listOf(
        Regex("(?i)(?:第\\s*)?(\\d{1,4})\\s*(?:集|话|話|期|回|章|话)"),
        Regex("(?i)\\b(?:EP|第)\\s*0*(\\d{1,4})\\b"),
        Regex("^\\s*0*(\\d{1,4})\\s*$")
    )
    return patterns.firstNotNullOfOrNull { pattern ->
        pattern.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
}

/** Match an episode across sources by its actual label/number, never by list position alone. */
fun matchEpisodeIndex(target: PlayEpisode, candidates: List<PlayEpisode>): Int {
    if (candidates.isEmpty()) return -1
    val targetLabel = target.name.trim().lowercase(java.util.Locale.ROOT)
        .replace(Regex("[\\s._-]+"), "")
    val exact = candidates.indexOfFirst {
        it.name.trim().lowercase(java.util.Locale.ROOT).replace(Regex("[\\s._-]+"), "") == targetLabel
    }
    if (exact >= 0) return exact

    val number = episodeNumberFromLabel(target.name) ?: target.episodeNumber.takeIf { it > 0 }
    if (number != null) {
        val byNumber = candidates.indexOfFirst { candidate ->
            (episodeNumberFromLabel(candidate.name) ?: candidate.episodeNumber.takeIf { it > 0 }) == number
        }
        if (byNumber >= 0) return byNumber
    }
    return -1
}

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
            val episodeName = item.substring(0, separator).trim().ifBlank { "第${episodeIndex + 1}集" }
            val url = item.substring(separator + 1).trim().replace("&amp;", "&").trim('"')
            if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                val number = episodeNumberFromLabel(episodeName) ?: (episodeIndex + 1)
                PlayEpisode(episodeName, url, movie.vodName, movie.vodPic, number, movie.vodId)
            } else null
        }.distinctBy { it.url }
        if (episodes.isEmpty()) null else {
            val playerKey = names.getOrNull(index)?.trim().orEmpty()
            val displayName = playerRemarks[playerKey]?.takeIf { it.isNotBlank() } ?: "线路${index + 1}"
            PlaySource(displayName, episodes)
        }
    }
}
