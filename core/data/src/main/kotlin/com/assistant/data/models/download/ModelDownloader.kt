package com.assistant.data.models.download

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelDownloader @Inject constructor(
    @ApplicationContext private val context: Context
) : DownloadClient {
    companion object {
        val ALLOWED_HOSTS = setOf(
            "huggingface.co",
            "cdn-lfs.huggingface.co",
            "cdn-lfs-us-1.huggingface.co",
            "github.com",
            "objects.githubusercontent.com"
        )

        fun validateUrl(urlString: String): URL {
            val uri = URI.create(urlString)
            val url = uri.toURL()

            require(url.protocol.equals("https", ignoreCase = true)) {
                "Only HTTPS URLs are allowed. Found protocol: ${url.protocol}"
            }

            val host = url.host.lowercase()
            val isAllowed = ALLOWED_HOSTS.contains(host) ||
                    host.endsWith(".huggingface.co") ||
                    host.endsWith(".githubusercontent.com")

            require(isAllowed) {
                "Host '$host' is not on the allowed download host list."
            }

            return url
        }

        fun verifySha256(file: File, expectedSha256: String): Boolean {
            if (!file.exists() || !file.isFile) return false

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { fis ->
                var read: Int
                while (fis.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            val calculatedSha256 = digest.digest().joinToString("") { "%02x".format(it) }

            val matches = calculatedSha256.equals(expectedSha256.trim(), ignoreCase = true)
            if (!matches) {
                file.delete()
            }
            return matches
        }
    }

    private val downloadManager: DownloadManager by lazy {
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    }

    private val downloadDir: File?
        get() = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)

    override fun startDownload(
        downloadUrl: String,
        fileName: String,
        wifiOnly: Boolean
    ): Long {
        val validUrl = validateUrl(downloadUrl)

        // A stale entry for the same file (e.g. an earlier attempt that was never cleaned up)
        // would keep writing into the destination we are about to reuse.
        queryAll()
            .filter { it.fileName == fileName }
            .forEach { downloadManager.remove(it.downloadId) }

        val destinationFile = File(downloadDir, fileName)
        if (destinationFile.exists()) {
            destinationFile.delete()
        }

        val request = DownloadManager.Request(Uri.parse(validUrl.toString()))
            .setTitle("Downloading $fileName")
            .setDescription("Downloading model for offline assistant")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(destinationFile))
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(false)

        return downloadManager.enqueue(request)
    }

    override fun observeDownload(downloadId: Long): Flow<DownloadProgress> = flow {
        var completed = false
        while (!completed) {
            val query = DownloadManager.Query().setFilterById(downloadId)
            val cursor = downloadManager.query(query)

            if (cursor != null && cursor.moveToFirst()) {
                val status = cursor.intColumn(DownloadManager.COLUMN_STATUS, -1)
                val reason = cursor.intColumn(DownloadManager.COLUMN_REASON, 0)
                val downloaded = cursor.longColumn(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR, 0L)
                val total = cursor.longColumn(DownloadManager.COLUMN_TOTAL_SIZE_BYTES, -1L)
                val localUriIndex = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val localUriString = if (localUriIndex >= 0) cursor.getString(localUriIndex) else null
                cursor.close()

                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        completed = true
                        val path = localUriString?.let { Uri.parse(it).path }
                        if (path.isNullOrEmpty()) {
                            emit(DownloadProgress.Failed(downloadId, "Download finished but the file could not be located"))
                        } else {
                            emit(DownloadProgress.Completed(downloadId, File(path)))
                        }
                    }
                    DownloadManager.STATUS_FAILED -> {
                        completed = true
                        emit(DownloadProgress.Failed(downloadId, failureMessage(reason)))
                    }
                    DownloadManager.STATUS_PAUSED -> {
                        emit(DownloadProgress.Paused(downloadId, downloaded, total, waitReason(reason)))
                        delay(1000)
                    }
                    DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                        emit(DownloadProgress.Progress(downloadId, downloaded, total))
                        delay(500)
                    }
                    else -> {
                        delay(1000)
                    }
                }
            } else {
                cursor?.close()
                emit(DownloadProgress.Failed(downloadId, "Download was removed by the system"))
                completed = true
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun cancelDownload(downloadId: Long, fileName: String?): Unit = withContext(Dispatchers.IO) {
        downloadManager.remove(downloadId)
        if (fileName != null) {
            val file = File(downloadDir, fileName)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    override suspend fun knownDownloads(): List<KnownDownload> = withContext(Dispatchers.IO) {
        queryAll()
    }

    override suspend fun forget(downloadId: Long): Unit = withContext(Dispatchers.IO) {
        downloadManager.remove(downloadId)
    }

    /** DownloadManager only returns downloads enqueued by this app. */
    private fun queryAll(): List<KnownDownload> {
        val result = mutableListOf<KnownDownload>()
        downloadManager.query(DownloadManager.Query())?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
            val uriIndex = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            while (cursor.moveToNext()) {
                if (idIndex < 0 || uriIndex < 0) break
                val fileName = cursor.getString(uriIndex)?.let { Uri.parse(it).lastPathSegment } ?: continue
                result.add(KnownDownload(cursor.getLong(idIndex), fileName))
            }
        }
        return result
    }

    private fun Cursor.intColumn(name: String, default: Int): Int {
        val index = getColumnIndex(name)
        return if (index >= 0) getInt(index) else default
    }

    private fun Cursor.longColumn(name: String, default: Long): Long {
        val index = getColumnIndex(name)
        return if (index >= 0) getLong(index) else default
    }

    private fun waitReason(reason: Int): DownloadWaitReason = when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> DownloadWaitReason.WAITING_FOR_WIFI
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> DownloadWaitReason.WAITING_FOR_NETWORK
        DownloadManager.PAUSED_WAITING_TO_RETRY -> DownloadWaitReason.WAITING_TO_RETRY
        else -> DownloadWaitReason.OTHER
    }

    private fun failureMessage(reason: Int): String = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free storage to finish the download"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage is not available"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "A file with the same name already exists"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "The server redirected too many times"
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "The connection was interrupted and the download could not resume"
        in 400..599 -> "The server refused the download (HTTP $reason)"
        else -> "Download failed (code $reason)"
    }
}
