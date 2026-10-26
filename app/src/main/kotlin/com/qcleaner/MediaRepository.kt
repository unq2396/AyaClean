package com.qcleaner

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore

class MediaRepository(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    fun queryImages(
        bucketId: String? = null,
        limit: Int? = null,
        offset: Int = 0,
        dateTakenFrom: Long? = null,
        dateTakenTo: Long? = null,
        sortDescending: Boolean = true
    ): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val baseProjection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.LATITUDE,
            MediaStore.Images.Media.LONGITUDE
        )
        val projection = if (Build.VERSION.SDK_INT >= 30) {
            baseProjection + arrayOf(MediaStore.Images.Media.IS_PENDING, MediaStore.Images.Media.IS_TRASHED)
        } else if (Build.VERSION.SDK_INT >= 29) {
            baseProjection + MediaStore.Images.Media.IS_PENDING
        } else baseProjection
        val baseSelection = when {
            Build.VERSION.SDK_INT >= 30 -> "${MediaStore.Images.Media.IS_PENDING} = 0 AND ${MediaStore.Images.Media.IS_TRASHED} = 0"
            Build.VERSION.SDK_INT >= 29 -> "${MediaStore.Images.Media.IS_PENDING} = 0"
            else -> null
        }
        val selectionParts = mutableListOf<String>()
        val selectionArgsList = mutableListOf<String>()
        baseSelection?.let(selectionParts::add)
        bucketId?.let {
            selectionParts += "${MediaStore.Images.Media.BUCKET_ID} = ?"
            selectionArgsList += it
        }
        dateTakenFrom?.let {
            selectionParts += "${MediaStore.Images.Media.DATE_TAKEN} >= ?"
            selectionArgsList += it.toString()
        }
        dateTakenTo?.let {
            selectionParts += "${MediaStore.Images.Media.DATE_TAKEN} <= ?"
            selectionArgsList += it.toString()
        }
        val selection = selectionParts.joinToString(" AND ").ifBlank { null }
        val selectionArgs = selectionArgsList.takeIf { it.isNotEmpty() }?.toTypedArray()
        val sortDirection = if (sortDescending) {
            ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
        } else {
            ContentResolver.QUERY_SORT_DIRECTION_ASCENDING
        }
        val cursor = if (limit != null && Build.VERSION.SDK_INT >= 26) {
            val args = Bundle().apply {
                putStringArray(
                    ContentResolver.QUERY_ARG_SORT_COLUMNS,
                    arrayOf(
                        MediaStore.Images.Media.DATE_TAKEN,
                        MediaStore.Images.Media.DATE_MODIFIED,
                        MediaStore.Images.Media.DATE_ADDED
                    )
                )
                putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, sortDirection)
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
                if (selection != null) putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                if (selectionArgs != null) putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            }
            resolver.query(collection, projection, args, null)
        } else {
            resolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Images.Media.DATE_TAKEN} ${if (sortDescending) "DESC" else "ASC"}, " +
                    "${MediaStore.Images.Media.DATE_MODIFIED} ${if (sortDescending) "DESC" else "ASC"}, " +
                    "${MediaStore.Images.Media.DATE_ADDED} ${if (sortDescending) "DESC" else "ASC"}"
            )
        }
        cursor?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val modifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val addedColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val widthColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val bucketIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val relativePathColumn = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                .takeIf { it >= 0 } ?: cursor.getColumnIndex(MediaStore.Images.Media.DATA)
            val latitudeColumn = cursor.getColumnIndex(MediaStore.Images.Media.LATITUDE)
            val longitudeColumn = cursor.getColumnIndex(MediaStore.Images.Media.LONGITUDE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val mediaStoreDateTaken = cursor.getLong(dateColumn)
                val modifiedMillis = cursor.getLong(modifiedColumn).takeIf { it > 0L }?.times(1000L)
                val addedMillis = cursor.getLong(addedColumn).takeIf { it > 0L }?.times(1000L)
                val effectiveDateTaken = when {
                    mediaStoreDateTaken >= VALID_DATE_MILLIS -> mediaStoreDateTaken
                    modifiedMillis != null && modifiedMillis >= VALID_DATE_MILLIS -> modifiedMillis
                    addedMillis != null && addedMillis >= VALID_DATE_MILLIS -> addedMillis
                    else -> mediaStoreDateTaken
                }
                result += MediaItem(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = cursor.getString(nameColumn) ?: "未命名照片",
                    sizeBytes = cursor.getLong(sizeColumn),
                    dateTaken = effectiveDateTaken,
                    dateModified = cursor.getLong(modifiedColumn),
                    width = cursor.getInt(widthColumn),
                    height = cursor.getInt(heightColumn),
                    bucketId = cursor.getString(bucketIdColumn),
                    bucketName = cursor.getString(bucketNameColumn),
                    relativePath = relativePathColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getString),
                    latitude = latitudeColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getDouble),
                    longitude = longitudeColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getDouble),
                    mediaStoreDateTaken = mediaStoreDateTaken,
                    dateAdded = cursor.getLong(addedColumn)
                )
            }
        }
        val effectiveOrder = compareBy<MediaItem> { it.dateTaken }.thenBy { it.id }
        return if (sortDescending) result.sortedWith(effectiveOrder.reversed())
        else result.sortedWith(effectiveOrder)
    }

    private companion object {
        // 过滤 1970/无效时间，同时保留正常的网络图片和截图时间。
        const val VALID_DATE_MILLIS = 946684800000L // 2000-01-01
    }

    /**
     * Returns a small window around a date without paging from the newest photo.
     * The two directional queries are important because MediaStore cannot sort by
     * the absolute distance from a date in a portable way.
     */
    fun queryImagesAroundDate(
        bucketId: String?,
        dateTaken: Long,
        limit: Int,
        dateTakenFrom: Long? = null,
        dateTakenTo: Long? = null
    ): List<MediaItem> {
        val side = (limit / 2).coerceAtLeast(1)
        val before = queryImages(
            bucketId = bucketId,
            limit = side,
            dateTakenFrom = dateTakenFrom,
            dateTakenTo = minOf(dateTaken, dateTakenTo ?: dateTaken),
            sortDescending = true
        )
        val after = queryImages(
            bucketId = bucketId,
            limit = side,
            dateTakenFrom = maxOf(dateTaken + 1L, dateTakenFrom ?: Long.MIN_VALUE),
            dateTakenTo = dateTakenTo,
            sortDescending = false
        )
        return (before + after)
            .distinctBy { it.uri.toString() }
            .sortedWith(compareByDescending<MediaItem> { it.dateTaken }.thenByDescending { it.id })
            .take(limit)
    }

    fun queryAlbums(): List<PhotoAlbum> {
        val images = queryImages()
        val grouped = images.groupBy { it.bucketId ?: "__unknown__" }
        return buildList {
            add(PhotoAlbum(null, "全部照片", images.size, images.firstOrNull()))
            grouped.values
                .map { group ->
                    val first = group.first()
                    PhotoAlbum(first.bucketId, first.bucketName ?: "未分类", group.size, first)
                }
                .sortedBy { it.name }
                .forEach(::add)
        }
    }
}
