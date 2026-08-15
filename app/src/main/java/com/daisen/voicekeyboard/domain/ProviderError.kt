package com.daisen.voicekeyboard.domain

sealed class ProviderError(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    data object NetworkUnavailable : ProviderError("No internet connection.")
    data object Authentication : ProviderError("Check API key.")
    data object RateLimited : ProviderError("Provider rate limit reached.")
    data object Timeout : ProviderError("Provider request timed out.")
    data class HttpError(val code: Int, val providerMessage: String?) :
        ProviderError(providerMessage ?: "Provider request failed with HTTP $code.")

    data class ProviderResponseError(val providerMessage: String) :
        ProviderError(providerMessage)

    data class Unknown(val error: Throwable) :
        ProviderError("Unexpected provider error.", error)
}

