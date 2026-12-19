package com.assistant.data.models.install

import com.assistant.data.models.download.DownloadClient
import com.assistant.data.models.download.DownloadProgress
import com.assistant.data.models.download.DownloadWaitReason
import com.assistant.domain.common.DomainResult
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope that outlives any screen, so a download finishes installing after the user navigates away. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ModelInstallScope

/** Where one catalog model is in its download → verify → install pipeline. Absent = idle. */
sealed interface ModelInstallState {
    /** [totalBytes] is -1 when neither the server nor the catalog gives a size. */
    data class Downloading(
        val downloadId: Long,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val waitReason: DownloadWaitReason? = null
    ) : ModelInstallState

    /** Checksum and smoke test of a finished download. Not cancellable. */
    data object Verifying : ModelInstallState

    data class Failed(val message: String) : ModelInstallState
}

sealed interface ModelInstallEvent {
    data class Installed(val model: InstalledModel) : ModelInstallEvent
}

/**
 * Owns every model download for the life of the process, keyed by catalog id, so several
 * models can download at once and none is lost when the screen that started it goes away.
 */
@Singleton
class ModelInstaller @Inject constructor(
    private val downloads: DownloadClient,
    private val repository: ModelRepository,
    @ModelInstallScope private val scope: CoroutineScope
) {
    private val _states = MutableStateFlow<Map<String, ModelInstallState>>(emptyMap())
    val states: StateFlow<Map<String, ModelInstallState>> = _states.asStateFlow()

    private val _events = MutableSharedFlow<ModelInstallEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ModelInstallEvent> = _events.asSharedFlow()

    private val jobs = mutableMapOf<String, Job>()
    private val recovered = AtomicBoolean(false)

    /** Every system download started for a model, so cancelling removes all of its parts. */
    private val startedDownloads = mutableMapOf<String, MutableList<Pair<Long, String>>>()

    /**
     * Picks up work left behind by an earlier run of the screen or the app: downloads the
     * system is still running or has finished, and catalog files sitting unrecorded in the
     * models directory. Runs once per process.
     */
    suspend fun recover(catalog: List<CatalogModel>) {
        if (!recovered.compareAndSet(false, true)) return
        val known = downloads.knownDownloads()
        for (model in catalog) {
            if (isBusy(model.id)) continue
            val partNames = model.downloadFiles.map { it.fileName }.toSet()
            val matching = known.filter { it.fileName in partNames }.sortedByDescending { it.downloadId }

            if (repository.getInstalledModel(model.id) != null) {
                matching.forEach { downloads.forget(it.downloadId) }
                continue
            }
            // The system keeps downloading while the app is closed, so a download of any number of
            // parts is picked up again: parts it still knows are followed, parts it lost are started
            // again (PLAN.md U1c). Wi-Fi only, as the setup default; the user's choice was not kept.
            if (matching.isNotEmpty()) {
                val existing = matching.groupBy { it.fileName }.mapValues { (_, same) -> same.first().downloadId }
                matching.filter { it.downloadId !in existing.values }.forEach { downloads.forget(it.downloadId) }
                existing.forEach { (fileName, id) -> remember(model.id, id, fileName) }
                setState(model.id, ModelInstallState.Downloading(existing.values.first(), 0L, expectedTotal(model)))
                downloadParts(model, wifiOnly = true, firstId = null, existing = existing)
                continue
            }
            repository.findUnregisteredModelFile(model)?.let { found ->
                val files = if (model.isMultiFile) model.files.map { File(found, it.fileName) } else listOf(found)
                setState(model.id, ModelInstallState.Verifying)
                launchFor(model.id) { install(model, files) }
            }
        }
    }

    fun start(model: CatalogModel, wifiOnly: Boolean) {
        if (isBusy(model.id)) return
        val parts = model.downloadFiles
        if (parts.isEmpty()) {
            setState(model.id, ModelInstallState.Failed("This model has no download address."))
            return
        }
        // The first part is enqueued here so a failure to start shows at once.
        val firstId = enqueue(model, parts.first().downloadUrl, parts.first().fileName, wifiOnly) ?: return
        setState(model.id, ModelInstallState.Downloading(firstId, 0L, expectedTotal(model)))
        downloadParts(model, wifiOnly, firstId, existing = emptyMap())
    }

    /**
     * Downloads [CatalogModel.downloadFiles] in order and installs them together. A part already
     * known to the system ([existing], by file name) is followed instead of started again; [firstId]
     * is a first part the caller has just enqueued.
     */
    private fun downloadParts(model: CatalogModel, wifiOnly: Boolean, firstId: Long?, existing: Map<String, Long>) {
        val parts = model.downloadFiles
        launchFor(model.id) {
            val files = mutableListOf<File>()
            var offset = 0L
            for ((index, part) in parts.withIndex()) {
                val downloadId = existing[part.fileName]
                    ?: firstId.takeIf { index == 0 }
                    ?: enqueue(model, part.downloadUrl, part.fileName, wifiOnly)
                    ?: run {
                        forgetAll(model.id)
                        return@launchFor
                    }
                val file = awaitDownload(model, downloadId, offset) ?: run {
                    forgetAll(model.id)
                    return@launchFor
                }
                files += file
                offset += part.sizeBytes
            }
            install(model, files)
            forgetAll(model.id)
        }
    }

    fun cancel(model: CatalogModel) {
        if (_states.value[model.id] !is ModelInstallState.Downloading) return
        synchronized(jobs) { jobs.remove(model.id) }?.cancel()
        clearState(model.id)
        val parts = synchronized(startedDownloads) { startedDownloads.remove(model.id) }.orEmpty()
        scope.launch { parts.forEach { (downloadId, fileName) -> downloads.cancelDownload(downloadId, fileName) } }
    }

    fun dismissFailure(modelId: String) {
        if (_states.value[modelId] is ModelInstallState.Failed) clearState(modelId)
    }

    private fun isBusy(modelId: String): Boolean {
        val state = _states.value[modelId]
        return state is ModelInstallState.Downloading || state is ModelInstallState.Verifying
    }

    private fun expectedTotal(model: CatalogModel): Long = model.sizeBytes.takeIf { it > 0 } ?: -1L

    private fun enqueue(model: CatalogModel, url: String, fileName: String, wifiOnly: Boolean): Long? = try {
        downloads.startDownload(url, fileName, wifiOnly).also { remember(model.id, it, fileName) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        setState(model.id, ModelInstallState.Failed(e.message ?: "Could not start the download."))
        null
    }

    /**
     * Follows one system download to its end, reporting progress as [offset] (bytes of the
     * model's earlier parts) plus this part's bytes. Returns the file, or null after failing.
     */
    private suspend fun awaitDownload(model: CatalogModel, downloadId: Long, offset: Long): File? {
        val expected = expectedTotal(model)
        // A single-file model can trust the server's size; a multi-file total comes from the catalog.
        fun total(serverTotal: Long) = if (!model.isMultiFile && serverTotal > 0) serverTotal else expected
        var result: File? = null
        downloads.observeDownload(downloadId).takeWhile { progress ->
            when (progress) {
                is DownloadProgress.Progress -> {
                    setState(
                        model.id,
                        ModelInstallState.Downloading(downloadId, offset + progress.bytesDownloaded, total(progress.totalBytes))
                    )
                    true
                }
                is DownloadProgress.Paused -> {
                    setState(
                        model.id,
                        ModelInstallState.Downloading(
                            downloadId,
                            offset + progress.bytesDownloaded,
                            total(progress.totalBytes),
                            progress.reason
                        )
                    )
                    true
                }
                is DownloadProgress.Completed -> {
                    result = progress.file
                    false
                }
                is DownloadProgress.Failed -> {
                    setState(model.id, ModelInstallState.Failed(progress.reason))
                    false
                }
            }
        }.collect {}
        return result
    }

    private suspend fun install(model: CatalogModel, files: List<File>) {
        setState(model.id, ModelInstallState.Verifying)
        val result = try {
            repository.registerDownloadedFiles(model, files)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DomainResult.Failure(e.message ?: "Could not install the model.")
        }
        when (result) {
            is DomainResult.Success -> {
                clearState(model.id)
                _events.tryEmit(ModelInstallEvent.Installed(result.data))
            }
            is DomainResult.Failure -> setState(model.id, ModelInstallState.Failed(result.message))
        }
    }

    private fun remember(modelId: String, downloadId: Long, fileName: String) {
        synchronized(startedDownloads) { startedDownloads.getOrPut(modelId) { mutableListOf() } += downloadId to fileName }
    }

    /** Drops the system's records once the files have been moved into place or discarded. */
    private suspend fun forgetAll(modelId: String) {
        val parts = synchronized(startedDownloads) { startedDownloads.remove(modelId) }.orEmpty()
        parts.forEach { (downloadId, _) -> downloads.forget(downloadId) }
    }

    private fun launchFor(modelId: String, block: suspend CoroutineScope.() -> Unit) {
        val job = scope.launch(block = block)
        synchronized(jobs) { jobs.put(modelId, job) }?.cancel()
        job.invokeOnCompletion { synchronized(jobs) { if (jobs[modelId] === job) jobs.remove(modelId) } }
    }

    private fun setState(modelId: String, state: ModelInstallState) {
        _states.update { it + (modelId to state) }
    }

    private fun clearState(modelId: String) {
        _states.update { it - modelId }
    }
}
