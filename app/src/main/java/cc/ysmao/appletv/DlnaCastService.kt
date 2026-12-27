package cc.ysmao.appletv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

data class CastSession(
    val device: DlnaDevice,
    val episodes: List<Pair<String, String>>,
    val index: Int,
    val autoNext: Boolean,
    val ready: String = "",
    val message: String = "",
    val movieName: String = ""
)

object CastSessionController {
    val state = kotlinx.coroutines.flow.MutableStateFlow<CastSession?>(null)
    fun stop() { state.value = null }
}

class DlnaCastService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var worker: Job? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("cast", "投屏播放", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(2408, notification(null))
        scope.launch {
            CastSessionController.state.collect { session ->
                worker?.cancel()
                if (session == null) {
                    getSystemService(NotificationManager::class.java).cancel(2408)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    getSystemService(NotificationManager::class.java).notify(2408, notification(session))
                    worker = scope.launch { monitor(session) }
                }
            }
        }
    }

    private fun notification(session: CastSession?): android.app.Notification {
        val episode = session?.episodes?.getOrNull(session.index)
        val movieTitle = session?.movieName?.takeIf { it.isNotBlank() } ?: "影视猫投屏"
        val detail = buildList {
            episode?.first?.takeIf { it.isNotBlank() }?.let(::add)
            session?.device?.name?.takeIf { it.isNotBlank() }?.let { add("投至 $it") }
            session?.message?.takeIf { it.isNotBlank() }?.let(::add)
            if (isEmpty()) add("正在准备投屏")
        }.distinct().joinToString(" · ")
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            action = "cc.ysmao.appletv.OPEN_CAST_SESSION"
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this, 2408, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, DlnaCastService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 2409, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, "cast")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(movieTitle)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "结束投屏", stopPendingIntent)
            .build()
    }

    private suspend fun monitor(session: CastSession) {
        if (session.message.startsWith("投屏失败")) return
        val episode = session.episodes.getOrNull(session.index) ?: return
        if (session.ready != episode.second) {
            val result = runCatching { DlnaRenderer.play(session.device, episode.second, episode.first) }
            currentCoroutineContext().ensureActive()
            if (CastSessionController.state.value != session) return
            if (result.isFailure) {
                CastSessionController.state.value = session.copy(
                    message = "投屏失败：" + (result.exceptionOrNull()?.message ?: "连接失败")
                )
                return
            }
            CastSessionController.state.value = session.copy(
                ready = episode.second,
                message = "正在投屏：${episode.first}"
            )
            return
        }

        var observed = false
        var position = 0L
        var duration = 0L
        var polls = 0
        while (currentCoroutineContext().isActive) {
            val status = runCatching { DlnaRenderer.playbackStatus(session.device) }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (CastSessionController.state.value != session) return
            if (status != null) {
                if (status.positionMs > 0) position = status.positionMs
                if (status.durationMs > 0) duration = status.durationMs
                if (status.state == "PLAYING") observed = true
                if (polls >= 2 && observed &&
                    status.state in setOf("STOPPED", "NO_MEDIA_PRESENT") &&
                    duration > 0 && position >= (duration - 8_000).coerceAtLeast(0)
                ) {
                    if (session.autoNext && session.index < session.episodes.lastIndex) {
                        CastSessionController.state.value = session.copy(
                            index = session.index + 1, ready = "", message = "正在投屏下一集"
                        )
                    } else {
                        CastSessionController.state.value = session.copy(
                            message = if (session.index == session.episodes.lastIndex)
                                "已播放至最后一集" else "本集播放完成，自动连播已关闭"
                        )
                    }
                    return
                }
            }
            polls++
            delay(2_500)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val device = CastSessionController.state.value?.device
            CastSessionController.stop()
            if (device != null) {
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    runCatching { DlnaRenderer.stop(device) }
                }
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        worker?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val ACTION_STOP = "cc.ysmao.appletv.action.STOP_CAST"
    }
}
