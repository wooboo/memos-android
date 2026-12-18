package dev.wooboo.memos.data

import dev.wooboo.memos.model.Memo
import dev.wooboo.memos.model.MemoAttachment
import dev.wooboo.memos.model.MemoProperty
import dev.wooboo.memos.model.MemoUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * REST client for Memos 26.10+ (`/api/...` routes, Bearer Personal Access Token auth).
 */
class MemosApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    suspend fun getCurrentUser(serverUrl: String, accessToken: String): Result<MemoUser> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = buildUrl(serverUrl, "api", "auth", "me")
                val body = executeJson(
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer ${accessToken.trim()}")
                        .get()
                        .build()
                )
                val userObj = body.optJSONObject("user") ?: body
                MemoUser(
                    name = userObj.optString("name", ""),
                    username = userObj.optString("username", ""),
                    displayName = userObj.optString("displayName", userObj.optString("username", "")),
                )
            }
        }

    suspend fun listMemos(
        serverUrl: String,
        accessToken: String,
        pageSize: Int = 100,
        filter: String = "parent == null",
        orderBy: String = "pinned desc, update_time desc",
        state: String = "NORMAL",
    ): Result<List<Memo>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = buildUrl(serverUrl, "api", "memos").newBuilder()
                .addQueryParameter("pageSize", pageSize.toString())
                .addQueryParameter("state", state)
            if (filter.isNotBlank()) base.addQueryParameter("filter", filter)
            if (orderBy.isNotBlank()) base.addQueryParameter("orderBy", orderBy)

            val json = executeJson(
                Request.Builder()
                    .url(base.build())
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .get()
                    .build()
            )
            val arr = json.optJSONArray("memos") ?: JSONArray()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(parseMemo(arr.getJSONObject(i)))
                }
            }
        }
    }

    suspend fun getMemo(
        serverUrl: String,
        accessToken: String,
        memoName: String,
    ): Result<Memo> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = memoName.removePrefix("memos/")
            val url = buildUrl(serverUrl, "api", "memos", uid)
            val json = executeJson(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .get()
                    .build()
            )
            parseMemo(json)
        }
    }

    suspend fun createMemo(
        serverUrl: String,
        accessToken: String,
        content: String,
        visibility: String = "PRIVATE",
    ): Result<Memo> = withContext(Dispatchers.IO) {
        runCatching {
            val url = buildUrl(serverUrl, "api", "memos")
            val payload = JSONObject().apply {
                put("content", content)
                put("visibility", visibility)
            }
            val json = executeJson(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
            parseMemo(json)
        }
    }

    suspend fun updateMemoContent(
        serverUrl: String,
        accessToken: String,
        memoName: String,
        content: String,
    ): Result<Memo> = patchMemo(
        serverUrl = serverUrl,
        accessToken = accessToken,
        memoName = memoName,
        updateMask = "content",
        fields = JSONObject().apply {
            put("name", normalizeMemoName(memoName))
            put("content", content)
        },
    )

    suspend fun updateMemoPinned(
        serverUrl: String,
        accessToken: String,
        memoName: String,
        pinned: Boolean,
    ): Result<Memo> = patchMemo(
        serverUrl = serverUrl,
        accessToken = accessToken,
        memoName = memoName,
        updateMask = "pinned",
        fields = JSONObject().apply {
            put("name", normalizeMemoName(memoName))
            put("pinned", pinned)
        },
    )

    suspend fun archiveMemo(
        serverUrl: String,
        accessToken: String,
        memoName: String,
    ): Result<Memo> = patchMemo(
        serverUrl = serverUrl,
        accessToken = accessToken,
        memoName = memoName,
        updateMask = "state",
        fields = JSONObject().apply {
            put("name", normalizeMemoName(memoName))
            put("state", "ARCHIVED")
        },
    )

    suspend fun deleteMemo(
        serverUrl: String,
        accessToken: String,
        memoName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = memoName.removePrefix("memos/")
            val url = buildUrl(serverUrl, "api", "memos", uid)
            executeRaw(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .delete()
                    .build()
            )
            Unit
        }
    }

    suspend fun uploadAttachment(
        serverUrl: String,
        accessToken: String,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
        memoName: String? = null,
    ): Result<MemoAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val url = buildUrl(serverUrl, "api", "attachments")
            val payload = JSONObject().apply {
                put("filename", filename)
                put("type", mimeType)
                put("content", Base64.getEncoder().encodeToString(bytes))
                if (!memoName.isNullOrBlank()) {
                    put("memo", normalizeMemoName(memoName))
                }
            }
            val json = executeJson(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
            parseAttachment(json)
        }
    }

    private suspend fun patchMemo(
        serverUrl: String,
        accessToken: String,
        memoName: String,
        updateMask: String,
        fields: JSONObject,
    ): Result<Memo> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = memoName.removePrefix("memos/")
            val url = buildUrl(serverUrl, "api", "memos", uid).newBuilder()
                .addQueryParameter("updateMask", updateMask)
                .build()
            val json = executeJson(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .patch(fields.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
            parseMemo(json)
        }
    }

    private fun executeJson(request: Request): JSONObject {
        val text = executeRaw(request)
        if (text.isBlank()) return JSONObject()
        return JSONObject(text)
    }

    private fun executeRaw(request: Request): String {
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = parseErrorMessage(body) ?: response.message.ifBlank { "HTTP ${response.code}" }
                throw IOException("Memos API (${response.code}): $detail")
            }
            return body
        }
    }

    private fun parseErrorMessage(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            JSONObject(body).optString("message").takeIf { it.isNotBlank() }
        }.getOrNull() ?: body.take(200)
    }

    private fun buildUrl(serverUrl: String, vararg segments: String): okhttp3.HttpUrl {
        val normalized = SettingsStore.normalizeUrl(serverUrl)
        val parsed = normalized.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Nieprawidłowy adres serwera Memos: $serverUrl")
        return parsed.newBuilder().apply {
            segments.forEach { addPathSegment(it) }
        }.build()
    }

    private fun normalizeMemoName(memoName: String): String =
        if (memoName.startsWith("memos/")) memoName else "memos/$memoName"

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

        fun parseMemo(json: JSONObject): Memo {
            val tagsArray = json.optJSONArray("tags") ?: JSONArray()
            val tags = buildList(tagsArray.length()) {
                for (i in 0 until tagsArray.length()) {
                    val tag = tagsArray.optString(i)
                    if (tag.isNotBlank()) add(tag)
                }
            }
            val propJson = json.optJSONObject("property")
            val property = if (propJson != null) {
                MemoProperty(
                    title = propJson.optString("title", ""),
                    hasTaskList = propJson.optBoolean("hasTaskList", false),
                    hasIncompleteTasks = propJson.optBoolean("hasIncompleteTasks", false),
                    hasLink = propJson.optBoolean("hasLink", false),
                    hasCode = propJson.optBoolean("hasCode", false),
                    hasInlineImage = propJson.optBoolean("hasInlineImage", false),
                )
            } else {
                MemoProperty()
            }
            val attArray = json.optJSONArray("attachments") ?: JSONArray()
            val attachments = buildList(attArray.length()) {
                for (i in 0 until attArray.length()) {
                    add(parseAttachment(attArray.getJSONObject(i)))
                }
            }
            return Memo(
                name = json.optString("name", ""),
                content = json.optString("content", ""),
                pinned = json.optBoolean("pinned", false),
                visibility = json.optString("visibility", "PRIVATE"),
                state = json.optString("state", "NORMAL"),
                tags = tags,
                createTime = json.optString("createTime", ""),
                updateTime = json.optString("updateTime", ""),
                snippet = json.optString("snippet", ""),
                property = property,
                attachments = attachments,
            )
        }

        fun serializeMemo(memo: Memo): JSONObject = JSONObject().apply {
            put("name", memo.name)
            put("content", memo.content)
            put("pinned", memo.pinned)
            put("visibility", memo.visibility)
            put("state", memo.state)
            put("tags", JSONArray(memo.tags))
            put("createTime", memo.createTime)
            put("updateTime", memo.updateTime)
            put("snippet", memo.snippet)
            put(
                "property",
                JSONObject().apply {
                    put("title", memo.property.title)
                    put("hasTaskList", memo.property.hasTaskList)
                    put("hasIncompleteTasks", memo.property.hasIncompleteTasks)
                    put("hasLink", memo.property.hasLink)
                    put("hasCode", memo.property.hasCode)
                    put("hasInlineImage", memo.property.hasInlineImage)
                },
            )
            put(
                "attachments",
                JSONArray().apply {
                    memo.attachments.forEach { att ->
                        put(
                            JSONObject().apply {
                                put("name", att.name)
                                put("filename", att.filename)
                                put("type", att.type)
                                put("size", att.size)
                            },
                        )
                    }
                },
            )
        }

        private fun parseAttachment(json: JSONObject): MemoAttachment = MemoAttachment(
            name = json.optString("name", ""),
            filename = json.optString("filename", ""),
            type = json.optString("type", ""),
            size = json.optString("size", "0").toLongOrNull() ?: json.optLong("size", 0L),
        )
    }
}
