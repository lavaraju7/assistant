package com.assistant.data.models.download

import kotlinx.coroutines.flow.Flow
import java.io.File

/** Why a queued or running download is not currently moving. */
enum class DownloadWaitReason {
    WAITING_FOR_WIFI,
    WAITING_FOR_NETWORK,
    WAITING_TO_RETRY,
    OTHER
}

sealed interface DownloadProgress {
    /** [totalBytes] is -1 while the server has not reported a size yet. */
    data class Progress(val downloadId: Long, val bytesDownloaded: Long, val totalBytes: Long) : DownloadProgress
    data class Completed(val downloadId: Long, val file: File) : DownloadProgress
    data class Failed(val downloadId: Long, val reason: String) : DownloadProgress
    data class Paused(
        val downloadId: Long,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val reason: DownloadWaitReason
    ) : DownloadProgress
}

/** A download the system still knows about, e.g. one that kept running after the app was closed. */
data class KnownDownload(val downloadId: Long, val fileName: String)

/**
 * The seam between model installation and the platform download service. Only
 * [ModelDownloader] implements it, so the network stays confined to that one class.
 */
interface DownloadClient {
    fun startDownload(downloadUrl: String, fileName: String, wifiOnly: Boolean): Long
    fun observeDownload(downloadId: Long): Flow<DownloadProgress>
    suspend fun cancelDownload(downloadId: Long, fileName: String? = null)

    /** Downloads this app started that are pending, running, paused or finished but not yet forgotten. */
    suspend fun knownDownloads(): List<KnownDownload>

    /** Drops the system's record of a download once its file has been moved or discarded. */
    suspend fun forget(downloadId: Long)
}
