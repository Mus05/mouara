package com.mouara.music.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Shared network stack: one OkHttp pool for media, images, lyrics and the InnerTube client. */
object Net {
    const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
        coerceInputValues = true
    }

    val okHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Ktor client handed to InnerTubeX (the caller owns it). Mirrors Metrolist's client setup. */
    val ktor: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = okHttp }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false })
            }
            install(ContentEncoding) {
                gzip(0.9f)
                deflate(0.8f)
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 30_000
            }
            expectSuccess = false
        }
    }

    /** Small blocking GET helper for lyric/metadata providers (call from Dispatchers.IO). */
    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutSec: Long = 12): String? {
        val req = Request.Builder().url(url).apply {
            header("User-Agent", headers["User-Agent"] ?: BROWSER_UA)
            headers.forEach { (k, v) -> if (k != "User-Agent") header(k, v) }
        }.build()
        val client = if (timeoutSec == 12L) okHttp else okHttp.newBuilder().callTimeout(timeoutSec, TimeUnit.SECONDS).build()
        return runCatching {
            client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.string() else null }
        }.getOrNull()
    }

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): String? {
        val req = Request.Builder().url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            .apply {
                header("User-Agent", headers["User-Agent"] ?: BROWSER_UA)
                headers.forEach { (k, v) -> if (k != "User-Agent") header(k, v) }
            }.build()
        return runCatching {
            okHttp.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.string() else null }
        }.getOrNull()
    }
}
