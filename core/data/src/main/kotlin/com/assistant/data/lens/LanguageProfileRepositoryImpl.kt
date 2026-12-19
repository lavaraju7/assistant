package com.assistant.data.lens

import android.content.Context
import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.lens.LanguageProfile
import com.assistant.domain.lens.LanguageProfileRepository
import com.assistant.domain.lens.LanguageProfileValidation
import com.assistant.domain.lens.LanguageProfileValidator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shipped language profiles, `assets/lens/<code>.json` (PLAN.md P3.3, NL2). Each is validated
 * on first use; a profile that fails validation, or names another language, is treated as absent,
 * which switches the lens off rather than showing unchecked text.
 */
@Singleton
class LanguageProfileRepositoryImpl internal constructor(
    private val readAsset: (String) -> String?,
    private val dispatchers: AppDispatchers
) : LanguageProfileRepository {

    @Inject constructor(@ApplicationContext context: Context, dispatchers: AppDispatchers) : this(
        readAsset = { path ->
            try {
                context.assets.open(path).bufferedReader().use { it.readText() }
            } catch (e: IOException) {
                null
            }
        },
        dispatchers = dispatchers
    )

    private val mutex = Mutex()
    private val cache = mutableMapOf<String, LanguageProfile?>()

    override suspend fun profileFor(languageCode: String): LanguageProfile? = withContext(dispatchers.io) {
        mutex.withLock {
            cache.getOrPut(languageCode) { load(languageCode) }
        }
    }

    private fun load(languageCode: String): LanguageProfile? {
        if (!CODE.matches(languageCode)) return null
        val text = readAsset("lens/$languageCode.json") ?: return null
        val result = LanguageProfileValidator.parseAndValidate(text) as? LanguageProfileValidation.Valid ?: return null
        return result.profile.takeIf { it.languageCode == languageCode }
    }

    private companion object {
        val CODE = Regex("^[a-z]{2,3}$")
    }
}
