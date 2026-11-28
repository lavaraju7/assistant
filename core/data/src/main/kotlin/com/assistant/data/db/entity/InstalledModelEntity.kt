package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus

@Entity(tableName = "installed_model")
data class InstalledModelEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "runtime") val runtime: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "path") val path: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "sha256") val sha256: String,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "license") val license: String,
    @ColumnInfo(name = "download_url") val downloadUrl: String? = null
) {
    fun toDomain(): InstalledModel = InstalledModel(
        id = id,
        role = ModelRole.valueOf(role),
        runtime = runtime,
        displayName = displayName,
        fileName = fileName,
        path = path,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        status = ModelStatus.valueOf(status),
        license = license,
        downloadUrl = downloadUrl
    )

    companion object {
        fun fromDomain(model: InstalledModel): InstalledModelEntity = InstalledModelEntity(
            id = model.id,
            role = model.role.name,
            runtime = model.runtime,
            displayName = model.displayName,
            fileName = model.fileName,
            path = model.path,
            sizeBytes = model.sizeBytes,
            sha256 = model.sha256,
            status = model.status.name,
            license = model.license,
            downloadUrl = model.downloadUrl
        )
    }
}
