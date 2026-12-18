package dev.wooboo.memos.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val serverUrl: String = "",
    val accessToken: String = "",
    val sttBaseUrl: String = "",
    val sttApiKey: String = "",
    val attachVoiceAudio: Boolean = true,
) {
    val isMemosConfigured: Boolean
        get() = serverUrl.isNotBlank() && accessToken.isNotBlank()

    val isSttConfigured: Boolean
        get() = sttBaseUrl.isNotBlank()
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun current(): AppSettings = read()

    fun save(updated: AppSettings) {
        val normalized = updated.copy(
            serverUrl = normalizeUrl(updated.serverUrl),
            accessToken = updated.accessToken.trim(),
            sttBaseUrl = normalizeUrl(updated.sttBaseUrl),
            sttApiKey = updated.sttApiKey.trim(),
        )
        prefs.edit()
            .putString(KEY_SERVER_URL, normalized.serverUrl)
            .putString(KEY_ACCESS_TOKEN, normalized.accessToken)
            .putString(KEY_STT_BASE_URL, normalized.sttBaseUrl)
            .putString(KEY_STT_API_KEY, normalized.sttApiKey)
            .putBoolean(KEY_ATTACH_VOICE_AUDIO, normalized.attachVoiceAudio)
            .apply()
        _settings.value = normalized
    }

    private fun read(): AppSettings = AppSettings(
        serverUrl = prefs.getString(KEY_SERVER_URL, "") ?: "",
        accessToken = prefs.getString(KEY_ACCESS_TOKEN, "") ?: "",
        sttBaseUrl = prefs.getString(KEY_STT_BASE_URL, "") ?: "",
        sttApiKey = prefs.getString(KEY_STT_API_KEY, "") ?: "",
        attachVoiceAudio = prefs.getBoolean(KEY_ATTACH_VOICE_AUDIO, true),
    )

    companion object {
        private const val PREFS_NAME = "memos_settings"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_STT_BASE_URL = "stt_base_url"
        private const val KEY_STT_API_KEY = "stt_api_key"
        private const val KEY_ATTACH_VOICE_AUDIO = "attach_voice_audio"

        fun normalizeUrl(raw: String): String =
            raw.trim().trimEnd('/')
    }
}
