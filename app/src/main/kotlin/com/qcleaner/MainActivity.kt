package com.qcleaner

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.DatePickerDialog
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.ColorDrawable
import android.media.ExifInterface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.util.LruCache
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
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
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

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

    private var photos = emptyList<MediaItem>()
    private var allAlbumPhotos = emptyList<MediaItem>()
    private var cleanMonth: Pair<Int, Int>? = null
    private var monthPickerExpanded = false
    private var completionLastPhoto: MediaItem? = null
    private var similaritySession: SimilarDetectionSession? = null
    private var similarityMode = false
    private val similarityExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var currentIndex = 0
    private var mode = Mode.CLEAN
    private var lastAction: Action? = null
    private var downY = 0f
    private var downX = 0f
    private var isAnimating = false
    private var isTabSwitchAnimating = false
    private var preserveCleanPage = false
    private var similarityIndicatorX: Float? = null
    private var albumGrid: GridLayout? = null
    private var albumScroll: ScrollView? = null
    private var albumLoading: View? = null
    private var albumOffset = 0
    private var albumHasMore = true
    private var albumLoadingNow = false
    private var albumDateWindowMode = false
    private var albumWindowLoading = false
    private var albumWindowCanLoadOlder = true
    private var albumWindowCanLoadNewer = true
    private var albumWindowOldestDate = Long.MIN_VALUE
    private var albumWindowNewestDate = Long.MIN_VALUE
    private var albumUserTouching = false
    private var albumSession = 0
    private var albumTargetUri: String? = null
    private val albumItems = mutableListOf<MediaItem>()
    private var albumView: View? = null
    private var trashSession = 0
    private var selectedAlbumId: String? = null
    private var selectedAlbumName = "全部照片"
    private val albumPageSize = 48
    private val thumbnailExecutor: ExecutorService = Executors.newFixedThreadPool(3)
    private val fullImageExecutor: ExecutorService = Executors.newFixedThreadPool(2)
    private val thumbnailCache = object : LruCache<String, android.graphics.Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount / 1024
    }
    private val fullImageCache = object : LruCache<String, android.graphics.Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount / 1024
    }

    private val permissionRequest = 40
    private val deleteRequest = 41

    private enum class Mode { CLEAN, ALBUM, TRASH }
    private data class Action(
        val item: MediaItem,
        val oldIndex: Int,
        val similarityGroupIndex: Int? = null,
        val similarPhoto: SimilarPhoto? = null
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = getColor(R.color.qcleaner_background)
        window.navigationBarColor = getColor(R.color.qcleaner_background)

        setContentView(R.layout.activity_main)
        root = findViewById(R.id.root)
        content = findViewById(R.id.content)
        bottomNavigation = findViewById(R.id.bottom_navigation)
        title = findViewById(R.id.title)
        subtitle = findViewById(R.id.subtitle)
        monthHeader = findViewById(R.id.month_header)
        monthArrow = findViewById(R.id.month_arrow)
        headerLoading = findViewById(R.id.header_loading)
        similarityButton = findViewById(R.id.similarity_button)
        findViewById<MaterialButton>(R.id.hint_button).setOnClickListener {
            if (mode == Mode.ALBUM) showAlbumDatePicker() else showOperationTips()
        }
        monthHeader.setOnClickListener {
            if (mode == Mode.CLEAN && !similarityMode && headerLoading.visibility != View.VISIBLE) {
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
                        albumView = null
                        similarityButton.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        similarityButton.iconTint = ColorStateList.valueOf(Color.WHITE)
                        similarityButton.visibility = View.VISIBLE
                        renderClean()
                    }
                    .show()
            } else if (mode == Mode.CLEAN) {
                showSimilarityConfig()
            }
        }
        repository = MediaRepository(this)
        trashStore = TrashStore(this)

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
                else -> false
            }
        }

        if (hasPhotoPermission()) refresh() else requestPhotoPermission()
    }

    private fun switchTab(target: Mode, render: () -> Unit) {
        if (mode == target || isTabSwitchAnimating) return
        isTabSwitchAnimating = true
        // 先更新标题，避免等待内容过渡和相册首批数据后标题才变化。
        title.text = when (target) {
            Mode.CLEAN -> if (similarityMode) "相似照片检测" else getString(R.string.app_name)
            Mode.ALBUM -> "相册"
            Mode.TRASH -> "垃圾箱"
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == permissionRequest && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) refresh()
        else showMessage("QCleaner 需要照片访问权限")
    }

    private fun refresh() {
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        photos = filteredCleanPhotos()
        currentIndex = currentIndex.coerceIn(0, photos.size)
        renderCurrent()
    }

    private fun renderCurrent() {
        when (mode) {
            Mode.CLEAN -> renderClean()
            Mode.ALBUM -> renderAlbum()
            Mode.TRASH -> renderTrash()
        }
    }

    private fun renderClean() {
        val oldContent = if (preserveCleanPage && mode == Mode.CLEAN) content.getChildAt(0) else null
        preserveCleanPage = false
        mode = Mode.CLEAN
        bottomNavigation.menu.findItem(R.id.nav_clean).isChecked = true
        title.text = if (similarityMode) "相似照片检测" else getString(R.string.app_name)
        monthHeader.visibility = View.VISIBLE
        monthHeader.isEnabled = !similarityMode
        monthArrow.visibility = if (similarityMode) View.GONE else View.VISIBLE
        similarityButton.visibility = View.VISIBLE
        monthArrow.rotation = if (monthPickerExpanded) 90f else 0f
        configureHeaderAction(calendar = false)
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
        val stack = view.findViewById<FrameLayout>(R.id.photo_stack)
        val previousCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val currentCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val nextCard = LayoutInflater.from(this).inflate(R.layout.item_photo_card, stack, false)
        val previous = photos.getOrNull(currentIndex - 1)
        val next = photos.getOrNull(currentIndex + 1)
        val previousImage = previousCard.findViewById<ImageView>(R.id.photo_image)
        val currentImage = currentCard.findViewById<ImageView>(R.id.photo_image)
        val nextImage = nextCard.findViewById<ImageView>(R.id.photo_image)
        previous?.let { fullImageCache.get(it.uri.toString())?.let(previousImage::setImageBitmap) }
        fullImageCache.get(item.uri.toString())?.let(currentImage::setImageBitmap)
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
        val undo = view.findViewById<MaterialButton>(R.id.undo_button)
        val previousButton = view.findViewById<MaterialButton>(R.id.previous_button)
        val trashCurrentButton = view.findViewById<MaterialButton>(R.id.trash_current_button)
        val shareButton = view.findViewById<MaterialButton>(R.id.share_button)
        val nextButton = view.findViewById<MaterialButton>(R.id.next_button)
        undo.isEnabled = lastAction != null
        previousButton.isEnabled = previous != null
        nextButton.isEnabled = true
        trashCurrentButton.isEnabled = true
        undo.setOnClickListener { undo() }
        trashCurrentButton.setOnClickListener {
            if (!isAnimating) animateSwipe(currentCard, Swipe.UP) { moveToTrash(item) }
        }
        shareButton.setOnClickListener { sharePhoto(item) }
        previousButton.setOnClickListener {
            if (previous != null && imageReady(previousImage, previous)) {
                animateHorizontalSwipe(currentCard, previousCard, Swipe.RIGHT, stack.width) { preserveCleanPage = true; currentIndex--; renderClean() }
            } else if (previous != null) showToast("上一张图片正在加载")
        }
        nextButton.setOnClickListener {
            if (next != null && imageReady(nextImage, next)) {
                animateHorizontalSwipe(currentCard, nextCard, Swipe.LEFT, stack.width) { preserveCleanPage = true; currentIndex++; renderClean() }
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
                MotionEvent.ACTION_POINTER_DOWN -> true
                MotionEvent.ACTION_UP -> {
                    val deltaX = event.rawX - downX
                    val deltaY = event.rawY - downY
                    if (kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) && deltaY < -100f) {
                        animateSwipe(currentCard, Swipe.UP) { moveToTrash(item) }
                    } else if (kotlin.math.abs(deltaX) > 100f) {
                        if (currentIndex == photos.lastIndex) {
                            completeFromLast(item, currentCard)
                        } else if (deltaX < 0f && currentIndex < photos.lastIndex && next != null && imageReady(nextImage, next)) {
                            animateHorizontalSwipe(currentCard, nextCard, Swipe.LEFT, stack.width) { preserveCleanPage = true; currentIndex++; renderClean() }
                        } else if (deltaX > 0f && currentIndex > 0 && previous != null && imageReady(previousImage, previous)) {
                            animateHorizontalSwipe(currentCard, previousCard, Swipe.RIGHT, stack.width) { preserveCleanPage = true; currentIndex--; renderClean() }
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
        if (!getPreferences(MODE_PRIVATE).getBoolean("operation_tips_shown", false)) {
            view.post { showOperationTips(firstLaunch = true) }
        }
    }

    private fun showOperationTips(firstLaunch: Boolean = false) {
        if (firstLaunch) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("operation_tips_shown", true).apply()
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.operation_tips_title)
            .setMessage(R.string.operation_tips_message)
            .setPositiveButton(R.string.understood, null)
            .show()
    }

    private fun showSimilarityConfig() {
        val prefs = getPreferences(MODE_PRIVATE)
        val savedTimeEnabled = prefs.getBoolean("similar_time_enabled", true)
        val savedTimeMinutes = prefs.getInt("similar_time_minutes", 3).coerceIn(0, 60)
        val savedPlaceEnabled = prefs.getBoolean("similar_place_enabled", true)
        val savedPlaceMeters = prefs.getInt("similar_place_meters", 50).coerceIn(10, 100)
        val savedThreshold = prefs.getInt("similar_threshold", 90).coerceIn(50, 95)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
        }
        val timeSwitch = android.widget.Switch(this).apply { text = "启用时间范围检测"; isChecked = savedTimeEnabled }
        val timeValue = TextView(this).apply { text = "时间范围：$savedTimeMinutes 分钟"; setTextColor(Color.WHITE) }
        val timeSeek = android.widget.SeekBar(this).apply {
            max = 60
            progress = savedTimeMinutes
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) { timeValue.text = "时间范围：$value 分钟" }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
            })
        }
        val placeSwitch = android.widget.Switch(this).apply { text = "启用地点范围检测"; isChecked = savedPlaceEnabled }
        val placeValue = TextView(this).apply { text = "地点范围：$savedPlaceMeters 米"; setTextColor(Color.WHITE) }
        val placeSeek = android.widget.SeekBar(this).apply {
            max = 90
            progress = savedPlaceMeters - 10
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) { placeValue.text = "地点范围：${value + 10} 米" }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
            })
        }
        val thresholdValue = TextView(this).apply { text = "相似度阈值：$savedThreshold%"; setTextColor(Color.WHITE) }
        val thresholdSeek = android.widget.SeekBar(this).apply {
            max = 45
            progress = savedThreshold - 50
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
        listOf(timeValue, timeSeek, placeValue, placeSeek).forEach(::indent)
        addSpaced(timeSwitch, 4); addSpaced(timeValue, 8); addSpaced(timeSeek, 2)
        addSpaced(placeSwitch, 18); addSpaced(placeValue, 8); addSpaced(placeSeek, 2)
        addSpaced(thresholdValue, 18); addSpaced(thresholdSeek, 2)
        MaterialAlertDialogBuilder(this)
            .setTitle("相似照片检测")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始计算") { _, _ ->
                prefs.edit()
                    .putBoolean("similar_time_enabled", timeSwitch.isChecked)
                    .putInt("similar_time_minutes", timeSeek.progress)
                    .putBoolean("similar_place_enabled", placeSwitch.isChecked)
                    .putInt("similar_place_meters", placeSeek.progress + 10)
                    .putInt("similar_threshold", thresholdSeek.progress + 50)
                    .apply()
                startSimilarityDetection(
                    if (timeSwitch.isChecked) timeSeek.progress else 0,
                    if (placeSwitch.isChecked) placeSeek.progress + 10 else 0,
                    50 + thresholdSeek.progress
                )
            }
            .show()
    }

    private fun startSimilarityDetection(timeMinutes: Int, distanceMeters: Int, threshold: Int) {
        val source = filteredCleanPhotos()
        if (source.size < 2) {
            showToast("当前范围内照片不足")
            return
        }
        headerLoading.visibility = View.VISIBLE
        similarityButton.visibility = View.GONE
        monthHeader.isEnabled = false
        monthArrow.visibility = View.GONE
        title.text = "相似照片检测"
        subtitle.text = "正在计算相似照片 0%"
        similarityExecutor.execute {
            val groups = SimilarityDetector(this).detect(source, timeMinutes, distanceMeters, threshold) { progress ->
                runOnUiThread { if (mode == Mode.CLEAN) subtitle.text = "正在计算相似照片 $progress%" }
            }
                runOnUiThread {
                    headerLoading.visibility = View.GONE
                    similarityButton.visibility = View.VISIBLE
                    monthHeader.isEnabled = true
                    if (groups.isEmpty()) {
                    monthHeader.isEnabled = true
                    monthArrow.visibility = View.VISIBLE
                    title.text = getString(R.string.app_name)
                    showToast("没有找到相似照片")
                    subtitle.text = cleanProgressText()
                    } else {
                        similaritySession = SimilarDetectionSession(selectedAlbumId, cleanMonth, timeMinutes, distanceMeters, threshold, groups.toMutableList())
                        similarityMode = true
                        photos = groups.flatMap { group -> group.photos.map { it.item } }
                        currentIndex = 0
                        completionLastPhoto = null
                        similarityButton.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        similarityButton.iconTint = ColorStateList.valueOf(0xFF4CAF50.toInt())
                        renderClean()
                        showToast("发现 ${groups.size} 组相似照片")
                    }
                }
        }
    }

    private fun filteredCleanPhotos(): List<MediaItem> {
        if (similarityMode) return similaritySession?.groups?.flatMap { group -> group.photos.map { it.item } }.orEmpty()
        val selected = cleanMonth ?: return allAlbumPhotos
        return allAlbumPhotos.filter { item ->
            val calendar = Calendar.getInstance().apply { timeInMillis = item.dateTaken }
            calendar.get(Calendar.YEAR) == selected.first &&
                calendar.get(Calendar.MONTH) == selected.second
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
        val monthValues = listOf<Pair<Int, Int>?>(null) + months
        val labels = listOf("全部照片") + months.map { "${it.first}年${it.second + 1}月" }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("选择年月")
            .setItems(labels.toTypedArray()) { _, which ->
                val currentUri = photos.getOrNull(currentIndex)?.uri
                cleanMonth = monthValues[which]
                photos = filteredCleanPhotos()
                albumView = null
                completionLastPhoto = null
                monthPickerExpanded = false
                animateMonthArrow(false)
                currentIndex = currentUri?.let { uri -> photos.indexOfFirst { it.uri == uri } }
                    ?.takeIf { it >= 0 } ?: 0
                lastAction = null
                renderClean()
            }
            .create()
        dialog.setOnDismissListener {
            monthPickerExpanded = false
            animateMonthArrow(false)
            if (mode == Mode.CLEAN) subtitle.text = cleanProgressText()
        }
        dialog.show()
    }

    private fun cleanProgressText(): String {
        if (similarityMode) {
            val session = similaritySession
            if (session != null && session.groups.isNotEmpty()) {
                val group = session.groups.getOrNull(session.groupIndex)
                val scope = cleanMonth?.let { "${it.first}年${it.second + 1}月" } ?: "全部照片"
                return "$scope 第${session.groupIndex + 1}/${session.groups.size}组 第${session.photoIndex + 1}/${group?.photos?.size ?: 0}张"
            }
        }
        val label = cleanMonth?.let { "${it.first}年${it.second + 1}月" } ?: "全部照片"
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
        val selected = cleanMonth ?: return null
        val start = Calendar.getInstance().apply {
            clear()
            set(selected.first, selected.second, 1, 0, 0, 0)
        }.timeInMillis
        val end = Calendar.getInstance().apply {
            clear()
            set(selected.first, selected.second + 1, 1, 0, 0, 0)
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
        val action = lastAction
        if (action != null && action.oldIndex >= photos.size) {
            animateCompletionReturn { undo() }
            return
        }
        completionLastPhoto?.let { item ->
            animateCompletionReturn {
                currentIndex = photos.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
                completionLastPhoto = null
                renderClean()
            }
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
        val validDates = allAlbumPhotos.map { it.dateTaken }.filter { it >= 946684800000L }
        if (validDates.isEmpty()) {
            showToast("当前相册没有可用日期")
            return
        }
        val minDate = validDates.minOrNull() ?: return
        val maxDate = validDates.maxOrNull() ?: return
        val initial = allAlbumPhotos.firstOrNull { it.uri == photos.getOrNull(currentIndex)?.uri }
            ?.dateTaken?.takeIf { it >= 946684800000L } ?: maxDate
        val initialCalendar = Calendar.getInstance().apply { timeInMillis = initial }
        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val selected = Calendar.getInstance().apply {
                    set(year, month, dayOfMonth, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                jumpAlbumToDate(selected)
            },
            initialCalendar.get(Calendar.YEAR),
            initialCalendar.get(Calendar.MONTH),
            initialCalendar.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.minDate = minDate
            datePicker.maxDate = maxDate
        }.show()
    }

    private fun jumpAlbumToDate(selectedDate: Long) {
        if (cleanMonth != null && !isDateInMonth(selectedDate, cleanMonth!!)) {
            cleanMonth = null
            photos = allAlbumPhotos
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
        albumTargetUri = target.uri.toString()
        val loadedIndex = albumItems.indexOfFirst { it.uri == target.uri }
        if (loadedIndex >= 0) {
            val cell = albumGrid?.getChildAt(loadedIndex)
            if (cell != null) albumScroll?.scrollTo(0, cell.top)
            syncAlbumCurrentPhoto()
            updateAlbumDate(albumScroll?.scrollY ?: 0)
        } else if (!albumLoadingNow) {
            albumLoadingNow = true
            albumLoading?.visibility = View.VISIBLE
            val session = albumSession
            Thread {
                val nearby = repository.queryImagesAroundDate(
                    bucketId = selectedAlbumId,
                    dateTaken = target.dateTaken,
                    limit = albumPageSize * 3,
                    dateTakenFrom = albumDateBounds()?.first,
                    dateTakenTo = albumDateBounds()?.second
                )
                val pending = trashStore.load()
                val page = nearby.filterNot { it.uri.toString() in pending }
                runOnUiThread {
                    if (session != albumSession || mode != Mode.ALBUM) return@runOnUiThread
                    albumLoadingNow = false
                    albumLoading?.visibility = View.GONE
                    albumDateWindowMode = true
                    albumHasMore = false
                    albumOffset = 0
                    albumWindowCanLoadOlder = nearby.size >= albumPageSize * 3
                    albumWindowCanLoadNewer = nearby.size >= albumPageSize * 3
                    albumWindowOldestDate = page.minOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
                    albumWindowNewestDate = page.maxOfOrNull { it.dateTaken } ?: Long.MIN_VALUE
                    albumItems.clear()
                    albumGrid?.removeAllViews()
                    appendAlbumPage(page)
                    syncAlbumCurrentPhoto()
                }
            }.start()
        }
    }

    private fun renderAlbum() {
        mode = Mode.ALBUM
        bottomNavigation.menu.findItem(R.id.nav_album).isChecked = true
        title.text = "相册"
        monthHeader.visibility = View.VISIBLE
        monthArrow.visibility = View.GONE
        similarityButton.visibility = View.GONE
        findViewById<MaterialButton>(R.id.hint_button).visibility = if (similarityMode) View.GONE else View.VISIBLE
        configureHeaderAction(calendar = similarityMode.not())
        content.removeAllViews()
        if (similarityMode) {
            renderSimilarityAlbum()
            return
        }
        albumView?.let { cachedView ->
            content.addView(cachedView)
            syncAlbumCurrentPhoto()
            updateAlbumDate(albumScroll?.scrollY ?: 0)
            return
        }
        subtitle.text = "按时间倒序加载"
        val view = LayoutInflater.from(this).inflate(R.layout.view_album, content, false)
        albumView = view
        val grid = view.findViewById<GridLayout>(R.id.album_grid)
        albumGrid = grid
        albumLoading = headerLoading
        view.findViewById<TextView>(R.id.current_album_name).text = selectedAlbumName
        view.findViewById<View>(R.id.album_selector_bar).setOnClickListener { openAlbumPicker() }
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
        albumSession++
        val session = albumSession
        val scroll = view.findViewById<ScrollView>(R.id.album_scroll)
        albumScroll = scroll
        // 相册到达边界时不显示系统 overscroll 回弹，避免松手后内容看起来回滚。
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        albumTargetUri = photos.getOrNull(currentIndex)?.uri?.toString()
        // 只记录手势状态，不拦截 ScrollView 事件；分页在松手后触发，避免改变内容高度干扰拖动。
        scroll.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> albumUserTouching = true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    albumUserTouching = false
                    scroll.postDelayed({ maybeLoadAlbumEdge(session) }, 80L)
                }
            }
            false
        }
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateAlbumDate(scrollY)
            maybeLoadAlbumEdge(session)
        }
        content.addView(view)
        loadAlbumPage(session)
    }

    private fun renderSimilarityAlbum() {
        val session = similaritySession ?: return
        subtitle.text = "${session.groups.size} 组相似照片"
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
        var targetGroupView: View? = null
        session.groups.forEachIndexed { groupIndex, group ->
            val label = TextView(this).apply {
                text = "第${groupIndex + 1}组"
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(8, 18, 8, 10)
            }
            groupsContainer.addView(label, LinearLayout.LayoutParams(-1, -2))
            if (groupIndex == session.groupIndex) targetGroupView = label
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
                card.strokeWidth = if (similar.item.uri == photos.getOrNull(currentIndex)?.uri) 5 else 1
                card.strokeColor = if (similar.item.uri == photos.getOrNull(currentIndex)?.uri) getColor(R.color.qcleaner_accent) else Color.WHITE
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
        scroll.post { targetGroupView?.let { scroll.scrollTo(0, it.top) } }
        content.addView(view)
    }

    private fun navigateToSimilarityPhoto() {
        switchTab(Mode.CLEAN) {
            mode = Mode.CLEAN
            renderClean()
        }
    }

    private fun maybeLoadAlbumEdge(session: Int) {
        val scroll = albumScroll ?: return
        val grid = albumGrid ?: return
        if (albumUserTouching) return
        val scrollY = scroll.scrollY
        if (albumDateWindowMode) {
            val atTop = scrollY <= 0
            val atBottom = scrollY + scroll.height >= grid.height - scroll.height
            if (atTop && albumWindowCanLoadNewer && !albumWindowLoading) {
                loadAlbumAdjacent(session, older = false)
            } else if (atBottom && albumWindowCanLoadOlder && !albumWindowLoading) {
                loadAlbumAdjacent(session, older = true)
            }
        } else if (scrollY + scroll.height >= grid.height - scroll.height && !albumLoadingNow && albumHasMore) {
            loadAlbumPage(session)
        }
    }

    private fun loadAlbumPage(session: Int) {
        if (albumLoadingNow || !albumHasMore) return
        albumLoadingNow = true
        albumLoading?.visibility = View.VISIBLE
        val offset = albumOffset
        Thread {
            val bounds = albumDateBounds()
            val rawPage = repository.queryImages(
                bucketId = selectedAlbumId,
                limit = albumPageSize,
                offset = offset,
                dateTakenFrom = bounds?.first,
                dateTakenTo = bounds?.second
            )
            val pending = trashStore.load()
            val page = rawPage.filterNot { it.uri.toString() in pending }
            runOnUiThread {
                if (session != albumSession || mode != Mode.ALBUM) return@runOnUiThread
                albumLoadingNow = false
                albumLoading?.visibility = View.GONE
                albumOffset += rawPage.size
                albumHasMore = rawPage.size == albumPageSize
                if (page.isEmpty() && offset == 0) {
                    addEmpty("暂无照片", "系统图库中没有可显示的照片")
                } else {
                    appendAlbumPage(page)
                    if (albumTargetUri != null && albumHasMore) loadAlbumPage(session)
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
        Thread {
            val raw = if (older) {
                val bounds = albumDateBounds()
                repository.queryImages(
                    bucketId = selectedAlbumId,
                    limit = albumPageSize,
                    dateTakenFrom = bounds?.first,
                    dateTakenTo = minOf(cursor, bounds?.second ?: cursor),
                    sortDescending = true
                )
            } else {
                val bounds = albumDateBounds()
                repository.queryImages(
                    bucketId = selectedAlbumId,
                    limit = albumPageSize,
                    dateTakenFrom = maxOf(cursor, bounds?.first ?: cursor),
                    dateTakenTo = bounds?.second,
                    sortDescending = false
                ).sortedWith(compareByDescending<MediaItem> { it.dateTaken }.thenByDescending { it.id })
            }
            val pending = trashStore.load()
            val page = raw.filterNot { it.uri.toString() in pending }
                .filterNot { item -> albumItems.any { it.uri == item.uri } }
            runOnUiThread {
                if (session != albumSession || mode != Mode.ALBUM) return@runOnUiThread
                albumWindowLoading = false
                albumLoading?.visibility = View.GONE
                if (raw.size < albumPageSize || page.isEmpty()) {
                    if (older) albumWindowCanLoadOlder = false else albumWindowCanLoadNewer = false
                }
                if (page.isNotEmpty()) {
                    if (older) {
                        albumWindowOldestDate = minOf(albumWindowOldestDate, page.minOf { it.dateTaken })
                        appendAlbumPage(page)
                    } else {
                        albumWindowNewestDate = maxOf(albumWindowNewestDate, page.maxOf { it.dateTaken })
                        prependAlbumPage(page, oldScrollY)
                    }
                }
            }
        }.start()
    }

    private fun appendAlbumPage(page: List<MediaItem>) {
        val grid = albumGrid ?: return
        val scroll = albumScroll
        val oldScrollY = scroll?.scrollY ?: 0
        val oldMaxScroll = ((grid.height - (scroll?.height ?: 0)).coerceAtLeast(0))
        val wasAtBottom = oldMaxScroll > 0 && oldScrollY >= oldMaxScroll - 8
        albumItems.addAll(page)
        val cellSize = resources.displayMetrics.widthPixels / 4
        val currentUri = photos.getOrNull(currentIndex)?.uri
        page.forEach { item ->
            val absoluteIndex = grid.childCount
            val cell = LayoutInflater.from(this).inflate(R.layout.item_album, grid, false)
            val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
            val albumImage = cell.findViewById<ImageView>(R.id.album_item_image)
            loadThumbnailAsync(albumImage, item, cellSize, cellSize)
            card.strokeWidth = if (item.uri == currentUri) 5 else 0
            card.strokeColor = if (item.uri == currentUri) getColor(R.color.qcleaner_accent) else 0x00000000
            card.setOnClickListener { navigateTo(item) }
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
                grid.post { albumScroll?.scrollTo(0, cell.top) }
            }
        }
        updateAlbumDate(albumScroll?.scrollY ?: 0)
        grid.post {
            val currentScroll = albumScroll ?: return@post
            val newMaxScroll = (grid.height - currentScroll.height).coerceAtLeast(0)
            if (wasAtBottom) {
                currentScroll.scrollTo(0, newMaxScroll)
            } else if (oldScrollY > 0) {
                currentScroll.scrollTo(0, oldScrollY.coerceAtMost(newMaxScroll))
            }
        }
    }

    private fun prependAlbumPage(page: List<MediaItem>, oldScrollY: Int) {
        val grid = albumGrid ?: return
        val cellSize = resources.displayMetrics.widthPixels / 4
        val currentUri = photos.getOrNull(currentIndex)?.uri
        page.asReversed().forEach { item ->
            val cell = LayoutInflater.from(this).inflate(R.layout.item_album, grid, false)
            val card = cell.findViewById<MaterialCardView>(R.id.album_item_card)
            val albumImage = cell.findViewById<ImageView>(R.id.album_item_image)
            loadThumbnailAsync(albumImage, item, cellSize, cellSize)
            card.strokeWidth = if (item.uri == currentUri) 5 else 0
            card.strokeColor = if (item.uri == currentUri) getColor(R.color.qcleaner_accent) else 0x00000000
            card.setOnClickListener { navigateTo(item) }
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

    private fun syncAlbumCurrentPhoto() {
        val grid = albumGrid ?: return
        val currentUri = photos.getOrNull(currentIndex)?.uri
        var currentChild: View? = null
        for (index in 0 until grid.childCount) {
            val card = grid.getChildAt(index).findViewById<MaterialCardView>(R.id.album_item_card)
            val item = albumItems.getOrNull(index)
            val selected = item?.uri == currentUri
            card.strokeWidth = if (selected) 5 else 0
            card.strokeColor = if (selected) getColor(R.color.qcleaner_accent) else 0x00000000
            if (selected) currentChild = grid.getChildAt(index)
        }
        currentChild?.let { child ->
            albumScroll?.post { albumScroll?.scrollTo(0, child.top) }
        }
    }

    private fun updateAlbumDate(scrollY: Int) {
        val grid = albumGrid ?: return
        val visibleIndex = (0 until grid.childCount).firstOrNull { index ->
            grid.getChildAt(index).bottom > scrollY
        } ?: return
        val dateTaken = albumItems.getOrNull(visibleIndex)?.dateTaken ?: return
        subtitle.text = if (dateTaken > 0) {
            SimpleDateFormat("yyyy年MM月dd日", Locale.getDefault()).format(Date(dateTaken))
        } else {
            "日期未知"
        }
    }


    private fun loadThumbnailAsync(imageView: ImageView, item: MediaItem, width: Int, height: Int) {
        val targetWidth = width.coerceAtLeast(1)
        val targetHeight = height.coerceAtLeast(1)
        val key = item.uri.toString()
        imageView.tag = key
        thumbnailCache.get(key)?.let {
            imageView.setImageBitmap(it)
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
                    if (imageView.tag == key) imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun loadFullImageAsync(imageView: ImageView, item: MediaItem, width: Int, height: Int) {
        val targetWidth = width.coerceAtLeast(1)
        val targetHeight = height.coerceAtLeast(1)
        val key = item.uri.toString()
        imageView.tag = key
        fullImageCache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }
        fullImageExecutor.execute {
            val bitmap = runCatching {
                if (Build.VERSION.SDK_INT >= 28) {
                    val source = ImageDecoder.createSource(contentResolver, item.uri)
                    ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.setTargetSize(targetWidth, targetHeight)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val sample = calculateSample(bounds.outWidth, bounds.outHeight, targetWidth, targetHeight)
                    @Suppress("DEPRECATION")
                    contentResolver.openInputStream(item.uri)?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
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
        val date = if (item.dateTaken > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(item.dateTaken))
        } else "未知"
        val basicInfo = buildString {
            append("文件名：${item.name}\n")
            append("大小：${formatBytes(item.sizeBytes)}\n")
            append("分辨率：${if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else "未知"}\n")
            append("拍摄时间：$date\n")
            append("\n正在读取 EXIF 信息…")
        }
        infoText.text = basicInfo
        dialog.setContentView(view)
        dialog.show()
        thumbnailExecutor.execute {
            val exifInfo = readExifDetails(item.uri)
            runOnUiThread {
                if (dialog.isShowing) infoText.text = basicInfo.removeSuffix("\n正在读取 EXIF 信息…") + "\n\n" + exifInfo
            }
        }
    }

    private fun readExifDetails(uri: android.net.Uri): String = runCatching {
        contentResolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            fun value(tag: String): String = exif.getAttribute(tag)?.takeIf { it.isNotBlank() } ?: "未知"
            val make = value(ExifInterface.TAG_MAKE)
            val model = value(ExifInterface.TAG_MODEL)
            val lens = exif.getAttribute("LensModel")
                ?.takeIf { it.isNotBlank() }
                ?: exif.getAttribute("LensMake")?.takeIf { it.isNotBlank() }
                ?: "未知"
            val fNumber = value(ExifInterface.TAG_F_NUMBER)
            val exposure = value(ExifInterface.TAG_EXPOSURE_TIME)
            val iso = exif.getAttribute("PhotographicSensitivity")
                ?.takeIf { it.isNotBlank() }
                ?: exif.getAttribute("ISOSpeedRatings")?.takeIf { it.isNotBlank() }
                ?: "未知"
            val focalLength = value(ExifInterface.TAG_FOCAL_LENGTH)
            val flash = value(ExifInterface.TAG_FLASH)
            val orientation = value(ExifInterface.TAG_ORIENTATION)
            val location = readExifLocationText(exif)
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
        val latitude = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
        val longitude = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
        if (latitude.isNullOrBlank() || longitude.isNullOrBlank()) return "未知"
        val latRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF).orEmpty()
        val lonRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF).orEmpty()
        return "${latitude.trim()} ${latRef.trim()}, ${longitude.trim()} ${lonRef.trim()}"
    }

    private fun openAlbumPicker() {
        val dialog = Dialog(this)
        val picker = LayoutInflater.from(this).inflate(R.layout.dialog_album_picker, null)
        val list = picker.findViewById<LinearLayout>(R.id.album_choice_list)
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
        albumView = null
        Thread {
            val selectedPhotos = repository.queryImages(bucketId = selectedAlbumId)
                .filterNot { it.uri.toString() in trashStore.load() }
            runOnUiThread {
                cleanMonth = null
                allAlbumPhotos = selectedPhotos
                photos = selectedPhotos
                currentIndex = 0
                mode = Mode.ALBUM
                renderAlbum()
            }
        }.start()
    }

    private fun renderTrash() {
        mode = Mode.TRASH
        bottomNavigation.menu.findItem(R.id.nav_trash).isChecked = true
        title.text = "垃圾箱"
        monthHeader.visibility = View.VISIBLE
        monthArrow.visibility = View.GONE
        similarityButton.visibility = View.GONE
        configureHeaderAction(calendar = false)
        headerLoading.visibility = View.VISIBLE
        content.removeAllViews()
        val session = ++trashSession
        Thread {
            val pendingUris = trashStore.load()
            val pending = repository.queryImages().filter { it.uri.toString() in pendingUris }
            runOnUiThread {
                if (session != trashSession || mode != Mode.TRASH) return@runOnUiThread
                renderTrashContent(pending)
            }
        }.start()
    }

    private fun renderTrashContent(pending: List<MediaItem>) {
        headerLoading.visibility = View.GONE
        content.removeAllViews()
        subtitle.text = "${pending.size} 张 · ${formatBytes(pending.sumOf { it.sizeBytes })}"

        if (pending.isEmpty()) {
            addEmpty("垃圾箱是空的", "上滑照片后，它们会出现在这里")
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.view_trash, content, false)
        val list = view.findViewById<LinearLayout>(R.id.trash_list)
        pending.forEach { item ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_trash, list, false)
            val thumb = row.findViewById<ImageView>(R.id.thumb)
            val thumbSize = (72 * resources.displayMetrics.density).toInt()
            loadThumbnailAsync(thumb, item, thumbSize, thumbSize)
            val displayName = if (item.name.length > 24) item.name.take(23) + "…" else item.name
            row.findViewById<TextView>(R.id.name).text = "$displayName\n${formatBytes(item.sizeBytes)}"
            row.setOnClickListener { showPreview(item) }
            row.findViewById<MaterialButton>(R.id.restore).setOnClickListener {
                restoreFromTrash(item)
                showToast("已恢复照片")
            }
            list.addView(row)
        }
        view.findViewById<MaterialButton>(R.id.delete_all_button).setOnClickListener { permanentlyDelete(pending) }
        content.addView(view)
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
        albumView = null
        lastAction = null
        renderCurrent()
    }

    private fun restoreFromTrash(item: MediaItem) {
        trashStore.remove(item.uri)
        if (similarityMode && lastAction?.item?.uri == item.uri) {
            undo()
            return
        }
        allAlbumPhotos = repository.queryImages(bucketId = selectedAlbumId)
            .filterNot { it.uri.toString() in trashStore.load() }
        photos = filteredCleanPhotos()
        albumView = null
        renderCurrent()
    }

    private fun progressText(): String {
        if (photos.isEmpty()) {
            val completed = lastAction?.oldIndex?.plus(1)
            return if (completed != null) "$completed/$completed" else "0/0"
        }
        return "${(currentIndex + 1).coerceAtMost(photos.size)}/${photos.size}"
    }

    private fun fitCardToPhoto(card: View, item: MediaItem?, stack: FrameLayout) {
        if (item == null || item.width <= 0 || item.height <= 0 || stack.width <= 0 || stack.height <= 0) return
        val ratio = item.height.toFloat() / item.width.toFloat()
        var width = stack.width
        var height = (width * ratio).toInt()
        if (height > stack.height) {
            height = stack.height
            width = (height / ratio).toInt()
        }
        card.layoutParams = FrameLayout.LayoutParams(width, height, android.view.Gravity.CENTER)
        card.requestLayout()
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

    private fun animateHorizontalSwipe(current: View, adjacent: View, direction: Swipe, width: Int, onEnd: () -> Unit) {
        isAnimating = true
        val out = if (direction == Swipe.LEFT) -width.toFloat() else width.toFloat()
        current.animate().cancel()
        adjacent.animate().cancel()
        AnimatorSet().apply {
            duration = 130L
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
        if (Build.VERSION.SDK_INT >= 30) {
            val intent = MediaStore.createDeleteRequest(contentResolver, uris)
            startIntentSenderForResult(intent.intentSender, deleteRequest, null, 0, 0, 0)
        } else {
            val deleted = uris.count { runCatching { contentResolver.delete(it, null, null) }.getOrDefault(0) > 0 }
            trashStore.clear()
            refresh()
            showToast("已删除 $deleted 张照片")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == deleteRequest && resultCode == RESULT_OK) {
            trashStore.clear()
            refresh()
            showToast("删除完成")
        } else if (requestCode == deleteRequest) {
            showToast("已取消删除")
        }
    }

    private fun showMessage(message: String) {
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).setAnchorView(bottomNavigation).show()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024f)
        else -> "$bytes B"
    }

    override fun onDestroy() {
        thumbnailExecutor.shutdownNow()
        fullImageExecutor.shutdownNow()
        similarityExecutor.shutdownNow()
        super.onDestroy()
    }
}
