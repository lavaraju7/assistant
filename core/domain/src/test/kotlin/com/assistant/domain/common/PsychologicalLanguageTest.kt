package com.assistant.domain.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PsychologicalLanguageTest {

    @Test
    fun findsWholeWordsInAnyCase() {
        assertEquals("neurotic", PsychologicalLanguage.firstTermIn("The answer sounded Neurotic."))
        assertEquals("neuroticism", PsychologicalLanguage.firstTermIn("signs of neuroticism"))
        assertTrue(PsychologicalLanguage.containsAny("You seemed NERVOUS"))
    }

    @Test
    fun ignoresTermsInsideOtherWords() {
        assertNull(PsychologicalLanguage.firstTermIn("A smartphone example, shyly-named variables aside"))
        assertFalse(PsychologicalLanguage.containsAny("Confidential data must stay on the device"))
        assertFalse(PsychologicalLanguage.containsAny(""))
    }
}
