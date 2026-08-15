package com.daisen.voicekeyboard.providers

import com.daisen.voicekeyboard.domain.ProviderError
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHttpTest {
    @Test fun `unknown host maps to offline`() {
        assertTrue(ProviderHttp.mapTransportError(UnknownHostException()) is ProviderError.NetworkUnavailable)
    }

    @Test fun `socket timeout maps to timeout`() {
        assertTrue(ProviderHttp.mapTransportError(SocketTimeoutException()) is ProviderError.Timeout)
    }

    @Test fun `403 maps to authentication`() {
        assertTrue(ProviderHttp.mapHttpError(403, null) is ProviderError.Authentication)
    }

    @Test fun `500 maps to HTTP error`() {
        assertTrue(ProviderHttp.mapHttpError(500, "server") is ProviderError.HttpError)
    }
}
