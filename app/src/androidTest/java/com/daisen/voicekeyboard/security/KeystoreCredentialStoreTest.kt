package com.daisen.voicekeyboard.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreCredentialStoreTest {
    @Test fun encryptsRoundTripsMasksAndDeletes() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = KeystoreCredentialStore(context)
        val reference = "instrumentation-test-secret"
        store.delete(reference)
        store.put(reference, "sk-test-1234".toCharArray())
        assertEquals("sk-test-1234", store.get(reference)?.concatToString())
        assertEquals("••••••••••••1234", store.masked(reference))
        val prefsXml = context.applicationInfo.dataDir.let { java.io.File(it, "shared_prefs/encrypted_provider_credentials.xml") }
        assertFalse(prefsXml.takeIf { it.exists() }?.readText().orEmpty().contains("sk-test-1234"))
        store.delete(reference)
        assertNull(store.get(reference))
    }
}
