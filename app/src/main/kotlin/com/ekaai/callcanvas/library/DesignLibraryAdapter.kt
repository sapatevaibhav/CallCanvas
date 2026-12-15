package com.ekaai.callcanvas.library

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ekaai.callcanvas.ads.LibraryAdSlot
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.render.CallScreenView
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import com.ekaai.callcanvas.render.RenderMode
import org.fossify.phone.R
import kotlin.math.roundToInt

sealed class LibraryItem {
    data class Header(val title: String) : LibraryItem()

    /** Contact mode: the contact's current assignment with actions. */
    data class ContactCard(
        val contactName: String,
        val currentName: String?,
        val onPreview: (() -> Unit)?,
        val onRemove: (() -> Unit)?,
    ) : LibraryItem()
    data object Blank : LibraryItem()
    data object Ad : LibraryItem()
    data class Design(
        val document: DesignDocument,
        val assets: RenderAssets,
        val subtitle: String,
        val isPreset: Boolean,
        val highlighted: Boolean,
    ) : LibraryItem()
}

class DesignLibraryAdapter(
    private val textColor: Int,
    private val accentColor: Int,
    private val aspect: Float,
    private val values: DynamicValues,
    private val usePresetSamples: Boolean,
    private val onBlank: () -> Unit,
    private val onDesign: (LibraryItem.Design) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var items: List<LibraryItem> = emptyList()
        set(value) { field = value; notifyDataSetChanged() }

    fun spanLookup(columns: Int) = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int) = when (items[position]) {
            is LibraryItem.Header, is LibraryItem.ContactCard -> columns
            else -> 1
        }
    }

    override fun getItemCount() = items.size

    override fun getItemViewType(position: Int) = when (items[position]) {
        is LibraryItem.Header -> TYPE_HEADER
        is LibraryItem.ContactCard -> TYPE_CONTACT
        LibraryItem.Blank -> TYPE_BLANK
        LibraryItem.Ad -> TYPE_AD
        is LibraryItem.Design -> TYPE_DESIGN
    }

    private class Holder(view: View) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val context = parent.context
        val view: View = when (viewType) {
            TYPE_HEADER -> TextView(context).apply {
                setTextColor(accentColor)
                textSize = BODY_TEXT_SP
                setPadding(dp(context, SMALL_DP), dp(context, LARGE_DP), dp(context, SMALL_DP), dp(context, SMALL_DP))
            }

            TYPE_CONTACT -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, SMALL_DP), dp(context, MEDIUM_DP), dp(context, SMALL_DP), dp(context, TINY_DP))
            }

            else -> createCard(context)
        }
        view.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        return Holder(view)
    }

    private fun createCard(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val padding = dp(context, CARD_PADDING_DP)
        setPadding(padding, padding, padding, padding)
        addView(AspectFrameLayout(context, aspect).apply { id = R.id.cc_card_frame })
        addView(TextView(context).apply {
            id = R.id.cc_card_title
            setTextColor(textColor)
            textSize = BODY_TEXT_SP
            maxLines = 1
            setPadding(0, dp(context, CARD_PADDING_DP), 0, 0)
        })
        addView(TextView(context).apply {
            id = R.id.cc_card_subtitle
            setTextColor(ColorUtils.setAlphaComponent(textColor, SECONDARY_ALPHA))
            textSize = CAPTION_TEXT_SP
            maxLines = 1
        })
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is LibraryItem.Header -> (holder.itemView as TextView).text = item.title
            is LibraryItem.ContactCard -> bindContact(holder.itemView as LinearLayout, item)
            LibraryItem.Blank -> {
                val title = holder.itemView.context.getString(R.string.cc_blank_canvas)
                bindCard(holder.itemView, null, title, "", false) { onBlank() }
            }

            LibraryItem.Ad -> bindAdCard(holder.itemView)

            is LibraryItem.Design -> bindCard(
                holder.itemView,
                item,
                item.document.name,
                item.subtitle,
                item.highlighted,
            ) {
                onDesign(item)
            }
        }
    }

    private fun bindContact(root: LinearLayout, item: LibraryItem.ContactCard) {
        val context = root.context
        root.removeAllViews()
        root.addView(TextView(context).apply {
            text = item.contactName
            textSize = TITLE_TEXT_SP
            setTextColor(textColor)
        })
        root.addView(TextView(context).apply {
            text = item.currentName?.let { context.getString(R.string.cc_current_design, it) }
                ?: context.getString(R.string.cc_no_custom_design)
            setTextColor(ColorUtils.setAlphaComponent(textColor, CURRENT_ALPHA))
            setPadding(0, dp(context, TINY_DP), 0, dp(context, TINY_DP))
        })
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun action(label: Int, onClick: () -> Unit) = TextView(context).apply {
            setText(label)
            setTextColor(accentColor)
            minHeight = dp(context, TOUCH_DP)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(context, ACTION_GAP_DP), 0)
            setOnClickListener { onClick() }
        }
        item.onPreview?.let { actions.addView(action(R.string.cc_preview, it)) }
        item.onRemove?.let { actions.addView(action(R.string.cc_remove_design, it)) }
        root.addView(actions)
        root.addView(TextView(context).apply {
            setText(R.string.cc_choose_design_hint)
            setTextColor(ColorUtils.setAlphaComponent(textColor, SECONDARY_ALPHA))
            textSize = SMALL_TEXT_SP
        })
    }

    private fun bindCard(
        root: View,
        item: LibraryItem.Design?,
        title: String,
        subtitle: String,
        highlighted: Boolean,
        onClick: () -> Unit,
    ) {
        val context = root.context
        val frame = root.findViewById<FrameLayout>(R.id.cc_card_frame)
        root.findViewById<TextView>(R.id.cc_card_title).text = title
        root.findViewById<TextView>(R.id.cc_card_subtitle).apply {
            text = subtitle
            visibility = if (subtitle.isEmpty()) View.GONE else View.VISIBLE
        }
        root.setOnClickListener { onClick() }
        root.contentDescription = listOf(title, subtitle).filter { it.isNotEmpty() }.joinToString(", ")

        styleCardFrame(frame, highlighted)

        val fill = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (item == null) {
            val plus = ImageView(context).apply {
                setImageResource(R.drawable.ic_plus_vector)
                imageTintList = ColorStateList.valueOf(accentColor)
                scaleType = ImageView.ScaleType.CENTER
            }
            frame.addView(plus, fill)
            return
        }
        val screen = CallScreenView(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        frame.addView(screen, fill)
        val cardValues = if (usePresetSamples) {
            DynamicValues.sampleForPreset(item.document.sourcePresetId ?: item.document.id)
        } else {
            values
        }
        screen.render(item.document, cardValues, item.assets, RenderMode.THUMBNAIL)
    }

    private fun bindAdCard(root: View) {
        val context = root.context
        val frame = root.findViewById<FrameLayout>(R.id.cc_card_frame)
        root.findViewById<TextView>(R.id.cc_card_title).setText(R.string.cc_ad)
        root.findViewById<TextView>(R.id.cc_card_subtitle).visibility = View.GONE
        root.setOnClickListener(null)
        root.isClickable = false
        root.contentDescription = context.getString(R.string.cc_ad)
        styleCardFrame(frame, highlighted = false)
        LibraryAdSlot.bindAdCard(frame, textColor, accentColor)
    }

    private fun styleCardFrame(frame: FrameLayout, highlighted: Boolean) {
        val context = frame.context
        frame.removeAllViews()
        val radius = dp(context, CARD_RADIUS_DP).toFloat()
        frame.background = GradientDrawable().apply {
            cornerRadius = radius
            val stroke = dp(context, if (highlighted) HIGHLIGHT_STROKE_DP else 1)
            setStroke(stroke, if (highlighted) accentColor else ColorUtils.setAlphaComponent(textColor, OUTLINE_ALPHA))
        }
        frame.clipToOutline = true
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }

    /** Keeps thumbnails at the phone's aspect ratio. */
    private class AspectFrameLayout(context: Context, private val aspect: Float) : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val height = MeasureSpec.makeMeasureSpec((width / aspect).roundToInt(), MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, height)
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CONTACT = 1
        private const val TYPE_BLANK = 2
        private const val TYPE_DESIGN = 3
        private const val TYPE_AD = 4
        private const val TITLE_TEXT_SP = 20f
        private const val BODY_TEXT_SP = 14f
        private const val SMALL_TEXT_SP = 13f
        private const val CAPTION_TEXT_SP = 12f
        private const val TINY_DP = 4
        private const val CARD_PADDING_DP = 6
        private const val SMALL_DP = 8
        private const val MEDIUM_DP = 12
        private const val LARGE_DP = 16
        private const val ACTION_GAP_DP = 24
        private const val TOUCH_DP = 48
        private const val CARD_RADIUS_DP = 14
        private const val HIGHLIGHT_STROKE_DP = 3
        private const val SECONDARY_ALPHA = 0xB0
        private const val CURRENT_ALPHA = 0xC0
        private const val OUTLINE_ALPHA = 0x40
    }
}

private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
