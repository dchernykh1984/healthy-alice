package com.dchernykh.healthyalice.core.speech

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpokenTest {
    @Test
    fun marksAndPicturesAreNotReadOut() {
        assertEquals("It is cold today, dress warm", Spoken.clean("**It is cold** today, `dress` warm \u2744\uFE0F\n"))
        assertEquals("2 + 2 = 4, 5 %", Spoken.clean("2 + 2 = 4, 5 %"))
    }

    @Test
    fun aTaleIsCutBetweenSentencesAndNothingOfItIsLost() {
        val tale = "Once upon a time there was a fox. She lived by a lake! Did she fish? She did.\n\nThe end."

        val pieces = Spoken.pieces(tale, 40)

        assertEquals(
            listOf("Once upon a time there was a fox.", "She lived by a lake! Did she fish?", "She did. The end."),
            pieces,
        )
    }

    @Test
    fun aSentenceLongerThanTheVoiceTakesIsCutAllTheSame() {
        val pieces = Spoken.pieces("a".repeat(95), 40)

        assertEquals(95, pieces.sumOf { it.length })
        assertTrue(pieces.all { it.length <= 40 })
        assertEquals(emptyList(), Spoken.pieces(" ", 40))
    }
}
