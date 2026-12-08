package com.assistant

import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import javax.inject.Provider

/** A residency manager over one chat engine, for device tests that build repositories by hand. */
internal fun testResidencyManager(engine: ManagedEngine): Provider<ModelResidencyManager> {
    val manager = ModelResidencyManager(
        deviceProfile = DeviceProfile(totalRamMb = 16384),
        modelResolver = object : ModelResolver {
            override suspend fun getActiveModel(role: ModelRole): InstalledModel? = null
        },
        engines = mapOf(ModelRole.CHAT to engine, ModelRole.CHAT_FALLBACK to engine)
    )
    return Provider { manager }
}
