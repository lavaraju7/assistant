package com.assistant.data.residency

import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.residency.ModelResolver
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RepositoryModelResolver @Inject constructor(
    private val modelRepository: ModelRepository
) : ModelResolver {

    override suspend fun getActiveModel(role: ModelRole): InstalledModel? {
        val models = modelRepository.getInstalledModelsByRole(role)
        return models.firstOrNull { it.status == ModelStatus.INSTALLED }
            ?: if (role == ModelRole.CHAT) {
                // If primary CHAT model not installed, check CHAT_FALLBACK
                modelRepository.getInstalledModelsByRole(ModelRole.CHAT_FALLBACK)
                    .firstOrNull { it.status == ModelStatus.INSTALLED }
            } else null
    }
}
