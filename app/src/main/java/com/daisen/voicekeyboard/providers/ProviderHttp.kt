package com.daisen.voicekeyboard.providers

import com.daisen.voicekeyboard.domain.ProviderError
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.coroutines.resumeWithException

internal class ProviderHttp(private val baseClient: OkHttpClient) {
    suspend fun execute(request: Request, timeoutMs: Long): String {
        val client = baseClient.newBuilder()
            .connectTimeout(timeoutMs.coerceIn(5_000, 300_000), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.coerceIn(5_000, 300_000), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.coerceIn(5_000, 300_000), TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs.coerceIn(5_000, 300_000), TimeUnit.MILLISECONDS)
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(mapTransportError(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!continuation.isActive) return
                        try {
                            val body = response.body.readBounded()
                            if (!response.isSuccessful) {
                                continuation.resumeWithException(mapHttpError(response.code, body))
                            } else {
                                continuation.resumeWith(Result.success(body))
                            }
                        } catch (error: Throwable) {
                            continuation.resumeWithException(
                                if (error is ProviderError) error else ProviderError.Unknown(error),
                            )
                        }
                    }
                }
            })
        }
    }

    private fun ResponseBody?.readBounded(): String {
        if (this == null) return ""
        if (contentLength() > MAX_RESPONSE_BYTES) {
            throw ProviderError.ProviderResponseError("Provider response is too large.")
        }
        val source = source()
        source.request(MAX_RESPONSE_BYTES + 1L)
        if (source.buffer.size > MAX_RESPONSE_BYTES) {
            throw ProviderError.ProviderResponseError("Provider response is too large.")
        }
        return source.readUtf8()
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1_048_576L

        fun mapTransportError(error: IOException): ProviderError = when (error) {
            is SocketTimeoutException -> ProviderError.Timeout
            is UnknownHostException -> ProviderError.NetworkUnavailable
            else -> if (error.message?.contains("timeout", ignoreCase = true) == true) {
                ProviderError.Timeout
            } else {
                ProviderError.NetworkUnavailable
            }
        }

        fun mapHttpError(code: Int, body: String?): ProviderError = when (code) {
            401, 403 -> ProviderError.Authentication
            429 -> ProviderError.RateLimited
            // Never surface an untrusted response body: custom servers can echo credentials.
            else -> ProviderError.HttpError(code, null)
        }
    }
}

object ProviderUrlValidator {
    fun validate(value: String, allowLocalhost: Boolean = false): Result<HttpUrl> = runCatching {
        val url = value.trim().toHttpUrl()
        require(url.scheme == "https" || (allowLocalhost && url.scheme == "http" && url.host.isLocalhost())) {
            "Provider URL must use HTTPS."
        }
        require(url.username.isEmpty() && url.password.isEmpty()) { "Provider URL cannot contain credentials." }
        require(url.fragment == null) { "Provider URL cannot contain a fragment." }
        require(url.query == null) { "Provider URL cannot contain a query." }
        url
    }

    private fun String.isLocalhost() = this == "localhost" || this == "127.0.0.1" || this == "::1"
}
