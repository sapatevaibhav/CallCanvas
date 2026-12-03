package com.ekaai.callcanvas.editor

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.ekaai.callcanvas.data.AssetEntity
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.render.Stickers
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.phone.R
import java.io.File
import kotlin.math.roundToInt

private const val TITLE_TEXT_SP = 18f
private const val ROW_TEXT_SP = 15f
private const val TITLE_PADDING_H_DP = 20
private const val TITLE_PADDING_TOP_DP = 16
private const val TITLE_PADDING_BOTTOM_DP = 8
private const val GRID_PADDING_DP = 12
private const val CELL_PADDING_DP = 10
private const val THUMB_PADDING_DP = 4
private const val ICON_SIZE_DP = 44
private const val ROW_MIN_HEIGHT_DP = 56
private const val ROW_END_PADDING_DP = 4
private const val LABEL_MAX_CHARS = 24
private const val DISABLED_ALPHA = 0.3f
private const val HIDDEN_ALPHA = 0.5f
private const val SELECTED_ROW_ALPHA = 0x33

private fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

private fun Activity.sheetTitle(text: Int) = TextView(this).apply {
    setText(text)
    textSize = TITLE_TEXT_SP
    setTextColor(getProperTextColor())
    setPadding(dp(TITLE_PADDING_H_DP), dp(TITLE_PADDING_TOP_DP), dp(TITLE_PADDING_H_DP), dp(TITLE_PADDING_BOTTOM_DP))
}

private fun Activity.sheetGrid(columns: Int) = GridLayout(this).apply {
    columnCount = columns
    setPadding(dp(GRID_PADDING_DP), 0, dp(GRID_PADDING_DP), dp(GRID_PADDING_DP))
}

private fun Activity.sheetContent(title: Int, body: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setBackgroundColor(getProperBackgroundColor())
    addView(sheetTitle(title))
    addView(body)
}

private fun Activity.scrolling(content: View) = NestedScrollView(this).apply { addView(content) }

private fun View.setPaddingAll(value: Int) = setPadding(value, value, value, value)

fun elementLabel(activity: Activity, element: DesignElement): String {
    element.name?.let { return it }
    val label = when (val c = element.content) {
        is ElementContent.Text -> return c.text.lineSequence().firstOrNull()?.take(LABEL_MAX_CHARS).orEmpty()
            .ifBlank { activity.getString(R.string.cc_tool_text) }

        is ElementContent.CallerName -> R.string.cc_tool_name
        is ElementContent.PhoneNumber -> R.string.cc_tool_number
        is ElementContent.ContactPhoto -> R.string.cc_tool_photo
        is ElementContent.Image -> R.string.cc_tool_image
        is ElementContent.Sticker -> R.string.cc_tool_sticker
        is ElementContent.Drawing -> R.string.cc_tool_draw
        is ElementContent.Shape -> R.string.cc_tool_shape
        is ElementContent.CallButton -> if (c.action == CallAction.ANSWER) {
            R.string.cc_tool_answer
        } else {
            R.string.cc_tool_reject
        }

        is ElementContent.SwipeControl -> R.string.cc_tool_swipe
    }
    return activity.getString(label)
}

private fun iconFor(element: DesignElement) = when (element.content) {
    is ElementContent.Text, is ElementContent.CallerName, is ElementContent.PhoneNumber -> R.drawable.cc_ic_text
    is ElementContent.ContactPhoto -> R.drawable.cc_ic_person_card
    is ElementContent.Image -> R.drawable.cc_ic_image
    is ElementContent.Sticker -> R.drawable.cc_ic_sticker
    is ElementContent.Drawing -> R.drawable.cc_ic_brush
    is ElementContent.Shape -> R.drawable.cc_ic_shapes
    is ElementContent.CallButton -> R.drawable.cc_ic_call
    is ElementContent.SwipeControl -> R.drawable.cc_ic_swipe
}

/** Layer list, top layer first. Drag the handle to reorder. */
class LayersSheet(private val activity: Activity, private val host: EditorHost) {
    private val dialog = BottomSheetDialog(activity)
    private val adapter = LayersAdapter()
    private val textColor = activity.getProperTextColor()
    private val accent = activity.getProperPrimaryColor()

    private val dragCallback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
            val ids = adapter.items.map { it.id }.toMutableList()
            val moved = ids.removeAt(from.bindingAdapterPosition)
            ids.add(to.bindingAdapterPosition, moved)
            // Displayed top-first, document stores bottom-first.
            host.state.moveLayer(moved, ids.size - 1 - to.bindingAdapterPosition)
            adapter.reload()
            host.refresh(rebuildPanel = true)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        override fun isLongPressDragEnabled() = true
    }

    fun show() {
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = this@LayersSheet.adapter
        }
        val touchHelper = ItemTouchHelper(dragCallback)
        touchHelper.attachToRecyclerView(list)
        adapter.startDrag = { touchHelper.startDrag(it) }
        adapter.reload()
        list.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        dialog.setContentView(activity.sheetContent(R.string.cc_layers, list))
        dialog.show()
    }

    private inner class LayersAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var items: List<DesignElement> = emptyList()
        var startDrag: (RecyclerView.ViewHolder) -> Unit = {}

        fun reload() {
            items = host.state.document.elements.reversed()
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = activity.dp(ROW_MIN_HEIGHT_DP)
                setPadding(activity.dp(GRID_PADDING_DP), 0, activity.dp(ROW_END_PADDING_DP), 0)
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
            return object : RecyclerView.ViewHolder(row) {}
        }

        private fun icon(
            res: Int,
            desc: Int,
            enabled: Boolean = true,
            onClick: (() -> Unit)? = null,
        ) = ImageView(activity).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(textColor)
            alpha = if (enabled) 1f else DISABLED_ALPHA
            contentDescription = activity.getString(desc)
            setPaddingAll(activity.dp(CELL_PADDING_DP))
            onClick?.let { click -> setOnClickListener { if (enabled) click() } }
        }

        private fun iconParams() = LinearLayout.LayoutParams(activity.dp(ICON_SIZE_DP), activity.dp(ICON_SIZE_DP))

        // The drag handle only starts a drag; screen reader users reorder with Bring forward and Send backward.
        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val element = items[position]
            val row = holder.itemView as LinearLayout
            row.removeAllViews()
            val selected = element.id == host.state.selectedId
            row.setBackgroundColor(if (selected) ColorUtils.setAlphaComponent(accent, SELECTED_ROW_ALPHA) else 0)
            row.addView(icon(iconFor(element), R.string.cc_layers), iconParams())
            val label = TextView(activity).apply {
                text = elementLabel(activity, element)
                setTextColor(textColor)
                alpha = if (element.hidden) HIDDEN_ALPHA else 1f
                textSize = ROW_TEXT_SP
                maxLines = 1
            }
            row.addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

            val lockIcon = if (element.locked) R.drawable.ic_lock_vector else R.drawable.cc_ic_lock_open
            row.addView(icon(lockIcon, R.string.cc_lock) { toggle { host.state.toggleLock(element.id) } }, iconParams())
            val visibilityIcon = if (element.hidden) R.drawable.cc_ic_visibility_off else R.drawable.cc_ic_visibility
            val hide = icon(visibilityIcon, R.string.cc_hide, enabled = !element.isCallControl) {
                toggle { host.state.toggleHidden(element.id) }
            }
            row.addView(hide, iconParams())

            val drag = icon(R.drawable.cc_ic_drag, R.string.cc_reorder)
            drag.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) startDrag(holder)
                false
            }
            row.addView(drag, iconParams())
            row.setOnClickListener {
                if (!element.hidden) host.state.select(element.id)
                host.refresh(true)
                dialog.dismiss()
            }
        }

        private fun toggle(change: () -> Unit) {
            change()
            reload()
            host.refresh(true)
        }
    }
}

/** Grid of built-in stickers plus imported stickers and an import button. */
class StickerSheet(
    private val activity: Activity,
    private val imported: List<Pair<AssetEntity, File>>,
    private val onBuiltIn: (String) -> Unit,
    private val onAsset: (AssetEntity) -> Unit,
    private val onImport: () -> Unit,
) {
    fun show() {
        val dialog = BottomSheetDialog(activity)
        val grid = activity.sheetGrid(COLUMNS)
        val size = activity.dp(CELL_SIZE_DP)
        fun cell(view: View, desc: String, onClick: () -> Unit) {
            view.contentDescription = desc
            view.setPaddingAll(activity.dp(CELL_PADDING_DP))
            view.setOnClickListener {
                onClick()
                dialog.dismiss()
            }
            grid.addView(view, GridLayout.LayoutParams().apply { width = size; height = size })
        }
        Stickers.builtIn.forEach { (id, res) ->
            cell(ImageView(activity).apply { setImageResource(res) }, id) { onBuiltIn(id) }
        }
        imported.forEach { (asset, file) ->
            val image = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            Glide.with(activity).asBitmap().load(file).override(size).into(image)
            cell(image, activity.getString(R.string.cc_tool_sticker)) { onAsset(asset) }
        }
        val importButton = ImageView(activity).apply {
            setImageResource(R.drawable.ic_plus_vector)
            imageTintList = ColorStateList.valueOf(activity.getProperPrimaryColor())
        }
        cell(importButton, activity.getString(R.string.cc_import_sticker)) { onImport() }

        dialog.setContentView(activity.sheetContent(R.string.cc_tool_sticker, activity.scrolling(grid)))
        dialog.show()
    }

    companion object {
        private const val COLUMNS = 4
        private const val CELL_SIZE_DP = 72
    }
}

/** Previously imported images with thumbnails, plus an import button. */
class AssetSheet(
    private val activity: Activity,
    private val assets: List<Pair<AssetEntity, File>>,
    private val onPick: (AssetEntity) -> Unit,
    private val onImport: () -> Unit,
) {
    fun show() {
        if (assets.isEmpty()) {
            onImport()
            return
        }
        val dialog = BottomSheetDialog(activity)
        val grid = activity.sheetGrid(COLUMNS)
        val size = activity.dp(CELL_SIZE_DP)
        val importButton = TextView(activity).apply {
            setText(R.string.cc_import_new)
            gravity = Gravity.CENTER
            setTextColor(activity.getProperPrimaryColor())
            setOnClickListener {
                onImport()
                dialog.dismiss()
            }
        }
        grid.addView(importButton, GridLayout.LayoutParams().apply { width = size; height = size })
        assets.forEach { (asset, file) ->
            val image = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = activity.getString(R.string.cc_tool_image)
                setPaddingAll(activity.dp(THUMB_PADDING_DP))
                setOnClickListener {
                    onPick(asset)
                    dialog.dismiss()
                }
            }
            Glide.with(activity).asBitmap().load(file).override(size).centerCrop().into(image)
            grid.addView(image, GridLayout.LayoutParams().apply { width = size; height = size })
        }
        dialog.setContentView(activity.sheetContent(R.string.cc_my_images, activity.scrolling(grid)))
        dialog.show()
    }

    companion object {
        private const val COLUMNS = 3
        private const val CELL_SIZE_DP = 96
    }
}
