package app.cwp.localshare.core.transfer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.discovery.DiscoveryManager
import app.cwp.localshare.core.notifications.LocalShareNotificationManager
import app.cwp.localshare.core.notifications.NotificationContracts
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class TransferForegroundService : Service() {

    @Inject lateinit var transferEngine: TransferEngine
    @Inject lateinit var discoveryManager: DiscoveryManager
    @Inject lateinit var notificationManager: LocalShareNotificationManager
    @Inject lateinit var preferencesRepository: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_RECEIVE -> {
                discoveryManager.stopAdvertising()
                transferEngine.stopReceiverServer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_RECEIVE -> {
                val port = transferEngine.startReceiverServer()
                discoveryManager.startAdvertising(port)
                serviceScope.launch {
                    val prefs = preferencesRepository.preferences.first()
                    val notif = notificationManager.buildReceiveServiceNotification(prefs.deviceName)
                    startTypedForeground(NotificationContracts.FG_RECEIVE_NOTIFICATION_ID, notif)
                }
            }
            NotificationContracts.ACTION_CANCEL_TRANSFER -> {
                val tid = intent.getStringExtra(NotificationContracts.EXTRA_TRANSFER_ID)
                if (!tid.isNullOrBlank()) transferEngine.cancelTransfer(tid)
            }
        }
        return START_STICKY
    }

    private fun startTypedForeground(id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(id, notification)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_RECEIVE = "app.cwp.localshare.service.START_RECEIVE"
        const val ACTION_STOP_RECEIVE = "app.cwp.localshare.service.STOP_RECEIVE"

        fun startReceiveMode(context: Context) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_START_RECEIVE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopReceiveMode(context: Context) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_STOP_RECEIVE
            }
            context.startService(intent)
        }
    }
}
