package com.assistant.data.models.catalog

import android.content.Context
import com.assistant.domain.model.CatalogArchive
import com.assistant.domain.model.CatalogFile
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.ModelRole
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

interface ModelCatalogSource {
    fun loadCatalog(): List<CatalogModel>
}

@Singleton
open class ModelCatalogDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) : ModelCatalogSource {
    override fun loadCatalog(): List<CatalogModel> {
        val jsonString = context.assets.open("model_catalog.json").bufferedReader().use { it.readText() }
        val array = JSONArray(jsonString)
        val list = mutableListOf<CatalogModel>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val capsObj = obj.optJSONObject("capabilities")
            val caps = mutableMapOf<String, Boolean>()
            capsObj?.keys()?.forEach { k ->
                caps[k] = capsObj.getBoolean(k)
            }
            val filesArray = obj.optJSONArray("files")
            val files = (0 until (filesArray?.length() ?: 0)).map { j ->
                val f = filesArray!!.getJSONObject(j)
                CatalogFile(
                    fileName = f.getString("fileName"),
                    // Files extracted from an archive have no address of their own.
                    downloadUrl = f.optString("downloadUrl"),
                    sha256 = f.getString("sha256"),
                    sizeBytes = f.getLong("sizeBytes")
                )
            }
            list.add(
                CatalogModel(
                    id = obj.getString("id"),
                    role = ModelRole.valueOf(obj.getString("role").uppercase()),
                    runtime = obj.getString("runtime"),
                    displayName = obj.getString("displayName"),
                    license = obj.getString("license"),
                    licenseUrl = obj.getString("licenseUrl"),
                    fileName = obj.getString("fileName"),
                    sizeBytes = obj.getLong("sizeBytes"),
                    // Multi-file models carry a checksum per file instead.
                    sha256 = obj.optString("sha256"),
                    downloadUrl = obj.optString("downloadUrl").takeIf { it.isNotBlank() },
                    minRamMb = obj.optInt("minRamMb", 4000),
                    recommendedContext = obj.optInt("recommendedContext", 4096),
                    capabilities = caps,
                    files = files,
                    archive = obj.optJSONObject("archive")?.let { a ->
                        CatalogArchive(
                            fileName = a.getString("fileName"),
                            downloadUrl = a.getString("downloadUrl"),
                            sha256 = a.getString("sha256"),
                            sizeBytes = a.getLong("sizeBytes")
                        )
                    }
                )
            )
        }
        return list
    }
}
