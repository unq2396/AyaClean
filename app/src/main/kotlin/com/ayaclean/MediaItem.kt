package com.ayaclean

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
    val longitude: Double? = null,
    /** Raw MediaStore DATE_TAKEN before any fallback to modified/added time. */
    val mediaStoreDateTaken: Long = 0L,
    /** MediaStore DATE_ADDED, stored in seconds since epoch. */
    val dateAdded: Long = 0L,
    /** True after the background EXIF capture-date lookup has completed. */
    val exifDateResolved: Boolean = false
)

data class PhotoAlbum(
    val id: String?,
    val name: String,
    val count: Int,
    val cover: MediaItem?
)
