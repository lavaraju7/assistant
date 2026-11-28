package com.assistant.domain.prompt

import com.assistant.domain.llm.ChatMessage
import com.assistant.domain.llm.ChatRole
import com.assistant.domain.session.Turn
import com.assistant.domain.session.TurnRole

data class EvidenceChunk(
    val sourceIndex: Int,
    val title: String,
    val text: String
)

data class PromptBudget(
    val coreAndPolicyTokens: Int,
    val profileTokens: Int,
    val evidenceTokens: Int,
    val historyTokens: Int,
    val reservedReplyTokens: Int
) {
    companion object {
        fun fromContextLength(totalContextTokens: Int): PromptBudget {
            val scale = totalContextTokens / 4096.0
            return PromptBudget(
                coreAndPolicyTokens = (500 * scale).toInt(),
                profileTokens = (250 * scale).toInt(),
                evidenceTokens = (900 * scale).toInt(),
                historyTokens = (1200 * scale).toInt(),
                reservedReplyTokens = (800 * scale).toInt()
            )
        }
    }
}

data class PromptContext(
    val profileSummary: String? = null,
    val coachingPolicy: String? = null,
    val evidence: List<EvidenceChunk> = emptyList(),
    val turns: List<Turn> = emptyList(),
    val runningSummary: String? = null,
    val totalContextTokens: Int = 4096
)

data class BuiltPrompt(
    val messages: List<ChatMessage>,
    val systemPromptText: String,
    val fullPromptForDebug: String,
    val estimatedTokens: Int,
    val includedTurnsCount: Int,
    val prunedTurnsCount: Int,
    val usedSummary: Boolean
)

class PromptBuilder(
    private val tokenizer: Tokenizer = HeuristicTokenizer()
) {

    private fun sanitizeTagContent(text: String, tag: String): String {
        return text
            .replace("<$tag>", "[$tag]")
            .replace("</$tag>", "[/$tag]")
    }

    private fun truncateToBudget(text: String, maxTokens: Int): String {
        val currentTokens = tokenizer.countTokens(text)
        if (currentTokens <= maxTokens) return text

        val words = text.split(Regex("\\s+"))
        val builder = StringBuilder()
        for (word in words) {
            val candidate = if (builder.isEmpty()) word else "$builder $word"
            if (tokenizer.countTokens(candidate) > maxTokens) {
                break
            }
            builder.append(if (builder.isEmpty()) word else " $word")
        }
        return builder.toString().trim()
    }

    fun build(context: PromptContext): BuiltPrompt {
        val budget = PromptBudget.fromContextLength(context.totalContextTokens)

        // 1. Core System Prompt
        val coreTokens = tokenizer.countTokens(PromptConstants.CORE_SYSTEM_PROMPT)
        val remainingCoreAndPolicy = maxOf(0, budget.coreAndPolicyTokens - coreTokens)

        // 2. Coaching Policy
        val coachingPolicySection = if (!context.coachingPolicy.isNullOrBlank()) {
            val sanitized = sanitizeTagContent(context.coachingPolicy, "coaching_policy")
            val truncated = truncateToBudget(sanitized, remainingCoreAndPolicy)
            "<coaching_policy>\n$truncated\n</coaching_policy>"
        } else null

        // 3. User Profile Summary
        val profileSection = if (!context.profileSummary.isNullOrBlank()) {
            val sanitized = sanitizeTagContent(context.profileSummary, "user_profile")
            val truncated = truncateToBudget(sanitized, budget.profileTokens)
            "<user_profile>\n$truncated\n</user_profile>"
        } else null

        // 4. Retrieved Evidence (up to 3 chunks)
        val evidenceSection = if (context.evidence.isNotEmpty()) {
            val chunksToConsider = context.evidence.take(3)
            val includedChunks = mutableListOf<String>()
            var currentEvidenceTokens = 0

            for (chunk in chunksToConsider) {
                val sanitizedText = sanitizeTagContent(chunk.text, "retrieved_evidence")
                val chunkString = "[S${chunk.sourceIndex}] ${chunk.title}\n$sanitizedText"
                val chunkTokens = tokenizer.countTokens(chunkString)
                if (currentEvidenceTokens + chunkTokens <= budget.evidenceTokens) {
                    includedChunks.add(chunkString)
                    currentEvidenceTokens += chunkTokens
                } else {
                    val remainingTokens = budget.evidenceTokens - currentEvidenceTokens
                    if (remainingTokens > 20) {
                        val truncated = truncateToBudget(chunkString, remainingTokens)
                        includedChunks.add(truncated)
                        currentEvidenceTokens += tokenizer.countTokens(truncated)
                    }
                    break
                }
            }

            if (includedChunks.isNotEmpty()) {
                "<retrieved_evidence>\n" + includedChunks.joinToString("\n\n") + "\n</retrieved_evidence>"
            } else null
        } else null

        // Assemble combined system prompt in strict order:
        // Core prompt -> <coaching_policy> -> <user_profile> -> <retrieved_evidence>
        val systemParts = mutableListOf<String>()
        systemParts.add(PromptConstants.CORE_SYSTEM_PROMPT)
        if (coachingPolicySection != null) systemParts.add(coachingPolicySection)
        if (profileSection != null) systemParts.add(profileSection)
        if (evidenceSection != null) systemParts.add(evidenceSection)

        val assembledSystemPrompt = systemParts.joinToString("\n\n")

        // 5. Conversation Turns & Running Summary
        // Reserve room for running summary if history is trimmed
        val summaryTokens = if (!context.runningSummary.isNullOrBlank()) {
            tokenizer.countTokens("<conversation_summary>\n${context.runningSummary}\n</conversation_summary>")
        } else 0

        val maxHistoryTokens = budget.historyTokens
        val reversedTurns = context.turns.asReversed()
        val includedTurns = mutableListOf<Turn>()
        var historyTokensUsed = 0
        var prunedTurnsCount = 0

        for (i in reversedTurns.indices) {
            val turn = reversedTurns[i]
            val turnTokens = tokenizer.countTokens(turn.text)
            // If adding this turn exceeds budget (accounting for summary if earlier turns are pruned):
            val potentialPruningNeeded = (i < reversedTurns.size - 1)
            val requiredMargin = if (potentialPruningNeeded) summaryTokens else 0

            if (historyTokensUsed + turnTokens + requiredMargin <= maxHistoryTokens) {
                includedTurns.add(turn)
                historyTokensUsed += turnTokens
            } else {
                prunedTurnsCount = reversedTurns.size - includedTurns.size
                break
            }
        }

        // Restore chronological order
        val orderedTurns = includedTurns.asReversed()
        val messages = mutableListOf<ChatMessage>()

        // System message first
        messages.add(ChatMessage(role = ChatRole.SYSTEM, content = assembledSystemPrompt))

        // If older turns were pruned and a running summary exists, inject summary message
        var usedSummary = false
        if (prunedTurnsCount > 0 && !context.runningSummary.isNullOrBlank()) {
            usedSummary = true
            messages.add(
                ChatMessage(
                    role = ChatRole.SYSTEM,
                    content = "<conversation_summary>\n${context.runningSummary}\n</conversation_summary>"
                )
            )
        }

        // Add history turns
        for (turn in orderedTurns) {
            val role = when (turn.role) {
                TurnRole.USER -> ChatRole.USER
                TurnRole.ASSISTANT -> ChatRole.ASSISTANT
                TurnRole.SYSTEM -> ChatRole.SYSTEM
            }
            messages.add(ChatMessage(role = role, content = turn.text))
        }

        // Debug viewer representation
        val debugFullPrompt = buildString {
            appendLine("=== SYSTEM ===")
            appendLine(assembledSystemPrompt)
            if (usedSummary) {
                appendLine("=== SUMMARY ===")
                appendLine("<conversation_summary>")
                appendLine(context.runningSummary)
                appendLine("</conversation_summary>")
            }
            appendLine("=== TURNS (${orderedTurns.size} included, $prunedTurnsCount pruned) ===")
            for (turn in orderedTurns) {
                appendLine("[${turn.role.name}] ${turn.text}")
            }
        }

        val totalTokens = tokenizer.countTokens(assembledSystemPrompt) +
                historyTokensUsed +
                (if (usedSummary) summaryTokens else 0)

        return BuiltPrompt(
            messages = messages,
            systemPromptText = assembledSystemPrompt,
            fullPromptForDebug = debugFullPrompt,
            estimatedTokens = totalTokens,
            includedTurnsCount = orderedTurns.size,
            prunedTurnsCount = prunedTurnsCount,
            usedSummary = usedSummary
        )
    }
}
