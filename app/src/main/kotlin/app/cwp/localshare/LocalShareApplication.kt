package app.cwp.localshare

import android.app.Application
import app.cwp.localshare.core.notifications.LocalShareNotificationManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class LocalShareApplication : Application() {

    @Inject lateinit var notificationManager: LocalShareNotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager.ensureChannels()
    }
}
