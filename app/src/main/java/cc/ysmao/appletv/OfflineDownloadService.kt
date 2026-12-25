package cc.ysmao.appletv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler

/** Keeps explicit offline downloads alive when the activity is no longer visible. */
class OfflineDownloadService : DownloadService(NOTIFICATION_ID) {
    companion object {
        private const val NOTIFICATION_ID = 3107
        private const val CHANNEL_ID = "offline_downloads"
    }

    override fun onCreate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "离线下载", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "显示视频下载进度" }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
        super.onCreate()
    }

    override fun getDownloadManager(): DownloadManager =
        OfflineDownloads.downloadManager(applicationContext)

    // Android 12+ cannot freely restart foreground services from the background.
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: List<Download>, notMetRequirements: Int
    ): Notification {
        val active = downloads.filter { it.state == Download.STATE_DOWNLOADING }
        val waiting = downloads.count { it.state == Download.STATE_QUEUED }
        val known = active.map { it.percentDownloaded }.filter { it >= 0f }
        val percent = if (known.isEmpty()) 0 else known.average().toInt().coerceIn(0, 100)
        val message = when {
            active.isNotEmpty() -> "正在下载 ${active.size} 个任务" +
                if (waiting > 0) "，等待 ${waiting} 个" else ""
            waiting > 0 -> "等待网络或下载条件"
            else -> "下载任务处理中"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("影视猫离线下载")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent, active.isNotEmpty() && known.size != active.size)
            .build()
    }
}
