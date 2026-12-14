package com.ayaclean

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SimilarPhoto(val item: MediaItem, val similarity: Int)

data class SimilarPhotoGroup(
    val id: Int,
    val photos: MutableList<SimilarPhoto>,
    val baselineUri: String? = null
)

data class SimilarDetectionSession(
    val albumId: String?,
    val month: Pair<Int, Int>?,
    val timeMinutes: Int,
    val distanceMeters: Int,
    val threshold: Int,
    val groups: MutableList<SimilarPhotoGroup>,
    val allowMissingLocation: Boolean = true,
    var groupIndex: Int = 0,
    var photoIndex: Int = 0
)

class SimilarityDetector(private val context: Context) {
    private val locationCache = HashMap<String, Pair<Double, Double>?>()
    private val hashCache = PhotoHashCache(context)

    fun detect(
        source: List<MediaItem>,
        timeMinutes: Int,
        distanceMeters: Int,
        threshold: Int,
        allowMissingLocation: Boolean = true,
        onProgress: (Int) -> Unit
    ): List<SimilarPhotoGroup> {
        val groups = mutableListOf<SimilarPhotoGroup>()
        val hashes = HashMap<String, Long>()
        val ordered = source.sortedByDescending { it.dateTaken }
        ordered.forEachIndexed { index, item ->
            val hash = hashes.getOrPut(item.uri.toString()) {
                hashCache.getValidHash(item) ?: perceptualHash(item.uri).also { hashCache.put(item, it) }
            }
            val match = groups.firstOrNull { group ->
                val representative = group.photos.first().item
                val sameTime = timeMinutes <= 0 ||
                    (item.dateTaken > 0 && representative.dateTaken > 0 &&
                        abs(item.dateTaken - representative.dateTaken) <= timeMinutes * 60_000L)
                val samePlace = distanceMeters <= 0 || passesLocation(item, representative, distanceMeters, allowMissingLocation)
                sameTime && samePlace && similarity(hash, hashes[representative.uri.toString()] ?: 0L) >= threshold
            }
            if (match != null) {
                val representativeHash = hashes[match.photos.first().item.uri.toString()] ?: hash
                match.photos += SimilarPhoto(item, similarity(hash, representativeHash))
            } else {
                groups += SimilarPhotoGroup(
                    groups.size + 1,
                    mutableListOf(SimilarPhoto(item, 100)),
                    item.uri.toString()
                )
            }
            onProgress(((index + 1) * 100) / ordered.size.coerceAtLeast(1))
        }
        return groups.filter { it.photos.size >= 2 }
            .onEach { group -> group.photos.sortByDescending { it.similarity } }
            .mapIndexed { index, group -> group.copy(id = index + 1) }
    }

    private fun perceptualHash(uri: Uri): Long {
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(32, 32), null)
            } else {
                @Suppress("DEPRECATION")
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull() ?: return 0L
        val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        val values = DoubleArray(64)
        for (y in 0 until 8) for (x in 0 until 8) {
            var sum = 0.0
            for (v in 0 until 32) for (u in 0 until 32) {
                val pixel = scaled.getPixel(x * 4 + u / 8, y * 4 + v / 8)
                sum += (0.299 * ((pixel shr 16) and 0xff) + 0.587 * ((pixel shr 8) and 0xff) + 0.114 * (pixel and 0xff))
            }
            values[y * 8 + x] = sum / 1024.0
        }
        val average = values.average()
        var hash = 0L
        values.forEachIndexed { index, value -> if (value >= average) hash = hash or (1L shl index) }
        return hash
    }

    private fun similarity(a: Long, b: Long): Int {
        return (100 - java.lang.Long.bitCount(a xor b) * 100 / 64).coerceIn(0, 100)
    }

    private fun distanceMeters(a: MediaItem, b: MediaItem): Double {
        val first = locationOf(a) ?: return Double.MAX_VALUE
        val second = locationOf(b) ?: return Double.MAX_VALUE
        val lat1 = first.first
        val lon1 = first.second
        val lat2 = second.first
        val lon2 = second.second
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 6_371_000.0 * 2 * kotlin.math.asin(sqrt(h))
    }

    private fun passesLocation(a: MediaItem, b: MediaItem, limit: Int, allowMissingLocation: Boolean): Boolean {
        val first = locationOf(a)
        val second = locationOf(b)
        if (!allowMissingLocation && (first == null || second == null)) return false
        return first == null || second == null || distanceMeters(a, b) <= limit
    }

    private fun locationOf(item: MediaItem): Pair<Double, Double>? {
        val key = item.uri.toString()
        if (locationCache.containsKey(key)) return locationCache[key]
        // GPS is persisted together with the hash, so cached photos do not
        // need to reopen the original file during every similarity scan.
        hashCache.getCachedLocation(item)?.let { cached ->
            if (cached.resolved) {
                locationCache[key] = cached.coordinates
                return cached.coordinates
            }
        }
        // MediaStore 对无定位照片常返回 0.0/0.0，不能把它当成真实坐标。
        val itemLatitude = item.latitude
        val itemLongitude = item.longitude
        val mediaLocation = if (itemLatitude != null && itemLongitude != null &&
            itemLatitude.isFinite() && itemLongitude.isFinite() &&
            (itemLatitude != 0.0 || itemLongitude != 0.0) &&
            itemLatitude in -90.0..90.0 && itemLongitude in -180.0..180.0
        ) itemLatitude to itemLongitude else null
        val result = mediaLocation ?: readExifLocation(item.uri)
        locationCache[key] = result
        return result
    }

    private fun readExifLocation(uri: Uri): Pair<Double, Double>? = runCatching {
        val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.setRequireOriginal(uri)
        } else uri
        context.contentResolver.openInputStream(originalUri)?.use { input ->
            val exif = ExifInterface(input)
            val coordinates = FloatArray(2)
            if (exif.getLatLong(coordinates)) {
                val lat = coordinates[0].toDouble()
                val lon = coordinates[1].toDouble()
                if ((lat != 0.0 || lon != 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0) {
                    return@use lat to lon
                }
            }
            val lat = dms(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
            val lon = dms(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
            if (lat == null || lon == null) return@use null
            val latRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF)
            val lonRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF)
            val signedLat = if (latRef.equals("S", true)) -lat else lat
            val signedLon = if (lonRef.equals("W", true)) -lon else lon
            if ((signedLat == 0.0 && signedLon == 0.0) ||
                signedLat !in -90.0..90.0 || signedLon !in -180.0..180.0
            ) null else signedLat to signedLon
        }
    }.getOrNull()

    private fun dms(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        val parts = value.split(",")
        if (parts.size < 3) return null
        fun fraction(text: String): Double {
            val pair = text.trim().split("/")
            return if (pair.size == 2) pair[0].toDouble() / pair[1].toDouble() else text.trim().toDouble()
        }
        return fraction(parts[0]) + fraction(parts[1]) / 60.0 + fraction(parts[2]) / 3600.0
    }
}
