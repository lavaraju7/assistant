package com.assistant.domain.session

import com.assistant.domain.common.DomainResult
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.knowledge.DocumentChunk
import com.assistant.domain.knowledge.RetrieveEvidenceUseCase
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.Sampling
import com.assistant.domain.model.ModelRole
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.prompt.CitationVerifier
import com.assistant.domain.prompt.PromptBuilder
import com.assistant.domain.prompt.PromptContext
import com.assistant.domain.prompt.SourceLabel
import com.assistant.domain.residency.ModelResidencyManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface ChatStreamEvent {
    data class Token(val text: String, val fullText: String) : ChatStreamEvent
    data class Finished(
        val assistantTurn: Turn,
        val sourceLabel: String = "Model knowledge",
        val citedChunks: Map<Int, DocumentChunk> = emptyMap()
    ) : ChatStreamEvent
    data class Cancelled(val partialTurn: Turn) : ChatStreamEvent
    data class Error(val message: String, val partialTurn: Turn? = null) : ChatStreamEvent
}

class SessionOrchestrator(
    private val sessionRepository: SessionRepository,
    private val profileRepository: UserProfileRepository?,
    private val residencyManager: ModelResidencyManager?,
    private val llmEngine: LlmEngine,
    private val promptBuilder: PromptBuilder = PromptBuilder(),
    private val retrieveEvidenceUseCase: RetrieveEvidenceUseCase? = null,
    private val coachingPackRepository: CoachingPackRepository? = null,
    private val learningRepository: LearningRepository? = null
) {

    // Cache the last built debug prompt for the debug-build prompt viewer (M3 Task 6)
    @Volatile
    var lastAssembledDebugPrompt: String? = null
        private set

    suspend fun createSession(
        type: SessionType = SessionType.CHAT,
        mode: String = "general_chat"
    ): Session {
        val session = Session(
            id = UUID.randomUUID().toString(),
            type = type,
            mode = mode,
            startedAt = System.currentTimeMillis()
        )
        sessionRepository.saveSession(session)
        return session
    }

    fun getSessionTurns(sessionId: String): Flow<List<Turn>> {
        return sessionRepository.getTurnsForSession(sessionId)
    }

    fun sendMessage(
        session: Session,
        userText: String,
        sampling: Sampling = Sampling(),
        maxTokens: Int = 1024,
        contextTokens: Int = 4096
    ): Flow<ChatStreamEvent> = flow {
        // 1. Fetch current turns to determine next turn index
        val currentTurns = sessionRepository.getTurnsForSession(session.id).first()
        val nextIndex = currentTurns.size

        // 2. Persist user turn
        val userTurn = Turn(
            id = UUID.randomUUID().toString(),
            sessionId = session.id,
            turnIndex = nextIndex,
            role = TurnRole.USER,
            text = userText.trim(),
            createdAt = System.currentTimeMillis()
        )
        sessionRepository.saveTurn(userTurn)

        // 3. Delegate to assistant generation
        val turnsForPrompt = currentTurns + userTurn
        generateAssistantReply(
            session = session,
            turnsForPrompt = turnsForPrompt,
            nextAssistantIndex = nextIndex + 1,
            sampling = sampling,
            maxTokens = maxTokens,
            contextTokens = contextTokens
        ).collect { emit(it) }
    }

    fun retryLastTurn(
        session: Session,
        sampling: Sampling = Sampling(),
        maxTokens: Int = 1024,
        contextTokens: Int = 4096
    ): Flow<ChatStreamEvent> = flow {
        val currentTurns = sessionRepository.getTurnsForSession(session.id).first().toMutableList()
        if (currentTurns.isEmpty()) {
            emit(ChatStreamEvent.Error("No turns to retry"))
            return@flow
        }

        // If the last turn was assistant or partial assistant, remove it
        if (currentTurns.last().role == TurnRole.ASSISTANT) {
            val lastAssistant = currentTurns.removeAt(currentTurns.size - 1)
            sessionRepository.deleteTurn(lastAssistant.id)
        }

        if (currentTurns.isEmpty() || currentTurns.last().role != TurnRole.USER) {
            emit(ChatStreamEvent.Error("No user prompt to retry"))
            return@flow
        }

        val nextAssistantIndex = currentTurns.size
        generateAssistantReply(
            session = session,
            turnsForPrompt = currentTurns,
            nextAssistantIndex = nextAssistantIndex,
            sampling = sampling,
            maxTokens = maxTokens,
            contextTokens = contextTokens
        ).collect { emit(it) }
    }

    private fun generateAssistantReply(
        session: Session,
        turnsForPrompt: List<Turn>,
        nextAssistantIndex: Int,
        sampling: Sampling,
        maxTokens: Int,
        contextTokens: Int
    ): Flow<ChatStreamEvent> = flow {
        var activeSummary = session.summary
        val profile = profileRepository?.getProfile()
        val baseProfileSummary = if (profile != null && profile.isOnboarded) {
            "Name: ${profile.name}. Primary goals: ${profile.goals}."
        } else null

        val learnedProfileSection = if (learningRepository != null) {
            val confirmedItems = learningRepository.getConfirmedMemoryItems()
            val skills = learningRepository.getSkillsFlow().firstOrNull() ?: emptyList()
            LearningEngine.buildUserProfilePromptSection(confirmedItems, skills, maxTokens = 250).takeIf { it.isNotBlank() }
        } else null

        val profileSummary = when {
            baseProfileSummary != null && learnedProfileSection != null ->
                "$baseProfileSummary\n\n$learnedProfileSection"
            learnedProfileSection != null -> learnedProfileSection
            else -> baseProfileSummary
        }

        val activePack = coachingPackRepository?.getActivePack()?.firstOrNull()
        val coachingPolicy = activePack?.instructions?.takeIf { it.isNotBlank() }

        val latestUserText = turnsForPrompt.lastOrNull { it.role == TurnRole.USER }?.text
        val retrieval = if (retrieveEvidenceUseCase != null && !latestUserText.isNullOrBlank()) {
            retrieveEvidenceUseCase.execute(latestUserText)
        } else null

        var promptContext = PromptContext(
            profileSummary = profileSummary,
            coachingPolicy = coachingPolicy,
            evidence = retrieval?.evidenceChunks ?: emptyList(),
            turns = turnsForPrompt,
            runningSummary = activeSummary,
            totalContextTokens = contextTokens
        )

        var builtPrompt = promptBuilder.build(promptContext)

        // If older turns were pruned, update running summary so earlier turns are not lost
        if (builtPrompt.prunedTurnsCount > 0) {
            val prunedTurns = turnsForPrompt.take(builtPrompt.prunedTurnsCount)
            activeSummary = buildRunningSummary(activeSummary, prunedTurns)
            val updatedSession = session.copy(summary = activeSummary)
            sessionRepository.saveSession(updatedSession)

            // Rebuild prompt with the injected summary
            promptContext = promptContext.copy(runningSummary = activeSummary)
            builtPrompt = promptBuilder.build(promptContext)
        }

        lastAssembledDebugPrompt = builtPrompt.fullPromptForDebug

        val request = GenerationRequest(
            messages = builtPrompt.messages,
            sampling = sampling,
            maxTokens = maxTokens
        )

        val accumulator = StringBuilder()
        var completedNormally = false

        try {
            val executionBlock: suspend () -> Unit = {
                llmEngine.generate(request).collect { token ->
                    accumulator.append(token.text)
                    emit(ChatStreamEvent.Token(token.text, accumulator.toString()))
                }
            }

            if (residencyManager != null) {
                residencyManager.withModel(ModelRole.CHAT) {
                    executionBlock()
                }
            } else {
                executionBlock()
            }

            completedNormally = true
        } catch (e: CancellationException) {
            // Cancellation mid-generation: keep and persist partial reply
            if (accumulator.isNotEmpty()) {
                val partialTurn = Turn(
                    id = UUID.randomUUID().toString(),
                    sessionId = session.id,
                    turnIndex = nextAssistantIndex,
                    role = TurnRole.ASSISTANT,
                    text = accumulator.toString(),
                    sourceLabel = "Model knowledge",
                    createdAt = System.currentTimeMillis()
                )
                withContext(NonCancellable) {
                    sessionRepository.saveTurn(partialTurn)
                }
                emit(ChatStreamEvent.Cancelled(partialTurn))
            }
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val partial = if (accumulator.isNotEmpty()) {
                val partialTurn = Turn(
                    id = UUID.randomUUID().toString(),
                    sessionId = session.id,
                    turnIndex = nextAssistantIndex,
                    role = TurnRole.ASSISTANT,
                    text = accumulator.toString(),
                    sourceLabel = "Model knowledge",
                    createdAt = System.currentTimeMillis()
                )
                withContext(NonCancellable) {
                    sessionRepository.saveTurn(partialTurn)
                }
                partialTurn
            } else null
            emit(ChatStreamEvent.Error(e.message ?: "Generation error", partial))
            return@flow
        }

        if (completedNormally && accumulator.isNotEmpty()) {
            val citationResult = CitationVerifier.verify(accumulator.toString(), retrieval?.evidenceChunks ?: emptyList())
            val assistantTurn = Turn(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                turnIndex = nextAssistantIndex,
                role = TurnRole.ASSISTANT,
                text = citationResult.cleanedText,
                sourceLabel = citationResult.sourceLabel.displayLabel,
                createdAt = System.currentTimeMillis()
            )
            sessionRepository.saveTurn(assistantTurn)
            val citedChunks = retrieval?.chunksBySourceIndex?.filterKeys { it in citationResult.citedSourceIndices } ?: emptyMap()
            emit(ChatStreamEvent.Finished(assistantTurn, sourceLabel = citationResult.sourceLabel.displayLabel, citedChunks = citedChunks))
        }
    }

    private fun buildRunningSummary(existingSummary: String?, prunedTurns: List<Turn>): String {
        val builder = StringBuilder()
        if (!existingSummary.isNullOrBlank()) {
            builder.append(existingSummary.trim()).append("\n")
        }
        for (turn in prunedTurns) {
            val snippet = turn.text.lines().firstOrNull { it.isNotBlank() }?.trim() ?: turn.text.take(80)
            val truncated = if (snippet.length > 120) snippet.take(117) + "..." else snippet
            when (turn.role) {
                TurnRole.USER -> builder.append("- User asked: \"").append(truncated).append("\"\n")
                TurnRole.ASSISTANT -> builder.append("- Key point: \"").append(truncated).append("\"\n")
                TurnRole.SYSTEM -> {}
            }
        }
        return builder.toString().trim()
    }
}
