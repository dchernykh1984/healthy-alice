package com.dchernykh.healthyalice.mobile

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmokeTest {
    /** The Data Layer delivers between the phone and the watch only while both report one applicationId. */
    @Test
    fun theAppKeepsTheApplicationIdItSharesWithTheOtherDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.dchernykh.healthyalice", context.packageName)
    }
}
