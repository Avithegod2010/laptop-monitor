package io.github.avithegod.laptopmonitor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, detail: String) : IOException(detail)

class ApiClient(baseUrl: String, private val token: String) {

    private val root = baseUrl.trim().trimEnd('/')
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun request(path: String): Request =
        Request.Builder()
            .url(root + path)
            .header("X-Auth-Token", token)
            .header("Accept", "application/json")
            .build()

    private suspend fun getText(path: String): String = withContext(Dispatchers.IO) {
        client.newCall(request(path)).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException(response.code, extractDetail(body) ?: "HTTP ${response.code}")
            }
            body
        }
    }

    suspend fun status(): StatusResponse =
        json.decodeFromString(getText("/api/status"))

    suspend fun history(hours: Int = 24): HistoryResponse =
        json.decodeFromString(getText("/api/history?hours=$hours"))

    suspend fun fsRoots(): FsRootsResponse =
        json.decodeFromString(getText("/api/fs/roots"))

    suspend fun fsList(path: String, hidden: Boolean = false): FsListing {
        val url = (root + "/api/fs/list").toHttpUrlOrNull()
            ?: throw IOException("invalid server URL")
        val target = url.newBuilder()
            .addQueryParameter("path", path)
            .addQueryParameter("hidden", hidden.toString())
            .build()
        return json.decodeFromString(getText(target.toString()))
    }

    /** Streams a file into [sink]; callers own the sink. Blocking — call on IO. */
    fun downloadTo(remotePath: String, sink: java.io.OutputStream) {
            val url = (root + "/api/fs/download").toHttpUrlOrNull()
                ?: throw IOException("invalid server URL")
            val target = url.newBuilder().addQueryParameter("path", remotePath).build()
            val call = Request.Builder()
                .url(target)
                .header("X-Auth-Token", token)
                .build()
            client.newCall(call).execute().use { response ->
                val body = response.body ?: throw IOException("empty response")
                if (!response.isSuccessful) {
                    val detail = extractDetail(body.string()) ?: ("HTTP " + response.code)
                    throw ApiException(response.code, detail)
                }
                body.byteStream().use { input -> input.copyTo(sink) }
            }
    }

    suspend fun action(action: String, target: String?, pin: String): ActionResult =
        withContext(Dispatchers.IO) {
            val payload = json.encodeToString(ActionRequest(action, target, pin))
            val post = Request.Builder()
                .url(root + "/api/action")
                .header("X-Auth-Token", token)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(post).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ApiException(response.code, extractDetail(body) ?: "HTTP ${response.code}")
                }
                json.decodeFromString(body)
            }
        }

    private fun extractDetail(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()
}
