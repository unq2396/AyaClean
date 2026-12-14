package com.ayaclean

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CacheBuildForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.ayaclean.action.START_CACHE_BUILD"
        const val ACTION_STOP = "com.ayaclean.action.STOP_CACHE_BUILD"
        const val CHANNEL_ID = "qcleaner_cache_build_v3"
        const val NOTIFICATION_ID = 2001
        private const val TAG = "CacheBuildService"
    }

    private val cancelled = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor()
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var repository: MediaRepository
    private lateinit var trashStore: TrashStore
    private lateinit var hashCache: PhotoHashCache

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cancelled.set(true)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        startForeground(NOTIFICATION_ID, buildNotification("正在准备缓存构建…"))
        if (!::repository.isInitialized) {
            repository = MediaRepository(applicationContext)
            trashStore = TrashStore(applicationContext)
            hashCache = PhotoHashCache(applicationContext)
            cancelled.set(false)
            val powerManager = getSystemService(PowerManager::class.java)
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:cache-build")
                .apply { setReferenceCounted(false); acquire() }
            executor.execute { buildCache() }
        }
        return START_STICKY
    }

    private fun buildCache() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
        val state = getSharedPreferences("MainActivity", MODE_PRIVATE)
        var completed = false
        try {
            while (!cancelled.get()) {
                try {
                    val trash = trashStore.load()
                    val pending = repository.queryImages()
                        .filterNot { it.uri.toString() in trash }
                        .filter { hashCache.getValidHash(it) == null }
                    if (pending.isEmpty()) {
                        state.edit().remove("cache_build_active").remove("cache_build_total")
                            .remove("cache_build_done").apply()
                        completed = true
                        break
                    }
                    val wasActive = state.getBoolean("cache_build_active", false)
                    val savedDone = if (wasActive) state.getInt("cache_build_done", 0).coerceAtLeast(0) else 0
                    val savedTotal = if (wasActive) state.getInt("cache_build_total", 0).coerceAtLeast(0) else 0
                    val total = if (wasActive) maxOf(savedTotal, savedDone + pending.size) else pending.size
                    var done = savedDone.coerceAtMost((total - pending.size).coerceAtLeast(0))
                    state.edit().putBoolean("cache_build_active", true).putInt("cache_build_total", total)
                        .putInt("cache_build_done", done).apply()
                    publish(done, total, true)
                    for ((index, item) in pending.withIndex()) {
                        if (cancelled.get()) break
                        try {
                            if (hashCache.getValidHash(item) == null) {
                                hashCache.put(item, hashCache.calculateHash(item))
                            }
                        } catch (error: Throwable) {
                            Log.w(TAG, "skip cache item: ${item.uri}", error)
                        }
                        done = (savedDone + index + 1).coerceAtMost(total)
                        state.edit().putInt("cache_build_done", done).apply()
                        publish(done, total, false)
                        Thread.sleep(10L)
                    }
                } catch (error: Throwable) {
                    // Keep the active marker and retry instead of leaving a
                    // dead notification that only resumes when the UI opens.
                    Log.e(TAG, "cache batch failed; retrying", error)
                    if (!cancelled.get()) Thread.sleep(2000L)
                }
            }
            completed = !cancelled.get()
        } catch (error: Throwable) {
            Log.e(TAG, "cache build stopped unexpectedly", error)
        } finally {
            if (completed) state.edit().remove("cache_build_active").remove("cache_build_total")
                .remove("cache_build_done").apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
            stopSelf()
        }
    }

    private var lastPublishedAt = 0L

    private fun publish(done: Int, total: Int, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPublishedAt < 300L) return
        lastPublishedAt = now
        val percent = (done * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)
        getSharedPreferences("MainActivity", MODE_PRIVATE).edit()
            .putBoolean("cache_build_active", true).putInt("cache_build_total", total)
            .putInt("cache_build_done", done).apply()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID, buildNotification("$done/${total}张 $percent%", done, total)
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "后台缓存构建", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }

    private fun buildNotification(text: String, done: Int = 0, total: Int = 0): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_similarity)
            .setContentTitle("AyaClean 正在构建缓存")
            .setContentText(text)
            .setProgress(total, done, false)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        cancelled.set(true)
        executor.shutdownNow()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (::hashCache.isInitialized) hashCache.close()
        super.onDestroy()
    }
}
