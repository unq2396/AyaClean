package com.ayaclean

import android.Manifest
import android.app.Activity
import android.app.Dialog
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import android.app.NotificationChannel
import android.app.NotificationManager
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.LayoutTransition
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.database.ContentObserver
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.drawable.ColorDrawable
import android.media.ExifInterface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Size
import android.util.LruCache
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.materialswitch.MaterialSwitch
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var root: View
    private lateinit var content: FrameLayout
    private lateinit var bottomNavigation: BottomNavigationView
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var monthHeader: View
    private lateinit var monthArrow: TextView
    private lateinit var headerLoading: ProgressBar
    private lateinit var similarityButton: MaterialButton
    private lateinit var repository: MediaRepository
    private lateinit var trashStore: TrashStore
    private lateinit var hashCache: PhotoHashCache

    private var photos = emptyList<MediaItem>()
    private var allAlbumPhotos = emptyList<MediaItem>()
    private var cleanYear: Int? = null
    private var cleanMonth: Pair<Int, Int>? = null
    private var monthPickerExpanded = false
    private var completionLastPhoto: MediaItem? = null
    private var similaritySession: SimilarDetectionSession? = null
    @Volatile private var similarityMode = false
    @Volatile private var similarityDetectionRunning = false
    @Volatile private var similarityDetectionProgress = 0
    private val similarityExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val cacheExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val cacheBuildRunning = AtomicBoolean(false)
    @Volatile private var cacheBuildCancelled = false
    @Volatile private var cacheBuildDone = 0
    @Volatile private var cacheBuildTotal = 0
    @Volatile private var cacheLastPublishedAt = 0L
    private var cacheToastOnFinish = false
    private var cacheUiWasActive = false
    private var cacheLastStatsAt = 0L
    private var displayedCacheDone = 0
    private var displayedCacheBytes = 0L
    private var displayedCacheCount = 0
    private var cacheProgressAnimator: ValueAnimator? = null
    private var cacheStatsAnimator: ValueAnimator? = null
    private val cacheNotificationId = 2001
    private val cacheNotificationChannel = "qcleaner_cache_build_v3"
    private var currentIndex = 0
    private var mode = Mode.CLEAN
    private var lastAction: Action? = null
    private var downY = 0f
    private var downX = 0f
    private var isAnimating = false
    private var lastHorizontalButtonTapAt = 0L
    private var isTabSwitchAnimating = false
    private var preserveCleanPage = false
    private var similarityIndicatorX: Float? = null
    private var albumGrid: GridLayout? = null
    private var albumScroll: ScrollView? = null
    private var albumRecycler: RecyclerView? = null
    private var albumAdapter: AlbumAdapter? = null
    private var albumLoading: View? = null
    private var albumOffset = 0
    private var albumHasMore = true
    private var albumLoadingNow = false
    private var albumPageAppending = false
    private var albumDateWindowMode = false
    private var albumWindowLoading = false
    private var albumWindowCanLoadOlder = true
    private var albumWindowCanLoadNewer = true
    private var albumWindowOldestDate = Long.MIN_VALUE
    private var albumWindowNewestDate = Long.MIN_VALUE
    private var albumUserTouching = false
    private var albumHeaderTime: Long? = null
    private var albumDatePinned = false
    private var albumSession = 0
    private var albumTargetUri: String? = null
    private var albumHighlightUri: String? = null
    private var similarityAlbumTargetGroup: View? = null
    private var similarityAlbumGroupsContainer: LinearLayout? = null
    private var similarityAlbumLoadedGroups = 0
    private var similarityAlbumLoading = false
    private var similarityAlbumRenderSession = 0
    private var settingsView: View? = null
    private val albumItems = mutableListOf<MediaItem>()
    private var albumView: View? = null
    private var albumSelectionMode = false
    private val selectedAlbumUris = linkedSetOf<String>()
    private var albumSelectionDragging = false
    private var albumSelectionDragValue: Boolean? = null
    private var albumSelectionDragStartIndex: Int? = null
    private var albumSelectionDragOriginal = emptySet<String>()
    private var albumSelectionDragStartRawX = 0f
    private var albumSelectionDragStartRawY = 0f
    private var albumSelectionGestureAxis = 0 // 0=未锁定，1=横向选择，-1=竖向滚动
    private var albumSelectionDownRawX = 0f
    private var albumSelectionDownRawY = 0f
    private var trashSession = 0
    private var selectedAlbumId: String? = null
    private var selectedAlbumName = "全部照片"
    private var browseStateRestored = false
    private val albumPageSize = 24
    private val thumbnailExecutor: ExecutorService = Executors.newFixedThreadPool(3)
    // 相册滚动期间只创建占位框，缩略图在手指松开后串行绑定，避免解码和
    // setImageBitmap 在滚动帧中争抢主线程时间。
    private data class ThumbnailRequest(
        val imageView: ImageView,
        val item: MediaItem,
        val width: Int,
        val height: Int
    )
    private val albumThumbnailQueue = java.util.ArrayDeque<ThumbnailRequest>()
    private var albumThumbnailPumpPosted = false
    private var albumThumbnailInFlight = 0
    private val fullImageExecutor: ExecutorService = Executors.newFixedThreadPool(2)
    private val thumbnailCache = object : LruCache<String, android.graphics.Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount / 1024
    }
    private val fullImageCache = object : LruCache<String, android.graphics.Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount / 1024
    }
    private val exifOrientationCache = object : LruCache<String, Int>(512) {}

    private val permissionRequest = 40
    private val deleteRequest = 41
    private val notificationPermissionRequest = 42
    private val mediaLocationPermissionRequest = 43
    private val moveRequest = 44
    private var startupPermissionFlow = false
    private var startupPhotoRequested = false
    private var pendingDeleteUris = emptyList<android.net.Uri>()
    private var pendingDeleteBytes = 0L
    private var pendingMoveItems = emptyList<MediaItem>()
    private var pendingMoveRelativePath: String? = null
    private var pendingMoveFromClean = false
    private val mediaStoreHandler = Handler(Looper.getMainLooper())
    private val cacheUiSyncRunnable = object : Runnable {
        override fun run() {
            val active = getPreferences(MODE_PRIVATE).getBoolean("cache_build_active", false)
            if (active) {
                syncCacheBuildProgress()
                cacheBuildRunning.set(true)
                cacheUiWasActive = true
                if (cacheBuildTotal > 0) {
                    // The foreground service initially posts a preparation
                    // notification. Republish the persisted progress here so
                    // the notification and settings page cannot diverge.
                    updateCacheNotification(cacheBuildDone, cacheBuildTotal)
                }
                if (mode == Mode.SETTINGS) setCacheActionButtonsEnabled(false)
                val now = System.currentTimeMillis()
                if (mode == Mode.SETTINGS && now - cacheLastStatsAt >= 1000L) {
                    settingsView?.let {
                        cacheLastStatsAt = now
                        updateSettingsStats(it)
                    }
                }
                mediaStoreHandler.postDelayed(this, 500L)
            } else {
                val finishedTotal = cacheBuildTotal
                val shouldToast = cacheToastOnFinish && cacheUiWasActive
                cacheBuildRunning.set(false)
                syncCacheBuildProgress()
                if (shouldToast) {
                    showToast(if (finishedTotal > 0) "缓存刷新完成" else "缓存已是最新")
                    cacheToastOnFinish = false
                }
                cacheUiWasActive = false
                if (mode == Mode.SETTINGS) setCacheActionButtonsEnabled(true)
                settingsView?.let { updateSettingsStats(it) }
            }
        }
    }
    private var mediaStoreObserver: ContentObserver? = null
    private var mediaStoreRefreshPending = false
    private val exifOrderingRunning = AtomicBoolean(false)

    private enum class Mode { CLEAN, ALBUM, TRASH, SETTINGS }
    private data class Action(
        val item: MediaItem,
        val oldIndex: Int,
        val similarityGroupIndex: Int? = null,
        val similarPhoto: SimilarPhoto? = null
    )

    private inner class AlbumAdapter : RecyclerView.Adapter<AlbumAdapter.Holder>() {
        inner class Holder(val view: View) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Holder {
            return Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_album, parent, false))
        }

        override fun getItemCount(): Int = albumItems.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = albumItems.getOrNull(position) ?: return
            val card = holder.view.findViewById<MaterialCardView>(R.id.album_item_card)
            val image = holder.view.findViewById<ImageView>(R.id.album_item_image)
            val cellSize = resources.displayMetrics.widthPixels / 4
            holder.view.layoutParams = RecyclerView.LayoutParams(cellSize, cellSize)
            card.tag = item.uri.toString()
            loadThumbnailAsync(image, item, cellSize, cellSize, defer = true)
            val selected = item.uri.toString() == albumHighlightUri
            val checked = albumSelectionMode && item.uri.toString() in selectedAlbumUris
            card.strokeWidth = when {
                checked -> (3 * resources.displayMetrics.density).toInt()
                selected -> 5
                else -> 0
            }
            card.strokeColor = when {
                checked -> Color.rgb(70, 145, 255)
                selected -> getColor(R.color.qcleaner_accent)
                else -> Color.TRANSPARENT
            }
            bindAlbumSelectionCell(item, holder.view, card) { navigateTo(item) }
        }

        fun append(items: List<MediaItem>) {
            val start = albumItems.size
            albumItems.addAll(items)
            notifyItemRangeInserted(start, items.size)
        }

        fun prepend(items: List<MediaItem>) {
            albumItems.addAll(0, items)
            notifyItemRangeInserted(0, items.size)
        }

        fun refresh() = notifyDataSetChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Do not let Android show the previous photo as a task snapshot while
        // the activity is being launched again.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setRecentsScreenshotEnabled(false)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = getColor(R.color.qcleaner_background)
        window.navigationBarColor = getColor(R.color.qcleaner_background)

        setContentView(R.layout.activity_main)
        root = findViewById(R.id.root)
        content = findViewById(R.id.content)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        // Use the shared maple-red tint directly; disable Material's default
        // purple active-indicator so it cannot override the app palette.
        bottomNavigation.isItemActiveIndicatorEnabled = false
        title = findViewById(R.id.title)
        subtitle = findViewById(R.id.subtitle)
        monthHeader = findViewById(R.id.month_header)
        monthArrow = findViewById(R.id.month_arrow)
        headerLoading = findViewById(R.id.header_loading)
        similarityButton = findViewById(R.id.similarity_button)
        findViewById<MaterialButton>(R.id.album_move_button).setOnClickListener { showMoveAlbumPicker() }
        findViewById<MaterialButton>(R.id.album_delete_button).setOnClickListener { deleteSelectedAlbumPhotos() }
        findViewById<MaterialButton>(R.id.album_cancel_button).setOnClickListener { exitAlbumSelectionMode() }
        findViewById<MaterialButton>(R.id.hint_button).setOnClickListener {
            if (mode == Mode.CLEAN) photos.getOrNull(currentIndex)?.let(::showPhotoInfo)
            else if (mode == Mode.ALBUM && !similarityMode) showAlbumDatePicker()
        }
        monthHeader.setOnClickListener {
            if (mode == Mode.CLEAN && !similarityMode && !similarityDetectionRunning && headerLoading.visibility != View.VISIBLE) {
                monthPickerExpanded = true
                animateMonthArrow(true)
                subtitle.text = cleanProgressText()
                showCleanMonthPicker()
            }
        }
        similarityButton.setOnClickListener {
            if (similarityMode) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("退出相似照片检测")
                    .setMessage("退出后将返回普通清理模式，当前检测结果不会保留。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("退出") { _, _ ->
                        similarityMode = false
                        similaritySession = null
                        photos = filteredCleanPhotos()
                        currentIndex = currentIndex.coerceAtMost(photos.size)
                        invalidateAlbumCache()
                        similarityButton.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        similarityButton.iconTint = ColorStateList.valueOf(Color.WHITE)
                        similarityButton.visibility = View.VISIBLE
                        renderClean()
                    }
                    .create().also { dialog ->
                        dialog.show()
                        tintMaterialDialogButtons(dialog)
                    }
            } else if (mode == Mode.CLEAN) {
                showSimilarityConfig()
            }
        }
        repository = MediaRepository(this)
        trashStore = TrashStore(this)
        hashCache = PhotoHashCache(this)
        cleanupLegacyCacheNotificationChannels()

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)

        bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_clean -> { switchTab(Mode.CLEAN) { renderClean() }; true }
                R.id.nav_album -> { switchTab(Mode.ALBUM) { renderAlbum() }; true }
                R.id.nav_trash -> { switchTab(Mode.TRASH) { renderTrash() }; true }
                R.id.nav_settings -> { switchTab(Mode.SETTINGS) { renderSettings() }; true }
                else -> false
            }
        }

        val permissionPrefs = getPreferences(MODE_PRIVATE)
        if (!permissionPrefs.getBoolean("startup_permissions_requested", false)) {
            startupPermissionFlow = true
            requestNextStartupPermission()
        } else if (hasPhotoPermission()) {
            refresh()
        } else {
            requestPhotoPermission()
        }
    }

    override fun onStart() {
        super.onStart()
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        // Reveal the page only after the activity is active again. This keeps
        // the system task snapshot from capturing or restoring a photo frame.
        content.visibility = View.VISIBLE
        if (mediaStoreObserver == null) {
            mediaStoreObserver = object : ContentObserver(mediaStoreHandler) {
                override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                    super.onChange(selfChange, uri)
                    scheduleMediaStoreRefresh()
                }
            }
            contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaStoreObserver!!
            )
        }
    }

    override fun onStop() {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        // Prevent the last photo from being used as the launch/task snapshot.
        content.visibility = View.INVISIBLE
        mediaStoreRefreshPending = false
        mediaStoreHandler.removeCallbacks(mediaStoreRefreshRunnable)
        mediaStoreObserver?.let(contentResolver::unregisterContentObserver)
        mediaStoreObserver = null
        super.onStop()
    }

    private val mediaStoreRefreshRunnable = Runnable {
        mediaStoreRefreshPending = false
        if (!isFinishing && hasPhotoPermission() && !similarityMode) refreshMediaStoreSnapshot()
    }

    private fun scheduleMediaStoreRefresh() {
        if (mediaStoreRefreshPending || !hasPhotoPermission()) return
        mediaStoreRefreshPending = true
        mediaStoreHandler.removeCallbacks(mediaStoreRefreshRunnable)
        // Gallery apps often emit several notifications for one operation.
        mediaStoreHandler.postDelayed(mediaStoreRefreshRunnable, 450L)
    }

    private fun refreshMediaStoreSnapshot() {
        val modeAtRequest = mode
        val currentUri = photos.getOrNull(currentIndex)?.uri?.toString()
        Thread {
            val trash = trashStore.load()
            var albumId = selectedAlbumId
            var albumName = selectedAlbumName
            val mediaSnapshot = repository.queryImages(bucketId = null)
            hashCache.pruneToUris(mediaSnapshot.mapTo(HashSet()) { it.uri.toString() })
            var latest = mediaSnapshot.filter { albumId == null || it.bucketId == albumId }
                .filterNot { it.uri.toString() in trash }
            if (albumId != null && latest.isEmpty()) {
                albumId = null
                albumName = "全部照片"
                latest = mediaSnapshot
                    .filterNot { it.uri.toString() in trash }
            }
            runOnUiThread {
                if (isFinishing || mode != modeAtRequest || similarityMode) return@runOnUiThread
                selectedAlbumId = albumId
                selectedAlbumName = albumName
                invalidateAlbumCache()
                allAlbumPhotos = latest
                photos = filteredCleanPhotos()
                currentIndex = currentUri?.let { uri ->
                    photos.indexOfFirst { it.uri.toString() == uri }.takeIf { it >= 0 }
                } ?: currentIndex.coerceAtMost(photos.size)
                when (mode) {
                    Mode.CLEAN -> renderClean()
                    Mode.ALBUM -> renderAlbum()
                    Mode.TRASH -> renderTrash()
                    Mode.SETTINGS -> renderSettings()
                }
            }
        }.start()
    }

    private fun switchTab(target: Mode, render: () -> Unit) {
        if (mode == target || isTabSwitchAnimating) return
        isTabSwitchAnimating = true
        // 先更新标题，避免等待内容过渡和相册首批数据后标题才变化。
        title.text = when (target) {
            Mode.CLEAN -> if (similarityMode) "相似照片检测" else getString(R.string.app_name)
            Mode.ALBUM -> "相册"
            Mode.TRASH -> "垃圾箱"
            Mode.SETTINGS -> "设置"
        }
        content.animate()
            .alpha(0f)
            .translationY(8f)
            .setDuration(100L)
            .withEndAction {
                render()
                content.alpha = 0f
                content.translationY = -8f
                content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(100L)
                    .withEndAction { isTabSwitchAnimating = false }
                    .start()
            }
            .start()
    }

    private fun hasPhotoPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPhotoPermission() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        requestPermissions(arrayOf(permission), permissionRequest)
    }

    private fun refreshWithMediaLocationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_MEDIA_LOCATION), mediaLocationPermissionRequest)
        } else {
            refresh()
        }
    }

    private fun requestNextStartupPermission() {
        if (!startupPhotoRequested && !hasPhotoPermission()) {
            startupPhotoRequested = true
            requestPhotoPermission()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_MEDIA_LOCATION), mediaLocationPermissionRequest)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionRequest)
            return
        }
        finishStartupPermissionFlow()
    }

    private fun finishStartupPermissionFlow() {
        getPreferences(MODE_PRIVATE).edit()
            .putBoolean("startup_permissions_requested", true)
            .apply()
        startupPermissionFlow = false
        if (hasPhotoPermission()) refresh() else showMessage("AyaClean 需要照片访问权限")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == permissionRequest) {
            if (startupPermissionFlow) requestNextStartupPermission()
            else if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) refreshWithMediaLocationPermission()
            else showMessage("AyaClean 需要照片访问权限")
        } else if (requestCode == mediaLocationPermissionRequest) {
            if (startupPermissionFlow) requestNextStartupPermission() else refresh()
        }
        else if (requestCode == notificationPermissionRequest) {
            if (startupPermissionFlow) requestNextStartupPermission()
            else if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) maybeStartBackgroundCacheBuild()
        }
    }

    private fun refresh() {
        invalidateAlbumCache()
        if (!browseStateRestored) {
            browseStateRestored = true
            restoreBrowseState()
        } else {
            allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
                .filterNot { it.uri.toString() in trashStore.load() }
            photos = filteredCleanPhotos()
        }
        currentIndex = currentIndex.coerceIn(0, photos.size)
        renderCurrent()
        maybeStartBackgroundCacheBuild()
    }

    private fun restoreBrowseState() {
        val prefs = getPreferences(MODE_PRIVATE)
        val savedAlbumId = prefs.getString("browse_album_id", null)
        val savedPhotoUri = prefs.getString("browse_photo_uri", null)
        val trash = trashStore.load()

        if (savedAlbumId != null) {
            val savedAlbumPhotos = repository.queryImages(bucketId = savedAlbumId)
                .filterNot { it.uri.toString() in trash }
            if (savedAlbumPhotos.isNotEmpty()) {
                selectedAlbumId = savedAlbumId
                selectedAlbumName = savedAlbumPhotos.firstOrNull()?.bucketName
                    ?: prefs.getString("browse_album_name", "全部照片").orEmpty()
                allAlbumPhotos = savedAlbumPhotos
                photos = filteredCleanPhotos()
                currentIndex = savedPhotoUri?.let { uri ->
                    photos.indexOfFirst { it.uri.toString() == uri }.takeIf { it >= 0 }
                } ?: 0
                return
            }
            // 原相册已没有照片，回退到全部照片并定位最新一张。
            selectedAlbumId = null
            selectedAlbumName = "全部照片"
        }

        allAlbumPhotos = repository.queryImages(bucketId = null)
            .filterNot { it.uri.toString() in trash }
        selectedAlbumId = null
        selectedAlbumName = "全部照片"
        photos = filteredCleanPhotos()
        // The all-photos view has no bucket id, so restore the photo URI
        // independently instead of falling back to the newest photo.
        currentIndex = savedPhotoUri?.let { uri ->
            photos.indexOfFirst { it.uri.toString() == uri }.takeIf { it >= 0 }
        } ?: 0
    }

    private fun saveBrowseState() {
        val editor = getPreferences(MODE_PRIVATE).edit()
        if (selectedAlbumId == null) editor.remove("browse_album_id")
        else editor.putString("browse_album_id", selectedAlbumId)
        editor.putString("browse_album_name", selectedAlbumName)
        photos.getOrNull(currentIndex)?.let {
            editor.putString("browse_photo_uri", it.uri.toString())
        } ?: editor.remove("browse_photo_uri")
        editor.apply()
    }

    private fun invalidateAlbumCache() {
        albumHeaderTime = null
        albumDatePinned = false
        albumView = null
        albumGrid = null
        albumScroll = null
        albumRecycler = null
        albumAdapter = null
        albumItems.clear()
        albumPageAppending = false
        albumThumbnailQueue.clear()
        albumThumbnailPumpPosted = false
        albumTargetUri = null
        albumHighlightUri = null
        similarityAlbumTargetGroup = null
        similarityAlbumGroupsContainer = null
        similarityAlbumLoadedGroups = 0
        similarityAlbumLoading = false
        similarityAlbumRenderSession = 0
        albumSession++
    }

    private fun isBatteryOptimizationIgnored(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val powerManager = getSystemService(PowerManager::class.java) ?: return false
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun showBatteryOptimizationGuide() {
        MaterialAlertDialogBuilder(this)
            .setTitle("后台缓存提示")
            .setMessage("当前应用仍受到系统省电策略限制，后台缓存可能会暂停或延迟。建议在系统设置中关闭 AyaClean 的耗电行为控制。缓存构建仍会继续启用。")
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun maybeStartBackgroundCacheBuild(showCompletionToast: Boolean = false) {
        if (!getPreferences(MODE_PRIVATE).getBoolean("background_cache_enabled", false)) return
        if (showCompletionToast) cacheToastOnFinish = true
        if (similarityMode || !hasPhotoPermission()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestNotificationPermissionIfNeeded()
        if (getPreferences(MODE_PRIVATE).getBoolean("cache_build_active", false)) {
            syncCacheBuildProgress()
            cacheBuildRunning.set(true)
            cacheUiWasActive = true
            runOnUiThread { setCacheActionButtonsEnabled(false) }
            startCacheForegroundService()
            mediaStoreHandler.removeCallbacks(cacheUiSyncRunnable)
            mediaStoreHandler.post(cacheUiSyncRunnable)
            return
        }
        if (!cacheBuildRunning.compareAndSet(false, true)) return
        cacheBuildCancelled = false
        cacheBuildDone = 0
        cacheBuildTotal = 0
        cacheUiWasActive = true
        runOnUiThread { setCacheActionButtonsEnabled(false) }
        getPreferences(MODE_PRIVATE).edit().putBoolean("cache_build_active", true).apply()
        startCacheForegroundService()
        mediaStoreHandler.removeCallbacks(cacheUiSyncRunnable)
        mediaStoreHandler.post(cacheUiSyncRunnable)
    }

    private fun syncCacheBuildProgress() {
        val prefs = getPreferences(MODE_PRIVATE)
        cacheBuildDone = prefs.getInt("cache_build_done", 0).coerceAtLeast(0)
        cacheBuildTotal = prefs.getInt("cache_build_total", 0).coerceAtLeast(0)
    }

    private fun stopBackgroundCacheBuild() {
        cacheBuildCancelled = true
        cacheBuildRunning.set(false)
        getPreferences(MODE_PRIVATE).edit()
            .remove("cache_build_active")
            .remove("cache_build_total")
            .remove("cache_build_done")
            .apply()
        cacheBuildDone = 0
        cacheBuildTotal = 0
        mediaStoreHandler.removeCallbacks(cacheUiSyncRunnable)
        cancelCacheNotification()
        stopCacheForegroundService()
        setCacheActionButtonsEnabled(true)
    }

    private fun startCacheForegroundService() {
        val intent = Intent(this, CacheBuildForegroundService::class.java)
            .setAction(CacheBuildForegroundService.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopCacheForegroundService() {
        stopService(Intent(this, CacheBuildForegroundService::class.java).setAction(CacheBuildForegroundService.ACTION_STOP))
    }

    private fun ensureCacheNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    cacheNotificationChannel,
                    "后台缓存构建",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "AyaClean 后台生成照片相似检测缓存" }
            )
        }
    }

    private fun cleanupLegacyCacheNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        listOf("qcleaner_cache_build", "qcleaner_cache_build_v2")
            .filter { it != cacheNotificationChannel }
            .forEach(manager::deleteNotificationChannel)
    }

    private fun updateCacheNotification(done: Int, total: Int, force: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val now = System.currentTimeMillis()
        if (!force && done < total && now - cacheLastPublishedAt < 300L) return
        cacheLastPublishedAt = now
        ensureCacheNotificationChannel()
        val percent = (done * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)
        val notification = NotificationCompat.Builder(this, cacheNotificationChannel)
            .setSmallIcon(R.drawable.ic_similarity)
            .setContentTitle("AyaClean 正在构建缓存")
            .setContentText("$done/${total}张 $percent%")
            .setProgress(total, done, false)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        cacheBuildDone = done
        cacheBuildTotal = total
        getPreferences(MODE_PRIVATE).edit()
            .putBoolean("cache_build_active", true)
            .putInt("cache_build_done", done)
            .putInt("cache_build_total", total)
            .apply()
        NotificationManagerCompat.from(this).notify(cacheNotificationId, notification)
        runOnUiThread { updateCacheProgressUi() }
    }

    private fun cancelCacheNotification() {
        NotificationManagerCompat.from(this).cancel(cacheNotificationId)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionRequest)
        }
    }

    private fun renderCurrent() {
        when (mode) {
            Mode.CLEAN -> renderClean()
            Mode.ALBUM -> renderAlbum()
            Mode.TRASH -> renderTrash()
            Mode.SETTINGS -> renderSettings()
        }
    }

    private fun renderClean() {
        albumSelectionMode = false
        selectedAlbumUris.clear()
        bottomNavigation.visibility = View.VISIBLE
        content.setPadding(
            (24 * resources.displayMetrics.density).toInt(), 0,
            (24 * resources.displayMetrics.density).toInt(), 0
        )
        val oldContent = if (preserveCleanPage && mode == Mode.CLEAN) content.getChildAt(0) else null
        preserveCleanPage = false
        mode = Mode.CLEAN
        scheduleExifDateEnrichment()
        photos.getOrNull(currentIndex)?.let { current ->
            albumHighlightUri = current.uri.toString()
        }
        saveBrowseState()
        bottomNavigation.menu.findItem(R.id.nav_clean).isChecked = true
        title.text = if (similarityMode || similarityDetectionRunning) "相似照片检测" else getString(R.string.app_name)
        monthHeader.visibility = View.VISIBLE
        monthHeader.isEnabled = !similarityMode && !similarityDetectionRunning
        monthArrow.visibility = if (similarityMode || similarityDetectionRunning) View.GONE else View.VISIBLE
        similarityButton.visibility = if (similarityDetectionRunning) View.GONE else View.VISIBLE
        if (similarityDetectionRunning) {
            subtitle.text = "正在计算相似照片 ${similarityDetectionProgress}%"
        }
        monthArrow.rotation = if (monthPickerExpanded) 90f else 0f
        configureHeaderAction(calendar = false)
        findViewById<MaterialButton>(R.id.hint_button).visibility = View.VISIBLE
        headerLoading.visibility = View.GONE
        if (oldContent == null) content.removeAllViews()
        val previousSimilarityGroup = similaritySession?.groupIndex
        syncSimilarityPosition()
        subtitle.text = cleanProgressText()

        if (currentIndex >= photos.size) {
            content.removeAllViews()
            if ((lastAction != null && lastAction!!.oldIndex >= photos.size) || completionLastPhoto != null) {
                addCompletion(completionLastPhoto ?: lastAction!!.item)
            } else {
                addEmpty("清理完成", "没有更多待处理照片了")
            }
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.view_clean, content, false)
        val item = photos[currentIndex]
        if (similarityMode) {
            bindSimilarityStrip(
                view,
                animateGroup = oldContent != null && previousSimilarityGroup != similaritySession?.groupIndex
            )
        }
        updateAlbumSelectionLayout()
        val stack = view.findViewById<FrameLayout>(R.id.photo_stack)
        val previousCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val currentCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val nextCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val previous = photos.getOrNull(currentIndex - 1)
        val next = photos.getOrNull(currentIndex + 1)
        listOfNotNull(previous, item, next).forEach(::cacheExifOrientation)
        val previousImage = previousCard.findViewById<ImageView>(R.id.photo_image)
        val currentImage = currentCard.findViewById<ImageView>(R.id.photo_image)
        val nextImage = nextCard.findViewById<ImageView>(R.id.photo_image)
        previous?.let { fullImageCache.get(it.uri.toString())?.let(previousImage::setImageBitmap) }
        next?.let { fullImageCache.get(it.uri.toString())?.let(nextImage::setImageBitmap) }
        // 所有卡片先隐藏，等待比例、圆角容器尺寸和离屏位置初始化完成后再显示，避免出现矩形闪帧。
        previousCard.visibility = View.INVISIBLE
        nextCard.visibility = View.INVISIBLE
        currentCard.visibility = View.INVISIBLE
        stack.addView(previousCard)
        stack.addView(nextCard)
        stack.addView(currentCard)
        stack.post {
            fitCardToPhoto(previousCard, previous, stack)
            fitCardToPhoto(currentCard, item, stack)
            fitCardToPhoto(nextCard, next, stack)
            stack.post {
                previousCard.translationX = -stack.width.toFloat()
                nextCard.translationX = stack.width.toFloat()
                currentCard.visibility = View.VISIBLE
                previousCard.visibility = if (previous == null) View.INVISIBLE else View.VISIBLE
                nextCard.visibility = if (next == null) View.INVISIBLE else View.VISIBLE
                previous?.let { loadFullImageAsync(previousImage, it, previousCard.width, previousCard.height) }
                loadFullImageAsync(currentImage, item, currentCard.width, currentCard.height)
                next?.let { loadFullImageAsync(nextImage, it, nextCard.width, nextCard.height) }
                if (oldContent != null) {
                    revealCleanPage(view, currentImage, item, oldContent)
                } else {
                    view.visibility = View.VISIBLE
                }
            }
        }
        val moveCurrentButton = view.findViewById<MaterialButton>(R.id.move_current_button)
        val previousButton = view.findViewById<MaterialButton>(R.id.previous_button)
        val trashCurrentButton = view.findViewById<MaterialButton>(R.id.trash_current_button)
        val shareButton = view.findViewById<MaterialButton>(R.id.share_button)
        val nextButton = view.findViewById<MaterialButton>(R.id.next_button)
        listOf(previousButton, trashCurrentButton, shareButton, moveCurrentButton, nextButton)
            .forEach(::installCleanButtonFeedback)
        previousButton.isEnabled = previous != null
        nextButton.isEnabled = true
        trashCurrentButton.isEnabled = true
        moveCurrentButton.isEnabled = true
        moveCurrentButton.setOnClickListener { showMoveAlbumPicker(listOf(item)) }
        trashCurrentButton.setOnClickListener {
            if (!isAnimating) animateSwipe(currentCard, Swipe.UP) { moveToTrash(item) }
        }
        shareButton.setOnClickListener { sharePhoto(item) }
        previousButton.setOnClickListener {
            if (isAnimating) return@setOnClickListener
            if (previous != null && imageReady(previousImage, previous)) {
                val duration = horizontalButtonAnimationDuration()
                animateHorizontalSwipe(currentCard, previousCard, Swipe.RIGHT, stack.width, duration) {
                    preserveCleanPage = true; currentIndex--; renderClean()
                }
            } else if (previous != null) showToast("上一张图片正在加载")
        }
        nextButton.setOnClickListener {
            if (isAnimating) return@setOnClickListener
            if (next != null && imageReady(nextImage, next)) {
                val duration = horizontalButtonAnimationDuration()
                animateHorizontalSwipe(currentCard, nextCard, Swipe.LEFT, stack.width, duration) {
                    preserveCleanPage = true; currentIndex++; renderClean()
                }
            } else if (next != null) showToast("下一张图片正在加载")
            else if (currentIndex == photos.lastIndex) {
                completeFromLast(item, currentCard)
            }
        }

        currentCard.setOnTouchListener { _, event ->
            if (isAnimating) return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    downX = event.rawX
                    currentCard.animate().cancel()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - downX
                    val deltaY = event.rawY - downY
                    if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX)) {
                        currentCard.translationY = deltaY.coerceAtMost(0f)
                        previousCard.translationX = -stack.width.toFloat()
                        nextCard.translationX = stack.width.toFloat()
                    } else if (deltaX < 0f && next != null && imageReady(nextImage, next)) {
                        currentCard.translationX = deltaX
                        nextCard.translationX = stack.width + deltaX
                    } else if (deltaX > 0f && previous != null && imageReady(previousImage, previous)) {
                        currentCard.translationX = deltaX
                        previousCard.translationX = -stack.width + deltaX
                    } else {
                        currentCard.translationX = deltaX
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val deltaX = event.rawX - downX
                    val deltaY = event.rawY - downY
                    if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) && deltaY < -100f) {
                        animateSwipe(currentCard, Swipe.UP) { moveToTrash(item) }
                    } else if (kotlin.math.abs(deltaX) > 100f) {
                        if (currentIndex == photos.lastIndex && deltaX < 0f && previous != null && imageReady(previousImage, previous)) {
                            // 最后一张左划返回上一张，避免被完成分支拦截。
                            animateHorizontalSwipe(currentCard, previousCard, Swipe.LEFT, stack.width) { preserveCleanPage = true; currentIndex--; renderClean() }
                        } else if (deltaX < 0f && currentIndex < photos.lastIndex && next != null && imageReady(nextImage, next)) {
                            animateHorizontalSwipe(currentCard, nextCard, Swipe.LEFT, stack.width) { preserveCleanPage = true; currentIndex++; renderClean() }
                        } else if (deltaX > 0f && currentIndex > 0 && previous != null && imageReady(previousImage, previous)) {
                            animateHorizontalSwipe(currentCard, previousCard, Swipe.RIGHT, stack.width) { preserveCleanPage = true; currentIndex--; renderClean() }
                        } else if (currentIndex == photos.lastIndex && deltaX > 0f) {
                            // 最后一张向右划才表示完成；向左划仍然返回上一张。
                            completeFromLast(item, currentCard)
                        } else if ((deltaX < 0f && next != null) || (deltaX > 0f && previous != null)) {
                            showToast("相邻图片正在加载")
                            currentCard.animate().translationX(0f).translationY(0f).setDuration(90L).start()
                            previousCard.animate().translationX(-stack.width.toFloat()).setDuration(90L).start()
                            nextCard.animate().translationX(stack.width.toFloat()).setDuration(90L).start()
                        } else {
                            bounce(currentCard, if (deltaX < 0f) Swipe.LEFT else Swipe.RIGHT)
                        }
                    } else {
                        if (kotlin.math.abs(deltaX) < 24f && kotlin.math.abs(deltaY) < 24f) showPreview(item)
                        currentCard.animate().translationX(0f).translationY(0f).setDuration(90L).start()
                        previousCard.animate().translationX(-stack.width.toFloat()).setDuration(90L).start()
                        nextCard.animate().translationX(stack.width.toFloat()).setDuration(90L).start()
                    }
                    true
                }
                else -> true
            }
        }
        if (oldContent != null) view.visibility = View.INVISIBLE
        content.addView(view)
    }

    private fun installCleanButtonFeedback(button: MaterialButton) {
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    animateCleanButtonColor(button, getColor(R.color.qcleaner_accent), 70L)
                    view.animate()
                        .scaleX(0.94f)
                        .scaleY(0.94f)
                        .setDuration(70L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animateCleanButtonColor(button, Color.WHITE, 150L)
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(150L)
                        .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f))
                        .start()
                }
            }
            false
        }
    }

    private fun animateCleanButtonColor(button: MaterialButton, target: Int, duration: Long) {
        val start = button.currentTextColor
        ValueAnimator.ofObject(ArgbEvaluator(), start, target).apply {
            this.duration = duration
            addUpdateListener { animator ->
                val color = animator.animatedValue as Int
                button.setTextColor(color)
                button.strokeColor = ColorStateList.valueOf(color)
                button.iconTint = ColorStateList.valueOf(color)
            }
            start()
        }
    }

    private fun showSimilarityConfig() {
        val prefs = getPreferences(MODE_PRIVATE)
        val savedTimeEnabled = prefs.getBoolean("similar_time_enabled", true)
        val timeOptions = intArrayOf(1, 5, 10, 30, 60, 360, 720, 1440, 10080)
        val timeLabels = arrayOf("1min", "5min", "10min", "30min", "1h", "6h", "12h", "24h", "7d")
        val savedTimeMinutes = prefs.getInt("similar_time_minutes", 5)
        val savedPlaceEnabled = prefs.getBoolean("similar_place_enabled", true)
        val savedAllowMissingLocation = prefs.getBoolean("similar_allow_missing_location", true)
        val placeOptions = intArrayOf(10, 50, 100, 500, 1000, 5000, 10000)
        val placeLabels = arrayOf("10m", "50m", "100m", "500m", "1km", "5km", "10km")
        val savedPlaceMeters = prefs.getInt("similar_place_meters", 50)
        val savedThreshold = prefs.getInt("similar_threshold", 90).coerceIn(50, 95)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
        }
        val accent = getColor(R.color.qcleaner_accent)
        val timeSwitch = android.widget.Switch(this).apply {
            text = "启用时间范围检测"
            isChecked = savedTimeEnabled
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, 0x6678A0A0.toInt())
            )
        }
        fun nearestIndex(values: IntArray, value: Int): Int = values.indices.minByOrNull {
            kotlin.math.abs(values[it] - value)
        } ?: 0
        val initialTimeIndex = nearestIndex(timeOptions, savedTimeMinutes)
        val initialPlaceIndex = nearestIndex(placeOptions, savedPlaceMeters)
        val timeValue = TextView(this).apply { text = "时间范围：${timeLabels[initialTimeIndex]}"; setTextColor(Color.WHITE) }
        val timeSeek = android.widget.SeekBar(this).apply {
            max = timeOptions.lastIndex
            progress = initialTimeIndex
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    timeValue.text = "时间范围：${timeLabels[value.coerceIn(timeLabels.indices)]}"
                }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
            })
        }
        val placeSwitch = android.widget.Switch(this).apply {
            text = "启用地点范围检测"
            isChecked = savedPlaceEnabled
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, 0x6678A0A0.toInt())
            )
        }
        val missingLocationSwitch = android.widget.Switch(this).apply {
            text = "无 GPS 照片仍参与检测"
            isChecked = savedAllowMissingLocation
            isEnabled = savedPlaceEnabled
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, 0x6678A0A0.toInt())
            )
        }
        placeSwitch.setOnCheckedChangeListener { _, enabled -> missingLocationSwitch.isEnabled = enabled }
        val placeValue = TextView(this).apply { text = "地点范围：${placeLabels[initialPlaceIndex]}"; setTextColor(Color.WHITE) }
        val placeSeek = android.widget.SeekBar(this).apply {
            max = placeOptions.lastIndex
            progress = initialPlaceIndex
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    placeValue.text = "地点范围：${placeLabels[value.coerceIn(placeLabels.indices)]}"
                }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
            })
        }
        val thresholdValue = TextView(this).apply { text = "相似度阈值：$savedThreshold%"; setTextColor(Color.WHITE) }
        val thresholdSeek = android.widget.SeekBar(this).apply {
            max = 45
            progress = savedThreshold - 50
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) { thresholdValue.text = "相似度阈值：${50 + value}%" }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
            })
        }
        fun addSpaced(view: View, top: Int = 10) {
            box.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (top * resources.displayMetrics.density).toInt() })
        }
        fun indent(view: View) {
            val inset = (24 * resources.displayMetrics.density).toInt()
            view.setPadding(inset, view.paddingTop, view.paddingRight, view.paddingBottom)
        }
        listOf(timeValue, timeSeek, placeValue, placeSeek, missingLocationSwitch).forEach(::indent)
        addSpaced(timeSwitch, 4); addSpaced(timeValue, 8); addSpaced(timeSeek, 2)
        addSpaced(placeSwitch, 18); addSpaced(placeValue, 8); addSpaced(placeSeek, 2)
        addSpaced(missingLocationSwitch, 8)
        addSpaced(thresholdValue, 18); addSpaced(thresholdSeek, 2)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("相似照片检测")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始计算") { _, _ ->
                prefs.edit()
                    .putBoolean("similar_time_enabled", timeSwitch.isChecked)
                    .putInt("similar_time_minutes", timeOptions[timeSeek.progress.coerceIn(timeOptions.indices)])
                    .putBoolean("similar_place_enabled", placeSwitch.isChecked)
                    .putInt("similar_place_meters", placeOptions[placeSeek.progress.coerceIn(placeOptions.indices)])
                    .putBoolean("similar_allow_missing_location", missingLocationSwitch.isChecked)
                    .apply()
                startSimilarityDetection(
                    if (timeSwitch.isChecked) timeOptions[timeSeek.progress.coerceIn(timeOptions.indices)] else 0,
                    if (placeSwitch.isChecked) placeOptions[placeSeek.progress.coerceIn(placeOptions.indices)] else 0,
                    50 + thresholdSeek.progress,
                    missingLocationSwitch.isChecked
                )
            }
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setTextColor(accent)
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setTextColor(accent)
    }

    private fun startSimilarityDetection(
        timeMinutes: Int,
        distanceMeters: Int,
        threshold: Int,
        allowMissingLocation: Boolean = true
    ) {
        stopBackgroundCacheBuild()
        val source = filteredCleanPhotos()
        if (source.size < 2) {
            showToast("当前范围内照片不足")
            return
        }
        headerLoading.visibility = View.VISIBLE
        similarityButton.visibility = View.GONE
        monthHeader.isEnabled = false
        monthArrow.visibility = View.GONE
        similarityDetectionRunning = true
        similarityDetectionProgress = 0
        title.text = "相似照片检测"
        subtitle.text = "正在计算相似照片 0%"
        similarityExecutor.execute {
            val groups = SimilarityDetector(this).detect(source, timeMinutes, distanceMeters, threshold, allowMissingLocation) { progress ->
                similarityDetectionProgress = progress
                runOnUiThread {
                    if (mode == Mode.CLEAN && similarityDetectionRunning) {
                        subtitle.text = "正在计算相似照片 $progress%"
                    }
                }
            }
                runOnUiThread {
                    similarityDetectionRunning = false
                    headerLoading.visibility = View.GONE
                    similarityButton.visibility = View.VISIBLE
                    monthHeader.isEnabled = true
                    val detectionSourceCount = source.size
                    if (groups.isEmpty()) {
                    monthHeader.isEnabled = true
                    monthArrow.visibility = View.VISIBLE
                    title.text = getString(R.string.app_name)
                    subtitle.text = cleanProgressText()
                    showSimilarityResultDialog(detectionSourceCount, groups, timeMinutes, distanceMeters, threshold)
                    } else {
                        similaritySession = SimilarDetectionSession(selectedAlbumId, cleanMonth, timeMinutes, distanceMeters, threshold, groups.toMutableList(), allowMissingLocation)
                        similarityMode = true
                        photos = groups.flatMap { group -> group.photos.map { it.item } }
                        currentIndex = 0
                        completionLastPhoto = null
                        // 检测完成后不能复用普通模式的相册网格，必须重建分组相册。
                        invalidateAlbumCache()
                        similarityButton.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        similarityButton.iconTint = ColorStateList.valueOf(getColor(R.color.qcleaner_accent))
                        renderClean()
                        showSimilarityResultDialog(detectionSourceCount, groups, timeMinutes, distanceMeters, threshold)
                    }
                    maybeStartBackgroundCacheBuild()
                }
        }
    }

    private fun showSimilarityResultDialog(
        sourceCount: Int,
        groups: List<SimilarPhotoGroup>,
        timeMinutes: Int,
        distanceMeters: Int,
        threshold: Int
    ) {
        val matchedPhotoCount = groups.sumOf { it.photos.size }
        val message = buildString {
            append("扫描照片：${sourceCount} 张\n")
            append("相似组数：${groups.size} 组\n")
            append("匹配照片：${matchedPhotoCount} 张\n")
            append("\n匹配条件\n")
            if (timeMinutes > 0) append("时间范围：${formatTimeRange(timeMinutes)}\n")
            if (distanceMeters > 0) append("地点范围：${formatDistanceRange(distanceMeters)}\n")
            append("相似阈值：${threshold}%")
            if (groups.isEmpty()) append("\n\n未找到满足条件的相似照片")
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("检测完成")
            .setMessage(message)
            .setPositiveButton("知道了", null)
            .create().also { dialog ->
                dialog.show()
                tintMaterialDialogButtons(dialog)
            }
    }

    private fun formatTimeRange(minutes: Int): String = when {
        minutes % (24 * 60) == 0 && minutes >= 24 * 60 -> "${minutes / (24 * 60)}d"
        minutes % 60 == 0 && minutes >= 60 -> "${minutes / 60}h"
        else -> "${minutes}min"
    }

    private fun formatDistanceRange(meters: Int): String = if (meters >= 1000 && meters % 1000 == 0) {
        "${meters / 1000}km"
    } else {
        "${meters}m"
    }

    private fun filteredCleanPhotos(): List<MediaItem> {
        if (similarityMode) return similaritySession?.groups?.flatMap { group -> group.photos.map { it.item } }.orEmpty()
        if (cleanYear == null && cleanMonth == null) return allAlbumPhotos
        return allAlbumPhotos.filter { item ->
            val calendar = Calendar.getInstance().apply { timeInMillis = item.dateTaken }
            calendar.get(Calendar.YEAR) == cleanYear &&
                (cleanMonth == null || calendar.get(Calendar.MONTH) == cleanMonth!!.second)
        }
    }

    private fun showCleanMonthPicker() {
        val months = allAlbumPhotos
            .filter { it.dateTaken >= 946684800000L }
            .map {
                Calendar.getInstance().apply { timeInMillis = it.dateTaken }
                    .let { calendar -> calendar.get(Calendar.YEAR) to calendar.get(Calendar.MONTH) }
            }
            .distinct()
            .sortedWith(compareByDescending<Pair<Int, Int>> { it.first }.thenByDescending { it.second })
        if (months.isEmpty()) {
            monthPickerExpanded = false
            animateMonthArrow(false)
            subtitle.text = cleanProgressText()
            showToast("当前相册没有可用日期")
            return
        }
        val years = months.map { it.first }.distinct().sortedDescending()
        val yearLabels = listOf("全部照片") + years.map { "${it}年" }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("选择年份")
            .setItems(yearLabels.toTypedArray()) { _, which ->
                if (which == 0) {
                    applyCleanMonthSelection(null, null)
                } else {
                    showYearMonthPicker(years[which - 1], months)
                }
            }
            .create()
        dialog.setOnDismissListener {
            monthPickerExpanded = false
            animateMonthArrow(false)
            if (mode == Mode.CLEAN) subtitle.text = cleanProgressText()
        }
        dialog.show()
        tintMaterialDialogButtons(dialog)
    }

    private fun showYearMonthPicker(year: Int, months: List<Pair<Int, Int>>) {
        val yearMonths = months
            .filter { it.first == year }
            .sortedByDescending { it.second }
        val values = listOf<Pair<Int, Int>?>(null) + yearMonths
        val labels = listOf("${year}年全部") + yearMonths.map { "${it.first}年${it.second + 1}月" }
        MaterialAlertDialogBuilder(this)
            .setTitle("选择月份")
            .setItems(labels.toTypedArray()) { _, which ->
                val selected = values[which]
                applyCleanMonthSelection(selected?.let { year to it.second }, year)
            }
            .setNegativeButton("返回") { _, _ -> showCleanMonthPicker() }
            .setOnDismissListener {
                if (mode == Mode.CLEAN) subtitle.text = cleanProgressText()
            }
            .create().also { dialog ->
                dialog.show()
                tintMaterialDialogButtons(dialog)
            }
    }

    private fun applyCleanMonthSelection(selection: Pair<Int, Int>?, yearFilter: Int? = selection?.first) {
        val currentUri = albumHighlightUri?.let { android.net.Uri.parse(it) }
            ?: photos.getOrNull(currentIndex)?.uri
        cleanYear = yearFilter
        cleanMonth = selection
        photos = filteredCleanPhotos()
        invalidateAlbumCache()
        completionLastPhoto = null
        monthPickerExpanded = false
        animateMonthArrow(false)
        currentIndex = currentUri?.let { uri -> photos.indexOfFirst { it.uri == uri } }
            ?.takeIf { it >= 0 } ?: 0
        lastAction = null
        renderClean()
    }

    private fun cleanProgressText(): String {
        if (similarityMode) {
            val session = similaritySession
            if (session != null && session.groups.isNotEmpty()) {
                val group = session.groups.getOrNull(session.groupIndex)
                val scope = when {
                    cleanMonth != null -> "${cleanMonth!!.first}年${cleanMonth!!.second + 1}月"
                    cleanYear != null -> "${cleanYear}年全部"
                    else -> "全部照片"
                }
                return "$scope 第${session.groupIndex + 1}/${session.groups.size}组 第${session.photoIndex + 1}/${group?.photos?.size ?: 0}张"
            }
        }
        val label = when {
            cleanMonth != null -> "${cleanMonth!!.first}年${cleanMonth!!.second + 1}月"
            cleanYear != null -> "${cleanYear}年全部"
            else -> "全部照片"
        }
        return "$label ${progressText()}"
    }

    private fun syncSimilarityPosition() {
        val session = similaritySession ?: return
        if (session.groups.isEmpty() || photos.isEmpty()) return
        val target = photos.getOrNull(currentIndex) ?: return
        session.groups.forEachIndexed { groupIndex, group ->
            val photoIndex = group.photos.indexOfFirst { it.item.uri == target.uri }
            if (photoIndex >= 0) {
                session.groupIndex = groupIndex
                session.photoIndex = photoIndex
                return
            }
        }
    }

    private fun bindSimilarityStrip(view: View, animateGroup: Boolean = false) {
        val session = similaritySession ?: return
        val group = session.groups.getOrNull(session.groupIndex) ?: return
        val score = view.findViewById<TextView>(R.id.similarity_score)
        val strip = view.findViewById<LinearLayout>(R.id.similarity_thumbnails)
        val stripContainer = view.findViewById<FrameLayout>(R.id.similarity_strip_container)
        val scroll = view.findViewById<android.widget.HorizontalScrollView>(R.id.similarity_thumbnails_scroll)
        score.visibility = View.VISIBLE
        scroll.visibility = View.VISIBLE
        if (animateGroup) {
            score.alpha = 0f
            score.translationY = 8f
            scroll.alpha = 0f
            scroll.translationY = 8f
            view.post {
                score.animate().alpha(1f).translationY(0f).setDuration(180L)
                    .setInterpolator(DecelerateInterpolator(1.3f)).start()
                scroll.animate().alpha(1f).translationY(0f).setDuration(180L)
                    .setInterpolator(DecelerateInterpolator(1.3f)).start()
            }
        }
        score.text = if (group.photos.getOrNull(session.photoIndex)?.item?.uri?.toString() == group.baselineUri) {
            "基准照片"
        } else {
            "相似度 ${group.photos.getOrNull(session.photoIndex)?.similarity ?: 0}%"
        }
        strip.removeAllViews()
        val size = (resources.displayMetrics.density * 56).toInt()
        group.photos.forEachIndexed { index, similar ->
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = (resources.displayMetrics.density * 3).toInt()
                    marginEnd = (resources.displayMetrics.density * 3).toInt()
                }
                radius = 0f
                strokeWidth = 1
                strokeColor = Color.WHITE
                setCardBackgroundColor(Color.BLACK)
                setOnClickListener {
                    session.groupIndex = session.groupIndex
                    session.photoIndex = index
                    currentIndex = photos.indexOfFirst { it.uri == similar.item.uri }.coerceAtLeast(0)
                    renderClean()
                }
            }
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "相似照片" }
            card.addView(image, FrameLayout.LayoutParams(-1, -1))
            strip.addView(card)
            loadThumbnailAsync(image, similar.item, size, size)
        }
        strip.post {
            val margin = (resources.displayMetrics.density * 3).toInt()
            val desiredWidth = group.photos.size * (size + margin * 2)
            strip.layoutParams = strip.layoutParams.apply {
                width = if (desiredWidth < scroll.width) scroll.width else android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            }
            strip.gravity = android.view.Gravity.CENTER
            strip.requestLayout()
            stripContainer.post {
                val selected = strip.getChildAt(session.photoIndex)
                if (selected != null) {
                    val selectedLocation = IntArray(2)
                    val containerLocation = IntArray(2)
                    selected.getLocationOnScreen(selectedLocation)
                    stripContainer.getLocationOnScreen(containerLocation)
                    val targetX = (selectedLocation[0] - containerLocation[0]).toFloat()
                    val targetY = selectedLocation[1] - containerLocation[1]
                    val indicator = MaterialCardView(this).apply {
                        layoutParams = FrameLayout.LayoutParams(selected.width, selected.height).apply {
                            leftMargin = 0
                            topMargin = targetY
                        }
                        radius = 0f
                        strokeWidth = (resources.displayMetrics.density * 2).toInt()
                        strokeColor = Color.rgb(255, 112, 112)
                        setCardBackgroundColor(Color.TRANSPARENT)
                        isClickable = false
                        isFocusable = false
                    }
                    stripContainer.addView(indicator)
                    val startX = similarityIndicatorX ?: targetX
                    indicator.translationX = startX
                    indicator.animate()
                        .translationX(targetX)
                        .setDuration(220L)
                        .setInterpolator(android.view.animation.PathInterpolator(0.2f, 0.8f, 0.2f, 1f))
                        .start()
                    similarityIndicatorX = targetX
                    scroll.smoothScrollTo((selected.left - scroll.width / 2 + selected.width / 2).coerceAtLeast(0), 0)
                }
            }
        }
    }

    private fun animateMonthArrow(expanded: Boolean) {
        monthArrow.animate()
            .rotation(if (expanded) 90f else 0f)
            .setDuration(200L)
            .start()
    }

    private fun albumDateBounds(): Pair<Long, Long>? {
        val year = cleanYear
        val selected = cleanMonth
        if (selected == null && year == null) return null
        val start = Calendar.getInstance().apply {
            clear()
            set(year ?: selected!!.first, selected?.second ?: Calendar.JANUARY, 1, 0, 0, 0)
        }.timeInMillis
        val end = Calendar.getInstance().apply {
            clear()
            if (selected != null) set(selected.first, selected.second + 1, 1, 0, 0, 0)
            else set(year!! + 1, Calendar.JANUARY, 1, 0, 0, 0)
            add(Calendar.MILLISECOND, -1)
        }.timeInMillis
        return start to end
    }

    private fun isDateInMonth(timeInMillis: Long, month: Pair<Int, Int>): Boolean {
        val calendar = Calendar.getInstance().also { it.timeInMillis = timeInMillis }
        return calendar.get(Calendar.YEAR) == month.first && calendar.get(Calendar.MONTH) == month.second
    }

    private fun addCompletion(@Suppress("UNUSED_PARAMETER") item: MediaItem) {
        val frame = FrameLayout(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
        }
        val check = TextView(this).apply {
            text = "✓"
            setTextColor(Color.WHITE)
            textSize = 64f
            gravity = android.view.Gravity.CENTER
        }
        val titleView = TextView(this).apply {
            text = "完成！"
            setTextColor(Color.WHITE)
            textSize = 24f
            gravity = android.view.Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }
        val subtitleView = TextView(this).apply {
            text = "照片清理完毕"
            setTextColor(0xFFB9BBC3.toInt())
            textSize = 16f
            gravity = android.view.Gravity.CENTER
            setPadding(0, 16, 0, 0)
        }
        val back = MaterialButton(this).apply {
            text = "返回"
            setOnClickListener { returnFromCompletion() }
        }
        layout.addView(check)
        layout.addView(titleView)
        layout.addView(subtitleView)
        frame.addView(layout, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.CENTER
        ))
        frame.addView(back, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = (20 * resources.displayMetrics.density).toInt() })
        content.addView(frame, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun completeFromLast(item: MediaItem, source: View) {
        if (isAnimating) return
        isAnimating = true
        source.animate()
            .translationX(-source.width.toFloat().coerceAtLeast(1f))
            .alpha(0f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .withEndAction {
                source.translationX = 0f
                source.alpha = 1f
                completionLastPhoto = item
                currentIndex = photos.size
                isAnimating = false
                renderClean()
                content.alpha = 0f
                content.translationY = 12f
                content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200L)
                    .setInterpolator(DecelerateInterpolator(1.4f))
                    .start()
            }
            .start()
    }

    private fun returnFromCompletion() {
        completionLastPhoto?.let { item ->
            animateCompletionReturn {
                currentIndex = photos.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
                completionLastPhoto = null
                renderClean()
            }
            return
        }
        // 普通清理中最后一张照片加入垃圾箱后，返回只显示空状态，
        // 不能把已加入垃圾箱的照片误当成撤回操作。
        animateCompletionReturn {
            lastAction = null
            completionLastPhoto = null
            currentIndex = photos.size
            renderClean()
        }
    }

    private fun animateCompletionReturn(onComplete: () -> Unit) {
        if (isAnimating) return
        isAnimating = true
        content.animate()
            .alpha(0f)
            .translationY(-12f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .withEndAction {
                onComplete()
                content.alpha = 0f
                content.translationY = 12f
                content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200L)
                    .setInterpolator(DecelerateInterpolator(1.4f))
                    .withEndAction { isAnimating = false }
                    .start()
            }
            .start()
    }

    private fun configureHeaderAction(calendar: Boolean) {
        val button = findViewById<MaterialButton>(R.id.hint_button)
        button.visibility = View.VISIBLE
        if (calendar) {
            button.layoutParams = button.layoutParams.apply {
                width = (23 * 1.25f * resources.displayMetrics.density).toInt()
                height = (23 * 1.25f * resources.displayMetrics.density).toInt()
            }
            button.text = ""
            button.setTextColor(Color.TRANSPARENT)
            button.icon = getDrawable(R.drawable.ic_calendar)
            button.iconSize = (20 * 1.25f * resources.displayMetrics.density).toInt()
            button.iconTint = ColorStateList.valueOf(Color.WHITE)
            button.strokeWidth = 0
            button.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            button.contentDescription = "按日期定位"
        } else {
            button.layoutParams = button.layoutParams.apply {
                width = (23 * resources.displayMetrics.density).toInt()
                height = (23 * resources.displayMetrics.density).toInt()
            }
            button.icon = null
            button.text = "i"
            button.setTextColor(Color.WHITE)
            button.strokeWidth = (3 * resources.displayMetrics.density).toInt()
            button.backgroundTintList = ColorStateList.valueOf(Color.BLACK)
            button.contentDescription = "操作提示"
        }
    }

    private fun showAlbumDatePicker() {
        val zone = ZoneId.systemDefault()
        val trash = trashStore.load()
        val current = photos.getOrNull(currentIndex)?.uri
        val dates = sortedMapOf<YearMonth, MutableMap<Int, Long>>()
        var initial: java.time.LocalDate? = null
        for (photo in allAlbumPhotos) {
            if (photo.dateTaken < 946684800000L || photo.uri.toString() in trash) continue
            val day = Instant.ofEpochMilli(photo.dateTaken).atZone(zone).toLocalDate()
            dates.getOrPut(YearMonth.from(day)) { mutableMapOf() }
                .putIfAbsent(day.dayOfMonth, photo.dateTaken)
            if (photo.uri == current) initial = day
        }
        if (dates.isEmpty()) {
            showToast("当前相册没有可用日期")
            return
        }
        val months = dates.keys.toList()
        val years = months.map { it.year }.distinct()
        val shown = albumHeaderTime?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val selected = shown?.takeIf { dates[YearMonth.from(it)]?.containsKey(it.dayOfMonth) == true }
            ?: initial ?: months.last().let { it.atDay(dates.getValue(it).keys.max()) }
        var month = YearMonth.from(selected)
        val accent = getColor(R.color.qcleaner_accent)
        val muted = android.graphics.Color.rgb(116, 116, 123)
        fun pixels(dp: Int) = (dp * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pixels(10), pixels(16), pixels(10), 0)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("取消", null).create()

        fun row() = LinearLayout(this).also { panel.addView(it) }
        fun LinearLayout.cell(label: String, weight: Float = 1f, size: Float = 16f) =
            TextView(context).also {
                it.text = label
                it.textSize = size
                it.gravity = android.view.Gravity.CENTER
                it.setTextColor(muted)
                it.isEnabled = false
                addView(it, LinearLayout.LayoutParams(0, pixels(44), weight))
            }
        fun TextView.action(color: Int, block: () -> Unit) {
            isEnabled = true
            isFocusable = true
            setTextColor(color)
            setBackgroundResource(android.R.drawable.list_selector_background)
            setOnClickListener { block() }
        }
        fun render() {
            panel.removeAllViews()
            val index = months.indexOf(month)
            val yearIndex = years.indexOf(month.year)
            fun inYear(year: Int?) = months.filter { it.year == year }
                .minByOrNull { kotlin.math.abs(it.monthValue - month.monthValue) }
            row().apply {
                fun arrow(label: String, description: String, target: YearMonth?) {
                    cell(label, size = 25f).apply {
                        contentDescription = description
                        if (target != null) action(accent) {
                            month = target
                            render()
                        }
                    }
                }
                arrow("‹", "上一年", inYear(years.getOrNull(yearIndex - 1)))
                cell("${month.year}年", 2.2f).action(android.graphics.Color.WHITE) {
                    MaterialAlertDialogBuilder(this@MainActivity)
                        .setTitle("选择年份")
                        .setItems(years.map { "${it}年" }.toTypedArray()) { _, i ->
                            month = inYear(years[i]) ?: month
                            render()
                        }.show()
                }
                arrow("›", "下一年", inYear(years.getOrNull(yearIndex + 1)))
                arrow("‹", "上一月", months.getOrNull(index - 1))
                cell("${month.monthValue}月", 1.6f).apply {
                    isEnabled = true
                    setTextColor(android.graphics.Color.WHITE)
                }
                arrow("›", "下一月", months.getOrNull(index + 1))
            }
            row().apply { "一二三四五六日".forEach { cell(it.toString(), size = 13f).setTextColor(0xffbcbcc4.toInt()) } }
            val offset = month.atDay(1).dayOfWeek.value - 1
            val days = dates.getValue(month)
            repeat(6) { week ->
                row().apply {
                    repeat(7) { column ->
                        val day = week * 7 + column - offset + 1
                        if (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day)
                            val time = days[day]
                            cell(day.toString()).apply {
                                contentDescription = "${month.year}年${month.monthValue}月${day}日"
                                if (time != null) action(if (date == selected) accent else android.graphics.Color.WHITE) {
                                    dialog.dismiss()
                                    albumRecycler?.stopScroll()
                                    albumDatePinned = true
                                    showAlbumHeaderTime(time)
                                    jumpAlbumToDate(time)
                                }
                            }
                        } else cell("")
                    }
                }
            }
        }
        render()
        dialog.show()
        tintMaterialDialogButtons(dialog)
    }

    private fun jumpAlbumToDate(selectedDate: Long) {
        if (cleanMonth != null && !isDateInMonth(selectedDate, cleanMonth!!)) {
            cleanYear = null
            cleanMonth = null
            photos = allAlbumPhotos
        } else if (cleanMonth == null && cleanYear != null) {
            val selectedCalendar = Calendar.getInstance().apply { timeInMillis = selectedDate }
            if (selectedCalendar.get(Calendar.YEAR) != cleanYear) {
                cleanYear = null
                photos = allAlbumPhotos
            }
        }
        val targetIndex = allAlbumPhotos.indices
            .filter { allAlbumPhotos[it].dateTaken >= 946684800000L }
            .minByOrNull { kotlin.math.abs(allAlbumPhotos[it].dateTaken - selectedDate) }
            ?: run {
                showToast("当前相册没有可用日期")
                return
            }
        val target = allAlbumPhotos[targetIndex]
        currentIndex = photos.indexOfFirst { it.uri == target.uri }.coerceAtLeast(0)
        albumHighlightUri = target.uri.toString()
        albumTargetUri = target.uri.toString()
        val loadedIndex = albumItems.indexOfFirst { it.uri == target.uri }
        if (loadedIndex >= 0) {
            albumRecycler?.let { recycler ->
                (recycler.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(loadedIndex, 0)
                albumAdapter?.refresh()
            }
            val cell = albumGrid?.getChildAt(loadedIndex)
            if (cell != null) scrollAlbumChildIntoView(cell)
            syncAlbumCurrentPhoto()
            updateAlbumDate(albumScroll?.scrollY ?: 0)
        } else if (!albumLoadingNow) {
            // allAlbumPhotos 已经是当前相册的完整、按最终有效日期排序列表。
            // 直接按索引取附近页面，避免把 EXIF/修改时间兜底日期错误地
            // 当成 MediaStore 原始 DATE_TAKEN 去查询，导致只返回少量照片。
            val targetPosition = allAlbumPhotos.indexOfFirst { it.uri == target.uri }
            if (targetPosition < 0) return
            val windowSize = albumPageSize * 3
            val start = (targetPosition - albumPageSize).coerceAtLeast(0)
            val end = minOf(allAlbumPhotos.size, start + windowSize)
            val pending = trashStore.load()
            val page = allAlbumPhotos.subList(start, end)
                .filterNot { it.uri.toString() in pending }
            albumDateWindowMode = true
            albumHasMore = false
            albumOffset = 0
            albumWindowCanLoadOlder = start > 0
            albumWindowCanLoadNewer = end < allAlbumPhotos.size
            albumWindowOldestDate = page.minOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
            albumWindowNewestDate = page.maxOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
            albumItems.clear()
            albumAdapter?.refresh()
            albumGrid?.removeAllViews()
            appendAlbumPage(page)
            syncAlbumCurrentPhoto()
        }
    }

    private fun renderAlbum() {
        val enteringAlbumFromAnotherTab = mode != Mode.ALBUM
        if (enteringAlbumFromAnotherTab) {
            albumDatePinned = false
            albumHeaderTime = null
        }
        mode = Mode.ALBUM
        // Tab 切换不会一定收到 ScrollView 的 ACTION_UP，避免旧页面把
        // 缩略图队列永久留在“用户仍在滑动”状态。
        albumUserTouching = false
        albumThumbnailPumpPosted = false
        saveBrowseState()
        val currentAlbumUri = photos.getOrNull(currentIndex)?.uri?.toString()
        if (enteringAlbumFromAnotherTab && currentAlbumUri != null && albumView != null &&
            albumItems.none { it.uri.toString() == currentAlbumUri }
        ) {
            // 复用窗口可能停留在旧月份；当前清理照片不在已加载窗口时，
            // 先从当前筛选范围的首批数据重建，保证首次定位即可完成。
            invalidateAlbumCache()
        }
        if (albumHighlightUri == null || photos.none { it.uri.toString() == albumHighlightUri }) {
            albumHighlightUri = currentAlbumUri
        }
        if (enteringAlbumFromAnotherTab) {
            // 进入相册时需要定位一次当前清理照片；分页过程中不再重复设置，
            // 避免用户向下浏览时被拉回当前月份。
            albumTargetUri = currentAlbumUri
        }
        scheduleExifDateEnrichment()
        bottomNavigation.menu.findItem(R.id.nav_album).isChecked = true
        title.text = "相册"
        monthHeader.visibility = View.VISIBLE
        monthArrow.visibility = View.GONE
        similarityButton.visibility = View.GONE
        val moveButton = findViewById<MaterialButton>(R.id.album_move_button)
        val deleteButton = findViewById<MaterialButton>(R.id.album_delete_button)
        val cancelButton = findViewById<MaterialButton>(R.id.album_cancel_button)
        cancelButton.visibility = if (!similarityMode && albumSelectionMode) View.VISIBLE else View.GONE
        moveButton.visibility = if (!similarityMode && albumSelectionMode) View.VISIBLE else View.GONE
        deleteButton.visibility = if (!similarityMode && albumSelectionMode) View.VISIBLE else View.GONE
        configureHeaderAction(calendar = similarityMode.not())
        findViewById<MaterialButton>(R.id.hint_button).visibility = if (similarityMode || albumSelectionMode) View.GONE else View.VISIBLE
        content.removeAllViews()
        if (similarityMode) {
            albumView?.let { cachedView ->
                content.addView(cachedView)
                albumScroll = cachedView.findViewById(R.id.album_scroll)
                headerLoading.visibility = if (similarityAlbumLoading) View.VISIBLE else View.GONE
                if (similarityAlbumLoading) {
                    similarityAlbumGroupsContainer?.let { container ->
                        // 使离开相册期间尚未执行的旧回调失效，再从已加载位置续接。
                        similarityAlbumRenderSession = ++albumSession
                        appendSimilarityAlbumGroups(
                            cachedView,
                            container,
                            similaritySession ?: return@let,
                            resources.displayMetrics.widthPixels / 4,
                            similarityAlbumLoadedGroups,
                            similarityAlbumRenderSession
                        )
                    }
                } else {
                    subtitle.text = "${similaritySession?.groups?.size ?: 0} 组相似照片"
                    cachedView.post { similarityAlbumTargetGroup?.let { albumScroll?.scrollTo(0, it.top) } }
                }
                return
            }
            renderSimilarityAlbum()
            return
        }
        // 清理页的年月筛选是相册页的同一数据范围。切换 Tab 或复用
        // RecyclerView 时重新计算一次，避免沿用筛选前的旧 photos/分页缓存。
        val currentUriBeforeScope = photos.getOrNull(currentIndex)?.uri
        val scopedPhotos = filteredCleanPhotos()
        photos = scopedPhotos
        currentIndex = currentUriBeforeScope?.let { uri ->
            scopedPhotos.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }
        } ?: currentIndex.coerceIn(0, scopedPhotos.size)
        if (albumItems.isNotEmpty()) {
            val allowedUris = scopedPhotos.asSequence().map { it.uri }.toHashSet()
            val cachedScopeMismatch = albumItems.size > scopedPhotos.size ||
                albumItems.any { it.uri !in allowedUris }
            if (cachedScopeMismatch) invalidateAlbumCache()
        }
        // 避免把用户手动翻过的大量分页 View 原样重新布局；重新进入时只重建当前照片附近窗口。
        if (albumRecycler == null && albumView != null && albumItems.size > albumPageSize * 3) {
            invalidateAlbumCache()
        }
        albumView?.let { cachedView ->
            content.addView(cachedView)
            albumScroll = null
            albumRecycler = cachedView.findViewById(R.id.album_recycler)
            albumAdapter = albumRecycler?.adapter as? AlbumAdapter
            // 复用相册页面时恢复尚未完成的缩略图队列；之前离开页面会让
            // 队列停在旧 ScrollView 上，回来后占位图不会再触发加载。
            albumThumbnailQueue.clear()
            albumThumbnailPumpPosted = false
            resumeAlbumThumbnailQueue()
            updateAlbumSelectionLayout(cachedView)
            syncAlbumCurrentPhoto()
            updateAlbumSelectionCells()
            updateAlbumDate(albumRecycler?.computeVerticalScrollOffset() ?: 0)
            pumpAlbumThumbnailQueue()
            albumRecycler?.postDelayed({
                if (mode == Mode.ALBUM && albumTargetUri != null) positionAlbumTarget()
            }, 180L)
            return
        }
        subtitle.text = "按时间倒序加载"
        val view = LayoutInflater.from(this).inflate(R.layout.view_album_recycler, content, false)
        albumView = view
        albumGrid = null
        val recycler = view.findViewById<RecyclerView>(R.id.album_recycler)
        albumRecycler = recycler
        recycler.layoutManager = GridLayoutManager(this, 4)
        albumAdapter = AlbumAdapter().also { recycler.adapter = it }
        albumLoading = headerLoading
        view.findViewById<TextView>(R.id.current_album_name).text = selectedAlbumName
        view.findViewById<View>(R.id.album_selector_bar).setOnClickListener { openAlbumPicker() }
        updateAlbumSelectionLayout(view)
        albumOffset = 0
        albumHasMore = true
        albumLoadingNow = false
        albumDateWindowMode = false
        albumWindowLoading = false
        albumWindowCanLoadOlder = true
        albumWindowCanLoadNewer = true
        albumWindowOldestDate = Long.MIN_VALUE
        albumWindowNewestDate = Long.MIN_VALUE
        albumItems.clear()
        albumThumbnailQueue.clear()
        albumSession++
        val session = albumSession
        albumScroll = null
        albumTargetUri = photos.getOrNull(currentIndex)?.uri?.toString()
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                updateAlbumDate(rv.computeVerticalScrollOffset())
                // 滑动过程中提前预取，避免 fling 到未加载区域时先触底停住。
                maybeLoadAlbumEdge(session)
            }

            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (rv === albumRecycler && newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    if (albumDatePinned) albumTargetUri = null
                    albumDatePinned = false
                    updateAlbumDate(rv.computeVerticalScrollOffset())
                }
                albumUserTouching = newState != RecyclerView.SCROLL_STATE_IDLE
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    rv.post { maybeLoadAlbumEdge(session) }
                }
            }
        })
        /*
         * RecyclerView 只绑定屏幕附近的 ViewHolder，避免 ScrollView/GridLayout
         * 在分页时一次性 inflate 整页卡片。
         */
        recycler.setHasFixedSize(true)
        recycler.itemAnimator = null
        recycler.setPadding(0, 0, 0, (72 * resources.displayMetrics.density).toInt())
        recycler.clipToPadding = false
        /* initial page is loaded below */
        /*
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateAlbumDate(scrollY)
            maybeLoadAlbumEdge(session)
        }
        */
        content.addView(view)
        if (!loadAlbumTargetWindow(session, currentAlbumUri)) {
            loadAlbumPage(session)
        }
    }

    private fun renderSimilarityAlbum() {
        val session = similaritySession ?: return
        subtitle.text = "正在加载相似照片 0/${session.groups.size}组"
        val view = LayoutInflater.from(this).inflate(R.layout.view_album, content, false)
        albumView = view
        val scroll = view.findViewById<ScrollView>(R.id.album_scroll)
        albumScroll = scroll
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        view.findViewById<View>(R.id.album_selector_bar).visibility = View.GONE
        val cellSize = resources.displayMetrics.widthPixels / 4
        val oldGrid = view.findViewById<GridLayout>(R.id.album_grid)
        val groupsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            setPadding(0, 4, 0, 72)
        }
        scroll.removeView(oldGrid)
        scroll.addView(groupsContainer)
        albumGrid = null
        similarityAlbumTargetGroup = null
        similarityAlbumGroupsContainer = groupsContainer
        albumSession++
        val renderSession = albumSession
        similarityAlbumRenderSession = renderSession
        similarityAlbumLoadedGroups = 0
        similarityAlbumLoading = true
        content.addView(view)
        headerLoading.visibility = View.VISIBLE
        appendSimilarityAlbumGroups(view, groupsContainer, session, cellSize, 0, renderSession)
    }

    private fun appendSimilarityAlbumGroups(
        view: View,
        groupsContainer: LinearLayout,
        session: SimilarDetectionSession,
        cellSize: Int,
        startIndex: Int,
        renderSession: Int
    ) {
        if (mode != Mode.ALBUM || similaritySession !== session || renderSession != albumSession) return
        val endIndex = minOf(startIndex + 3, session.groups.size)
        for (groupIndex in startIndex until endIndex) {
            val group = session.groups[groupIndex]
            val label = TextView(this).apply {
                text = "第${groupIndex + 1}组"
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(8, 18, 8, 10)
            }
            groupsContainer.addView(label, LinearLayout.LayoutParams(-1, -2))
            if (groupIndex == session.groupIndex) similarityAlbumTargetGroup = label
            val groupGrid = GridLayout(this).apply {
                columnCount = 4
                useDefaultMargins = false
                alignmentMode = GridLayout.ALIGN_MARGINS
                layoutParams = LinearLayout.LayoutParams(-1, -2)
            }
            groupsContainer.addView(groupGrid)
            group.photos.forEach { similar ->
                val cell = LayoutInflater.from(this).inflate(R.layout.item_album, groupGrid, false)
                val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
                val image = cell.findViewById<ImageView>(R.id.album_item_image)
                card.strokeWidth = if (similar.item.uri == photos.getOrNull(currentIndex)?.uri) 5 else 0
                card.strokeColor = if (similar.item.uri == photos.getOrNull(currentIndex)?.uri) getColor(R.color.qcleaner_accent) else Color.TRANSPARENT
                loadThumbnailAsync(image, similar.item, cellSize, cellSize)
                card.setOnClickListener {
                    session.groupIndex = groupIndex
                    session.photoIndex = group.photos.indexOf(similar).coerceAtLeast(0)
                    currentIndex = photos.indexOfFirst { it.uri == similar.item.uri }.coerceAtLeast(0)
                    navigateToSimilarityPhoto()
                }
                val position = groupGrid.childCount
                groupGrid.addView(cell, GridLayout.LayoutParams(
                    GridLayout.spec(position / 4), GridLayout.spec(position % 4, 1, 1f)
                ).apply { width = 0; height = cellSize })
            }
        }
        val loaded = endIndex
        similarityAlbumLoadedGroups = loaded
        subtitle.text = "正在加载相似照片 $loaded/${session.groups.size}组"
        if (loaded < session.groups.size) {
            view.postDelayed({
                appendSimilarityAlbumGroups(view, groupsContainer, session, cellSize, loaded, renderSession)
            }, 40L)
        } else {
            similarityAlbumLoading = false
            headerLoading.visibility = View.GONE
            subtitle.text = "${session.groups.size} 组相似照片"
            view.post { similarityAlbumTargetGroup?.let { albumScroll?.scrollTo(0, it.top) } }
        }
    }

    private fun navigateToSimilarityPhoto() {
        switchTab(Mode.CLEAN) {
            mode = Mode.CLEAN
            renderClean()
        }
    }

    private fun loadAlbumTargetWindow(session: Int, targetUri: String?): Boolean {
        val recycler = albumRecycler ?: return false
        if (targetUri == null) return false
        val targetIndex = photos.indexOfFirst { it.uri.toString() == targetUri }
        if (targetIndex < 0) return false
        val start = (targetIndex - albumPageSize).coerceAtLeast(0)
        val end = minOf(photos.size, start + albumPageSize * 3)
        val page = photos.subList(start, end)
        if (page.isEmpty()) return false

        albumDateWindowMode = true
        albumHasMore = false
        albumOffset = 0
        albumWindowCanLoadNewer = start > 0
        albumWindowCanLoadOlder = end < photos.size
        albumWindowOldestDate = page.minOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
        albumWindowNewestDate = page.maxOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
        albumItems.clear()
        albumAdapter?.refresh()
        appendAlbumPage(page)
        recycler.post { if (albumTargetUri == targetUri) positionAlbumTarget() }
        return true
    }

    private fun maybeLoadAlbumEdge(session: Int) {
        albumRecycler?.let { recycler ->
            val itemCount = albumAdapter?.itemCount ?: 0
            val offset = recycler.computeVerticalScrollOffset()
            val extent = recycler.computeVerticalScrollExtent()
            val range = recycler.computeVerticalScrollRange()
            if (albumDateWindowMode) {
                val prefetchDistance = (extent * 2).coerceAtLeast(1)
                val nearTop = offset <= prefetchDistance
                val nearBottom = offset + extent >= range - prefetchDistance
                if (nearTop && albumWindowCanLoadNewer && !albumWindowLoading) {
                    loadAlbumAdjacent(session, older = false)
                } else if (nearBottom && albumWindowCanLoadOlder && !albumWindowLoading) {
                    loadAlbumAdjacent(session, older = true)
                }
                return
            }
            if (itemCount == 0 || range <= extent * 2) {
                if (!albumDateWindowMode && !albumLoadingNow && !albumPageAppending && albumHasMore) {
                    loadAlbumPage(session)
                }
                return
            }
            if (!albumDateWindowMode && offset + extent >= range - extent * 2 &&
                !albumLoadingNow && !albumPageAppending && albumHasMore
            ) {
                loadAlbumPage(session)
            }
            return
        }
        val scroll = albumScroll ?: return
        val grid = albumGrid ?: return
        // 首屏内容尚未超过可视区域时，必须继续补页，否则 24 张照片
        // 可能刚好铺满屏幕，ScrollView 会被判定为不可滚动。
        if (grid.height <= scroll.height) {
            if (!albumDateWindowMode && !albumLoadingNow && !albumPageAppending && albumHasMore) {
                loadAlbumPage(session)
            }
            return
        }
        val scrollY = scroll.scrollY
        if (albumDateWindowMode) {
            val atTop = scrollY <= 0
            val atBottom = scrollY + scroll.height >= grid.height - scroll.height
            if (atTop && albumWindowCanLoadNewer && !albumWindowLoading) {
                loadAlbumAdjacent(session, older = false)
            } else if (atBottom && albumWindowCanLoadOlder && !albumWindowLoading) {
                loadAlbumAdjacent(session, older = true)
            }
        } else if (scrollY + scroll.height >= grid.height - (scroll.height * 2) && !albumLoadingNow && !albumPageAppending && albumHasMore) {
            loadAlbumPage(session)
        }
    }

    private fun loadAlbumPage(session: Int) {
        if (albumLoadingNow || !albumHasMore) return
        albumLoadingNow = true
        albumLoading?.visibility = View.VISIBLE
        val offset = albumOffset
        // 每次分页都从当前年月筛选结果取源，避免复用旧的 photos 列表。
        val source = filteredCleanPhotos()
        photos = source
        val loadedUris = albumItems.map { it.uri }.toSet()
        Thread {
            // source 已经包含当前相册、年月筛选和清理页范围，
            // 直接按游标分页，确保全部照片模式可以连续加载到更早月份。
            val rawPage = source.drop(offset).take(albumPageSize)
            val pending = trashStore.load()
            val page = rawPage
                .filterNot { it.uri.toString() in pending }
                .filterNot { item -> item.uri in loadedUris }
            runOnUiThread {
                if (session != albumSession || mode != Mode.ALBUM) return@runOnUiThread
                albumLoadingNow = false
                albumLoading?.visibility = View.GONE
                albumOffset += rawPage.size
                albumHasMore = albumOffset < source.size
                if (page.isEmpty() && offset == 0) {
                    addEmpty("暂无照片", "系统图库中没有可显示的照片")
                } else {
                    appendAlbumPage(page)
                    // 当前照片不在首屏时由 MediaStore 按日期直接查询附近页，禁止递归加载整本相册。
                    val target = albumTargetUri?.let { uri -> allAlbumPhotos.firstOrNull { it.uri.toString() == uri } }
                    if (albumRecycler == null && target != null && albumHasMore && target.dateTaken >= 946684800000L) {
                        jumpAlbumToDate(target.dateTaken)
                    }
                }
            }
        }.start()
    }

    private fun loadAlbumAdjacent(session: Int, older: Boolean) {
        if (albumWindowLoading || mode != Mode.ALBUM) return
        val cursor = if (older) albumWindowOldestDate - 1L else albumWindowNewestDate + 1L
        if (cursor <= 0L) {
            if (older) albumWindowCanLoadOlder = false else albumWindowCanLoadNewer = false
            return
        }
        albumWindowLoading = true
        albumLoading?.visibility = View.VISIBLE
        val oldScrollY = albumScroll?.scrollY ?: 0
        // 日期可能来自文件修改/加入媒体库时间，不能再用原始 DATE_TAKEN 查询邻页。
        // 当前相册已经载入完整列表，按列表索引追加即可保证顺序和连续性。
        // 之前这里是 photos.indices × albumItems.any 的嵌套查找，
        // 相册越大，滑动到边界时主线程越容易卡顿。
        val loadedUris = albumItems.asSequence().map { it.uri }.toHashSet()
        val loadedIndexes = photos.indices.filter { photos[it].uri in loadedUris }
        val start: Int
        val end: Int
        if (loadedIndexes.isEmpty()) {
            albumWindowLoading = false
            albumLoading?.visibility = View.GONE
            return
        } else if (older) {
            start = loadedIndexes.maxOrNull()!! + 1
            end = minOf(photos.size, start + albumPageSize)
        } else {
            end = loadedIndexes.minOrNull()!!
            start = (end - albumPageSize).coerceAtLeast(0)
        }
        val pending = trashStore.load()
        val page = photos.subList(start, end)
            .filterNot { it.uri.toString() in pending }
        albumWindowLoading = false
        albumLoading?.visibility = View.GONE
        if (page.isEmpty()) {
            if (older) albumWindowCanLoadOlder = false else albumWindowCanLoadNewer = false
        } else if (older) {
            albumWindowOldestDate = page.minOf { it.dateTaken }
            appendAlbumPage(page)
        } else {
            albumWindowNewestDate = page.maxOf { it.dateTaken }
            prependAlbumPage(page, oldScrollY)
        }
    }

    private fun appendAlbumPage(page: List<MediaItem>) {
        if (albumRecycler != null) {
            if (page.isEmpty()) return
            albumPageAppending = true
            albumAdapter?.append(page)
            albumPageAppending = false
            updateAlbumDate(albumRecycler?.computeVerticalScrollOffset() ?: 0)
            albumRecycler?.post {
                maybeLoadAlbumEdge(albumSession)
                positionAlbumTarget()
            }
            return
        }
        val grid = albumGrid ?: return
        if (page.isEmpty()) return
        albumPageAppending = true
        albumItems.addAll(page)
        val cellSize = resources.displayMetrics.widthPixels / 4
        val currentUri = albumHighlightUri?.let { android.net.Uri.parse(it) }
            ?: photos.getOrNull(currentIndex)?.uri
        fun addChunk(start: Int) {
            if (mode != Mode.ALBUM || albumGrid !== grid) {
                albumPageAppending = false
                return
            }
            val end = minOf(start + 4, page.size)
            for (offset in start until end) {
                val item = page[offset]
                val absoluteIndex = grid.childCount
                val cell = LayoutInflater.from(this).inflate(R.layout.item_album, grid, false)
                val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
                val albumImage = cell.findViewById<ImageView>(R.id.album_item_image)
                card.tag = item.uri.toString()
                loadThumbnailAsync(albumImage, item, cellSize, cellSize, defer = true)
                card.strokeWidth = if (item.uri == currentUri) 5 else 0
                card.strokeColor = if (item.uri == currentUri) getColor(R.color.qcleaner_accent) else 0x00000000
                bindAlbumSelectionCell(item, cell, card) { navigateTo(item) }
                val params = GridLayout.LayoutParams(
                    GridLayout.spec(absoluteIndex / 4),
                    GridLayout.spec(absoluteIndex % 4, 1, 1f)
                ).apply {
                    width = 0
                    height = cellSize
                }
                grid.addView(cell, params)
                if (item.uri.toString() == albumTargetUri) {
                    albumTargetUri = null
                    grid.post { scrollAlbumChildIntoView(cell) }
                }
            }
            if (end < page.size) {
                // 分帧插入，避免一次性布局整页阻塞 ScrollView 的触摸和 fling。
                grid.post { addChunk(end) }
            } else {
                albumPageAppending = false
                updateAlbumSelectionUi()
                updateAlbumDate(albumScroll?.scrollY ?: 0)
                // 分帧追加期间分页锁会屏蔽滚动边界检查；首屏追加完成后
                // 主动再检查一次，避免内容刚好不足一屏而停在不可滚动状态。
                grid.post {
                    maybeLoadAlbumEdge(albumSession)
                    positionAlbumTarget()
                }
            }
        }
        addChunk(0)
    }

    private fun prependAlbumPage(page: List<MediaItem>, oldScrollY: Int) {
        if (albumRecycler != null) {
            val oldFirst = (albumRecycler?.layoutManager as? GridLayoutManager)
                ?.findFirstVisibleItemPosition()?.coerceAtLeast(0) ?: 0
            albumAdapter?.prepend(page)
            albumRecycler?.post {
                (albumRecycler?.layoutManager as? GridLayoutManager)
                    ?.scrollToPositionWithOffset(oldFirst + page.size, 0)
                updateAlbumDate(albumRecycler?.computeVerticalScrollOffset() ?: 0)
            }
            return
        }
        val grid = albumGrid ?: return
        val cellSize = resources.displayMetrics.widthPixels / 4
        val currentUri = albumHighlightUri?.let { android.net.Uri.parse(it) }
            ?: photos.getOrNull(currentIndex)?.uri
        page.asReversed().forEach { item ->
            val cell = LayoutInflater.from(this).inflate(R.layout.item_album, grid, false)
            val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
            val albumImage = cell.findViewById<ImageView>(R.id.album_item_image)
            card.tag = item.uri.toString()
            loadThumbnailAsync(albumImage, item, cellSize, cellSize, defer = true)
            card.strokeWidth = if (item.uri == currentUri) 5 else 0
            card.strokeColor = if (item.uri == currentUri) getColor(R.color.qcleaner_accent) else 0x00000000
            bindAlbumSelectionCell(item, cell, card) { navigateTo(item) }
            grid.addView(cell, 0)
        }
        albumItems.addAll(0, page)
        for (index in 0 until grid.childCount) {
            val params = (grid.getChildAt(index).layoutParams as GridLayout.LayoutParams).apply {
                rowSpec = GridLayout.spec(index / 4)
                columnSpec = GridLayout.spec(index % 4, 1, 1f)
                width = 0
                height = cellSize
            }
            grid.getChildAt(index).layoutParams = params
        }
        grid.requestLayout()
        val addedRows = (page.size + 3) / 4
        albumScroll?.post {
            albumScroll?.scrollTo(0, oldScrollY + addedRows * cellSize)
            updateAlbumDate(albumScroll?.scrollY ?: 0)
        }
    }

    private fun requestAlbumParentDisallowIntercept(view: View, disallow: Boolean) {
        var parent = view.parent
        while (parent != null) {
            if (parent is RecyclerView) {
                parent.requestDisallowInterceptTouchEvent(disallow)
                return
            }
            parent = parent.parent
        }
        view.parent?.requestDisallowInterceptTouchEvent(disallow)
    }

    private fun bindAlbumSelectionCell(item: MediaItem, cell: View, card: MaterialCardView, open: () -> Unit) {
        val check = cell.findViewById<android.widget.CheckBox>(R.id.album_item_check)
        check.visibility = if (albumSelectionMode) View.VISIBLE else View.GONE
        check.isChecked = item.uri.toString() in selectedAlbumUris
        check.setOnClickListener { setAlbumItemSelected(item, check.isChecked) }
        card.setOnLongClickListener {
            if (similarityMode) return@setOnLongClickListener false
            if (!albumSelectionMode) {
                enterAlbumSelectionMode()
            }
            toggleAlbumItem(item)
            true
        }
        card.setOnClickListener {
            if (albumSelectionMode) toggleAlbumItem(item) else open()
        }
        card.setOnTouchListener { _, event ->
            if (!albumSelectionMode) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    albumSelectionDragging = false
                    albumSelectionDragValue = null
                    albumSelectionDragStartIndex = albumItems.indexOfFirst { it.uri == item.uri }.takeIf { it >= 0 }
                    albumSelectionDragOriginal = selectedAlbumUris.toSet()
                    albumSelectionDragStartRawX = event.rawX
                    albumSelectionDragStartRawY = event.rawY
                    albumSelectionGestureAxis = 0
                    albumSelectionDownRawX = event.rawX
                    albumSelectionDownRawY = event.rawY
                    requestAlbumParentDisallowIntercept(cell, false)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (albumSelectionGestureAxis == 0) {
                        val deltaX = kotlin.math.abs(event.rawX - albumSelectionDownRawX)
                        val deltaY = kotlin.math.abs(event.rawY - albumSelectionDownRawY)
                        if (deltaX > 12f || deltaY > 12f) {
                            if (deltaX > deltaY) {
                                albumSelectionGestureAxis = 1
                                albumSelectionDragging = true
                                requestAlbumParentDisallowIntercept(cell, true)
                                // 方向锁定前 RecyclerView 可能已经响应了一个 MOVE，
                                // 立即停止这段微小滚动，保证“横向起手后竖向拖动”
                                // 全程只改变选区，不会继续滚动列表。
                                albumRecycler?.stopScroll()
                            } else {
                                albumSelectionGestureAxis = -1
                                albumSelectionDragging = false
                                albumSelectionDragValue = null
                                albumSelectionDragStartIndex = null
                                requestAlbumParentDisallowIntercept(cell, false)
                                return@setOnTouchListener false
                            }
                        }
                    }
                    if (albumSelectionGestureAxis == 1) {
                        selectAlbumCellAt(event.rawX, event.rawY, item)
                        true
                    } else if (albumSelectionGestureAxis == -1) {
                        false
                    } else {
                        true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (albumSelectionGestureAxis == 0) toggleAlbumItem(item)
                    albumSelectionDragging = false
                    albumSelectionDragValue = null
                    albumSelectionDragStartIndex = null
                    albumSelectionDragOriginal = emptySet()
                    albumSelectionGestureAxis = 0
                    requestAlbumParentDisallowIntercept(cell, false)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (albumSelectionGestureAxis == 1) {
                        selectedAlbumUris.clear()
                        selectedAlbumUris.addAll(albumSelectionDragOriginal)
                        updateAlbumSelectionUi()
                    }
                    albumSelectionDragging = false
                    albumSelectionDragValue = null
                    albumSelectionDragStartIndex = null
                    albumSelectionDragOriginal = emptySet()
                    albumSelectionGestureAxis = 0
                    requestAlbumParentDisallowIntercept(cell, false)
                    true
                }
                else -> true
            }
        }
    }

    private fun setAlbumItemSelected(item: MediaItem, selected: Boolean) {
        val key = item.uri.toString()
        if (selected) selectedAlbumUris.add(key) else selectedAlbumUris.remove(key)
        updateAlbumSelectionUi()
    }

    private fun toggleAlbumItem(item: MediaItem) {
        setAlbumItemSelected(item, item.uri.toString() !in selectedAlbumUris)
    }

    private fun updateAlbumSelectionUi() {
        val moveButton = findViewById<MaterialButton>(R.id.album_move_button)
        val deleteButton = findViewById<MaterialButton>(R.id.album_delete_button)
        val cancelButton = findViewById<MaterialButton>(R.id.album_cancel_button)
        val active = mode == Mode.ALBUM && !similarityMode && albumSelectionMode
        cancelButton.visibility = if (active) View.VISIBLE else View.GONE
        moveButton.visibility = if (active) View.VISIBLE else View.GONE
        deleteButton.visibility = if (active) View.VISIBLE else View.GONE
        findViewById<MaterialButton>(R.id.hint_button).visibility = if (active || similarityMode) View.GONE else View.VISIBLE
        if (active) subtitle.text = "已选择${selectedAlbumUris.size}项"
        else if (mode == Mode.ALBUM) updateAlbumDate(albumScroll?.scrollY ?: 0)
        if (albumRecycler != null) {
            // 多选拖动期间 RecyclerView 可能正在布局/滚动，不能调用
            // notifyDataSetChanged，否则会触发
            // "Cannot call this method while RecyclerView is computing a layout or scrolling"。
            // 直接更新当前可见 ViewHolder，既即时又不会打断手势。
            val recycler = albumRecycler ?: return
            for (childIndex in 0 until recycler.childCount) {
                val cell = recycler.getChildAt(childIndex)
                val position = recycler.getChildAdapterPosition(cell)
                val item = albumItems.getOrNull(position) ?: continue
                val check = cell.findViewById<android.widget.CheckBox>(R.id.album_item_check)
                val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
                val checked = item.uri.toString() in selectedAlbumUris
                check.visibility = if (active) View.VISIBLE else View.GONE
                check.isChecked = checked
                if (active && checked) {
                    card.strokeWidth = (3 * resources.displayMetrics.density).toInt()
                    card.strokeColor = Color.rgb(70, 145, 255)
                } else {
                    val current = !active && item.uri.toString() ==
                        (albumHighlightUri ?: photos.getOrNull(currentIndex)?.uri?.toString())
                    card.strokeWidth = if (current) 5 else 0
                    card.strokeColor = if (current) getColor(R.color.qcleaner_accent) else Color.TRANSPARENT
                }
            }
            return
        }
        val grid = albumGrid ?: return
        for (index in 0 until grid.childCount) {
            val cell = grid.getChildAt(index)
            val item = albumItems.getOrNull(index) ?: continue
            val check = cell.findViewById<android.widget.CheckBox>(R.id.album_item_check)
            check.visibility = if (active) View.VISIBLE else View.GONE
            check.isChecked = item.uri.toString() in selectedAlbumUris
            val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
            if (active && item.uri.toString() in selectedAlbumUris) {
                card.strokeWidth = (3 * resources.displayMetrics.density).toInt()
                card.strokeColor = Color.rgb(70, 145, 255)
            } else {
                // 多选模式不显示清理页当前照片的单张红色高亮。
                val current = !active && cell.findViewById<MaterialCardView>(R.id.album_item_card).tag ==
                    (albumHighlightUri ?: photos.getOrNull(currentIndex)?.uri?.toString())
                card.strokeWidth = if (current) 5 else 0
                card.strokeColor = if (current) getColor(R.color.qcleaner_accent) else Color.TRANSPARENT
            }
        }
    }

    private fun updateAlbumSelectionCells() = updateAlbumSelectionUi()

    private fun selectAlbumCellAt(rawX: Float, rawY: Float, startItem: MediaItem) {
        albumRecycler?.let { recycler ->
            if (albumSelectionDragValue == null) {
                albumSelectionDragValue = startItem.uri.toString() !in selectedAlbumUris
            }
            selectedAlbumUris.clear()
            selectedAlbumUris.addAll(albumSelectionDragOriginal)
            // findChildViewUnder 使用 RecyclerView 内部坐标，不能直接传 rawX/rawY。
            // 之前这里混用屏幕坐标会造成跨行拖拽漏选、命中错误的照片。
            val location = IntArray(2)
            recycler.getLocationOnScreen(location)
            val localX = (rawX - location[0]).coerceIn(0f, (recycler.width - 1).coerceAtLeast(0).toFloat())
            val localY = (rawY - location[1]).coerceIn(0f, (recycler.height - 1).coerceAtLeast(0).toFloat())
            val child = recycler.findChildViewUnder(localX, localY)
                ?: recycler.findClosestChildForAlbumSelection(localY)
                ?: return
            val targetIndex = recycler.getChildAdapterPosition(child)
            if (targetIndex == RecyclerView.NO_POSITION) return
            val startIndex = albumSelectionDragStartIndex ?: return
            val minIndex = minOf(startIndex, targetIndex)
            val maxIndex = maxOf(startIndex, targetIndex)
            for (index in minIndex..maxIndex) {
                albumItems.getOrNull(index)?.let { item ->
                    if (albumSelectionDragValue == true) selectedAlbumUris.add(item.uri.toString())
                    else selectedAlbumUris.remove(item.uri.toString())
                }
            }
            updateAlbumSelectionUi()
            return
        }
        val grid = albumGrid ?: return
        if (albumSelectionDragValue == null) {
            albumSelectionDragValue = startItem.uri.toString() !in selectedAlbumUris
        }
        // 每次移动都从本次手势开始前的状态重算，矩形缩小时，
        // 被移出矩形的照片会立即恢复原来的选中/未选中状态。
        selectedAlbumUris.clear()
        selectedAlbumUris.addAll(albumSelectionDragOriginal)
        // 按网格从左到右、从上到下的线性 indexPath 范围选择。
        // 例如 [1,2] 到 [3,3] 会覆盖 [1,2]...[1,4]、
        // [2,1]...[2,4]、[3,1]...[3,3]，共 10 张。
        val targetIndex = (0 until grid.childCount).firstOrNull { index ->
            val cell = grid.getChildAt(index)
            val location = IntArray(2)
            cell.getLocationOnScreen(location)
            val cellLeft = location[0].toFloat()
            val cellTop = location[1].toFloat()
            val cellRight = cellLeft + cell.width
            val cellBottom = cellTop + cell.height
            rawX >= cellLeft && rawX <= cellRight && rawY >= cellTop && rawY <= cellBottom
        } ?: return
        val startIndex = albumSelectionDragStartIndex ?: return
        val minIndex = minOf(startIndex, targetIndex)
        val maxIndex = maxOf(startIndex, targetIndex)
        for (index in minIndex..maxIndex) {
            val item = albumItems.getOrNull(index) ?: continue
            if (albumSelectionDragValue == true) selectedAlbumUris.add(item.uri.toString())
            else selectedAlbumUris.remove(item.uri.toString())
        }
        updateAlbumSelectionUi()
    }

    private fun RecyclerView.findClosestChildForAlbumSelection(localY: Float): View? {
        if (childCount == 0) return null
        var closest: View? = null
        var distance = Float.MAX_VALUE
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val top = child.top.toFloat()
            val bottom = child.bottom.toFloat()
            val candidateDistance = when {
                localY < top -> top - localY
                localY > bottom -> localY - bottom
                else -> 0f
            }
            if (candidateDistance < distance) {
                distance = candidateDistance
                closest = child
            }
        }
        return closest
    }

    private fun enterAlbumSelectionMode() {
        albumSelectionMode = true
        albumSelectionDragging = false
        albumSelectionDragValue = null
        albumSelectionDragStartIndex = null
        albumSelectionDragOriginal = emptySet()
        albumSelectionDragStartRawX = 0f
        albumSelectionDragStartRawY = 0f
        albumSelectionGestureAxis = 0
        bottomNavigation.visibility = View.VISIBLE
        content.setPadding(0, 0, 0, 0)
        val selectorBar = albumView?.findViewById<View>(R.id.album_selector_bar)
        selectorBar?.visibility = View.VISIBLE
        albumRecycler?.setPadding(0, 0, 0, 0)
        albumScroll?.setPadding(0, 0, 0, 0)
        updateAlbumSelectionUi()
        bottomNavigation.post {
            val duration = 200L
            val nav = bottomNavigation
            val navDistance = nav.height.toFloat().coerceAtLeast(1f)
            val barDistance = (selectorBar?.height ?: 0).toFloat() + (16 * resources.displayMetrics.density)
            nav.animate()
                .translationY(navDistance)
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(AccelerateInterpolator(1.2f))
                .withEndAction {
                    nav.visibility = View.GONE
                    nav.translationY = 0f
                    nav.alpha = 1f
                }
                .start()
            selectorBar?.animate()
                ?.translationY(barDistance)
                ?.alpha(0f)
                ?.setDuration(duration)
                ?.setInterpolator(AccelerateInterpolator(1.2f))
                ?.withEndAction {
                    selectorBar.visibility = View.GONE
                    selectorBar.translationY = 0f
                    selectorBar.alpha = 1f
                }
                ?.start()
        }
    }

    private fun exitAlbumSelectionMode() {
        selectedAlbumUris.clear()
        albumSelectionMode = false
        albumSelectionDragging = false
        albumSelectionDragValue = null
        albumSelectionDragStartIndex = null
        albumSelectionDragOriginal = emptySet()
        albumSelectionDragStartRawX = 0f
        albumSelectionDragStartRawY = 0f
        albumSelectionGestureAxis = 0
        val selectorBar = albumView?.findViewById<View>(R.id.album_selector_bar)
        bottomNavigation.visibility = View.VISIBLE
        updateAlbumSelectionLayout()
        selectorBar?.visibility = View.VISIBLE
        albumRecycler?.setPadding(0, 0, 0, (72 * resources.displayMetrics.density).toInt())
        albumScroll?.setPadding(0, 0, 0, (72 * resources.displayMetrics.density).toInt())
        updateAlbumSelectionUi()
        bottomNavigation.post {
            val duration = 200L
            val nav = bottomNavigation
            val navDistance = nav.height.toFloat().coerceAtLeast(1f)
            val barDistance = (selectorBar?.height ?: 0).toFloat() + (16 * resources.displayMetrics.density)
            nav.translationY = navDistance
            nav.alpha = 0f
            selectorBar?.translationY = barDistance
            selectorBar?.alpha = 0f
            nav.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(duration)
                .setInterpolator(DecelerateInterpolator(1.2f))
                .start()
            selectorBar?.animate()
                ?.translationY(0f)
                ?.alpha(1f)
                ?.setDuration(duration)
                ?.setInterpolator(DecelerateInterpolator(1.2f))
                ?.start()
        }
    }

    private fun updateAlbumSelectionLayout(view: View? = albumView) {
        if (mode != Mode.ALBUM || similarityMode) return
        val active = albumSelectionMode
        bottomNavigation.visibility = if (active) View.GONE else View.VISIBLE
        // 普通相册和多选相册使用完全相同的网格宽度与单元格尺寸。
        content.setPadding(0, 0, 0, 0)
        view?.findViewById<View>(R.id.album_selector_bar)?.visibility = if (active) View.GONE else View.VISIBLE
        albumRecycler?.setPadding(0, 0, 0, if (active) 0 else (72 * resources.displayMetrics.density).toInt())
        albumScroll?.setPadding(0, 0, 0, if (active) 0 else (72 * resources.displayMetrics.density).toInt())
    }

    private fun resolveSelectedAlbumItems(): List<MediaItem> {
        if (selectedAlbumUris.isEmpty()) return emptyList()
        val byUri = LinkedHashMap<String, MediaItem>()
        (allAlbumPhotos + albumItems).forEach { item -> byUri[item.uri.toString()] = item }
        val missing = selectedAlbumUris.filterNot(byUri::containsKey)
        if (missing.isNotEmpty()) {
            repository.queryImages(bucketId = selectedAlbumId)
                .filter { it.uri.toString() in missing }
                .forEach { byUri[it.uri.toString()] = it }
        }
        return selectedAlbumUris.mapNotNull(byUri::get)
    }

    private fun deleteSelectedAlbumPhotos() {
        val selected = resolveSelectedAlbumItems()
        val selectedKeys = selected.map { it.uri.toString() }.toSet()
        if (selected.isEmpty()) {
            showToast("请先选择照片")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("加入垃圾箱")
            .setMessage("确定将选中的 ${selected.size} 张照片加入垃圾箱吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("加入") { _, _ ->
                selected.forEach { trashStore.add(it.uri) }
                selectedAlbumUris.clear()
                albumSelectionMode = false
                invalidateAlbumCache()
                allAlbumPhotos = allAlbumPhotos.filterNot { it.uri.toString() in selectedKeys }
                photos = filteredCleanPhotos()
                currentIndex = currentIndex.coerceIn(0, photos.size)
                renderAlbum()
                showToast("已加入垃圾箱 ${selected.size} 张")
            }
            .create().also { dialog ->
                dialog.show()
                tintMaterialDialogButtons(dialog)
            }
    }

    private fun showMoveAlbumPicker(selectedOverride: List<MediaItem>? = null) {
        val selected = selectedOverride ?: resolveSelectedAlbumItems()
        if (selected.isEmpty()) {
            showToast("请先选择照片")
            return
        }
        val dialog = Dialog(this)
        val picker = LayoutInflater.from(this).inflate(R.layout.dialog_album_picker, null)
        val list = picker.findViewById<LinearLayout>(R.id.album_choice_list)
        picker.findViewById<TextView>(R.id.album_picker_title).text = "选择要移动到的相册"
        dialog.setContentView(picker)
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        dialog.window?.let { forceBlackSystemBars(it) }
        dialog.window?.setLayout(-1, -1)
        Thread {
            val sourceBucketIds = selected.mapNotNull { it.bucketId }.toSet().ifEmpty {
                selectedAlbumId?.let(::setOf) ?: emptySet()
            }
            val albums = repository.queryAlbums().filter { it.id != null && it.id !in sourceBucketIds }
            runOnUiThread {
                if (!dialog.isShowing) return@runOnUiThread
                albums.forEach { album ->
                    val row = LayoutInflater.from(this).inflate(R.layout.item_album_choice, list, false)
                    album.cover?.let { loadThumbnailAsync(row.findViewById(R.id.album_choice_cover), it, 48, 48) }
                    row.findViewById<TextView>(R.id.album_choice_name).text = album.name
                    row.findViewById<TextView>(R.id.album_choice_count).text = "${album.count}"
                    row.setOnClickListener {
                        dialog.dismiss()
                        moveSelectedPhotosTo(album, selected)
                    }
                    list.addView(row)
                }
            }
        }.start()
    }

    private fun moveSelectedPhotosTo(album: PhotoAlbum, selected: List<MediaItem>) {
        if (Build.VERSION.SDK_INT < 29 || album.cover?.relativePath.isNullOrBlank()) {
            showToast("当前系统不支持移动到指定相册")
            return
        }
        val targetPath = album.cover?.relativePath?.trimEnd('/') + "/"
        pendingMoveFromClean = mode == Mode.CLEAN
        if (Build.VERSION.SDK_INT >= 30) {
            pendingMoveItems = selected
            pendingMoveRelativePath = targetPath
            val request = MediaStore.createWriteRequest(contentResolver, selected.map { it.uri })
            startIntentSenderForResult(request.intentSender, moveRequest, null, 0, 0, 0)
            return
        }
        performMoveSelectedPhotos(selected, targetPath)
    }

    private fun performMoveSelectedPhotos(selected: List<MediaItem>, targetPath: String) {
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.RELATIVE_PATH, targetPath)
        }
        var moved = 0
        val failures = mutableListOf<String>()
        selected.forEach { item ->
            val currentPath = item.relativePath?.trimEnd('/')?.plus("/")
            if (currentPath != null && currentPath == targetPath) {
                failures += "已在目标相册"
                return@forEach
            }
            try {
                val updated = contentResolver.update(item.uri, values, null, null)
                if (updated > 0) {
                    moved++
                } else {
                    failures += "MediaStore 未更新（可能无写入权限或路径无效）"
                }
            } catch (error: SecurityException) {
                failures += "没有写入权限"
            } catch (error: Exception) {
                val detail = error.message?.trim()?.takeIf { it.isNotEmpty() } ?: error.javaClass.simpleName
                failures += detail
            }
        }
        val fromClean = pendingMoveFromClean
        pendingMoveFromClean = false
        if (fromClean) {
            val movedUris = selected.map { it.uri }.toSet()
            invalidateAlbumCache()
            allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
                .filterNot { it.uri.toString() in trashStore.load() }
            photos = photos.filterNot { it.uri in movedUris }
            currentIndex = currentIndex.coerceAtMost(photos.size)
            lastAction = null
            renderClean()
            showMoveResultToast(moved, failures)
            return
        }
        selectedAlbumUris.clear()
        albumSelectionMode = false
        invalidateAlbumCache()
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        photos = filteredCleanPhotos()
        currentIndex = currentIndex.coerceIn(0, photos.size)
        renderAlbum()
        showMoveResultToast(moved, failures)
    }

    private fun showMoveResultToast(moved: Int, failures: List<String>) {
        if (failures.isEmpty()) {
            showToast("已移动 $moved 张照片")
            return
        }
        val reasons = failures.distinct()
        val details = reasons.take(2).joinToString("；")
        val suffix = if (reasons.size > 2) "；另有${reasons.size - 2}种原因" else ""
        showToast("已移动 $moved 张，失败 ${failures.size} 张：$details$suffix")
    }

    private fun syncAlbumCurrentPhoto() {
        if (albumRecycler != null) {
            albumAdapter?.refresh()
            positionAlbumTarget()
            return
        }
        val grid = albumGrid ?: return
        val currentUri = albumHighlightUri ?: photos.getOrNull(currentIndex)?.uri?.toString()
        var currentChild: View? = null
        for (index in 0 until grid.childCount) {
            val card = grid.getChildAt(index).findViewById<MaterialCardView>(R.id.album_item_card)
            val selected = card.tag == currentUri
            card.strokeWidth = if (selected) 5 else 0
            card.strokeColor = if (selected) getColor(R.color.qcleaner_accent) else 0x00000000
            if (selected) currentChild = grid.getChildAt(index)
        }
        currentChild?.let { child ->
            positionAlbumTarget()
        }
    }

    private fun positionAlbumTarget() {
        albumRecycler?.let { recycler ->
            // 高亮 URI 不等于滚动目标；滚动目标只消费一次。
            val targetUri = albumTargetUri ?: return
            val targetIndex = albumItems.indexOfFirst { it.uri.toString() == targetUri }
            if (targetIndex < 0) {
                // 当前照片尚未加载时才继续取下一页；不要因为“目标附近还要
                // 再留一屏”而反复重新定位当前月份。
                if (albumHasMore && !albumLoadingNow && !albumPageAppending && !albumDateWindowMode) {
                    loadAlbumPage(albumSession)
                }
                return
            }
            val rowStart = targetIndex - (targetIndex % 4)
            // 等 RecyclerView 完成首轮测量后再定位，并定位到目标所在行，
            // 确保该行紧贴标题栏下方，而不是把单元格放在视口中间。
            recycler.post {
                if (albumRecycler === recycler && mode == Mode.ALBUM && albumTargetUri == targetUri) {
                    recycler.stopScroll()
                    val layoutManager = recycler.layoutManager as? GridLayoutManager
                    layoutManager?.scrollToPositionWithOffset(rowStart, recycler.paddingTop)
                    // 再按实际 child.top 校正一次，避免首次布局或分页插入时
                    // LayoutManager 的 pending scroll 被覆盖。
                    recycler.post {
                        if (albumTargetUri != targetUri || albumRecycler !== recycler) return@post
                        val row = layoutManager?.findViewByPosition(rowStart)
                        if (row != null) {
                            recycler.scrollBy(0, row.top - recycler.paddingTop)
                            // 只有实际找到并校正目标行后才消费定位目标，
                            // 避免首次布局尚未完成时定位失败且不再重试。
                            if (albumTargetUri == targetUri) albumTargetUri = null
                        } else if (albumTargetUri == targetUri) {
                            recycler.postDelayed({
                                if (albumTargetUri == targetUri) positionAlbumTarget()
                            }, 32L)
                        }
                    }
                    updateAlbumDate(recycler.computeVerticalScrollOffset())
                }
            }
            return
        }
        val grid = albumGrid ?: return
        val scroll = albumScroll ?: return
        // albumHighlightUri 只用于绘制当前照片高亮，不能作为持续滚动目标。
        // 只有显式设置的 albumTargetUri 才允许触发一次定位，否则每次分页
        // 回调都会把用户重新拉回当前月份。
        val targetUri = albumTargetUri ?: return
        val targetIndex = (0 until grid.childCount).firstOrNull { index ->
            grid.getChildAt(index)
                .findViewById<MaterialCardView>(R.id.album_item_card)
                .tag == targetUri
        } ?: return
        val cellSize = (resources.displayMetrics.widthPixels / 4).coerceAtLeast(1)
        val rowsBelow = (scroll.height / cellSize) + 1
        val requiredItems = targetIndex + rowsBelow * 4
        if (requiredItems >= albumItems.size && albumHasMore &&
            !albumLoadingNow && !albumPageAppending && !albumDateWindowMode
        ) {
            loadAlbumPage(albumSession)
            return
        }
        scrollAlbumChildIntoView(grid.getChildAt(targetIndex))
    }

    private fun scrollAlbumChildIntoView(child: View) {
        val scroll = albumScroll ?: return
        scroll.post {
            // 当前照片所在行尽量贴到标题栏下方第一行；如果已经接近
            // 相册末尾，ScrollView 会自动按最大 scrollY 限制位置。
            scroll.scrollTo(0, child.top.coerceAtLeast(0))
        }
    }

    private fun updateAlbumDate(scrollY: Int) {
        if (albumSelectionMode || mode != Mode.ALBUM || similarityMode) return
        if (albumDatePinned) {
            albumHeaderTime?.let { showAlbumHeaderTime(it) }
            return
        }
        albumRecycler?.let { recycler ->
            val position = (recycler.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition()
                ?: RecyclerView.NO_POSITION
            val dateTaken = albumItems.getOrNull(position)?.dateTaken ?: return
            showAlbumHeaderTime(dateTaken)
            return
        }
        val grid = albumGrid ?: return
        val visibleIndex = (0 until grid.childCount).firstOrNull { index ->
            grid.getChildAt(index).bottom > scrollY
        } ?: return
        val dateTaken = albumItems.getOrNull(visibleIndex)?.dateTaken ?: return
        showAlbumHeaderTime(dateTaken)
    }

    private fun showAlbumHeaderTime(dateTaken: Long) {
        albumHeaderTime = dateTaken
        subtitle.text = if (dateTaken > 0) {
            SimpleDateFormat("yyyy年MM月dd日", Locale.getDefault()).format(Date(dateTaken))
        } else {
            "日期未知"
        }
    }


    private fun loadThumbnailAsync(
        imageView: ImageView,
        item: MediaItem,
        width: Int,
        height: Int,
        defer: Boolean = false,
        onFinished: (() -> Unit)? = null
    ) {
        val targetWidth = width.coerceAtLeast(1)
        val targetHeight = height.coerceAtLeast(1)
        // 同一张照片可能同时用于相册封面、网格缩略图和垃圾箱列表，
        // 必须把目标尺寸放入缓存键，避免先加载的 48x48 封面被放大复用。
        val key = "${item.uri}|${targetWidth}x${targetHeight}"
        imageView.tag = key
        // 先显示稳定的占位内容，避免新分页加入时出现空白或上一张图片残留。
        imageView.animate().cancel()
        imageView.alpha = 1f
        imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
        imageView.background = null
        imageView.setImageResource(R.drawable.ic_photo)
        thumbnailCache.get(key)?.let {
            imageView.scaleType = ImageView.ScaleType.CENTER_CROP
            imageView.background = null
            imageView.setImageBitmap(it)
            imageView.tag = "loaded:$key"
            onFinished?.invoke()
            return
        }
        if (defer) {
            // 只排队，不在分页插入期间启动解码任务。
            albumThumbnailQueue.removeIf { it.imageView === imageView }
            albumThumbnailQueue.addLast(ThumbnailRequest(imageView, item, targetWidth, targetHeight))
            pumpAlbumThumbnailQueue()
            return
        }
        thumbnailExecutor.execute {
            val bitmap = runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    contentResolver.loadThumbnail(item.uri, Size(targetWidth, targetHeight), null)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Thumbnails.getThumbnail(
                        contentResolver,
                        item.id,
                        MediaStore.Images.Thumbnails.MINI_KIND,
                        null
                    )
                }
            }.getOrNull()
            if (bitmap != null) {
                thumbnailCache.put(key, bitmap)
                runOnUiThread {
                    if (imageView.tag == key) {
                        // 不先把占位图淡出，直接替换为缩略图再淡入，避免出现
                        // “占位图闪一下后立刻消失”的视觉跳变。
                        imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                        imageView.background = null
                        imageView.setImageBitmap(bitmap)
                        imageView.tag = "loaded:$key"
                        imageView.alpha = 0f
                        imageView.animate().alpha(1f).setDuration(140L).start()
                    }
                    onFinished?.invoke()
                }
            } else {
                runOnUiThread { onFinished?.invoke() }
            }
        }
    }

    private fun pumpAlbumThumbnailQueue() {
        if (mode != Mode.ALBUM || albumThumbnailPumpPosted || albumThumbnailQueue.isEmpty()) return
        if (albumThumbnailInFlight >= 3) return
        albumThumbnailPumpPosted = true
        (albumScroll ?: root).postDelayed({
            albumThumbnailPumpPosted = false
            if (mode != Mode.ALBUM) return@postDelayed
            while (albumThumbnailInFlight < 3 && albumThumbnailQueue.isNotEmpty()) {
                val request = albumThumbnailQueue.pollFirst() ?: break
                if (request.imageView.tag != "${request.item.uri}|${request.width}x${request.height}") {
                    continue
                }
                albumThumbnailInFlight++
                loadThumbnailAsync(
                    request.imageView,
                    request.item,
                    request.width,
                    request.height,
                    onFinished = {
                        albumThumbnailInFlight = (albumThumbnailInFlight - 1).coerceAtLeast(0)
                        pumpAlbumThumbnailQueue()
                    }
                )
            }
            if (albumThumbnailInFlight < 3) pumpAlbumThumbnailQueue()
        }, 1L)
    }

    private fun resumeAlbumThumbnailQueue() {
        val grid = albumGrid ?: return
        val size = resources.displayMetrics.widthPixels / 4
        for (index in 0 until minOf(grid.childCount, albumItems.size)) {
            val item = albumItems[index]
            val image = grid.getChildAt(index).findViewById<ImageView>(R.id.album_item_image)
            val key = "${item.uri}|${size}x${size}"
            if (image.tag != "loaded:$key" || image.drawable == null) {
                loadThumbnailAsync(image, item, size, size, defer = true)
            }
        }
    }

    private fun loadFullImageAsync(imageView: ImageView, item: MediaItem, width: Int, height: Int) {
        val targetWidth = width.coerceAtLeast(1)
        val targetHeight = height.coerceAtLeast(1)
        val key = item.uri.toString()
        val orientation = exifOrientation(item)
        imageView.tag = key
        fullImageCache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }
        fullImageExecutor.execute {
            val bitmap = runCatching {
                @Suppress("DEPRECATION")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == ExifInterface.ORIENTATION_TRANSVERSE
                val rawTargetWidth = if (rotated) targetHeight else targetWidth
                val rawTargetHeight = if (rotated) targetWidth else targetHeight
                val sample = calculateSample(bounds.outWidth, bounds.outHeight, rawTargetWidth, rawTargetHeight)
                @Suppress("DEPRECATION")
                val decoded = contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@runCatching null
                applyExifOrientation(decoded, orientation)
            }.getOrNull()
            if (bitmap != null) {
                fullImageCache.put(key, bitmap)
                runOnUiThread {
                    if (imageView.tag == key) imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun imageReady(imageView: ImageView, item: MediaItem): Boolean {
        return imageView.drawable != null || fullImageCache.get(item.uri.toString()) != null
    }

    private fun calculateSample(sourceWidth: Int, sourceHeight: Int, targetWidth: Int, targetHeight: Int): Int {
        var sample = 1
        while (sourceWidth / sample > targetWidth * 2 || sourceHeight / sample > targetHeight * 2) sample *= 2
        return sample
    }

    private fun navigateTo(item: MediaItem) {
        trashStore.remove(item.uri)
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        photos = filteredCleanPhotos()
        currentIndex = photos.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
        albumHighlightUri = item.uri.toString()
        completionLastPhoto = null
        switchTab(Mode.CLEAN) {
            mode = Mode.CLEAN
            renderClean()
        }
    }

    private fun showPreview(item: MediaItem) {
        val dialog = Dialog(this)
        val preview = LayoutInflater.from(this).inflate(R.layout.dialog_preview, null)
        val image = preview.findViewById<SubsamplingScaleImageView>(R.id.preview_image)
        dialog.setContentView(preview)
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        dialog.window?.let { forceBlackSystemBars(it) }
        dialog.window?.setLayout(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.MATCH_PARENT
        )
        image.setMinimumScaleType(SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE)
        image.setOrientation(exifOrientationDegrees(exifOrientation(item)))
        image.setImage(ImageSource.uri(item.uri.toString()))
        image.setOnClickListener { dialog.dismiss() }

        preview.findViewById<MaterialButton>(R.id.preview_exit).setOnClickListener { dialog.dismiss() }
        preview.findViewById<MaterialButton>(R.id.preview_info).setOnClickListener { showPhotoInfo(item) }
    }

    private fun sharePhoto(item: MediaItem) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "分享照片"))
    }

    private fun showPhotoInfo(item: MediaItem) {
        val dialog = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_photo_info, null)
        val infoText = view.findViewById<TextView>(R.id.info_text)
        val basicInfo = buildString {
            append("文件名：${item.name}\n")
            append("大小：${formatBytes(item.sizeBytes)}\n")
            append("分辨率：${if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "未知"}\n")
            append(formatPhotoTimes(item, null))
            append("\n正在读取 EXIF 信息…")
        }
        infoText.text = basicInfo
        dialog.setContentView(view)
        dialog.show()
        thumbnailExecutor.execute {
            val exifOriginalDate = readExifOriginalDate(item)
            val exifInfo = readExifDetails(item)
            runOnUiThread {
                if (dialog.isShowing) {
                    val updated = buildString {
                        append("文件名：${item.name}\n")
                        append("大小：${formatBytes(item.sizeBytes)}\n")
                        append("分辨率：${if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "未知"}\n")
                        append(formatPhotoTimes(item, exifOriginalDate))
                    }
                    infoText.text = updated + "\n\n" + exifInfo
                }
            }
        }
    }

    private fun formatPhotoTimes(item: MediaItem, exifOriginalDate: Long?): String {
        fun format(millis: Long?): String = millis?.takeIf { it > 0L }?.let {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(it))
        } ?: "未知"

        val original = exifOriginalDate?.takeIf { it > 0L }
            ?: item.mediaStoreDateTaken.takeIf { it >= 946684800000L }
        return buildString {
            append("拍摄时间：${format(original)}\n")
            append("修改时间：${format(item.dateModified.takeIf { it > 0L }?.times(1000L))}\n")
            append("入库时间：${format(item.dateAdded.takeIf { it > 0L }?.times(1000L))}")
        }
    }

    private fun readExifOriginalDate(item: MediaItem): Long? = runCatching {
        val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.setRequireOriginal(item.uri)
        } else item.uri
        contentResolver.openInputStream(originalUri)?.use { input ->
            val exif = ExifInterface(input)
            val value = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
            value?.let {
                SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time
            }
        }
    }.getOrNull()

    private fun scheduleExifDateEnrichment() {
        if (similarityMode || allAlbumPhotos.isEmpty() || !exifOrderingRunning.compareAndSet(false, true)) return
        val source = allAlbumPhotos
        val albumIdAtStart = selectedAlbumId
        val currentUri = photos.getOrNull(currentIndex)?.uri?.toString()
        val candidates = source.filter {
            it.mediaStoreDateTaken < 946684800000L && !it.exifDateResolved
        }
        if (candidates.isEmpty()) {
            exifOrderingRunning.set(false)
            return
        }
        Thread {
            val replacements = HashMap<String, MediaItem>()
            candidates.forEach { item ->
                val cachedDate = hashCache.getExifDate(item)
                if (cachedDate != null) {
                    replacements[item.uri.toString()] = item.copy(
                        dateTaken = cachedDate.takeIf { it > 0L } ?: item.dateTaken,
                        exifDateResolved = true
                    )
                    return@forEach
                }
                val originalDate = readExifOriginalDate(item)
                hashCache.putExifDate(item, originalDate)
                replacements[item.uri.toString()] = item.copy(
                    dateTaken = originalDate ?: item.dateTaken,
                    exifDateResolved = true
                )
            }
            runOnUiThread {
                exifOrderingRunning.set(false)
                if (isFinishing || similarityMode || selectedAlbumId != albumIdAtStart) return@runOnUiThread
                if (replacements.isEmpty()) return@runOnUiThread
                allAlbumPhotos = allAlbumPhotos.map { replacements[it.uri.toString()] ?: it }
                    .sortedWith(compareByDescending<MediaItem> { it.dateTaken }.thenByDescending { it.id })
                photos = filteredCleanPhotos()
                currentIndex = currentUri?.let { uri ->
                    photos.indexOfFirst { it.uri.toString() == uri }.takeIf { it >= 0 }
                } ?: currentIndex.coerceAtMost(photos.size)
                invalidateAlbumCache()
                renderCurrent()
            }
        }.start()
    }

    private fun readExifDetails(item: MediaItem): String = runCatching {
        val originalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.setRequireOriginal(item.uri)
        } else item.uri
        contentResolver.openInputStream(originalUri)?.use { input ->
            val exif = ExifInterface(input)
            fun value(tag: String): String = exif.getAttribute(tag)?.takeIf { it.isNotBlank() } ?: "未知"
            val make = value(ExifInterface.TAG_MAKE)
            val model = value(ExifInterface.TAG_MODEL)
            val lens = exif.getAttribute("LensModel")
                ?.takeIf { it.isNotBlank() }
                ?: exif.getAttribute("LensMake")?.takeIf { it.isNotBlank() }
                ?: "未知"
            val fNumber = value(ExifInterface.TAG_F_NUMBER)
            val exposure = formatShutterSpeed(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
            val iso = exif.getAttribute("PhotographicSensitivity")
                ?.takeIf { it.isNotBlank() }
                ?: exif.getAttribute("ISOSpeedRatings")?.takeIf { it.isNotBlank() }
                ?: "未知"
            val focalLength = formatFocalLength(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
            val flash = value(ExifInterface.TAG_FLASH)
            val orientation = value(ExifInterface.TAG_ORIENTATION)
            val location = formatMediaStoreLocation(item) ?: readExifLocationText(exif)
            buildString {
                append("拍摄设备：${if (make == "未知") model else "$make $model"}\n")
                append("镜头型号：$lens\n")
                append("光圈：${if (fNumber == "未知") "未知" else "f/$fNumber"}\n")
                append("快门：$exposure\n")
                append("ISO：$iso\n")
                append("焦距：$focalLength\n")
                append("闪光灯：$flash\n")
                append("方向：$orientation\n")
                append("GPS：$location")
            }
        } ?: "EXIF 信息不可用"
    }.getOrElse { "EXIF 信息不可用" }

    private fun readExifLocationText(exif: ExifInterface): String {
        val coordinates = FloatArray(2)
        if (exif.getLatLong(coordinates)) {
            val lat = coordinates[0].toDouble()
            val lon = coordinates[1].toDouble()
            if ((lat != 0.0 || lon != 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0) {
                return String.format(Locale.getDefault(), "%.6f°, %.6f°", lat, lon)
            }
        }
        val latitude = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
        val longitude = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
        if (latitude.isNullOrBlank() || longitude.isNullOrBlank()) return "未知"
        fun dms(value: String): Double? {
            val parts = value.split(",")
            if (parts.size < 3) return null
            fun rational(text: String): Double? {
                val pair = text.trim().split("/")
                return runCatching {
                    if (pair.size == 2) pair[0].trim().toDouble() / pair[1].trim().toDouble()
                    else text.trim().toDouble()
                }.getOrNull()
            }
            val degrees = rational(parts[0]) ?: return null
            val minutes = rational(parts[1]) ?: return null
            val seconds = rational(parts[2]) ?: return null
            return degrees + minutes / 60.0 + seconds / 3600.0
        }
        var lat = dms(latitude) ?: return "未知"
        var lon = dms(longitude) ?: return "未知"
        if (lat == 0.0 && lon == 0.0) return "无 GPS 定位"
        val latRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF).orEmpty()
        val lonRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF).orEmpty()
        if (latRef.equals("S", true)) lat = -lat
        if (lonRef.equals("W", true)) lon = -lon
        return String.format(Locale.getDefault(), "%.6f°, %.6f°", lat, lon)
    }

    private fun formatMediaStoreLocation(item: MediaItem): String? {
        val lat = item.latitude ?: return null
        val lon = item.longitude ?: return null
        if (!lat.isFinite() || !lon.isFinite() ||
            (lat == 0.0 && lon == 0.0) || lat !in -90.0..90.0 || lon !in -180.0..180.0
        ) return null
        return String.format(Locale.getDefault(), "%.6f°, %.6f°", lat, lon)
    }

    private fun parseExifRational(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        val pair = value.trim().split("/")
        return runCatching {
            if (pair.size == 2) pair[0].trim().toDouble() / pair[1].trim().toDouble()
            else value.trim().toDouble()
        }.getOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    }

    private fun formatShutterSpeed(value: String?): String {
        val seconds = parseExifRational(value) ?: return "未知"
        if (seconds <= 0.0) return "未知"
        if (seconds >= 1.0) {
            val whole = seconds.toInt()
            return if (kotlin.math.abs(seconds - whole) < 0.001) "$whole s"
            else String.format(Locale.getDefault(), "%.2f s", seconds)
        }
        val denominator = (1.0 / seconds).let { kotlin.math.round(it).toInt().coerceAtLeast(1) }
        return "1/$denominator s"
    }

    private fun formatFocalLength(value: String?): String {
        val millimeters = parseExifRational(value) ?: return "未知"
        val number = String.format(Locale.getDefault(), "%.2f", millimeters)
            .trimEnd('0').trimEnd('.')
        return "$number mm"
    }

    private fun openAlbumPicker() {
        val dialog = Dialog(this)
        val picker = LayoutInflater.from(this).inflate(R.layout.dialog_album_picker, null)
        val list = picker.findViewById<LinearLayout>(R.id.album_choice_list)
        picker.findViewById<TextView>(R.id.album_picker_title).text = "选择相册"
        dialog.setContentView(picker)
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        dialog.window?.let { forceBlackSystemBars(it) }
        dialog.window?.setLayout(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.MATCH_PARENT
        )
        Thread {
            val albums = repository.queryAlbums()
            runOnUiThread {
                if (!dialog.isShowing) return@runOnUiThread
                albums.forEach { album ->
                    val row = LayoutInflater.from(this).inflate(R.layout.item_album_choice, list, false)
                    val cover = row.findViewById<ImageView>(R.id.album_choice_cover)
                    album.cover?.let { loadThumbnailAsync(cover, it, 48, 48) }
                    row.findViewById<TextView>(R.id.album_choice_name).text = album.name
                    row.findViewById<TextView>(R.id.album_choice_count).text = "${album.count}"
                    row.isSelected = album.id == selectedAlbumId
                    row.setOnClickListener { selectAlbum(album, dialog) }
                    list.addView(row)
                }
            }
        }.start()
    }

    private fun selectAlbum(album: PhotoAlbum, dialog: Dialog) {
        dialog.dismiss()
        selectedAlbumId = album.id
        selectedAlbumName = album.name
        invalidateAlbumCache()
        Thread {
            val selectedPhotos = repository.queryImages(bucketId = selectedAlbumId)
                .filterNot { it.uri.toString() in trashStore.load() }
            runOnUiThread {
                cleanYear = null
                cleanMonth = null
                allAlbumPhotos = selectedPhotos
                photos = selectedPhotos
                currentIndex = 0
                saveBrowseState()
                mode = Mode.ALBUM
                renderAlbum()
            }
        }.start()
    }

    private fun renderTrash() {
        bottomNavigation.visibility = View.VISIBLE
        content.setPadding(
            (24 * resources.displayMetrics.density).toInt(), 0,
            (24 * resources.displayMetrics.density).toInt(), 0
        )
        mode = Mode.TRASH
        bottomNavigation.menu.findItem(R.id.nav_trash).isChecked = true
        title.text = "垃圾箱"
        monthHeader.visibility = View.VISIBLE
        monthArrow.visibility = View.GONE
        similarityButton.visibility = View.GONE
        configureHeaderAction(calendar = false)
        findViewById<MaterialButton>(R.id.hint_button).visibility = View.GONE
        headerLoading.visibility = View.VISIBLE
        content.removeAllViews()
        val session = ++trashSession
        Thread {
            val pendingUris = trashStore.loadNewestFirst()
            val pendingByUri = repository.queryImages().associateBy { it.uri.toString() }
            val pending = pendingUris.mapNotNull { pendingByUri[it] }
            runOnUiThread {
                if (session != trashSession || mode != Mode.TRASH) return@runOnUiThread
                renderTrashContent(pending)
            }
        }.start()
    }

    private fun renderSettings() {
        syncCacheBuildProgress()
        bottomNavigation.visibility = View.VISIBLE
        content.setPadding(
            (24 * resources.displayMetrics.density).toInt(), 0,
            (24 * resources.displayMetrics.density).toInt(), 0
        )
        mode = Mode.SETTINGS
        bottomNavigation.menu.findItem(R.id.nav_settings).isChecked = true
        title.text = "设置"
        subtitle.text = "后台缓存"
        monthHeader.visibility = View.VISIBLE
        monthHeader.isEnabled = false
        monthArrow.visibility = View.GONE
        similarityButton.visibility = View.GONE
        findViewById<MaterialButton>(R.id.hint_button).visibility = View.GONE
        headerLoading.visibility = View.GONE
        content.removeAllViews()

        val view = LayoutInflater.from(this).inflate(R.layout.view_settings, content, false)
        settingsView = view
        val clearCacheButton = view.findViewById<MaterialButton>(R.id.clear_cache_button)
        val rebuildCacheButton = view.findViewById<MaterialButton>(R.id.rebuild_cache_button)
        val cacheSwitch = view.findViewById<MaterialSwitch>(R.id.background_cache_switch)
        val accent = getColor(R.color.qcleaner_accent)
        cacheSwitch.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        cacheSwitch.trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accent, 0xFF303238.toInt())
        )
        cacheSwitch.isChecked = getPreferences(MODE_PRIVATE)
            .getBoolean("background_cache_enabled", false)
        cacheSwitch.setOnCheckedChangeListener { _, enabled ->
            if (enabled && !isBatteryOptimizationIgnored()) {
                showBatteryOptimizationGuide()
            }
            getPreferences(MODE_PRIVATE).edit()
                .putBoolean("background_cache_enabled", enabled)
                .apply()
            if (enabled) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestNotificationPermissionIfNeeded()
                } else {
                    maybeStartBackgroundCacheBuild()
                    showToast("已开始刷新缓存")
                    Handler(Looper.getMainLooper()).postDelayed({
                        if (getPreferences(MODE_PRIVATE).getBoolean("background_cache_enabled", false) &&
                            !cacheBuildRunning.get()
                        ) maybeStartBackgroundCacheBuild()
                    }, 1500L)
                }
            } else {
                val wasBuilding = cacheBuildRunning.get() ||
                    getPreferences(MODE_PRIVATE).getBoolean("cache_build_active", false)
                stopBackgroundCacheBuild()
                showToast(if (wasBuilding) "已停止构建" else "已关闭后台构建缓存")
            }
        }
        clearCacheButton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("清除缓存")
                .setMessage("将删除所有照片哈希缓存，但不会删除照片。确定继续吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除") { _, _ ->
                    if (cacheBuildRunning.get()) {
                        showToast("缓存正在构建，请完成后再清除")
                        return@setPositiveButton
                    }
                    stopBackgroundCacheBuild()
                    getPreferences(MODE_PRIVATE).edit()
                        .remove("cache_build_active")
                        .remove("cache_build_total")
                        .remove("cache_build_done")
                        .apply()
                    cacheExecutor.execute {
                        hashCache.clearAll()
                        runOnUiThread {
                            if (mode == Mode.SETTINGS) {
                                view.findViewById<TextView>(R.id.cache_status)?.text = "缓存已清除"
                                updateSettingsStats(view)
                            }
                            showToast("缓存已清除")
                        }
                    }
                }
                .create().also { dialog ->
                    dialog.show()
                    tintMaterialDialogButtons(dialog)
                }
        }
        rebuildCacheButton.setOnClickListener {
            if (!getPreferences(MODE_PRIVATE).getBoolean("background_cache_enabled", false)) {
                showToast("请先启用后台构建缓存")
                return@setOnClickListener
            }
            if (cacheBuildRunning.get()) {
                showToast("缓存正在构建中")
                return@setOnClickListener
            }
            maybeStartBackgroundCacheBuild(showCompletionToast = true)
            updateSettingsStats(view)
            showToast("已开始刷新缓存")
        }
        content.addView(view)
        setCacheActionButtonsEnabled(!cacheBuildRunning.get())
        updateSettingsStats(view)
    }

    private fun setCacheActionButtonsEnabled(enabled: Boolean) {
        val view = settingsView ?: return
        if (view.parent == null || mode != Mode.SETTINGS) return
        view.findViewById<MaterialButton>(R.id.clear_cache_button)?.apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.45f
        }
        view.findViewById<MaterialButton>(R.id.rebuild_cache_button)?.apply {
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.45f
        }
        view.findViewById<TextView>(R.id.cache_status)?.text = if (enabled) {
            cacheProgressAnimator?.cancel()
            "缓存已最新"
        } else if (cacheBuildTotal <= 0) {
            "正在准备缓存…"
        } else {
            animateCacheProgress(view, cacheBuildDone, cacheBuildTotal)
            "正在构建缓存：$displayedCacheDone/$cacheBuildTotal（${cacheBuildDone * 100 / cacheBuildTotal.coerceAtLeast(1)}%）"
        }
    }

    private fun animateCacheProgress(view: View, targetDone: Int, total: Int) {
        val start = displayedCacheDone
        cacheProgressAnimator?.cancel()
        cacheProgressAnimator = ValueAnimator.ofInt(start, targetDone.coerceIn(0, total)).apply {
            duration = 280L
            addUpdateListener {
                displayedCacheDone = it.animatedValue as Int
                val percent = displayedCacheDone * 100 / total.coerceAtLeast(1)
                view.findViewById<TextView>(R.id.cache_status)?.text =
                    "正在构建缓存：$displayedCacheDone/$total（$percent%）"
            }
            start()
        }
    }

    private fun updateCacheProgressUi() {
        if (mode != Mode.SETTINGS) return
        val view = settingsView ?: return
        if (view.parent == null) return
        syncCacheBuildProgress()
        if (cacheBuildRunning.get()) setCacheActionButtonsEnabled(false)
    }

    private fun updateSettingsStats(view: View) {
        cacheExecutor.execute {
            val stats = hashCache.stats()
            runOnUiThread {
                if (mode != Mode.SETTINGS || view.parent == null) return@runOnUiThread
                val countStart = displayedCacheCount
                val bytesStart = displayedCacheBytes
                cacheStatsAnimator?.cancel()
                cacheStatsAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 280L
                    addUpdateListener {
                        val t = it.animatedFraction
                        val count = (countStart + (stats.count - countStart) * t).toInt()
                        val bytes = (bytesStart + (stats.bytes - bytesStart) * t).toLong()
                        displayedCacheCount = count
                        displayedCacheBytes = bytes
                        view.findViewById<TextView>(R.id.cache_count).text = "已缓存照片：$count 张"
                        view.findViewById<TextView>(R.id.cache_size).text = "缓存占用空间：${formatBytes(bytes)}"
                    }
                    start()
                }
            }
        }
    }

    private fun renderTrashContent(pending: List<MediaItem>) {
        headerLoading.visibility = View.GONE
        content.removeAllViews()
        subtitle.text = "${pending.size} 张  ${formatBytes(pending.sumOf { it.sizeBytes })}"

        if (pending.isEmpty()) {
            val prefs = getPreferences(MODE_PRIVATE)
            val cleanedCount = prefs.getInt("permanently_deleted_count", 0)
            val cleanedBytes = prefs.getLong("permanently_deleted_bytes", 0L)
            addEmpty("垃圾箱是空的", "累计清理 ${cleanedCount} 张照片，释放 ${formatBytes(cleanedBytes)} 空间")
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.view_trash, content, false)
        val list = view.findViewById<LinearLayout>(R.id.trash_list)
        list.layoutTransition = LayoutTransition().apply {
            setDuration(60L)
            enableTransitionType(LayoutTransition.DISAPPEARING)
            enableTransitionType(LayoutTransition.CHANGING)
        }
        val visibleItems = pending.toMutableList()
        pending.forEach { item ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_trash, list, false)
            val thumb = row.findViewById<ImageView>(R.id.thumb)
            val thumbSize = (72 * resources.displayMetrics.density).toInt()
            loadThumbnailAsync(thumb, item, thumbSize, thumbSize)
            val displayName = if (item.name.length > 24) item.name.take(23) + "…" else item.name
            row.findViewById<TextView>(R.id.name).text = "$displayName\n${formatBytes(item.sizeBytes)}"
            row.setOnClickListener { showPreview(item) }
            row.findViewById<MaterialButton>(R.id.restore).setOnClickListener {
                if (!row.isEnabled) return@setOnClickListener
                row.isEnabled = false
                animateTrashRowOut(row) {
                    restoreFromTrash(item, render = false)
                    visibleItems.removeAll { it.uri == item.uri }
                    list.removeView(row)
                    updateTrashSummary(visibleItems)
                    if (visibleItems.isEmpty()) renderTrashContent(emptyList())
                }
            }
            list.addView(row)
        }
        view.findViewById<MaterialButton>(R.id.delete_all_button).setOnClickListener {
            if (visibleItems.isNotEmpty()) permanentlyDelete(visibleItems)
        }
        content.addView(view)
    }

    private fun updateTrashSummary(items: List<MediaItem>) {
        subtitle.text = "${items.size} 张  ${formatBytes(items.sumOf { it.sizeBytes })}"
    }

    private fun animateTrashRowOut(row: View, onEnd: () -> Unit) {
        val distance = (row.width.takeIf { it > 0 } ?: content.width).toFloat()
        row.animate()
            .translationX(-distance)
            .alpha(0f)
            .setDuration(120L)
            .setInterpolator(PathInterpolator(0.22f, 1f, 0.36f, 1f))
            .withEndAction {
                row.animate().cancel()
                onEnd()
            }
            .start()
    }

    private fun animateAllTrashRowsOut(onEnd: () -> Unit) {
        val list = content.findViewById<LinearLayout>(R.id.trash_list)
        if (list == null || list.childCount == 0) {
            onEnd()
            return
        }
        val rows = (0 until list.childCount).map { list.getChildAt(it) }
        rows.forEach { it.isEnabled = false }
        // Remove from the bottom upward so the visible stack closes naturally
        // toward the top instead of making the first row wait for every row.
        list.layoutTransition = null
        var remaining = rows.size
        var finished = false
        rows.asReversed().forEachIndexed { reverseIndex, row ->
            val delay = (reverseIndex * 14L).coerceAtMost(140L)
            row.animate()
                .translationY(-((row.height.takeIf { it > 0 } ?: (row.resources.displayMetrics.density * 96f).toInt()).toFloat()))
                .alpha(0f)
                .setStartDelay(delay)
                .setDuration(220L)
                .setInterpolator(PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .withEndAction {
                    if (row.parent == list) list.removeView(row)
                    remaining--
                    if (remaining == 0 && !finished) {
                        finished = true
                        onEnd()
                    }
                }
                .start()
        }
    }

    private fun addEmpty(emptyTitle: String, emptySubtitle: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.view_empty, content, false)
        view.findViewById<TextView>(R.id.empty_title).text = emptyTitle
        view.findViewById<TextView>(R.id.empty_subtitle).text = emptySubtitle
        content.addView(view)
    }

    private fun moveToTrash(item: MediaItem) {
        val similarityGroupIndex = if (similarityMode) {
            similaritySession?.groups?.indexOfFirst { group -> group.photos.any { it.item.uri == item.uri } }
                ?.takeIf { it >= 0 }
        } else null
        val similarPhoto = if (similarityMode) {
            similaritySession?.groups?.firstOrNull { group -> group.photos.any { it.item.uri == item.uri } }
                ?.photos?.firstOrNull { it.item.uri == item.uri }
        } else null
        lastAction = Action(item, currentIndex, similarityGroupIndex, similarPhoto)
        trashStore.add(item.uri)
        // 相册页面可能保留了已异步加载的旧缩略图，删除后必须使其失效并重新分页加载。
        invalidateAlbumCache()
        allAlbumPhotos = allAlbumPhotos.filterNot { it.uri == item.uri }
        if (similarityMode) {
            val session = similaritySession
            if (session != null) {
                session.groups.forEach { group -> group.photos.removeAll { it.item.uri == item.uri } }
                session.groups.removeAll { it.photos.isEmpty() }
                session.groups.forEachIndexed { index, group ->
                    if (group.id != index + 1) session.groups[index] = group.copy(id = index + 1)
                }
                photos = session.groups.flatMap { group -> group.photos.map { it.item } }
            } else photos = emptyList()
        } else {
            photos = photos.filterNot { it.uri == item.uri }
        }
        currentIndex = if (similarityMode) {
            currentIndex.coerceAtMost((photos.size - 1).coerceAtLeast(0))
        } else {
            currentIndex.coerceAtMost(photos.size)
        }
        syncSimilarityPosition()
        renderClean()
    }

    private fun undo() {
        val action = lastAction ?: return
        trashStore.remove(action.item.uri)
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        if (similarityMode && action.similarPhoto != null) {
            val session = similaritySession
            if (session != null) {
                val groupIndex = action.similarityGroupIndex ?: session.groups.size
                val group = session.groups.getOrNull(groupIndex)
                if (group != null) group.photos.add(action.similarPhoto)
                else session.groups.add(
                    SimilarPhotoGroup(groupIndex + 1, mutableListOf(action.similarPhoto), action.item.uri.toString())
                )
                session.groups.forEachIndexed { index, item ->
                    if (item.id != index + 1) session.groups[index] = item.copy(id = index + 1)
                }
            }
            photos = filteredCleanPhotos()
            currentIndex = photos.indexOfFirst { it.uri == action.item.uri }.coerceAtLeast(0)
        } else {
            photos = filteredCleanPhotos()
            currentIndex = action.oldIndex
        }
        invalidateAlbumCache()
        lastAction = null
        renderCurrent()
    }

    private fun restoreFromTrash(item: MediaItem, render: Boolean = true) {
        trashStore.remove(item.uri)
        if (similarityMode && lastAction?.item?.uri == item.uri) {
            undo()
            return
        }
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        photos = filteredCleanPhotos()
        albumView = null
        if (render) renderCurrent()
    }

    private fun progressText(): String {
        if (photos.isEmpty()) {
            return "0/0"
        }
        return "${(currentIndex + 1).coerceAtMost(photos.size)}/${photos.size}"
    }

    private fun fitCardToPhoto(card: View, item: MediaItem?, stack: FrameLayout) {
        if (item == null || item.width <= 0 || item.height <= 0 || stack.width <= 0 || stack.height <= 0) return
        val orientation = exifOrientation(item)
        val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        val orientedWidth = if (rotated) item.height else item.width
        val orientedHeight = if (rotated) item.width else item.height
        val ratio = orientedHeight.toFloat() / orientedWidth.toFloat()
        var width = stack.width
        var height = (width * ratio).toInt()
        if (height > stack.height) {
            height = stack.height
            width = (height / ratio).toInt()
        }
        card.layoutParams = FrameLayout.LayoutParams(width, height, android.view.Gravity.CENTER)
        card.requestLayout()
    }

    private fun cacheExifOrientation(item: MediaItem) {
        if (exifOrientationCache.get(item.uri.toString()) == null) exifOrientation(item)
    }

    private fun exifOrientation(item: MediaItem): Int {
        val key = item.uri.toString()
        exifOrientationCache.get(key)?.let { return it }
        val orientation = runCatching {
            contentResolver.openInputStream(item.uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        exifOrientationCache.put(key, orientation)
        return orientation
    }

    private fun exifOrientationDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }

    private fun applyExifOrientation(bitmap: android.graphics.Bitmap, orientation: Int): android.graphics.Bitmap {
        if (orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            return bitmap
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return runCatching {
            android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }.getOrDefault(bitmap)
    }

    private enum class Swipe { UP, LEFT, RIGHT }

    private fun animateSwipe(card: View, direction: Swipe, onEnd: () -> Unit) {
        isAnimating = true
        val distance = (if (direction == Swipe.UP) card.height else card.width).coerceAtLeast(1)
        val animator = card.animate()
            .setDuration(130L)
            .setInterpolator(if (direction == Swipe.UP) AccelerateInterpolator(1.4f) else DecelerateInterpolator(1.6f))
        when (direction) {
            Swipe.UP -> animator.translationY(-distance.toFloat())
            Swipe.LEFT -> animator.translationX(-distance.toFloat())
            Swipe.RIGHT -> animator.translationX(distance.toFloat())
        }
        animator.withEndAction {
            card.animate().cancel()
            isAnimating = false
            onEnd()
        }.start()
    }

    private fun horizontalButtonAnimationDuration(): Long {
        val now = SystemClock.uptimeMillis()
        val interval = if (lastHorizontalButtonTapAt == 0L) 130L else now - lastHorizontalButtonTapAt
        lastHorizontalButtonTapAt = now
        return interval.coerceIn(55L, 130L)
    }

    private fun animateHorizontalSwipe(
        current: View,
        adjacent: View,
        direction: Swipe,
        width: Int,
        duration: Long = 130L,
        onEnd: () -> Unit
    ) {
        if (isAnimating) return
        isAnimating = true
        val out = if (direction == Swipe.LEFT) -width.toFloat() else width.toFloat()
        current.animate().cancel()
        adjacent.animate().cancel()
        AnimatorSet().apply {
            setDuration(duration.coerceIn(55L, 130L))
            interpolator = DecelerateInterpolator(1.7f)
            playTogether(
                ObjectAnimator.ofFloat(current, View.TRANSLATION_X, current.translationX, out),
                ObjectAnimator.ofFloat(adjacent, View.TRANSLATION_X, adjacent.translationX, 0f)
            )
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    current.translationX = out
                    adjacent.translationX = 0f
                    isAnimating = false
                    onEnd()
                }
            })
            start()
        }
    }

    private fun revealCleanPage(page: View, imageView: ImageView, item: MediaItem, oldPage: View, attempts: Int = 0) {
        if (imageReady(imageView, item) || attempts >= 60) {
            page.visibility = View.VISIBLE
            content.removeView(oldPage)
            return
        }
        page.postDelayed({ revealCleanPage(page, imageView, item, oldPage, attempts + 1) }, 16L)
    }

    private fun bounce(card: View, direction: Swipe) {
        if (isAnimating) return
        isAnimating = true
        val amount = 28f * if (direction == Swipe.LEFT) -1f else 1f
        card.animate()
            .translationX(amount)
            .setDuration(55L)
            .setInterpolator(DecelerateInterpolator(1.8f))
            .withEndAction {
                card.animate()
                    .translationX(0f)
                    .setDuration(100L)
                    .setInterpolator(DecelerateInterpolator(1.6f))
                    .withEndAction { isAnimating = false }
                    .start()
            }
            .start()
    }

    private fun permanentlyDelete(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val uris = items.map { it.uri }
        pendingDeleteUris = uris
        pendingDeleteBytes = items.sumOf { it.sizeBytes }
        if (Build.VERSION.SDK_INT >= 30) {
            val intent = MediaStore.createDeleteRequest(contentResolver, uris)
            startIntentSenderForResult(intent.intentSender, deleteRequest, null, 0, 0, 0)
        } else {
            val deletedItems = items.filter {
                runCatching { contentResolver.delete(it.uri, null, null) }.getOrDefault(0) > 0
            }
            val deleted = deletedItems.size
            recordPermanentCleanup(deleted, deletedItems.sumOf { it.sizeBytes })
            uris.forEach(hashCache::remove)
            pendingDeleteUris = emptyList()
            pendingDeleteBytes = 0L
            trashStore.clear()
            animateAllTrashRowsOut {
                if (mode == Mode.TRASH) renderTrashContent(emptyList())
                showToast("已删除 $deleted 张照片")
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == deleteRequest && resultCode == RESULT_OK) {
            val deletedCount = pendingDeleteUris.size
            val deletedBytes = pendingDeleteBytes
            recordPermanentCleanup(deletedCount, deletedBytes)
            pendingDeleteUris.forEach(hashCache::remove)
            pendingDeleteUris = emptyList()
            pendingDeleteBytes = 0L
            trashStore.clear()
            animateAllTrashRowsOut {
                if (mode == Mode.TRASH) renderTrashContent(emptyList())
                showToast("删除完成")
            }
        } else if (requestCode == deleteRequest) {
            pendingDeleteUris = emptyList()
            pendingDeleteBytes = 0L
            showToast("已取消删除")
        } else if (requestCode == moveRequest) {
            val items = pendingMoveItems
            val path = pendingMoveRelativePath
            pendingMoveItems = emptyList()
            pendingMoveRelativePath = null
            if (resultCode == RESULT_OK && path != null) {
                performMoveSelectedPhotos(items, path)
            } else {
                showToast("已取消移动")
            }
        }
    }

    override fun onBackPressed() {
        if (mode == Mode.ALBUM && albumSelectionMode) {
            exitAlbumSelectionMode()
            return
        }
        super.onBackPressed()
    }

    private fun recordPermanentCleanup(count: Int, bytes: Long) {
        if (count <= 0) return
        val prefs = getPreferences(MODE_PRIVATE)
        prefs.edit()
            .putInt(
                "permanently_deleted_count",
                prefs.getInt("permanently_deleted_count", 0) + count
            )
            .putLong(
                "permanently_deleted_bytes",
                prefs.getLong("permanently_deleted_bytes", 0L) + bytes
            )
            .apply()
    }

    private fun showMessage(message: String) {
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).setAnchorView(bottomNavigation).show()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun tintMaterialDialogButtons(dialog: androidx.appcompat.app.AlertDialog) {
        val accent = getColor(R.color.qcleaner_accent)
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setTextColor(accent)
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.setTextColor(accent)
        dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)?.setTextColor(accent)
    }

    private fun forceBlackSystemBars(window: android.view.Window) {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= 28) window.navigationBarDividerColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.decorView.setBackgroundColor(Color.BLACK)
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1000L * 1024L * 1024L -> "%.2f GB".format(bytes / 1024f / 1024f / 1024f)
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024f)
        else -> "$bytes B"
    }

    override fun onPause() {
        saveBrowseState()
        super.onPause()
    }

    override fun onDestroy() {
        mediaStoreHandler.removeCallbacks(mediaStoreRefreshRunnable)
        val cacheStillRunning = cacheBuildRunning.get() ||
            getPreferences(MODE_PRIVATE).getBoolean("cache_build_active", false)
        if (!cacheStillRunning) stopBackgroundCacheBuild()
        thumbnailExecutor.shutdownNow()
        fullImageExecutor.shutdownNow()
        similarityExecutor.shutdownNow()
        if (!cacheStillRunning) cacheExecutor.shutdownNow()
        hashCache.close()
        super.onDestroy()
    }
}
