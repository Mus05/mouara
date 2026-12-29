package com.mouara.music.account

import com.mouara.music.core.Net
import com.mouara.music.geng.CloudError
import com.mouara.music.geng.toJson
import com.mouara.music.geng.toPlain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Single questions to the database. Unlike the gang's open line ([com.mouara.music.geng.Cloud]) nothing stays connected:
 * the radio goes back to sleep, and none of the hundred places of the free plan is taken up.
 */
interface Store {
    suspend fun get(path: String): JsonElement?
    /** Writes all of these or none. Null removes. */
    suspend fun put(values: Map<String, JsonElement?>)
}

/** [Store] over Firebase's web interface. [space]: only for the emulator, which keeps several databases at one address. */
class RestStore(base: String, private val space: String? = null, private val token: suspend (fresh: Boolean) -> String?) : Store {
    private val base = base.trimEnd('/').toHttpUrl()
    private val http: OkHttpClient by lazy { Net.okHttp.newBuilder().callTimeout(60, TimeUnit.SECONDS).followRedirects(false).build() }

    override suspend fun get(path: String): JsonElement? =
        Net.json.parseToJsonElement(call("GET", path, null)).takeUnless { it is JsonNull }?.toPlain().toJson().takeUnless { it is JsonNull }

    override suspend fun put(values: Map<String, JsonElement?>) { call("PATCH", "", JsonObject(values.mapValues { it.value ?: JsonNull }).toString()) }

    private suspend fun call(method: String, path: String, body: String?): String {
        val first = send(method, path, body, token(false) ?: throw CloudError(CloudError.Kind.Setup))
        // The phone's clock may be wrong, or the account was changed elsewhere: one new token settles it.
        val r = if (first.code == 401 && !first.denied) send(method, path, body, token(true) ?: throw CloudError(CloudError.Kind.Setup)) else first
        if (r.code in 200..299) return r.text
        throw CloudError(if (r.denied) CloudError.Kind.Denied else CloudError.Kind.Other, IOException("HTTP ${r.code}"))
    }

    private class Reply(val code: Int, val text: String) { val denied get() = (code == 401 || code == 403) && "Permission denied" in text }

    private suspend fun send(method: String, path: String, body: String?, token: String): Reply = withContext(Dispatchers.IO) {
        val url: HttpUrl = base.newBuilder().apply {
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) addPathSegment(".json") else parts.forEachIndexed { i, p -> addPathSegment(if (i == parts.lastIndex) "$p.json" else p) }
            if (space != null) addQueryParameter("ns", space)
            if (body != null) addQueryParameter("print", "silent")
            addQueryParameter("auth", token)
        }.build()
        try {
            http.newCall(Request.Builder().url(url).method(method, body?.toRequestBody(JSON)).build()).execute().use { Reply(it.code, it.body.string()) }
        } catch (e: CancellationException) { throw e } catch (e: IOException) { throw CloudError(CloudError.Kind.Offline, e) }
    }

    private companion object { val JSON = "application/json; charset=utf-8".toMediaType() }
}
