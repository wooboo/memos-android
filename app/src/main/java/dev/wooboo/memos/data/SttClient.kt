package dev.wooboo.memos.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible speech-to-text client (works directly with Parakeet Ultra MLX
 * `/v1/audio/transcriptions` and any Whisper-compatible endpoint).
 */
class SttClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    suspend fun transcribe(
        sttBaseUrl: String,
        audioFile: File,
        apiKey: String = "",
        mimeType: String = "audio/mp4",
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = resolveTranscriptionUrl(sttBaseUrl)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    audioFile.name,
                    audioFile.asRequestBody(mimeType.toMediaType()),
                )
                .build()

            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(multipart)

            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = runCatching {
                        JSONObject(body).optString("error").ifBlank {
                            JSONObject(body).optString("detail")
                        }
                    }.getOrNull().takeUnless { it.isNullOrBlank() } ?: body.take(200)
                    throw IOException("STT (${response.code}): ${detail.ifBlank { response.message }}")
                }
                parseTranscript(body)
            }
        }
    }

    suspend fun checkHealth(sttBaseUrl: String, apiKey: String = ""): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = resolveBaseUrl(sttBaseUrl)
                val healthUrl = base.newBuilder().addPathSegment("health").build()
                val req = Request.Builder().url(healthUrl).apply {
                    if (apiKey.isNotBlank()) header("Authorization", "Bearer ${apiKey.trim()}")
                }.get().build()

                httpClient.newCall(req).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IOException("STT health (${response.code}): ${body.take(160)}")
                    }
                    runCatching {
                        val json = JSONObject(body)
                        val model = json.optString("model")
                        val status = json.optString("status", "ok")
                        if (model.isNotBlank()) "$status · $model" else status
                    }.getOrElse { "ok" }
                }
            }
        }

    internal fun resolveTranscriptionUrl(rawUrl: String): okhttp3.HttpUrl {
        val cleaned = SettingsStore.normalizeUrl(rawUrl)
        val parsed = cleaned.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Nieprawidłowy adres serwera STT: $rawUrl")
        if (parsed.encodedPath.endsWith("/audio/transcriptions")) {
            return parsed
        }
        val builder = parsed.newBuilder()
        if (!parsed.encodedPath.endsWith("/v1")) {
            builder.addPathSegment("v1")
        }
        return builder
            .addPathSegment("audio")
            .addPathSegment("transcriptions")
            .build()
    }

    private fun resolveBaseUrl(rawUrl: String): okhttp3.HttpUrl {
        val cleaned = SettingsStore.normalizeUrl(rawUrl)
            .removeSuffix("/v1/audio/transcriptions")
            .removeSuffix("/v1")
        return cleaned.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Nieprawidłowy adres serwera STT: $rawUrl")
    }

    private fun parseTranscript(body: String): String {
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) {
            val json = JSONObject(trimmed)
            return json.optString("text", "").trim()
        }
        return trimmed
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // Parakeet server timeout is 120s.
            .readTimeout(130, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
