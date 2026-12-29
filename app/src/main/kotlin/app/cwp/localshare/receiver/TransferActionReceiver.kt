package app.cwp.localshare.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.cwp.localshare.core.network.WebSharingServer
import app.cwp.localshare.core.notifications.NotificationContracts
import app.cwp.localshare.core.transfer.TransferEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class TransferActionReceiver : BroadcastReceiver() {

    @Inject lateinit var transferEngine: TransferEngine
    @Inject lateinit var webSharingServer: WebSharingServer

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            NotificationContracts.ACTION_CANCEL_TRANSFER -> {
                val tid = intent.getStringExtra(NotificationContracts.EXTRA_TRANSFER_ID)
                if (!tid.isNullOrBlank()) {
                    transferEngine.cancelTransfer(tid)
                }
            }
            NotificationContracts.ACTION_STOP_WEB_SHARE -> {
                webSharingServer.stopServer()
            }
        }
    }
}
