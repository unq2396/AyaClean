package com.qcleaner

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Size

class PhotoHashCache(context: Context) : SQLiteOpenHelper(context, "photo_hash_cache.db", null, 2) {
    private val appContext = context.applicationContext

    data class Stats(val count: Int, val bytes: Long)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE photo_hash (uri TEXT PRIMARY KEY, modified INTEGER NOT NULL, size INTEGER NOT NULL, hash INTEGER NOT NULL, updated INTEGER NOT NULL)"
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
    }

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
        val values = ContentValues().apply {
            put("uri", item.uri.toString())
            put("modified", item.dateModified)
            put("size", item.sizeBytes)
            put("hash", hash)
            put("updated", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("photo_hash", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun remove(uri: Uri) {
        writableDatabase.delete("photo_hash", "uri = ?", arrayOf(uri.toString()))
        writableDatabase.delete("photo_exif_date", "uri = ?", arrayOf(uri.toString()))
    }

    fun clearAll() {
        writableDatabase.delete("photo_hash", null, null)
        writableDatabase.delete("photo_exif_date", null, null)
    }

    fun stats(): Stats {
        val count = readableDatabase.rawQuery("SELECT COUNT(*) FROM photo_hash", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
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
