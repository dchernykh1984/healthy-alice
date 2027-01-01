package com.dchernykh.healthyalice.mobile.hear

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.vosk.LibVosk
import org.vosk.LogLevel

@RunWith(AndroidJUnit4::class)
class SpeechLibraryTest {
    /** The library is C behind Java: whether it is there for this processor shows only on a device. */
    @Test
    fun theSpeechLibraryLoads() {
        LibVosk.setLogLevel(LogLevel.WARNINGS)
    }

    @Test
    fun aPhraseIsReadWhetherItIsOverOrNot() {
        assertEquals("what time is it", Words.of("{ \"text\" : \"what time is it\" }"))
        assertEquals("what time", Words.of("{ \"partial\" : \"what time\" }"))
        assertEquals("", Words.of("{ \"text\" : \"\" }"))
    }
}
