package com.assistant.domain.knowledge

import com.assistant.domain.common.DomainResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** JSON parser (ARCHITECTURE.md section 10): flattened to `path: value` lines, one section. */
class JsonDocumentParser : DocumentParser {
    override val format: DocumentFormat = DocumentFormat.JSON

    override fun parse(bytes: ByteArray): DomainResult<ParsedDocument> {
        checkSizeLimit(bytes.size.toLong()).let { if (it is DomainResult.Failure) return it }

        val text = String(bytes, Charsets.UTF_8)
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            return DomainResult.Failure("Malformed JSON: ${e.message}", e)
        }

        val lines = mutableListOf<String>()
        flatten("$", root, lines)
        if (lines.isEmpty()) {
            return DomainResult.Failure("Document has no readable content")
        }
        return DomainResult.Success(ParsedDocument(listOf(ParsedSection(title = null, text = lines.joinToString("\n")))))
    }

    private fun flatten(path: String, element: JsonElement, out: MutableList<String>) {
        when (element) {
            is JsonObject -> element.jsonObject.forEach { (key, value) -> flatten("$path.$key", value, out) }
            is JsonArray -> element.jsonArray.forEachIndexed { index, value -> flatten("$path[$index]", value, out) }
            is JsonPrimitive -> {
                if (element is JsonNull) {
                    out.add("$path: null")
                } else {
                    out.add("$path: ${element.jsonPrimitive.content}")
                }
            }
        }
    }
}
