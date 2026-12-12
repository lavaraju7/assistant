package com.assistant

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.assistant.data.knowledge.ImportDocumentUseCase
import com.assistant.di.AppModule
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.residency.ResidencyLifecycle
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

    @Inject
    lateinit var residencyManager: ModelResidencyManager

    private lateinit var residencyLifecycle: ResidencyLifecycle

    override fun onCreate() {
        super.onCreate()
        // Documents imported before PRAGMA_FINDINGS G5 were stored as plaintext; encrypt them.
        applicationScope.launch { importDocumentUseCase.encryptLegacyDocuments() }

        residencyLifecycle = ResidencyLifecycle(residencyManager, applicationScope)
        registerActivityLifecycleCallbacks(VisibilityCallbacks(residencyLifecycle))
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::residencyLifecycle.isInitialized) residencyLifecycle.onTrimMemory(level)
    }

    /** The app is in the foreground while at least one activity is started. */
    private class VisibilityCallbacks(private val lifecycle: ResidencyLifecycle) : ActivityLifecycleCallbacks {
        private var startedActivities = 0

        override fun onActivityStarted(activity: Activity) {
            if (startedActivities++ == 0) lifecycle.onAppForegrounded()
        }

        override fun onActivityStopped(activity: Activity) {
            // A rotation stops and restarts the activity; only report once nothing is visible.
            if (--startedActivities == 0 && !activity.isChangingConfigurations) lifecycle.onAppBackgrounded()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
