package com.assistant

import android.app.Application
import com.assistant.data.knowledge.ImportDocumentUseCase
import com.assistant.di.AppModule
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltAndroidApp
class AssistantApplication : Application() {

    @Inject
    lateinit var importDocumentUseCase: ImportDocumentUseCase

    @Inject
    @Named(AppModule.APPLICATION_SCOPE)
    lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Documents imported before PRAGMA_FINDINGS G5 were stored as plaintext; encrypt them.
        applicationScope.launch { importDocumentUseCase.encryptLegacyDocuments() }
    }
}
