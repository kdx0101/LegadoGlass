package io.legado.app.ui.main

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.legado.app.R
import io.legado.app.constant.NotificationId
import io.legado.app.help.update.DownloadProgress
import io.legado.app.help.update.MozhouRelease

internal fun formatDownloadEta(seconds: Long): String =
    if (seconds >= 60) "${seconds / 60}分${seconds % 60}秒" else "${seconds}秒"

/** Uses a dedicated quiet channel, independent of the update sheet's visibility. */
internal class UpdateNotification(private val context: Context) {
    companion object {
        private const val CHANNEL = "mozhou_app_update"
    }

    private val manager get() = NotificationManagerCompat.from(context)

    fun enabled(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 26) {
            val system = context.getSystemService(NotificationManager::class.java) ?: return false
            if (system.getNotificationChannel(CHANNEL) == null) system.createNotificationChannel(NotificationChannel(
                CHANNEL, "墨舟应用更新", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "安装包下载、校验和下载结果"
                setSound(null, null)
                enableVibration(false)
            })
            if (system.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    private fun base(release: MozhouRelease): NotificationCompat.Builder {
        val intent = Intent(context, MainActivity::class.java).setAction(MainActivity.OPEN_UPDATE)
        val tap = PendingIntent.getActivity(context, NotificationId.MozhouUpdate, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("墨舟 ${release.tag}")
            .setContentIntent(tap)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
    }

    fun progress(release: MozhouRelease, detail: DownloadProgress): Boolean = runCatching {
        if (!enabled()) return false
        val received = Formatter.formatShortFileSize(context, detail.downloaded)
        val total = Formatter.formatShortFileSize(context, detail.total)
        val speed = if (detail.bytesPerSecond > 0)
            Formatter.formatShortFileSize(context, detail.bytesPerSecond) + "/s" else "估算中"
        val eta = detail.secondsRemaining?.let { "剩余 " + formatDownloadEta(it) }
        val text = if (detail.verifying) "正在校验安装包…" else
            "下载中 ${detail.percent}% · $speed" + (eta?.let { " · $it" } ?: "")
        val expanded = if (detail.verifying) "$text\n请稍候，校验通过后才能安装" else
            "$text\n$received / $total"
        val notification = base(release)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            .setSubText(if (detail.verifying) "校验中" else "${detail.percent}%")
            .setProgress(100, if (detail.verifying) 0 else detail.percent, detail.verifying)
            .setOngoing(true)
            // Avoid a stale ongoing notification after the process is killed.
            // The download reports at least once per second while active.
            .setTimeoutAfter(90_000L)
            .build()
        @Suppress("MissingPermission")
        manager.notify(NotificationId.MozhouUpdate, notification)
        true
    }.getOrDefault(false)

    fun result(release: MozhouRelease, title: String, text: String): Boolean = runCatching {
        if (!enabled()) return false
        val notification = base(release)
            .setContentTitle("墨舟 ${release.tag} · $title")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(86_400_000L)
            .build()
        @Suppress("MissingPermission")
        manager.notify(NotificationId.MozhouUpdate, notification)
        true
    }.getOrDefault(false)

    fun clear() { runCatching { manager.cancel(NotificationId.MozhouUpdate) } }
}
