package com.qcleaner

import android.net.Uri

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val dateTaken: Long,
    val dateModified: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val bucketId: String? = null,
    val bucketName: String? = null,
    val relativePath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

data class PhotoAlbum(
    val id: String?,
    val name: String,
    val count: Int,
    val cover: MediaItem?
)
