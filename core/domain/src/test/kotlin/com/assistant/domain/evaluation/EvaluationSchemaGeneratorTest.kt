package com.assistant.domain.evaluation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for a real failure observed on-device (PROGRESS.md 2026-11-20): the model
 * added an extra "score" key to a strengths item under JSON-schema-constrained decoding. The
 * schema never forbade extra keys ([additionalProperties] defaults to true when omitted), so
 * the constrained decoder was structurally permitted to produce it; Kotlin's strict deserializer
 * then rejected it. Every object in the generated schema must set additionalProperties=false so
 * a constrained decoder can never legally emit a key this app's parser will reject.
 */
class EvaluationSchemaGeneratorTest {

    private fun JsonObject.forbidsAdditionalProperties(): Boolean =
        this["additionalProperties"]?.jsonPrimitive?.booleanOrNull == false

    @Test
    fun everyObjectSchemaForbidsAdditionalProperties() {
        val schema = Json.parseToJsonElement(
            EvaluationSchemaGenerator.generateJsonSchema(
                allowedDimensionKeys = listOf("clarity", "conciseness"),
                allowedExerciseIds = listOf("ex-concise-summary")
            )
        ).jsonObject

        assertTrue("root object must forbid additional properties", schema.forbidsAdditionalProperties())

        val properties = schema["properties"]!!.jsonObject
        val dimensionItem = properties["dimensions"]!!.jsonObject["items"]!!.jsonObject
        val strengthItem = properties["strengths"]!!.jsonObject["items"]!!.jsonObject
        val problemItem = properties["problems"]!!.jsonObject["items"]!!.jsonObject
        val improvedExample = properties["improved_example"]!!.jsonObject

        assertTrue("dimension item must forbid additional properties", dimensionItem.forbidsAdditionalProperties())
        assertTrue("strength item must forbid additional properties", strengthItem.forbidsAdditionalProperties())
        assertTrue("problem item must forbid additional properties", problemItem.forbidsAdditionalProperties())
        assertTrue("improved_example must forbid additional properties", improvedExample.forbidsAdditionalProperties())
    }

    @Test
    fun dimensionSchemaOrdersEvidenceAndRationaleBeforeBand() {
        val schema = EvaluationSchemaGenerator.generateJsonSchema(
            allowedDimensionKeys = listOf("technical_correctness"),
            allowedExerciseIds = listOf("ex-1")
        )
        val dimProps = Json.parseToJsonElement(schema)
            .jsonObject["properties"]!!.jsonObject["dimensions"]!!
            .jsonObject["items"]!!.jsonObject["properties"]!!.jsonObject
        val keyOrder = dimProps.keys.toList()
        assertEquals(listOf("key", "evidence", "rationale", "band"), keyOrder)

        val grammar = EvaluationSchemaGenerator.generateGbnfGrammar(
            allowedDimensionKeys = listOf("technical_correctness"),
            allowedExerciseIds = listOf("ex-1")
        )
        val dimRule = grammar.lines().first { it.startsWith("dimension-item ::=") }
        assertTrue(dimRule.indexOf("evidence") in 0 until dimRule.indexOf("band"))
        assertTrue(dimRule.indexOf("rationale") in 0 until dimRule.indexOf("band"))
    }
}
