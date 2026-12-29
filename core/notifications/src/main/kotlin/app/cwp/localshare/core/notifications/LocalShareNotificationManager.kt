package app.cwp.localshare.core.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.cwp.localshare.core.common.util.Formatters
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

object NotificationContracts {
    const val CHANNEL_INCOMING = "localshare_incoming"
    const val CHANNEL_TRANSFERS = "localshare_transfers"
    const val CHANNEL_RESULTS = "localshare_results"
    const val CHANNEL_WEB_SHARING = "localshare_web_sharing"

    const val ACTION_OPEN_TRANSFER = "app.cwp.localshare.ACTION_OPEN_TRANSFER"
    const val ACTION_OPEN_RECEIVE = "app.cwp.localshare.ACTION_OPEN_RECEIVE"
    const val ACTION_CANCEL_TRANSFER = "app.cwp.localshare.ACTION_CANCEL_TRANSFER"
    const val ACTION_STOP_WEB_SHARE = "app.cwp.localshare.ACTION_STOP_WEB_SHARE"
    const val EXTRA_TRANSFER_ID = "extra_transfer_id"

    const val FG_TRANSFER_NOTIFICATION_ID = 4101
    const val FG_RECEIVE_NOTIFICATION_ID = 4102
    const val FG_WEB_NOTIFICATION_ID = 4103
}

@Singleton
class LocalShareNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val systemManager: NotificationManager by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    fun ensureChannels() {
        val channels = listOf(
            NotificationChannel(
                NotificationContracts.CHANNEL_INCOMING,
                "Incoming Transfers",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a nearby device wants to connect or send files"
            },
            NotificationChannel(
                NotificationContracts.CHANNEL_TRANSFERS,
                "Active Transfers",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing local file transfer progress"
                setShowBadge(false)
            },
            NotificationChannel(
                NotificationContracts.CHANNEL_RESULTS,
                "Transfer Results",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Completed, failed, and cancelled transfer alerts"
            },
            NotificationChannel(
                NotificationContracts.CHANNEL_WEB_SHARING,
                "Web Local Sharing",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Status while temporary browser sharing server is active"
                setShowBadge(false)
            }
        )
        systemManager.createNotificationChannels(channels)
    }

    fun buildReceiveServiceNotification(deviceName: String): Notification {
        ensureChannels()
        return NotificationCompat.Builder(context, NotificationContracts.CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("LocalShare Receive Ready")
            .setContentText("Visible as $deviceName on local Wi-Fi")
            .setOngoing(true)
            .setContentIntent(createLaunchIntent(NotificationContracts.ACTION_OPEN_RECEIVE))
            .build()
    }

    fun buildTransferProgressNotification(
        transferId: String,
        title: String,
        bytesTransferred: Long,
        totalBytes: Long,
        speedBytesPerSec: Long
    ): Notification {
        ensureChannels()
        val progress = if (totalBytes > 0) ((bytesTransferred * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val speedText = Formatters.formatSpeed(speedBytesPerSec)
        val sizeText = "${Formatters.formatBytes(bytesTransferred)} / ${Formatters.formatBytes(totalBytes)}"

        val cancelIntent = Intent(NotificationContracts.ACTION_CANCEL_TRANSFER).apply {
            setPackage(context.packageName)
            putExtra(NotificationContracts.EXTRA_TRANSFER_ID, transferId)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            transferId.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, NotificationContracts.CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText("$progress% • $sizeText • $speedText")
            .setProgress(100, progress, totalBytes <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createLaunchIntent(NotificationContracts.ACTION_OPEN_TRANSFER, transferId))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPendingIntent)
            .build()
    }

    fun buildWebShareNotification(url: String): Notification {
        ensureChannels()
        val stopIntent = Intent(NotificationContracts.ACTION_STOP_WEB_SHARE).apply {
            setPackage(context.packageName)
        }
        val stopPi = PendingIntent.getBroadcast(
            context,
            4103,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, NotificationContracts.CHANNEL_WEB_SHARING)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("LocalShare Web Sharing Active")
            .setContentText(url)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Server", stopPi)
            .build()
    }

    fun showIncomingRequestNotification(senderName: String, fileCount: Int, totalBytes: Long, transferId: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val notification = NotificationCompat.Builder(context, NotificationContracts.CHANNEL_INCOMING)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Incoming transfer from $senderName")
            .setContentText("$fileCount file(s) • ${Formatters.formatBytes(totalBytes)} • Tap to review")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(createLaunchIntent(NotificationContracts.ACTION_OPEN_RECEIVE, transferId))
            .build()
        NotificationManagerCompat.from(context).notify(transferId.hashCode(), notification)
    }

    fun showTransferCompletedNotification(transferId: String, title: String, summary: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val notification = NotificationCompat.Builder(context, NotificationContracts.CHANNEL_RESULTS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(summary)
            .setAutoCancel(true)
            .setContentIntent(createLaunchIntent(NotificationContracts.ACTION_OPEN_TRANSFER, transferId))
            .build()
        NotificationManagerCompat.from(context).notify(transferId.hashCode() + 1, notification)
    }

    fun showTransferFailedNotification(transferId: String, title: String, reason: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val notification = NotificationCompat.Builder(context, NotificationContracts.CHANNEL_RESULTS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(reason)
            .setAutoCancel(true)
            .setContentIntent(createLaunchIntent(NotificationContracts.ACTION_OPEN_TRANSFER, transferId))
            .build()
        NotificationManagerCompat.from(context).notify(transferId.hashCode() + 2, notification)
    }

    fun cancelNotification(id: Int) {
        NotificationManagerCompat.from(context).cancel(id)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun createLaunchIntent(action: String, transferId: String? = null): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            this.action = action
            if (transferId != null) putExtra(NotificationContracts.EXTRA_TRANSFER_ID, transferId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        } ?: Intent(action).apply {
            setPackage(context.packageName)
            if (transferId != null) putExtra(NotificationContracts.EXTRA_TRANSFER_ID, transferId)
        }
        return PendingIntent.getActivity(
            context,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
