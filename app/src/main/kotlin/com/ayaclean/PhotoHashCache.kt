package com.ayaclean

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size

// Keep the schema version compatible with newer installs. The previous build
// used version 3, so declaring version 2 here makes SQLite abort with a
// downgrade exception when the app is rolled back.
class PhotoHashCache(context: Context) : SQLiteOpenHelper(context, "photo_hash_cache.db", null, 4) {
    private val appContext = context.applicationContext

    data class Stats(val count: Int, val bytes: Long)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE photo_hash (uri TEXT PRIMARY KEY, modified INTEGER NOT NULL, size INTEGER NOT NULL, hash INTEGER NOT NULL, updated INTEGER NOT NULL, latitude REAL, longitude REAL, location_resolved INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX photo_hash_updated ON photo_hash(updated)")
        db.execSQL(
            "CREATE TABLE photo_exif_date (uri TEXT PRIMARY KEY, modified INTEGER NOT NULL, size INTEGER NOT NULL, original_date INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS photo_exif_date (uri TEXT PRIMARY KEY, modified INTEGER NOT NULL, size INTEGER NOT NULL, original_date INTEGER NOT NULL)"
            )
        }
        if (oldVersion < 3) {
            // The cache format is shared by different algorithm revisions.
            // Rebuild hashes instead of mixing stale entries with this build.
            db.delete("photo_hash", null, null)
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE photo_hash ADD COLUMN latitude REAL")
            db.execSQL("ALTER TABLE photo_hash ADD COLUMN longitude REAL")
            db.execSQL("ALTER TABLE photo_hash ADD COLUMN location_resolved INTEGER NOT NULL DEFAULT 0")
            // Existing rows have no cached location state, so rebuild them.
            db.delete("photo_hash", null, null)
        }
    }

    data class CachedLocation(val resolved: Boolean, val coordinates: Pair<Double, Double>?)

    fun getExifDate(item: MediaItem): Long? {
        readableDatabase.query(
            "photo_exif_date", arrayOf("modified", "size", "original_date"), "uri = ?",
            arrayOf(item.uri.toString()), null, null, null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            if (cursor.getLong(0) != item.dateModified || cursor.getLong(1) != item.sizeBytes) return null
            // 0 means the file was checked and has no EXIF capture date.
            return cursor.getLong(2)
        }
    }

    fun putExifDate(item: MediaItem, date: Long?) {
        val values = ContentValues().apply {
            put("uri", item.uri.toString())
            put("modified", item.dateModified)
            put("size", item.sizeBytes)
            put("original_date", date ?: 0L)
        }
        writableDatabase.insertWithOnConflict("photo_exif_date", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getValidHash(item: MediaItem): Long? {
        readableDatabase.query(
            "photo_hash", arrayOf("modified", "size", "hash"), "uri = ?",
            arrayOf(item.uri.toString()), null, null, null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            if (cursor.getLong(0) != item.dateModified || cursor.getLong(1) != item.sizeBytes) return null
            return cursor.getLong(2)
        }
    }

    fun put(item: MediaItem, hash: Long) {
        val location = resolveLocation(item)
        val values = ContentValues().apply {
            put("uri", item.uri.toString())
            put("modified", item.dateModified)
            put("size", item.sizeBytes)
            put("hash", hash)
            put("updated", System.currentTimeMillis())
            if (location != null) {
                put("latitude", location.first)
                put("longitude", location.second)
            } else {
                putNull("latitude")
                putNull("longitude")
            }
            put("location_resolved", 1)
        }
        writableDatabase.insertWithOnConflict("photo_hash", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCachedLocation(item: MediaItem): CachedLocation? {
        readableDatabase.query(
            "photo_hash",
            arrayOf("modified", "size", "latitude", "longitude", "location_resolved"),
            "uri = ?",
            arrayOf(item.uri.toString()), null, null, null
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            if (cursor.getLong(0) != item.dateModified || cursor.getLong(1) != item.sizeBytes) return null
            val resolved = cursor.getInt(4) != 0
            val coordinates = if (!cursor.isNull(2) && !cursor.isNull(3)) {
                cursor.getDouble(2) to cursor.getDouble(3)
            } else null
            return CachedLocation(resolved, coordinates)
        }
    }

    private fun resolveLocation(item: MediaItem): Pair<Double, Double>? {
        val mediaLocation = item.latitude?.let { lat -> item.longitude?.let { lon -> lat to lon } }
            ?.takeIf { (lat, lon) -> lat.isFinite() && lon.isFinite() && (lat != 0.0 || lon != 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0 }
        if (mediaLocation != null) return mediaLocation
        return runCatching {
            val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.setRequireOriginal(item.uri) else item.uri
            appContext.contentResolver.openInputStream(originalUri)?.use { input ->
                val exif = ExifInterface(input)
                val coordinates = FloatArray(2)
                if (!exif.getLatLong(coordinates)) return@use null
                val lat = coordinates[0].toDouble()
                val lon = coordinates[1].toDouble()
                if (lat in -90.0..90.0 && lon in -180.0..180.0 && (lat != 0.0 || lon != 0.0)) lat to lon else null
            }
        }.getOrNull()
    }

    fun remove(uri: Uri) {
        writableDatabase.delete("photo_hash", "uri = ?", arrayOf(uri.toString()))
        writableDatabase.delete("photo_exif_date", "uri = ?", arrayOf(uri.toString()))
    }

    /** Remove rows whose media URI is no longer present in the current MediaStore snapshot. */
    fun pruneToUris(activeUris: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (activeUris.isEmpty()) {
                db.delete("photo_hash", null, null)
                db.delete("photo_exif_date", null, null)
            } else {
                val placeholders = activeUris.joinToString(",") { "?" }
                val args = activeUris.toTypedArray()
                db.delete("photo_hash", "uri NOT IN ($placeholders)", args)
                db.delete("photo_exif_date", "uri NOT IN ($placeholders)", args)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearAll() {
        writableDatabase.delete("photo_hash", null, null)
        writableDatabase.delete("photo_exif_date", null, null)
    }

    fun stats(): Stats {
        val count = readableDatabase.rawQuery("SELECT COUNT(*) FROM photo_hash", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        // SQLite keeps the database header/pages after DELETE. They are not
        // photo cache data, so an empty cache must report zero bytes.
        if (count == 0) return Stats(0, 0L)
        val database = appContext.getDatabasePath("photo_hash_cache.db")
        val wal = java.io.File(database.path + "-wal")
        val shm = java.io.File(database.path + "-shm")
        return Stats(count, database.length() + wal.length() + shm.length())
    }

    fun calculateHash(item: MediaItem): Long {
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                appContext.contentResolver.loadThumbnail(item.uri, Size(32, 32), null)
            } else {
                @Suppress("DEPRECATION")
                appContext.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull() ?: return 0L
        return try {
            val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
            val values = DoubleArray(64)
            for (y in 0 until 8) for (x in 0 until 8) {
                var sum = 0.0
                for (v in 0 until 32) for (u in 0 until 32) {
                    val pixel = scaled.getPixel(x * 4 + u / 8, y * 4 + v / 8)
                    sum += 0.299 * ((pixel shr 16) and 0xff) +
                        0.587 * ((pixel shr 8) and 0xff) + 0.114 * (pixel and 0xff)
                }
                values[y * 8 + x] = sum / 1024.0
            }
            val average = values.average()
            var hash = 0L
            values.forEachIndexed { index, value -> if (value >= average) hash = hash or (1L shl index) }
            hash
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }
}
