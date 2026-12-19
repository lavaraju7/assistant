package com.assistant.domain.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTextTest {

    @Test
    fun soundTagsAndExtraSpacesAreRemoved() {
        assertEquals(
            "I went to the market.",
            DictationText.clean(" [BLANK_AUDIO]  I went   to the (music) market. *cough* ", DictationFit.TEXT)
        )
    }

    @Test
    fun onlyNoiseCleansToNothing() {
        assertEquals("", DictationText.clean("[BLANK_AUDIO]", DictationFit.TEXT))
        assertEquals("", DictationText.clean("  (silence) ", DictationFit.LINE))
    }

    @Test
    fun aLineLosesItsEndPunctuationButKeepsInnerPunctuation() {
        assertEquals("Mary-Ann O'Neil", DictationText.clean("Mary-Ann O'Neil.", DictationFit.LINE))
        assertEquals("well, you know", DictationText.clean("well, you know...", DictationFit.LINE))
        assertEquals("um", DictationText.clean("um.", DictationFit.LINE))
    }

    @Test
    fun freeTextKeepsItsPunctuation() {
        assertEquals("It was late. We left!", DictationText.clean("It was late. We left!", DictationFit.TEXT))
    }

    @Test
    fun aLineReplacesWhatWasThere() {
        assertEquals("Lava", DictationText.insert("old name", "Lava", DictationFit.LINE))
    }

    @Test
    fun freeTextIsAddedAfterWhatWasThere() {
        assertEquals("First part. Second part.", DictationText.insert("First part.", "Second part.", DictationFit.TEXT))
        assertEquals("First\nSecond", DictationText.insert("First\n", "Second", DictationFit.TEXT))
        assertEquals("Second", DictationText.insert("", "Second", DictationFit.TEXT))
        assertEquals("Second", DictationText.insert("   ", "Second", DictationFit.TEXT))
    }

    @Test
    fun noWordsLeavesTheFieldAlone() {
        assertEquals("kept", DictationText.insert("kept", "", DictationFit.TEXT))
        assertEquals("kept", DictationText.insert("kept", "  ", DictationFit.LINE))
    }
}
