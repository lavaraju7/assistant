package com.assistant.data.residency

import com.assistant.domain.model.activeModelFor
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ModelResolver
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RepositoryModelResolver @Inject constructor(
    private val modelRepository: ModelRepository
) : ModelResolver {

    /** The one choice rule shared with the screens that name the model ([activeModelFor], G4). */
    override suspend fun getActiveModel(role: ModelRole): InstalledModel? {
        val candidates = modelRepository.getInstalledModelsByRole(role) +
            if (role == ModelRole.CHAT) modelRepository.getInstalledModelsByRole(ModelRole.CHAT_FALLBACK) else emptyList()
        return activeModelFor(role, candidates)
    }
}
