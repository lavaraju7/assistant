package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonDocumentParserTest {

    private val parser = JsonDocumentParser()

    @Test
    fun testFlattensNestedObjectAndArray() {
        val json = """{"name":"Ada","skills":["math","code"],"address":{"city":"London"}}"""
        val result = parser.parse(json.toByteArray())
        val lines = (result as DomainResult.Success).data.sections[0].text.lines()

        assertTrue(lines.contains("\$.name: Ada"))
        assertTrue(lines.contains("\$.skills[0]: math"))
        assertTrue(lines.contains("\$.skills[1]: code"))
        assertTrue(lines.contains("\$.address.city: London"))
    }

    @Test
    fun testNullAndPrimitiveValues() {
        val json = """{"active":true,"count":3,"note":null}"""
        val result = parser.parse(json.toByteArray())
        val lines = (result as DomainResult.Success).data.sections[0].text.lines()

        assertTrue(lines.contains("\$.active: true"))
        assertTrue(lines.contains("\$.count: 3"))
        assertTrue(lines.contains("\$.note: null"))
    }

    @Test
    fun testMalformedJsonIsRejected() {
        val result = parser.parse("{\"name\": \"Ada\", }".toByteArray())
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testEmptyObjectIsRejected() {
        val result = parser.parse("{}".toByteArray())
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testOversizeDocumentIsRejected() {
        val result = parser.parse(ByteArray((MAX_DOCUMENT_BYTES + 1).toInt()))
        assertEquals(DomainResult.Failure::class, result::class)
    }
}
