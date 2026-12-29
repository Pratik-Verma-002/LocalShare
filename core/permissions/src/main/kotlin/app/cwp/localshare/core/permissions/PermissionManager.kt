package app.cwp.localshare.core.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class PermissionGroup {
    DISCOVERY,
    MEDIA_READ,
    NOTIFICATIONS,
    CAMERA
}

data class PermissionSnapshot(
    val hasDiscoveryPermission: Boolean,
    val hasMediaPermission: Boolean,
    val hasNotificationPermission: Boolean,
    val hasCameraPermission: Boolean
)

@Singleton
class PermissionManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun requiredPermissions(group: PermissionGroup): List<String> = when (group) {
        PermissionGroup.DISCOVERY -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                listOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }
        }
        PermissionGroup.MEDIA_READ -> {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> listOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO
                )
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> listOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
                else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        PermissionGroup.NOTIFICATIONS -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }
        }
        PermissionGroup.CAMERA -> listOf(Manifest.permission.CAMERA)
    }

    fun isGranted(group: PermissionGroup): Boolean {
        val required = requiredPermissions(group)
        if (required.isEmpty()) return true
        return required.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isAnyMediaGranted(): Boolean {
        val required = requiredPermissions(PermissionGroup.MEDIA_READ)
        if (required.isEmpty()) return true
        return required.any { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun snapshot(): PermissionSnapshot = PermissionSnapshot(
        hasDiscoveryPermission = isGranted(PermissionGroup.DISCOVERY),
        hasMediaPermission = isAnyMediaGranted(),
        hasNotificationPermission = isGranted(PermissionGroup.NOTIFICATIONS),
        hasCameraPermission = isGranted(PermissionGroup.CAMERA)
    )
}
