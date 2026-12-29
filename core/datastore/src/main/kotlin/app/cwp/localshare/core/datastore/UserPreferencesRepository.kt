package app.cwp.localshare.core.datastore

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.IncomingRequestPolicy
import app.cwp.localshare.core.common.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "localshare_prefs")

data class AppPreferences(
    val onboardingCompleted: Boolean = false,
    val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android Device" },
    val avatarIndex: Int = 0,
    val languageCode: String = "en",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val defaultReceiveFolderUri: String? = null,
    val autoOrganizeReceived: Boolean = true,
    val autoSaveToGallery: Boolean = true,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.ASK,
    val transferNotifications: Boolean = true,
    val maxConcurrentJobs: Int = 2,
    val chunkSizeKb: Int = 256,
    val isDiscoverable: Boolean = true,
    val incomingRequestPolicy: IncomingRequestPolicy = IncomingRequestPolicy.ALWAYS_ASK,
    val sessionExpirationMinutes: Int = 10,
    val preferredConnectionMethod: ConnectionMethod = ConnectionMethod.LAN_WIFI,
    val webSharingPort: Int = 8765,
    val webSharingRequireHttps: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val AVATAR_INDEX = intPreferencesKey("avatar_index")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_RECEIVE_FOLDER_URI = stringPreferencesKey("default_receive_folder_uri")
        val AUTO_ORGANIZE_RECEIVED = booleanPreferencesKey("auto_organize_received")
        val AUTO_SAVE_TO_GALLERY = booleanPreferencesKey("auto_save_to_gallery")
        val CONFLICT_POLICY = stringPreferencesKey("conflict_policy")
        val TRANSFER_NOTIFICATIONS = booleanPreferencesKey("transfer_notifications")
        val MAX_CONCURRENT_JOBS = intPreferencesKey("max_concurrent_jobs")
        val CHUNK_SIZE_KB = intPreferencesKey("chunk_size_kb")
        val IS_DISCOVERABLE = booleanPreferencesKey("is_discoverable")
        val INCOMING_REQUEST_POLICY = stringPreferencesKey("incoming_request_policy")
        val SESSION_EXPIRATION_MINUTES = intPreferencesKey("session_expiration_minutes")
        val PREFERRED_CONNECTION_METHOD = stringPreferencesKey("preferred_connection_method")
        val WEB_SHARING_PORT = intPreferencesKey("web_sharing_port")
        val WEB_SHARING_HTTPS = booleanPreferencesKey("web_sharing_https")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
    }

    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val defaultName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "LocalShare Device" }
        AppPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            deviceName = prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultName,
            avatarIndex = prefs[Keys.AVATAR_INDEX] ?: 0,
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en",
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            defaultReceiveFolderUri = prefs[Keys.DEFAULT_RECEIVE_FOLDER_URI],
            autoOrganizeReceived = prefs[Keys.AUTO_ORGANIZE_RECEIVED] ?: true,
            autoSaveToGallery = prefs[Keys.AUTO_SAVE_TO_GALLERY] ?: true,
            conflictPolicy = prefs[Keys.CONFLICT_POLICY]?.let { runCatching { ConflictPolicy.valueOf(it) }.getOrNull() }
                ?: ConflictPolicy.ASK,
            transferNotifications = prefs[Keys.TRANSFER_NOTIFICATIONS] ?: true,
            maxConcurrentJobs = (prefs[Keys.MAX_CONCURRENT_JOBS] ?: 2).coerceIn(1, 4),
            chunkSizeKb = (prefs[Keys.CHUNK_SIZE_KB] ?: 256).coerceIn(64, 1024),
            isDiscoverable = prefs[Keys.IS_DISCOVERABLE] ?: true,
            incomingRequestPolicy = prefs[Keys.INCOMING_REQUEST_POLICY]
                ?.let { runCatching { IncomingRequestPolicy.valueOf(it) }.getOrNull() }
                ?: IncomingRequestPolicy.ALWAYS_ASK,
            sessionExpirationMinutes = (prefs[Keys.SESSION_EXPIRATION_MINUTES] ?: 10).coerceIn(2, 60),
            preferredConnectionMethod = prefs[Keys.PREFERRED_CONNECTION_METHOD]
                ?.let { runCatching { ConnectionMethod.valueOf(it) }.getOrNull() }
                ?: ConnectionMethod.LAN_WIFI,
            webSharingPort = (prefs[Keys.WEB_SHARING_PORT] ?: 8765).coerceIn(1024, 65535),
            webSharingRequireHttps = prefs[Keys.WEB_SHARING_HTTPS] ?: false,
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) = update { it[Keys.ONBOARDING_COMPLETED] = completed }
    suspend fun setDeviceName(name: String) = update { it[Keys.DEVICE_NAME] = name.trim().take(48) }
    suspend fun setAvatarIndex(index: Int) = update { it[Keys.AVATAR_INDEX] = index.coerceIn(0, 7) }
    suspend fun setLanguageCode(code: String) = update { it[Keys.LANGUAGE_CODE] = if (code == "hi") "hi" else "en" }
    suspend fun setThemeMode(mode: ThemeMode) = update { it[Keys.THEME_MODE] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = update { it[Keys.DYNAMIC_COLOR] = enabled }

    suspend fun setDefaultReceiveFolderUri(uri: String?) = update {
        if (uri.isNullOrBlank()) it.remove(Keys.DEFAULT_RECEIVE_FOLDER_URI)
        else it[Keys.DEFAULT_RECEIVE_FOLDER_URI] = uri
    }

    suspend fun setAutoOrganizeReceived(enabled: Boolean) = update { it[Keys.AUTO_ORGANIZE_RECEIVED] = enabled }
    suspend fun setAutoSaveToGallery(enabled: Boolean) = update { it[Keys.AUTO_SAVE_TO_GALLERY] = enabled }
    suspend fun setConflictPolicy(policy: ConflictPolicy) = update { it[Keys.CONFLICT_POLICY] = policy.name }
    suspend fun setTransferNotifications(enabled: Boolean) = update { it[Keys.TRANSFER_NOTIFICATIONS] = enabled }
    suspend fun setMaxConcurrentJobs(jobs: Int) = update { it[Keys.MAX_CONCURRENT_JOBS] = jobs.coerceIn(1, 4) }
    suspend fun setChunkSizeKb(kb: Int) = update { it[Keys.CHUNK_SIZE_KB] = kb.coerceIn(64, 1024) }
    suspend fun setDiscoverable(enabled: Boolean) = update { it[Keys.IS_DISCOVERABLE] = enabled }
    suspend fun setIncomingRequestPolicy(policy: IncomingRequestPolicy) =
        update { it[Keys.INCOMING_REQUEST_POLICY] = policy.name }
    suspend fun setSessionExpirationMinutes(mins: Int) =
        update { it[Keys.SESSION_EXPIRATION_MINUTES] = mins.coerceIn(2, 60) }
    suspend fun setPreferredConnectionMethod(method: ConnectionMethod) =
        update { it[Keys.PREFERRED_CONNECTION_METHOD] = method.name }
    suspend fun setWebSharingPort(port: Int) = update { it[Keys.WEB_SHARING_PORT] = port.coerceIn(1024, 65535) }
    suspend fun setWebSharingHttps(enabled: Boolean) = update { it[Keys.WEB_SHARING_HTTPS] = enabled }
    suspend fun setHapticFeedback(enabled: Boolean) = update { it[Keys.HAPTIC_FEEDBACK] = enabled }

    suspend fun resetAllPreferences() {
        context.dataStore.edit { prefs ->
            val onboarded = prefs[Keys.ONBOARDING_COMPLETED] ?: true
            prefs.clear()
            prefs[Keys.ONBOARDING_COMPLETED] = onboarded
        }
    }

    private suspend fun update(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
