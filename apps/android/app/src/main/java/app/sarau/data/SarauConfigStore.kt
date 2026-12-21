package app.sarau.data

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import app.sarau.model.DeviceKind
import java.util.UUID

enum class AccentTint(val id: String, val label: String) {
    DYNAMIC("dynamic", "Capa"),
    BRASS("brass", "Âmbar"),
    EMERALD("emerald", "Mata"),
    TERRACOTTA("terracotta", "Terracota"),
    INDIGO("indigo", "Anil"),
    BERRY("berry", "Açaí");

    companion object {
        fun fromId(raw: String?): AccentTint = entries.firstOrNull { it.id == raw } ?: DYNAMIC
    }
}

data class SarauConfig(
    val hubUrl: String,
    val deviceId: String,
    val deviceName: String,
    val deviceKind: DeviceKind,
    val authToken: String,
    val tint: AccentTint,
    val showMomentCard: Boolean = true,
    val autoCacheEnabled: Boolean = true,
    val maxCacheGb: Int = 2,
)

class SarauConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("sarau_config", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    fun isTelevision(): Boolean {
        val uiMode = appContext.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
        val model = Build.MODEL.orEmpty().uppercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().uppercase()
        return manufacturer.contains("AMAZON") && model.startsWith("AFT")
    }

    fun load(): SarauConfig {
        val defaultKind = if (isTelevision()) DeviceKind.FIRE_TV else DeviceKind.ANDROID
        val defaultName = if (isTelevision()) {
            "Fire TV Stick"
        } else {
            Build.MODEL?.takeIf { it.isNotBlank() } ?: "Sarau Android"
        }

        val id = prefs.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }

        return SarauConfig(
            hubUrl = (prefs.getString(KEY_HUB_URL, DEFAULT_HUB_URL) ?: DEFAULT_HUB_URL)
                .trim()
                .trimEnd('/'),
            deviceId = id,
            deviceName = prefs.getString(KEY_DEVICE_NAME, defaultName) ?: defaultName,
            deviceKind = defaultKind,
            authToken = prefs.getString(KEY_AUTH_TOKEN, "") ?: "",
            tint = AccentTint.fromId(prefs.getString(KEY_TINT, AccentTint.DYNAMIC.id)),
            showMomentCard = prefs.getBoolean(KEY_SHOW_MOMENT, true),
            autoCacheEnabled = prefs.getBoolean(KEY_AUTO_CACHE, true),
            maxCacheGb = prefs.getInt(KEY_MAX_CACHE_GB, 2).coerceIn(1, 20),
        )
    }

    fun save(config: SarauConfig): SarauConfig {
        val clean = config.copy(
            hubUrl = config.hubUrl.trim().trimEnd('/'),
            deviceName = config.deviceName.trim().ifEmpty { "Sarau Android" },
            authToken = config.authToken.trim(),
        )
        prefs.edit()
            .putString(KEY_HUB_URL, clean.hubUrl)
            .putString(KEY_DEVICE_ID, clean.deviceId)
            .putString(KEY_DEVICE_NAME, clean.deviceName)
            .putString(KEY_AUTH_TOKEN, clean.authToken)
            .putString(KEY_TINT, clean.tint.id)
            .putBoolean(KEY_SHOW_MOMENT, clean.showMomentCard)
            .putBoolean(KEY_AUTO_CACHE, clean.autoCacheEnabled)
            .putInt(KEY_MAX_CACHE_GB, clean.maxCacheGb.coerceIn(1, 20))
            .apply()
        return clean
    }

    companion object {
        private const val DEFAULT_HUB_URL = "http://192.168.1.10:4545"
        private const val KEY_HUB_URL = "hub_url"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_TINT = "tint"
        private const val KEY_SHOW_MOMENT = "show_moment_card"
        private const val KEY_AUTO_CACHE = "auto_cache_enabled"
        private const val KEY_MAX_CACHE_GB = "max_cache_gb"
    }
}
