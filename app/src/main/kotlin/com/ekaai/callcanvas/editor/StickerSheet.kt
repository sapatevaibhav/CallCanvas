package com.ekaai.callcanvas.editor

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.ekaai.callcanvas.assets.AssetKind
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.assets.OnlineSticker
import com.ekaai.callcanvas.assets.OnlineStickerRepository
import com.ekaai.callcanvas.data.AssetEntity
import com.ekaai.callcanvas.render.Stickers
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Bottom sheet for picking online stickers (non-GIF), searching by keyword, or choosing saved/built-in stickers.
 */
@Suppress("TooManyFunctions")
class StickerSheet(
    private val activity: Activity,
    private val imported: List<Pair<AssetEntity, File>>,
    private val onBuiltIn: (String) -> Unit,
    private val onAsset: (AssetEntity) -> Unit,
    private val onImport: () -> Unit,
) {
    private val bgColor = activity.getProperBackgroundColor()
    private val textColor = activity.getProperTextColor()
    private val accentColor = activity.getProperPrimaryColor()
    private val handler = Handler(Looper.getMainLooper())
    private val assetRepo by lazy { AssetRepository.get(activity) }

    private lateinit var dialog: BottomSheetDialog
    private lateinit var searchInput: EditText
    private lateinit var clearButton: ImageView
    private lateinit var chipsRow: LinearLayout
    private lateinit var recycler: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var downloadingOverlay: FrameLayout
    private lateinit var statusBox: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var retryButton: TextView
    private lateinit var savedFallbackButton: TextView

    private val adapter = StickerAdapter()
    private var dismissed = false
    private var selectedTab: Tab = Tab.Popular
    private var activeQuery: String = ""
    private var requestToken = 0
    private var nextPage: Int? = null
    private var loadingPage = false
    private var importingOnline = false
    private var suppressTextWatch = false
    private var pendingSearch: Runnable? = null

    private sealed class Tab(val labelRes: Int?, val rawLabel: String? = null) {
        data object Popular : Tab(R.string.cc_sticker_popular)
        data object Saved : Tab(R.string.cc_saved_stickers)
        data class Tag(val query: String) : Tab(null, query)
    }

    private sealed class GridItem {
        data class Online(val sticker: OnlineSticker) : GridItem()
        data class Imported(val asset: AssetEntity, val file: File) : GridItem()
        data class BuiltIn(val id: String, val resId: Int) : GridItem()
        data object ImportAction : GridItem()
    }

    fun show() {
        dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            addView(buildHeader())
            addView(buildSearchBar())
            addView(buildChipsBar())
            addView(buildContentArea())
        }
        dialog.setOnDismissListener {
            dismissed = true
            pendingSearch?.let { handler.removeCallbacks(it) }
        }
        dialog.setContentView(root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.show()

        renderChips()
        loadPopular(reset = true)
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()

    private fun buildHeader(): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(HEADER_H_DP), dp(HEADER_TOP_DP), dp(HEADER_END_DP), dp(HEADER_BOTTOM_DP))
        val title = TextView(activity).apply {
            setText(R.string.cc_tool_sticker)
            textSize = TITLE_TEXT_SP
            setTextColor(textColor)
        }
        addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val importAction = TextView(activity).apply {
            setText(R.string.cc_import_sticker)
            textSize = ACTION_TEXT_SP
            setTextColor(accentColor)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_plus_vector, 0, 0, 0)
            compoundDrawablePadding = dp(SMALL_GAP_DP)
            compoundDrawableTintList = ColorStateList.valueOf(accentColor)
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(activity, org.fossify.commons.R.drawable.ripple_all_corners)
            setPadding(dp(CHIP_H_DP), dp(CHIP_V_DP), dp(CHIP_H_DP), dp(CHIP_V_DP))
            setOnClickListener {
                dialog.dismiss()
                onImport()
            }
        }
        addView(importAction)
    }

    private fun buildSearchBar(): View {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(SEARCH_RADIUS_DP).toFloat()
                setColor(ColorUtils.setAlphaComponent(textColor, SEARCH_FILL_ALPHA))
            }
            setPadding(dp(SEARCH_INNER_DP), 0, dp(SMALL_GAP_DP), 0)
        }
        val icon = ImageView(activity).apply {
            setImageResource(R.drawable.ic_search_vector)
            imageTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, MUTED_ALPHA))
        }
        box.addView(icon, LinearLayout.LayoutParams(dp(SEARCH_ICON_DP), dp(SEARCH_ICON_DP)))

        searchInput = EditText(activity).apply {
            setHint(R.string.cc_search_stickers)
            setTextColor(textColor)
            setHintTextColor(ColorUtils.setAlphaComponent(textColor, MUTED_ALPHA))
            textSize = SEARCH_TEXT_SP
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(SMALL_GAP_DP), dp(SEARCH_V_DP), dp(SMALL_GAP_DP), dp(SEARCH_V_DP))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    pendingSearch?.let { handler.removeCallbacks(it) }
                    runSearch(text.toString())
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val query = s?.toString().orEmpty()
                    clearButton.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                    if (!suppressTextWatch) scheduleSearch(query)
                }
            })
        }
        box.addView(searchInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        clearButton = ImageView(activity).apply {
            setImageResource(R.drawable.cc_ic_close)
            imageTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, MUTED_ALPHA))
            contentDescription = activity.getString(R.string.cc_clear)
            visibility = View.GONE
            setPadding(dp(SMALL_GAP_DP), dp(SMALL_GAP_DP), dp(SMALL_GAP_DP), dp(SMALL_GAP_DP))
            setOnClickListener { searchInput.setText("") }
        }
        box.addView(clearButton, LinearLayout.LayoutParams(dp(CLEAR_SIZE_DP), dp(CLEAR_SIZE_DP)))

        return FrameLayout(activity).apply {
            setPadding(dp(HEADER_H_DP), 0, dp(HEADER_H_DP), dp(SMALL_GAP_DP))
            addView(box, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun buildChipsBar(): View {
        chipsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(HEADER_H_DP), dp(TINY_DP), dp(HEADER_H_DP), dp(SMALL_GAP_DP))
        }
        return HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipsRow)
        }
    }

    private fun renderChips() {
        val tabs = listOf(Tab.Popular, Tab.Saved) + QUICK_TAGS.map { Tab.Tag(it) }
        chipsRow.removeAllViews()
        tabs.forEach { tab ->
            val selected = activeQuery.isEmpty() && tab == selectedTab
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(CHIP_GAP_DP) }
            chipsRow.addView(chipView(tab, selected), params)
        }
    }

    private fun chipView(tab: Tab, selected: Boolean): TextView = TextView(activity).apply {
        text = tab.labelRes?.let { activity.getString(it) } ?: tab.rawLabel
        textSize = CHIP_TEXT_SP
        setTextColor(if (selected) contrastColor(accentColor) else textColor)
        background = chipBackground(selected)
        setPadding(dp(CHIP_H_DP), dp(CHIP_V_DP), dp(CHIP_H_DP), dp(CHIP_V_DP))
        setOnClickListener { onTabClicked(tab) }
    }

    private fun chipBackground(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(CHIP_RADIUS_DP).toFloat()
        if (selected) {
            setColor(accentColor)
        } else {
            setStroke(dp(1), ColorUtils.setAlphaComponent(textColor, OUTLINE_ALPHA))
        }
    }

    private fun onTabClicked(tab: Tab) {
        selectedTab = tab
        if (searchInput.text?.isNotEmpty() == true) {
            pendingSearch?.let { handler.removeCallbacks(it) }
            suppressTextWatch = true
            searchInput.setText("")
            suppressTextWatch = false
        }
        activeQuery = ""
        renderChips()
        when (tab) {
            Tab.Popular -> loadPopular(reset = true)
            Tab.Saved -> showSavedStickers()
            is Tab.Tag -> loadSearch(tab.query)
        }
    }

    private fun buildContentArea(): View {
        val height = (activity.resources.displayMetrics.heightPixels * SHEET_HEIGHT_FRACTION).roundToInt()
        val container = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, height)
        }
        val layoutManager = GridLayoutManager(activity, COLUMNS)
        recycler = RecyclerView(activity).apply {
            this.layoutManager = layoutManager
            adapter = this@StickerSheet.adapter
            setPadding(dp(GRID_PADDING_DP), 0, dp(GRID_PADDING_DP), dp(GRID_PADDING_DP))
            clipToPadding = false
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0 || selectedTab != Tab.Popular || activeQuery.isNotEmpty()) return
                    val total = layoutManager.itemCount
                    val last = layoutManager.findLastVisibleItemPosition()
                    if (!loadingPage && nextPage != null && last >= total - PREFETCH_THRESHOLD) {
                        loadPopular(reset = false)
                    }
                }
            })
        }
        container.addView(recycler, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        progress = ProgressBar(activity).apply { visibility = View.GONE }
        container.addView(
            progress,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER),
        )

        statusBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(HEADER_H_DP), dp(HEADER_H_DP), dp(HEADER_H_DP), dp(HEADER_H_DP))
        }
        statusText = TextView(activity).apply {
            textSize = ACTION_TEXT_SP
            setTextColor(ColorUtils.setAlphaComponent(textColor, MUTED_ALPHA))
            gravity = Gravity.CENTER
        }
        retryButton = actionPill(R.string.cc_retry) { retryLast() }
        savedFallbackButton = actionPill(R.string.cc_saved_stickers) { onTabClicked(Tab.Saved) }
        val buttonsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(CHIP_H_DP), 0, 0)
            addView(retryButton)
            addView(View(activity), LinearLayout.LayoutParams(dp(SMALL_GAP_DP), 1))
            addView(savedFallbackButton)
        }
        statusBox.addView(statusText)
        statusBox.addView(buttonsRow)
        container.addView(statusBox, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))

        downloadingOverlay = FrameLayout(activity).apply {
            setBackgroundColor(ColorUtils.setAlphaComponent(bgColor, OVERLAY_ALPHA))
            visibility = View.GONE
            isClickable = true
            addView(ProgressBar(activity), FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        }
        container.addView(downloadingOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        return container
    }

    private fun actionPill(textRes: Int, onClick: () -> Unit) = TextView(activity).apply {
        setText(textRes)
        textSize = CHIP_TEXT_SP
        setTextColor(accentColor)
        background = GradientDrawable().apply {
            cornerRadius = dp(CHIP_RADIUS_DP).toFloat()
            setStroke(dp(1), accentColor)
        }
        setPadding(dp(HEADER_H_DP), dp(CHIP_V_DP), dp(HEADER_H_DP), dp(CHIP_V_DP))
        setOnClickListener { onClick() }
    }

    private fun scheduleSearch(query: String) {
        pendingSearch?.let { handler.removeCallbacks(it) }
        val task = Runnable { runSearch(query) }
        pendingSearch = task
        handler.postDelayed(task, SEARCH_DEBOUNCE_MS)
    }

    private fun runSearch(rawQuery: String) {
        val trimmed = rawQuery.trim()
        activeQuery = trimmed
        renderChips()
        if (trimmed.isEmpty()) {
            when (val tab = selectedTab) {
                Tab.Popular -> loadPopular(reset = true)
                Tab.Saved -> showSavedStickers()
                is Tab.Tag -> loadSearch(tab.query)
            }
        } else {
            loadSearch(trimmed)
        }
    }

    private fun retryLast() {
        val currentTab = selectedTab
        when {
            activeQuery.isNotEmpty() -> loadSearch(activeQuery)
            currentTab is Tab.Tag -> loadSearch(currentTab.query)
            else -> loadPopular(reset = true)
        }
    }

    private fun loadPopular(reset: Boolean) {
        val pageToLoad = if (reset) 1 else (nextPage ?: return)
        val token = if (reset) ++requestToken else requestToken
        loadingPage = true
        if (reset) {
            nextPage = null
            adapter.submit(emptyList())
            showLoadingState()
        }
        ensureBackgroundThread {
            val result = try {
                Result.success(OnlineStickerRepository.fetchPopular(pageToLoad))
            } catch (e: IOException) {
                Result.failure(e)
            }
            activity.runOnUiThread {
                if (dismissed || activity.isDestroyed || token != requestToken) return@runOnUiThread
                loadingPage = false
                result.onSuccess { page ->
                    nextPage = page.nextPage
                    val newItems = page.items.map { GridItem.Online(it) }
                    val combined = if (reset) newItems else adapter.items + newItems
                    if (combined.isEmpty()) {
                        showStatus(R.string.cc_sticker_no_results, showRetry = false)
                    } else {
                        showGrid(combined)
                    }
                }.onFailure {
                    if (reset) showStatus(R.string.cc_sticker_load_failed, showRetry = true)
                }
            }
        }
    }

    private fun loadSearch(query: String) {
        val token = ++requestToken
        nextPage = null
        loadingPage = true
        adapter.submit(emptyList())
        showLoadingState()
        ensureBackgroundThread {
            val result = try {
                Result.success(OnlineStickerRepository.search(query))
            } catch (e: IOException) {
                Result.failure(e)
            }
            activity.runOnUiThread {
                if (dismissed || activity.isDestroyed || token != requestToken) return@runOnUiThread
                loadingPage = false
                result.onSuccess { page ->
                    val items = page.items.map { GridItem.Online(it) }
                    if (items.isEmpty()) {
                        showStatus(R.string.cc_sticker_no_results, showRetry = false)
                    } else {
                        showGrid(items)
                    }
                }.onFailure {
                    showStatus(R.string.cc_sticker_load_failed, showRetry = true)
                }
            }
        }
    }

    private fun showSavedStickers() {
        requestToken++
        loadingPage = false
        nextPage = null
        val items = buildList {
            imported.forEach { (asset, file) -> add(GridItem.Imported(asset, file)) }
            Stickers.builtIn.forEach { (id, res) -> add(GridItem.BuiltIn(id, res)) }
            add(GridItem.ImportAction)
        }
        showGrid(items)
    }

    private fun showLoadingState() {
        progress.visibility = View.VISIBLE
        statusBox.visibility = View.GONE
        recycler.visibility = View.GONE
    }

    private fun showGrid(items: List<GridItem>) {
        progress.visibility = View.GONE
        statusBox.visibility = View.GONE
        recycler.visibility = View.VISIBLE
        adapter.submit(items)
    }

    private fun showStatus(messageRes: Int, showRetry: Boolean) {
        progress.visibility = View.GONE
        recycler.visibility = View.GONE
        statusBox.visibility = View.VISIBLE
        statusText.setText(messageRes)
        retryButton.visibility = if (showRetry) View.VISIBLE else View.GONE
        savedFallbackButton.visibility = View.VISIBLE
    }

    private fun importOnlineSticker(sticker: OnlineSticker) {
        if (importingOnline) return
        importingOnline = true
        downloadingOverlay.visibility = View.VISIBLE
        ensureBackgroundThread {
            var tempFile: File? = null
            val asset = try {
                tempFile = OnlineStickerRepository.downloadToTempFile(sticker.imageUrl, activity.cacheDir)
                assetRepo.import(Uri.fromFile(tempFile), AssetKind.STICKER)
            } catch (_: IOException) {
                null
            } finally {
                tempFile?.delete()
            }
            activity.runOnUiThread {
                if (dismissed || activity.isDestroyed) return@runOnUiThread
                importingOnline = false
                downloadingOverlay.visibility = View.GONE
                if (asset == null) {
                    activity.toast(R.string.cc_import_failed)
                } else {
                    dialog.dismiss()
                    onAsset(asset)
                }
            }
        }
    }

    private fun contrastColor(color: Int) =
        if (ColorUtils.calculateLuminance(color) > LUMINANCE_MID) Color.BLACK else Color.WHITE

    private inner class StickerAdapter : RecyclerView.Adapter<StickerAdapter.Holder>() {
        var items: List<GridItem> = emptyList()
            private set

        private val cellSize = (activity.resources.displayMetrics.widthPixels - dp(GRID_PADDING_DP * 2)) / COLUMNS

        fun submit(newItems: List<GridItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = dp(CELL_PADDING_DP)
                setPadding(pad, pad, pad, pad)
                background = ContextCompat.getDrawable(activity, org.fossify.commons.R.drawable.ripple_all_corners)
                layoutParams = RecyclerView.LayoutParams(cellSize, cellSize)
            }
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val view = holder.image
            Glide.with(view).clear(view)
            view.imageTintList = null
            when (val item = items[position]) {
                is GridItem.Online -> {
                    view.contentDescription = item.sticker.name
                    Glide.with(view)
                        .load(item.sticker.imageUrl)
                        .override(cellSize)
                        .fitCenter()
                        .into(view)
                    view.setOnClickListener { importOnlineSticker(item.sticker) }
                }

                is GridItem.Imported -> {
                    view.contentDescription = activity.getString(R.string.cc_tool_sticker)
                    val request = if (item.asset.animated) {
                        Glide.with(view).asDrawable()
                    } else {
                        Glide.with(view).asBitmap()
                    }
                    request.load(item.file).override(cellSize).fitCenter().into(view)
                    view.setOnClickListener {
                        dialog.dismiss()
                        onAsset(item.asset)
                    }
                }

                is GridItem.BuiltIn -> {
                    view.contentDescription = item.id
                    view.setImageResource(item.resId)
                    view.setOnClickListener {
                        dialog.dismiss()
                        onBuiltIn(item.id)
                    }
                }

                GridItem.ImportAction -> {
                    view.contentDescription = activity.getString(R.string.cc_import_sticker)
                    view.setImageResource(R.drawable.ic_plus_vector)
                    view.imageTintList = ColorStateList.valueOf(accentColor)
                    view.setOnClickListener {
                        dialog.dismiss()
                        onImport()
                    }
                }
            }
        }

        inner class Holder(val image: ImageView) : RecyclerView.ViewHolder(image)
    }

    companion object {
        private const val COLUMNS = 4
        private const val PREFETCH_THRESHOLD = 8
        private const val SEARCH_DEBOUNCE_MS = 350L
        private const val SHEET_HEIGHT_FRACTION = 0.56f
        private const val TITLE_TEXT_SP = 18f
        private const val ACTION_TEXT_SP = 14f
        private const val SEARCH_TEXT_SP = 14f
        private const val CHIP_TEXT_SP = 13f
        private const val HEADER_H_DP = 16
        private const val HEADER_TOP_DP = 14
        private const val HEADER_BOTTOM_DP = 10
        private const val HEADER_END_DP = 10
        private const val SMALL_GAP_DP = 8
        private const val TINY_DP = 2
        private const val CHIP_GAP_DP = 6
        private const val CHIP_H_DP = 12
        private const val CHIP_V_DP = 6
        private const val CHIP_RADIUS_DP = 16
        private const val SEARCH_RADIUS_DP = 22
        private const val SEARCH_INNER_DP = 12
        private const val SEARCH_V_DP = 10
        private const val SEARCH_ICON_DP = 18
        private const val CLEAR_SIZE_DP = 32
        private const val GRID_PADDING_DP = 8
        private const val CELL_PADDING_DP = 8
        private const val SEARCH_FILL_ALPHA = 0x16
        private const val MUTED_ALPHA = 0x99
        private const val OUTLINE_ALPHA = 0x55
        private const val OVERLAY_ALPHA = 0xAA
        private const val LUMINANCE_MID = 0.5
        private val QUICK_TAGS = listOf("Love", "Cute", "Funny", "Cat", "Happy", "Cool", "Anime")
    }
}
