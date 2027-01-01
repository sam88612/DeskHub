package com.deskhub.app.photos

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.deskhub.app.data.DeskHubSettings
import com.deskhub.app.data.PhotoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PhotoRepository(
    private val context: Context,
    val googlePhotosClient: GooglePhotosPickerClient
) {
    suspend fun loadPhotos(settings: DeskHubSettings): List<DeskPhoto> = withContext(Dispatchers.IO) {
        val result = mutableListOf<DeskPhoto>()

        if (settings.photoSource == PhotoSource.ALL || settings.photoSource == PhotoSource.LOCAL_ONLY) {
            // 1. Individually picked local photos
            settings.localPhotoUris.forEach { uriStr ->
                runCatching {
                    val uri = Uri.parse(uriStr)
                    result += DeskPhoto.LocalUri(id = "local_$uriStr", uri = uri)
                }
            }

            // 2. Local SAF folder photos
            if (settings.localFolderUri.isNotBlank()) {
                runCatching {
                    val treeUri = Uri.parse(settings.localFolderUri)
                    val root = DocumentFile.fromTreeUri(context, treeUri)
                    root?.listFiles()
                        ?.filter { doc ->
                            doc.isFile && (doc.type?.startsWith("image/") == true ||
                                doc.name?.lowercase()?.let { n ->
                                    n.endsWith(".jpg") || n.endsWith(".jpeg") ||
                                        n.endsWith(".png") || n.endsWith(".webp")
                                } == true)
                        }
                        ?.sortedBy { it.name.orEmpty() }
                        ?.forEach { doc ->
                            result += DeskPhoto.LocalUri(
                                id = "folder_${doc.uri}",
                                uri = doc.uri
                            )
                        }
                }
            }
        }

        if (settings.photoSource == PhotoSource.ALL || settings.photoSource == PhotoSource.GOOGLE_PHOTOS_ONLY) {
            googlePhotosClient.listCachedPhotos().forEach { file ->
                result += DeskPhoto.CachedGooglePhoto(
                    id = "gp_${file.name}",
                    file = file
                )
            }
        }

        result.distinctBy { it.id }
    }
}
