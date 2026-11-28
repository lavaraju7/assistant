package com.assistant.domain.knowledge

import com.assistant.domain.prompt.HeuristicTokenizer
import com.assistant.domain.prompt.Tokenizer

private val PARAGRAPH_BOUNDARY = Regex("\\n\\s*\\n")
private val WHITESPACE = Regex("\\s+")

/**
 * Chunks a parsed document (ARCHITECTURE.md section 10): about 350 tokens with 50 overlap,
 * split on paragraph and heading boundaries (headings are already separate [ParsedSection]s).
 * Overlap never crosses a section boundary, since a heading is itself a split point.
 */
class DocumentChunker(
    private val tokenizer: Tokenizer = HeuristicTokenizer(),
    private val targetTokens: Int = 350,
    private val overlapTokens: Int = 50
) {
    fun chunk(documentId: String, document: ParsedDocument): List<DocumentChunk> {
        val chunks = mutableListOf<DocumentChunk>()
        for (section in document.sections) {
            chunks += chunkSection(documentId, section, chunks.size)
        }
        return chunks
    }

    private fun chunkSection(documentId: String, section: ParsedSection, startIndex: Int): List<DocumentChunk> {
        val paragraphs = section.text.split(PARAGRAPH_BOUNDARY).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return emptyList()

        val result = mutableListOf<DocumentChunk>()
        var currentWords = mutableListOf<String>()
        var currentTokens = 0

        fun flush() {
            if (currentWords.isEmpty()) return
            result.add(
                DocumentChunk(
                    documentId = documentId,
                    index = startIndex + result.size,
                    sectionTitle = section.title,
                    page = section.page,
                    text = currentWords.joinToString(" ")
                )
            )
        }

        fun overlapTail(): MutableList<String> {
            val tail = mutableListOf<String>()
            var tokens = 0
            for (word in currentWords.asReversed()) {
                val wordTokens = tokenizer.countTokens(word)
                if (tokens + wordTokens > overlapTokens) break
                tail.add(0, word)
                tokens += wordTokens
            }
            return tail
        }

        fun startNewChunkWithOverlap() {
            flush()
            currentWords = overlapTail()
            currentTokens = currentWords.sumOf { tokenizer.countTokens(it) }
        }

        for (paragraph in paragraphs) {
            val paragraphTokens = tokenizer.countTokens(paragraph)

            if (paragraphTokens > targetTokens) {
                if (currentWords.isNotEmpty()) startNewChunkWithOverlap()
                for (word in paragraph.split(WHITESPACE).filter { it.isNotEmpty() }) {
                    val wordTokens = tokenizer.countTokens(word)
                    if (currentWords.isNotEmpty() && currentTokens + wordTokens > targetTokens) {
                        startNewChunkWithOverlap()
                    }
                    currentWords.add(word)
                    currentTokens += wordTokens
                }
                continue
            }

            if (currentWords.isNotEmpty() && currentTokens + paragraphTokens > targetTokens) {
                startNewChunkWithOverlap()
            }
            currentWords.addAll(paragraph.split(WHITESPACE).filter { it.isNotEmpty() })
            currentTokens += paragraphTokens
        }
        flush()
        return result
    }
}
