package com.assistant.domain.evaluation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Generates JSON Schema and GBNF grammars for constraining LLM evaluation outputs
 * per ARCHITECTURE.md section 7, docs/SPEC.md E4, and Hard Rule 4.
 */
object EvaluationSchemaGenerator {

    private val json = Json { prettyPrint = false }

    /**
     * Builds a strict JSON schema constraining the LLM to output a valid [EvaluationReport]
     * where dimension keys and exercise IDs are restricted to the allowed sets.
     *
     * @param allowedDimensionKeys The set of valid dimension keys from the active rubric.
     * @param allowedExerciseIds The set of valid exercise IDs from the active pack.
     * @return Compact JSON schema string.
     */
    fun generateJsonSchema(
        allowedDimensionKeys: List<String>,
        allowedExerciseIds: List<String>
    ): String {
        require(allowedDimensionKeys.isNotEmpty()) { "allowedDimensionKeys must not be empty" }
        require(allowedExerciseIds.isNotEmpty()) { "allowedExerciseIds must not be empty" }

        val rootObject = buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            putJsonObject("properties") {
                // 1. dimensions array
                putJsonObject("dimensions") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        put("additionalProperties", false)
                        putJsonObject("properties") {
                            putJsonObject("key") {
                                put("type", "string")
                                putJsonArray("enum") {
                                    allowedDimensionKeys.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                                }
                            }
                            putJsonObject("evidence") {
                                put("type", "array")
                                putJsonObject("items") {
                                    put("type", "string")
                                }
                            }
                            putJsonObject("rationale") {
                                put("type", "string")
                            }
                            putJsonObject("band") {
                                put("type", "integer")
                                put("minimum", 1)
                                put("maximum", 5)
                            }
                        }
                        putJsonArray("required") {
                            add(kotlinx.serialization.json.JsonPrimitive("key"))
                            add(kotlinx.serialization.json.JsonPrimitive("evidence"))
                            add(kotlinx.serialization.json.JsonPrimitive("rationale"))
                            add(kotlinx.serialization.json.JsonPrimitive("band"))
                        }
                    }
                }

                // 2. strengths array
                putJsonObject("strengths") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        put("additionalProperties", false)
                        putJsonObject("properties") {
                            putJsonObject("point") { put("type", "string") }
                            putJsonObject("evidence") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            add(kotlinx.serialization.json.JsonPrimitive("point"))
                            add(kotlinx.serialization.json.JsonPrimitive("evidence"))
                        }
                    }
                }

                // 3. problems array
                putJsonObject("problems") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        put("additionalProperties", false)
                        putJsonObject("properties") {
                            putJsonObject("point") { put("type", "string") }
                            putJsonObject("evidence") { put("type", "string") }
                            putJsonObject("impact") { put("type", "string") }
                            putJsonObject("suggestion") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            add(kotlinx.serialization.json.JsonPrimitive("point"))
                            add(kotlinx.serialization.json.JsonPrimitive("evidence"))
                            add(kotlinx.serialization.json.JsonPrimitive("impact"))
                            add(kotlinx.serialization.json.JsonPrimitive("suggestion"))
                        }
                    }
                }

                // 4. improved_example (optional or object)
                putJsonObject("improved_example") {
                    put("type", "object")
                    put("additionalProperties", false)
                    putJsonObject("properties") {
                        putJsonObject("original") { put("type", "string") }
                        putJsonObject("improved") { put("type", "string") }
                    }
                    putJsonArray("required") {
                        add(kotlinx.serialization.json.JsonPrimitive("original"))
                        add(kotlinx.serialization.json.JsonPrimitive("improved"))
                    }
                }

                // 5. exercise_id
                putJsonObject("exercise_id") {
                    put("type", "string")
                    putJsonArray("enum") {
                        allowedExerciseIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                }

                // 6. not_assessable array
                putJsonObject("not_assessable") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "string")
                        putJsonArray("enum") {
                            allowedDimensionKeys.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                        }
                    }
                }
            }
            putJsonArray("required") {
                add(kotlinx.serialization.json.JsonPrimitive("dimensions"))
                add(kotlinx.serialization.json.JsonPrimitive("strengths"))
                add(kotlinx.serialization.json.JsonPrimitive("problems"))
                add(kotlinx.serialization.json.JsonPrimitive("exercise_id"))
                add(kotlinx.serialization.json.JsonPrimitive("not_assessable"))
            }
        }

        return json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), rootObject)
    }

    /**
     * Generates a GBNF grammar string corresponding to the evaluation schema.
     */
    fun generateGbnfGrammar(
        allowedDimensionKeys: List<String>,
        allowedExerciseIds: List<String>
    ): String {
        val dimEnum = allowedDimensionKeys.joinToString(" | ") { "\"\\\"$it\\\"\"" }
        val exEnum = allowedExerciseIds.joinToString(" | ") { "\"\\\"$it\\\"\"" }

        return """
root ::= "{" ws "\"dimensions\":" ws dimensions-list "," ws "\"strengths\":" ws strengths-list "," ws "\"problems\":" ws problems-list ( "," ws "\"improved_example\":" ws improved-example )? "," ws "\"exercise_id\":" ws exercise-id "," ws "\"not_assessable\":" ws not-assessable-list ws "}"
dimensions-list ::= "[" ws ( dimension-item ( "," ws dimension-item )* )? ws "]"
dimension-item ::= "{" ws "\"key\":" ws dimension-key "," ws "\"evidence\":" ws string-list "," ws "\"rationale\":" ws string "," ws "\"band\":" ws [1-5] ws "}"
strengths-list ::= "[" ws ( strength-item ( "," ws strength-item )* )? ws "]"
strength-item ::= "{" ws "\"point\":" ws string "," ws "\"evidence\":" ws string ws "}"
problems-list ::= "[" ws ( problem-item ( "," ws problem-item )* )? ws "]"
problem-item ::= "{" ws "\"point\":" ws string "," ws "\"evidence\":" ws string "," ws "\"impact\":" ws string "," ws "\"suggestion\":" ws string ws "}"
improved-example ::= "{" ws "\"original\":" ws string "," ws "\"improved\":" ws string ws "}"
exercise-id ::= $exEnum
not-assessable-list ::= "[" ws ( dimension-key ( "," ws dimension-key )* )? ws "]"
dimension-key ::= $dimEnum
string-list ::= "[" ws ( string ( "," ws string )* )? ws "]"
string ::= "\"" ([^"\\] | "\\" (["\\/bfnrt] | "u" [0-9a-fA-F] [0-9a-fA-F] [0-9a-fA-F] [0-9a-fA-F]))* "\""
ws ::= [ \t\n\r]*
""".trimIndent()
    }
}
