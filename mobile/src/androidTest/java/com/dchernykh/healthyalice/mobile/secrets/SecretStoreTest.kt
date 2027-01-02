package com.dchernykh.healthyalice.mobile.secrets

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class SecretStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val store = SecretStore(context)
    private val modelKey = SecretStore.ofModel("example.com")

    @Before
    @After
    fun forgetEverything() {
        files.edit().clear().commit()
    }

    @Test
    fun aKeyComesBackAsItWasTypedAndIsNotOnDisk() {
        store.write("weather", " key-\u043a\u043b\u044e\u0447 \n")

        assertEquals("key-\u043a\u043b\u044e\u0447", SecretStore(context).read("weather"))
        assertTrue(store.has("weather"))
        assertFalse("${files.all}".contains("key-"))
    }

    @Test
    fun aToolThatCallsItsKeyLikeOneOfTheAppsIsNotGivenTheApps() {
        for (own in listOf(modelKey, SecretStore.UPDATES)) {
            store.write(own, "the app's")
            assertNull(store.read(SecretStore.ofTool(own)))

            store.write(SecretStore.ofTool(own), "the tool's")
            assertEquals("the app's", store.read(own))
        }
    }

    @Test
    fun aTypedKeyGoesBeforeTheOneThatCameWithTheApp() {
        val store = SecretStore(context, mapOf(modelKey to "built in"))
        assertEquals("built in", store.read(modelKey))
        assertTrue(store.has(modelKey))
        assertFalse(store.isTyped(modelKey))
        assertNull(store.read(SecretStore.ofTool(modelKey)))

        store.write(modelKey, "typed")
        assertEquals("typed", store.read(modelKey))

        store.write(modelKey, null)
        assertEquals("built in", store.read(modelKey))
    }

    @Test
    fun aKeyTypedForOneServiceIsNotForTheNextOne() {
        store.write(modelKey, "typed for the first")
        val other = SecretStore.ofModel("other.example.com")

        assertNull(SecretStore(context).read(other))
        assertEquals("built in", SecretStore(context, mapOf(other to "built in")).read(other))
    }

    @Test
    fun aForgottenKeyIsGone() {
        store.write("weather", "key")

        store.write("weather", null)

        assertNull(store.read("weather"))
        assertFalse(store.has("weather"))
    }

    @Test
    fun aKeyThisPhoneCannotOpenIsAskedForAgain() {
        store.write("weather", "key")
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("secrets")

        assertNull(store.read("weather"))
        assertFalse(store.has("weather"))
    }
}
