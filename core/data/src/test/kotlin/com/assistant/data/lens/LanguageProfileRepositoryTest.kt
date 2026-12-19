package com.assistant.data.lens

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.lens.LanguageProfileValidation
import com.assistant.domain.lens.LanguageProfileValidator
import com.assistant.domain.lens.TendencyCheck
import com.assistant.domain.profile.SpokenLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LanguageProfileRepositoryTest {

    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined, default = Dispatchers.Unconfined, main = Dispatchers.Main)
    private val assetDir = File("src/main/assets")

    private fun repository(read: (String) -> String? = { File(assetDir, it).takeIf(File::exists)?.readText() }) =
        LanguageProfileRepositoryImpl(read, dispatchers)

    @Test
    fun everyLanguageMarkedWithAProfileShipsAValidOne() {
        val codes = SpokenLanguages.ALL.filter { it.hasProfile }.map { it.code }
        codes.forEach { code ->
            val result = LanguageProfileValidator.parseAndValidate(File(assetDir, "lens/$code.json").readText())
            assertTrue("$code: $result", result is LanguageProfileValidation.Valid)
            val profile = (result as LanguageProfileValidation.Valid).profile
            assertEquals(code, profile.languageCode)
            // Both measured checks are offered (NL1).
            assertTrue(profile.tendencies.any { it.check == TendencyCheck.RHYTHM })
            assertTrue(profile.tendencies.any { it.check == TendencyCheck.READ_ALOUD })
        }
        assertEquals(codes.toSet(), File(assetDir, "lens").list()!!.map { it.removeSuffix(".json") }.toSet())
    }

    @Test
    fun shippedProfilesLoadByLanguageCode() = runTest {
        assertEquals("lens_te", repository().profileFor("te")!!.id)
        assertNotNull(repository().profileFor("ta"))
        assertNull(repository().profileFor("kn"))
        assertNull(repository().profileFor("../te"))
    }

    @Test
    fun anInvalidOrMislabelledProfileIsTreatedAsAbsent() = runTest {
        val te = File(assetDir, "lens/te.json").readText()
        assertNull(repository { "{}" }.profileFor("te"))
        assertNull(repository { te }.profileFor("hi"))
        assertNull(repository { te.replace("\"about\": \"", "\"about\": \"Your accent: ") }.profileFor("te"))
    }
}
