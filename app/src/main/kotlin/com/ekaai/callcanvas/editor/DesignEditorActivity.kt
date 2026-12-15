package com.ekaai.callcanvas.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.ekaai.callcanvas.assets.AssetKind
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.data.AssetEntity
import com.ekaai.callcanvas.data.DesignRepository
import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.CanvasConfig
import com.ekaai.callcanvas.design.CropRect
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignJson
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.PresetLibrary
import com.ekaai.callcanvas.design.ShapeKind
import com.ekaai.callcanvas.design.Stroke
import com.ekaai.callcanvas.design.SwipeOrientation
import com.ekaai.callcanvas.library.CallScreenPreviewActivity
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAsset
import com.ekaai.callcanvas.render.RenderAssets
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.showKeyboard
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityDesignEditorBinding

@Suppress("TooManyFunctions")
class DesignEditorActivity : SimpleActivity(), EditorHost, EditorCanvasView.Listener {
    private val binding by viewBinding(ActivityDesignEditorBinding::inflate)
    private val repository by lazy { DesignRepository.get(this) }
    private val assetRepository by lazy { AssetRepository.get(this) }

    private var editorState: EditorState? = null
    override val state get() = editorState!!

    private var assets = RenderAssets.EMPTY
    private var values = DynamicValues.SAMPLE
    private var panelCollapsed = false
    private var drawing = false
    private var importTarget: ImportTarget? = null
    private lateinit var panel: PropertiesPanel
    private lateinit var factory: ElementFactory

    private sealed class ImportTarget {
        data object NewImage : ImportTarget()
        data object NewSticker : ImportTarget()
        data object Background : ImportTarget()
        data class Replace(val id: String, val kind: AssetKind = AssetKind.IMAGE) : ImportTarget()
    }

    private val pickMedia = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = importTarget
        importTarget = null
        if (uri != null && target != null) importAsset(uri, target)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.editorToolsScroll))
        values = DynamicValues(
            callerName = intent.getStringExtra(EXTRA_CALLER_NAME) ?: DynamicValues.SAMPLE.callerName,
            phoneNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: DynamicValues.SAMPLE.phoneNumber,
            numberLabel = if (intent.hasExtra(EXTRA_CALLER_NUMBER)) "" else DynamicValues.SAMPLE.numberLabel,
            photoUri = intent.getStringExtra(EXTRA_CALLER_PHOTO),
        )

        val textColor = getProperTextColor()
        val builder = PanelBuilder(
            activity = this,
            container = binding.editorPanelContent,
            textColor = textColor,
            accentColor = getProperPrimaryColor(),
            onContinuousStart = { state.beginTransaction() },
            onContinuousEnd = {
                state.endTransaction()
                refresh(rebuildPanel = false)
            },
        )
        panel = PropertiesPanel(this, this, builder)
        binding.editorCanvas.listener = this
        binding.editorPanelHeader.setOnClickListener { togglePanel() }
        binding.editorPanelToggle.imageTintList = ColorStateList.valueOf(textColor)
        binding.editorPanelTitle.setTextColor(textColor)
        binding.editorPanel.setBackgroundColor(getProperBackgroundColor())
        binding.editorToolsScroll.setBackgroundColor(getProperBackgroundColor())
        setupToolbar()
        setupTools()
        readSafeArea()
        load(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.editorAppbar, NavigationIcon.Arrow)
        updateMenu()
    }

    private fun load(savedInstanceState: Bundle?) {
        val deviceAspect = deviceAspect()
        binding.editorCanvas.previewAspect = deviceAspect
        val restoredJson = savedInstanceState?.getString(STATE_DOCUMENT)
        val designId = intent.getStringExtra(EXTRA_DESIGN_ID)
        ensureBackgroundThread {
            val restored = restoredJson?.let { DesignJson.default.decodeOrNull(it) }
            val loaded = restored ?: designId?.let { repository.getDesign(it) }
            val document = when {
                loaded == null -> ElementFactory.blankDocument(
                    DesignRepository.newId(),
                    getString(R.string.cc_untitled_design),
                    deviceAspect,
                )
                // Presets are never edited in place; the editor works on a copy that is saved as a new design.
                PresetLibrary.isPreset(loaded.id) -> loaded.copy(
                    id = DesignRepository.newId(),
                    sourcePresetId = loaded.id,
                    createdAt = 0L,
                    updatedAt = 0L,
                )
                else -> loaded
            }
            val resolved = RenderAssets.resolve(document, assetRepository)
            val missing = assetRepository.findMissing(document.assetIds())
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (!intent.hasExtra(EXTRA_CALLER_NAME)) {
                    values = DynamicValues.sampleForPreset(document.sourcePresetId ?: document.id)
                }
                assets = resolved
                factory = ElementFactory(document.canvas.aspectRatio)
                val editor = EditorState(document)
                if (restored == null && loaded != null && !PresetLibrary.isPreset(loaded.id)) editor.markSaved(document)
                editorState = editor
                if (missing.isNotEmpty()) toast(R.string.cc_missing_assets)
                refresh(rebuildPanel = true)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        editorState?.let { outState.putString(STATE_DOCUMENT, DesignJson.default.encode(it.document)) }
    }

    private fun deviceAspect(): Float {
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val metrics = android.util.DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
            metrics.widthPixels to metrics.heightPixels
        }
        val ratio = minOf(w, h).toFloat() / maxOf(w, h).toFloat()
        return if (ratio.isFinite() && ratio in MIN_ASPECT..1f) ratio else CanvasConfig().aspectRatio
    }

    private fun readSafeArea() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.editorCanvas) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val screenHeight = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
            binding.editorCanvas.safeTopFraction = (bars.top / screenHeight).coerceIn(MIN_SAFE_TOP, MAX_SAFE_BAND)
            val bottom = bars.bottom / screenHeight
            binding.editorCanvas.safeBottomFraction = bottom.coerceIn(MIN_SAFE_BOTTOM, MAX_SAFE_BAND)
            view.invalidate()
            insets
        }
    }

    private fun setupToolbar() {
        val actions: Map<Int, (android.view.MenuItem) -> Unit> = mapOf(
            R.id.editor_undo to { _ -> state.undo(); refresh(true) },
            R.id.editor_redo to { _ -> state.redo(); refresh(true) },
            R.id.editor_preview to { _ -> preview() },
            R.id.editor_save to { _ -> save(finishAfter = false) },
            R.id.editor_rename to { _ -> rename() },
            R.id.editor_layers to { _ -> showLayers() },
            R.id.editor_device to { _ -> choosePreviewSize() },
            R.id.editor_safe_area to { item ->
                item.isChecked = !item.isChecked
                binding.editorCanvas.showSafeArea = item.isChecked
            },
            R.id.editor_reset_zoom to { _ -> binding.editorCanvas.resetZoom() },
        )
        binding.editorToolbar.setOnMenuItemClickListener { item ->
            val action = actions[item.itemId] ?: return@setOnMenuItemClickListener false
            if (editorState != null) action(item)
            true
        }
        binding.editorToolbar.setOnClickListener { if (editorState != null) rename() }
    }

    private fun updateMenu() {
        val menu = binding.editorToolbar.menu
        val ready = editorState != null
        menu.findItem(R.id.editor_undo)?.setEnabledWithAlpha(ready && state.canUndo)
        menu.findItem(R.id.editor_redo)?.setEnabledWithAlpha(ready && state.canRedo)
        binding.editorToolbar.title = if (ready) state.document.name else ""
    }

    private fun android.view.MenuItem.setEnabledWithAlpha(enabled: Boolean) {
        isEnabled = enabled
        icon?.alpha = if (enabled) ENABLED_ICON_ALPHA else DISABLED_ICON_ALPHA
    }

    private data class Tool(val icon: Int, val label: Int, val onClick: () -> Unit)

    private fun setupTools() {
        val tools = listOf(
            Tool(R.drawable.cc_ic_text, R.string.cc_tool_text) { addText() },
            Tool(R.drawable.cc_ic_call, R.string.cc_tool_call) { showCallElements() },
            Tool(R.drawable.cc_ic_image, R.string.cc_tool_image) { pickImage(ImportTarget.NewImage) },
            Tool(R.drawable.cc_ic_sticker, R.string.cc_tool_sticker) { pickSticker(null) },
            Tool(R.drawable.cc_ic_shapes, R.string.cc_tool_shape) { chooseShape() },
            Tool(R.drawable.cc_ic_brush, R.string.cc_tool_draw) { startDrawing(null) },
            Tool(R.drawable.cc_ic_palette, R.string.cc_tool_background) { showBackgroundPanel() },
            Tool(R.drawable.cc_ic_layers, R.string.cc_layers) { showLayers() },
        )
        val itemWidth = resources.getDimensionPixelSize(R.dimen.cc_tool_button)
        tools.forEach { tool ->
            binding.editorTools.addView(
                toolView(tool),
                LinearLayout.LayoutParams(itemWidth, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
    }

    private fun toolView(tool: Tool) = LinearLayout(this).apply {
        val textColor = getProperTextColor()
        val iconSize = resources.getDimensionPixelSize(R.dimen.cc_tool_icon)
        val padding = resources.getDimensionPixelSize(R.dimen.small_margin)
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, padding, 0, padding)
        background = getDrawable(org.fossify.commons.R.drawable.ripple_all_corners)
        contentDescription = getString(tool.label)
        setOnClickListener { if (editorState != null) tool.onClick() }
        val icon = ImageView(context).apply {
            setImageResource(tool.icon)
            imageTintList = ColorStateList.valueOf(textColor)
        }
        addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply { gravity = Gravity.CENTER_HORIZONTAL })
        // Full width and centred text, so the label sits exactly under the icon.
        val label = TextView(context).apply {
            setText(tool.label)
            setTextColor(textColor)
            textSize = TOOL_TEXT_SP
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, padding / 2, 0, 0)
        }
        val labelParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        addView(label, labelParams)
    }

    /** Caller details and call controls live under one toolbar entry. */
    private fun showCallElements() {
        val item = CallElementsSheet::Item
        CallElementsSheet(this).show(
            callerItems = listOf(
                item(R.drawable.cc_ic_name, R.string.cc_tool_name) { add { factory.callerName() } },
                item(R.drawable.cc_ic_dialpad_number, R.string.cc_tool_number) { add { factory.phoneNumber() } },
                item(R.drawable.cc_ic_photo_circle, R.string.cc_tool_photo) { add { factory.photo() } },
            ),
            controlItems = listOf(
                item(R.drawable.cc_ic_call, R.string.cc_tool_answer) { add { factory.button(CallAction.ANSWER) } },
                item(R.drawable.cc_ic_call_end, R.string.cc_tool_reject) { add { factory.button(CallAction.REJECT) } },
                item(R.drawable.cc_ic_swipe, R.string.cc_tool_swipe_horizontal) {
                    add { factory.swipe(SwipeOrientation.HORIZONTAL) }
                },
                item(R.drawable.cc_ic_swipe_vertical, R.string.cc_tool_swipe_vertical) {
                    add { factory.swipe(SwipeOrientation.VERTICAL) }
                },
                item(R.drawable.cc_ic_swipe_radial, R.string.cc_tool_swipe_radial) {
                    add { factory.swipe(SwipeOrientation.RADIAL) }
                },
            ),
        )
    }

    // region rendering

    override fun refresh(rebuildPanel: Boolean) {
        val editor = editorState ?: return
        if (drawing && editor.document.element(binding.editorCanvas.drawingTargetId ?: "") == null) stopDrawing()
        binding.editorCanvas.update(editor.document, editor.selectedId, values, assets)
        updateMenu()
        if (rebuildPanel) rebuildPanel()
    }

    private var backgroundPanel = false

    private fun rebuildPanel() {
        val scroll = binding.editorPanelScroll.scrollY
        val selected = state.selected
        when {
            drawing -> {
                binding.editorPanelTitle.setText(R.string.cc_tool_draw)
                panel.showBrush(binding.editorCanvas) { rebuildPanel() }
            }

            selected != null -> {
                backgroundPanel = false
                binding.editorPanelTitle.text = elementLabel(this, selected)
                panel.showElement(selected)
            }

            backgroundPanel -> {
                binding.editorPanelTitle.setText(R.string.cc_tool_background)
                panel.showBackground()
            }

            else -> {
                binding.editorPanelTitle.setText(R.string.cc_tap_to_edit)
                binding.editorPanelContent.removeAllViews()
            }
        }
        binding.editorPanelScroll.post { binding.editorPanelScroll.scrollTo(0, scroll) }
        val empty = binding.editorPanelContent.childCount == 0
        binding.editorPanelScroll.visibility = if (panelCollapsed || empty) View.GONE else View.VISIBLE
        binding.editorPanelToggle.visibility = if (empty) View.GONE else View.VISIBLE
    }

    private fun togglePanel() {
        panelCollapsed = !panelCollapsed
        binding.editorPanelToggle.setImageResource(
            if (panelCollapsed) R.drawable.cc_ic_arrow_up else R.drawable.cc_ic_arrow_down,
        )
        rebuildPanel()
    }

    private fun showBackgroundPanel() {
        state.select(null)
        backgroundPanel = true
        panelCollapsed = false
        refresh(true)
    }

    // endregion

    // region canvas callbacks

    private var panelDirty = false

    override fun onSelect(id: String?) {
        state.select(id)
        if (id != null) backgroundPanel = false
        // The panel is rebuilt when the finger lifts: resizing the canvas mid-drag would be disorienting.
        panelDirty = true
        refresh(false)
    }

    override fun onTouchFinished() {
        if (panelDirty) {
            panelDirty = false
            rebuildPanel()
        }
    }

    override fun onTransformStart() = state.beginTransaction()

    override fun onTransform(id: String, frame: Frame) {
        state.update(id) { it.copy(frame = frame) }
        refresh(rebuildPanel = false)
    }

    override fun onTransformEnd() {
        state.endTransaction()
        refresh(rebuildPanel = true)
    }

    override fun onStroke(drawingId: String, stroke: Stroke) {
        state.update(drawingId) { el ->
            val c = el.content as? ElementContent.Drawing ?: return@update el
            el.copy(content = c.copy(strokes = c.strokes + stroke))
        }
        refresh(rebuildPanel = false)
    }

    override fun onDoubleTapElement(id: String) {
        when (state.document.element(id)?.content) {
            is ElementContent.Text -> editText(id)
            is ElementContent.CallButton -> editButtonLabel(id)
            else -> Unit
        }
    }

    // endregion

    // region tools

    private fun add(create: () -> com.ekaai.callcanvas.design.DesignElement) {
        stopDrawing()
        state.add(create())
        panelCollapsed = false
        refresh(true)
    }

    private fun addText() {
        textDialog(R.string.cc_tool_text, "") { text -> if (text.isNotBlank()) add { factory.text(text) } }
    }

    private fun chooseShape() {
        val kinds = listOf(
            R.string.cc_rectangle to ShapeKind.RECT,
            R.string.cc_rounded to ShapeKind.ROUNDED_RECT,
            R.string.cc_oval to ShapeKind.OVAL,
            R.string.cc_triangle to ShapeKind.TRIANGLE,
            R.string.cc_star to ShapeKind.STAR,
            R.string.cc_line to ShapeKind.LINE,
        )
        getAlertDialogBuilder()
            .setTitle(R.string.cc_tool_shape)
            .setItems(kinds.map { getString(it.first) }.toTypedArray()) { _, which ->
                add { factory.shape(kinds[which].second) }
            }
            .show()
    }


    private fun choosePreviewSize() {
        val device = deviceAspect()
        val sizes = listOf(
            getString(R.string.cc_this_phone) to device,
        ) + PREVIEW_HEIGHTS.map { height -> "9:${height.toString().removeSuffix(".0")}" to PREVIEW_WIDTH / height }
        getAlertDialogBuilder()
            .setTitle(R.string.cc_preview_size)
            .setItems(sizes.map { it.first }.toTypedArray()) { _, which ->
                binding.editorCanvas.previewAspect = sizes[which].second
            }
            .show()
    }

    override fun startDrawing(id: String?) {
        val target = id?.takeIf { state.document.element(it)?.content is ElementContent.Drawing }
            ?: state.selected?.takeIf { it.content is ElementContent.Drawing }?.id
            ?: factory.drawing().also { state.add(it) }.id
        state.select(target)
        drawing = true
        panelCollapsed = false
        binding.editorCanvas.drawingTargetId = target
        refresh(true)
    }

    override fun stopDrawing() {
        if (!drawing) return
        drawing = false
        binding.editorCanvas.drawingTargetId = null
        // Remove an empty drawing layer that was created but never used.
        val selected = state.selected
        val emptyDrawing = (selected?.content as? ElementContent.Drawing)?.strokes?.isEmpty() == true
        if (selected != null && emptyDrawing) state.delete(selected.id)
        refresh(true)
    }

    override fun showLayers() = LayersSheet(this, this).show()

    override fun showMessage(text: Int) = toast(text)

    override fun editText(id: String) {
        val content = state.document.element(id)?.content as? ElementContent.Text ?: return
        textDialog(R.string.cc_edit_text, content.text) { text ->
            if (text.isNotBlank()) {
                state.update(id) { it.copy(content = content.copy(text = text)) }
                refresh(true)
            }
        }
    }

    override fun editButtonLabel(id: String) {
        val content = state.document.element(id)?.content as? ElementContent.CallButton ?: return
        textDialog(R.string.cc_edit_label, content.style.label, multiLine = false) { text ->
            state.update(id) { it.copy(content = content.copy(style = content.style.copy(label = text.trim()))) }
            refresh(true)
        }
    }

    private fun rename() {
        textDialog(R.string.cc_rename, state.document.name, multiLine = false) { text ->
            state.rename(text)
            refresh(false)
        }
    }

    private fun textDialog(title: Int, initial: String, multiLine: Boolean = true, onDone: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                (if (multiLine) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        }
        val padding = resources.getDimensionPixelSize(R.dimen.activity_margin)
        val container = FrameLayout(this).apply { setPadding(padding, padding / 2, padding, 0); addView(input) }
        getAlertDialogBuilder()
            .setPositiveButton(R.string.ok) { _, _ -> onDone(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .apply {
                setupDialogStuff(container, this, title) { dialog ->
                    showKeyboard(input)
                    dialog.setOnDismissListener { }
                }
            }
    }

    // endregion

    // region assets

    private fun pickImage(target: ImportTarget) {
        ensureBackgroundThread {
            val existing = assetRepository.list(AssetKind.IMAGE) + assetRepository.list(AssetKind.ANIMATION)
            val withFiles = existing.map { it to assetRepository.file(it) }.filter { it.second.exists() }
            runOnUiThread {
                AssetSheet(
                    this,
                    withFiles,
                    onPick = { onAssetReady(it, target) },
                    onImport = { launchPicker(target) },
                ).show()
            }
        }
    }

    override fun pickSticker(replaceId: String?) {
        val assetTarget = if (replaceId != null) {
            ImportTarget.Replace(replaceId, AssetKind.STICKER)
        } else {
            ImportTarget.NewSticker
        }
        ensureBackgroundThread {
            val stickers = assetRepository.list(AssetKind.STICKER)
                .map { it to assetRepository.file(it) }
                .filter { it.second.exists() }
            runOnUiThread {
                StickerSheet(
                    this, stickers,
                    onBuiltIn = { builtIn ->
                        if (replaceId != null) {
                            state.update(replaceId) { el ->
                                el.copy(content = ElementContent.Sticker(builtInId = builtIn))
                            }
                            refresh(true)
                        } else {
                            add { factory.sticker(builtInId = builtIn) }
                        }
                    },
                    onAsset = { asset -> onAssetReady(asset, assetTarget) },
                    onImport = { launchPicker(assetTarget) },
                ).show()
            }
        }
    }

    override fun pickBackgroundImage() = pickImage(ImportTarget.Background)

    override fun replaceImage(id: String) = pickImage(ImportTarget.Replace(id))

    private fun launchPicker(target: ImportTarget) {
        importTarget = target
        pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun importAsset(uri: Uri, target: ImportTarget) {
        val kind = when (target) {
            ImportTarget.NewSticker -> AssetKind.STICKER
            is ImportTarget.Replace -> target.kind
            else -> AssetKind.IMAGE
        }
        toast(R.string.cc_importing)
        ensureBackgroundThread {
            val asset = try {
                assetRepository.import(uri, kind)
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (asset == null) toast(R.string.cc_import_failed) else onAssetReady(asset, target)
            }
        }
    }

    private fun onAssetReady(asset: AssetEntity, target: ImportTarget) {
        assets = assets.with(asset.id, RenderAsset(assetRepository.file(asset), asset.animated))
        val aspect = if (asset.height > 0) asset.width.toFloat() / asset.height else 1f
        when (target) {
            ImportTarget.NewImage -> add { factory.image(asset.id, aspect) }
            ImportTarget.NewSticker -> add { factory.sticker(assetId = asset.id, aspect = aspect) }
            ImportTarget.Background -> {
                val previous = state.document.background
                val fallback = when (previous) {
                    is Background.Solid -> previous.color
                    is Background.Gradient -> previous.colors.first()
                    is Background.Image -> previous.fallbackColor
                }
                state.setBackground(Background.Image(asset.id, fallbackColor = fallback))
                showBackgroundPanel()
            }

            is ImportTarget.Replace -> {
                state.update(target.id) { el ->
                    when (val c = el.content) {
                        is ElementContent.Image -> el.copy(content = c.copy(assetId = asset.id, crop = CropRect()))
                        is ElementContent.Sticker -> el.copy(
                            content = ElementContent.Sticker(assetId = asset.id, flipHorizontal = c.flipHorizontal),
                        )
                        else -> el
                    }
                }
                refresh(true)
            }
        }
    }

    override fun cropImage(id: String) {
        val content = state.document.element(id)?.content as? ElementContent.Image ?: return
        val file = assets[content.assetId]?.file ?: return toast(R.string.cc_missing_assets)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        val bitmap = if (options.outWidth > 0 && options.outHeight > 0) {
            options.inSampleSize = AssetRepository.sampleSize(options.outWidth, options.outHeight, CROP_PREVIEW_SIZE)
            options.inJustDecodeBounds = false
            BitmapFactory.decodeFile(file.path, options)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(file),
                ) { decoder, info, _ ->
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    val sample = AssetRepository.sampleSize(info.size.width, info.size.height, CROP_PREVIEW_SIZE)
                    if (sample > 1) decoder.setTargetSampleSize(sample)
                }
            } catch (_: Exception) {
                null
            }
        } else {
            null
        } ?: return toast(R.string.cc_import_failed)
        val cropView = CropView(this, bitmap, content.crop)
        val height = (resources.displayMetrics.heightPixels * CROP_HEIGHT_FRACTION).toInt()
        val container = FrameLayout(this).apply {
            addView(cropView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height))
        }
        getAlertDialogBuilder()
            .setPositiveButton(R.string.ok) { _, _ ->
                state.update(id) { el -> el.copy(content = content.copy(crop = cropView.crop)) }
                refresh(true)
            }
            .setNeutralButton(R.string.cc_reset, null)
            .setNegativeButton(R.string.cancel, null)
            .apply {
                setupDialogStuff(container, this, R.string.cc_crop) { dialog ->
                    dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { cropView.reset() }
                }
            }
    }

    // endregion

    // region save and exit

    private fun preview() {
        CallScreenPreviewActivity.start(this, state.document, values)
    }

    private fun save(finishAfter: Boolean) {
        val document = state.document
        ensureBackgroundThread {
            val saved = repository.save(document)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                state.markSaved(saved)
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_DESIGN_ID, saved.id))
                toast(R.string.cc_design_saved)
                refresh(false)
                if (finishAfter) finish()
            }
        }
    }

    override fun onBackPressedCompat(): Boolean {
        val editor = editorState ?: return false
        if (drawing) {
            stopDrawing()
            return true
        }
        if (!editor.isDirty) return false
        getAlertDialogBuilder()
            .setMessage(R.string.cc_unsaved_changes)
            .setPositiveButton(R.string.cc_save) { _, _ -> save(finishAfter = true) }
            .setNegativeButton(R.string.cc_discard) { _, _ -> finish() }
            .setNeutralButton(R.string.cancel, null)
            .show()
        return true
    }

    // endregion

    companion object {
        const val EXTRA_DESIGN_ID = "design_id"
        const val EXTRA_CALLER_NAME = "caller_name"
        const val EXTRA_CALLER_NUMBER = "caller_number"
        const val EXTRA_CALLER_PHOTO = "caller_photo"
        private const val STATE_DOCUMENT = "document"
        private const val DISABLED_ICON_ALPHA = 90
        private const val ENABLED_ICON_ALPHA = 255
        private const val MIN_ASPECT = 0.3f
        private const val MIN_SAFE_TOP = 0.02f
        private const val MIN_SAFE_BOTTOM = 0.01f
        private const val MAX_SAFE_BAND = 0.1f
        private const val TOOL_TEXT_SP = 12f
        private const val CROP_PREVIEW_SIZE = 1024
        private const val CROP_HEIGHT_FRACTION = 0.55f

        /** Common phone screens as 9 by N ratios. */
        private const val PREVIEW_WIDTH = 9f
        private val PREVIEW_HEIGHTS = listOf(16f, 19.5f, 20f, 21f)

        /** [designId] null opens a blank canvas. Preset ids open an editable copy. */
        fun intent(
            context: Context,
            designId: String?,
            values: DynamicValues? = null,
        ) = Intent(context, DesignEditorActivity::class.java).apply {
            putExtra(EXTRA_DESIGN_ID, designId)
            values?.let {
                putExtra(EXTRA_CALLER_NAME, it.callerName)
                putExtra(EXTRA_CALLER_NUMBER, it.phoneNumber)
                putExtra(EXTRA_CALLER_PHOTO, it.photoUri)
            }
        }
    }
}
