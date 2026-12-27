package cc.ysmao.appletv

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * Owns the Compose-to-service synchronization for an active DLNA cast session.
 *
 * Changing only the auto-next preference must not clear the ready URL: doing so
 * makes the foreground service resend the current episode unnecessarily.
 */
@Composable
internal fun PlayerCastSessionEffect(
    episodes: List<PlayEpisode>,
    index: Int,
    setIndex: (Int) -> Unit,
    activeDevice: DlnaDevice?,
    setActiveDevice: (DlnaDevice?) -> Unit,
    castAutoNextEnabled: Boolean,
    manualSelectionRequired: Boolean,
    setReadyUrl: (String) -> Unit,
    setMessage: (String) -> Unit,
    setControlsLocked: (Boolean) -> Unit,
    setControlsVisible: (Boolean) -> Unit,
    context: Context
) {
    val castSession by CastSessionController.state.collectAsState()
    var lastCastIndex by remember { mutableIntStateOf(index) }

    LaunchedEffect(castSession, episodes) {
        val session = castSession
        if (session == null) {
            setActiveDevice(null)
            setReadyUrl("")
            setMessage("")
            setControlsLocked(false)
            setControlsVisible(true)
            return@LaunchedEffect
        }
        setActiveDevice(session.device)
        if (manualSelectionRequired) {
            setReadyUrl(session.ready)
            setMessage("请选择要投屏的集数")
            return@LaunchedEffect
        }
        if (session.episodes.map { it.second } != episodes.map { it.url }) return@LaunchedEffect


        setReadyUrl(session.ready)
        setMessage(session.message)
        lastCastIndex = session.index

        if (session.index in episodes.indices && index != session.index) {
            setIndex(session.index)
        }
        if (session.message.startsWith("投屏失败")) {
            setActiveDevice(null)
            setControlsLocked(false)
            setControlsVisible(true)
            CastSessionController.stop()
        }
    }

    LaunchedEffect(activeDevice, episodes, index, castAutoNextEnabled, manualSelectionRequired) {
        if (manualSelectionRequired) return@LaunchedEffect
        val device = activeDevice ?: return@LaunchedEffect
        val session = CastSessionController.state.value
        val episodeUrls = episodes.map { it.url }
        if (session == null || session.device != device ||
            session.episodes.map { it.second } != episodeUrls
        ) {
            lastCastIndex = index
            CastSessionController.state.value = CastSession(
                device, episodes.map { it.name to it.url }, index, castAutoNextEnabled,
                movieName = episodes.firstOrNull()?.movieName?.takeIf { it.isNotBlank() }
                    ?: episodes.firstOrNull()?.name.orEmpty()
            )
            ContextCompat.startForegroundService(
                context, Intent(context, DlnaCastService::class.java)
            )
        } else if (index != lastCastIndex) {
            lastCastIndex = index
            CastSessionController.state.value = session.copy(
                episodes = episodes.map { it.name to it.url },
                movieName = episodes.firstOrNull()?.movieName?.takeIf { it.isNotBlank() }
                    ?: session.movieName,
                index = index,
                autoNext = castAutoNextEnabled,
                ready = "",
                message = "正在切换投屏集数"
            )
        } else if (session.autoNext != castAutoNextEnabled) {
            // Preference-only update: preserve ready/message so the service does not replay.
            CastSessionController.state.value = session.copy(autoNext = castAutoNextEnabled)
        }
    }
}
