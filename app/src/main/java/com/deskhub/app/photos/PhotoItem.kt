package com.deskhub.app.photos

import android.net.Uri
import java.io.File

enum class PhotoOrigin {
    LOCAL,
    GOOGLE_PHOTOS
}

sealed class DeskPhoto {
    abstract val id: String
    abstract val origin: PhotoOrigin
    abstract val model: Any

    data class LocalUri(
        override val id: String,
        val uri: Uri
    ) : DeskPhoto() {
        override val origin: PhotoOrigin = PhotoOrigin.LOCAL
        override val model: Any = uri
    }

    data class CachedGooglePhoto(
        override val id: String,
        val file: File
    ) : DeskPhoto() {
        override val origin: PhotoOrigin = PhotoOrigin.GOOGLE_PHOTOS
        override val model: Any = file
    }
}
