package com.ekaai.callcanvas.editor

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import org.fossify.commons.dialogs.ColorPickerDialog
import java.util.Locale
import kotlin.math.roundToInt

/** Small DSL that builds the contextual properties panel rows. */
@Suppress("TooManyFunctions")
class PanelBuilder(
    private val activity: Activity,
    private val container: LinearLayout,
    private val textColor: Int,
    private val accentColor: Int,
    /** Wraps a continuous edit (slider drag) into one undo step. */
    private val onContinuousStart: () -> Unit,
    private val onContinuousEnd: () -> Unit,
) {
    private val density = activity.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()

    fun clear() = container.removeAllViews()

    fun section(title: String) {
        container.addView(TextView(activity).apply {
            text = title
            setTextColor(accentColor)
            textSize = SMALL_TEXT_SP
            setPadding(dp(ROW_PADDING_DP), dp(SECTION_TOP_DP), dp(ROW_PADDING_DP), dp(TINY_DP))
        })
    }

    data class Action(
        val icon: Int,
        val label: String,
        val enabled: Boolean = true,
        val active: Boolean = false,
        val onClick: () -> Unit,
    )

    fun actions(actions: List<Action>) {
        val row = horizontalRow(dp(ACTION_ROW_PADDING_DP), dp(ACTION_ROW_VERTICAL_DP), dp(ACTION_ROW_VERTICAL_DP))
        actions.forEach { action ->
            val button = ImageView(activity).apply {
                setImageResource(action.icon)
                imageTintList = ColorStateList.valueOf(if (action.active) accentColor else textColor)
                alpha = if (action.enabled) 1f else DISABLED_ALPHA
                isEnabled = action.enabled
                contentDescription = action.label
                tooltipText = action.label
                val padding = dp(ACTION_ICON_PADDING_DP)
                setPadding(padding, padding, padding, padding)
                background = ContextCompat.getDrawable(activity, org.fossify.commons.R.drawable.ripple_all_corners)
                setOnClickListener { action.onClick() }
            }
            row.addView(button, LinearLayout.LayoutParams(dp(ACTION_SIZE_DP), dp(ACTION_SIZE_DP)))
        }
        container.addView(scrollable(row))
    }

    fun slider(
        label: String,
        value: Float,
        from: Float,
        to: Float,
        step: Float = 0f,
        format: (Float) -> String = { String.format(Locale.ROOT, "%.2f", it) },
        onChange: (Float) -> Unit,
    ) {
        val valueLabel = TextView(activity).apply {
            setTextColor(textColor)
            textSize = SMALL_TEXT_SP
            text = format(value)
        }
        val slider = Slider(activity).apply {
            valueFrom = from
            valueTo = to
            if (step > 0f) stepSize = step
            this.value = snap(value.coerceIn(from, to), from, step)
            labelBehavior = LabelFormatter.LABEL_GONE
            thumbTintList = ColorStateList.valueOf(accentColor)
            trackActiveTintList = ColorStateList.valueOf(accentColor)
            val inactive = ColorUtils.setAlphaComponent(accentColor, INACTIVE_TRACK_ALPHA)
            trackInactiveTintList = ColorStateList.valueOf(inactive)
            contentDescription = label
            addOnChangeListener { _, v, fromUser ->
                if (fromUser) {
                    valueLabel.text = format(v)
                    onChange(v)
                }
            }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) = onContinuousStart()
                override fun onStopTrackingTouch(slider: Slider) = onContinuousEnd()
            })
        }
        container.addView(labelledRow(label, valueLabel))
        val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            marginStart = dp(SLIDER_MARGIN_DP)
            marginEnd = dp(SLIDER_MARGIN_DP)
        }
        container.addView(slider, params)
    }

    private fun snap(value: Float, from: Float, step: Float) =
        if (step > 0f) from + ((value - from) / step).roundToInt() * step else value

    fun <T> chips(label: String?, options: List<Pair<String, T>>, selected: T?, onSelect: (T) -> Unit) {
        if (label != null) container.addView(labelledRow(label, null))
        val row = horizontalRow(dp(CHIP_ROW_PADDING_DP), dp(TINY_DP), dp(CHIP_ROW_BOTTOM_DP))
        options.forEach { (text, value) ->
            val isSelected = value == selected
            val chip = TextView(activity).apply {
                this.text = text
                textSize = SMALL_TEXT_SP
                gravity = Gravity.CENTER
                setPadding(dp(CHIP_PADDING_H_DP), dp(CHIP_PADDING_V_DP), dp(CHIP_PADDING_H_DP), dp(CHIP_PADDING_V_DP))
                setTextColor(if (isSelected) contrast(accentColor) else textColor)
                background = chipBackground(isSelected)
                this.isSelected = isSelected
                setOnClickListener { if (!isSelected) onSelect(value) }
            }
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(ITEM_GAP_DP) }
            row.addView(chip, params)
        }
        container.addView(scrollable(row))
    }

    fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val switch = SwitchCompat(activity).apply {
            text = label
            setTextColor(textColor)
            isChecked = checked
            setPadding(dp(ROW_PADDING_DP), dp(ACTION_ROW_VERTICAL_DP), dp(ROW_PADDING_DP), dp(ACTION_ROW_VERTICAL_DP))
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        container.addView(switch, LinearLayout.LayoutParams(MATCH_PARENT, dp(ROW_HEIGHT_DP)))
    }

    /** Colour row with quick swatches, a custom picker and an optional opacity slider for the colour itself. */
    fun color(label: String, color: Int, withAlpha: Boolean = false, onPick: (Int) -> Unit) {
        container.addView(labelledRow(label, null))
        val row = horizontalRow(dp(CHIP_ROW_PADDING_DP), dp(TINY_DP), dp(CHIP_ROW_BOTTOM_DP)).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        // Picking a new colour keeps the current opacity when the colour has its own alpha.
        fun keepAlpha(picked: Int) =
            if (withAlpha) ColorUtils.setAlphaComponent(picked, Color.alpha(color).coerceAtLeast(1)) else picked

        row.addView(swatch(color, selected = true) {
            ColorPickerDialog(activity, color or OPAQUE) { positive, picked ->
                if (positive) onPick(keepAlpha(picked))
            }
        })
        row.addView(View(activity), LinearLayout.LayoutParams(dp(SWATCH_GAP_DP), 1))
        QUICK_COLORS.forEach { quick ->
            row.addView(swatch(quick, selected = false) { onPick(keepAlpha(quick)) })
        }
        container.addView(scrollable(row))
        if (withAlpha) {
            val percent: (Float) -> String = { "${(it * PERCENT).roundToInt()}%" }
            slider("$label opacity", Color.alpha(color) / MAX_ALPHA, 0f, 1f, format = percent) {
                onPick(ColorUtils.setAlphaComponent(color, (it * MAX_ALPHA).roundToInt()))
            }
        }
    }

    private fun chipBackground(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(CHIP_RADIUS_DP).toFloat()
        if (selected) {
            setColor(accentColor)
        } else {
            setStroke(dp(1), ColorUtils.setAlphaComponent(textColor, OUTLINE_ALPHA))
        }
    }

    private fun swatch(color: Int, selected: Boolean, onClick: () -> Unit) = View(activity).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            val stroke = dp(if (selected) SELECTED_STROKE_DP else 1)
            setStroke(stroke, if (selected) accentColor else ColorUtils.setAlphaComponent(textColor, OUTLINE_ALPHA))
        }
        contentDescription = String.format(Locale.ROOT, "#%08X", color)
        setOnClickListener { onClick() }
        val size = dp(if (selected) SELECTED_SWATCH_DP else SWATCH_DP)
        layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(ITEM_GAP_DP) }
    }

    fun button(label: String, icon: Int? = null, onClick: () -> Unit) {
        container.addView(TextView(activity).apply {
            text = label
            textSize = BODY_TEXT_SP
            setTextColor(accentColor)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(ROW_HEIGHT_DP)
            setPadding(dp(ROW_PADDING_DP), 0, dp(ROW_PADDING_DP), 0)
            if (icon != null) {
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                compoundDrawablePadding = dp(CHIP_ROW_PADDING_DP)
                compoundDrawableTintList = ColorStateList.valueOf(accentColor)
            }
            background = ContextCompat.getDrawable(activity, org.fossify.commons.R.drawable.ripple_all_corners)
            setOnClickListener { onClick() }
        })
    }

    fun note(text: String) {
        container.addView(TextView(activity).apply {
            this.text = text
            textSize = SMALL_TEXT_SP
            setTextColor(ColorUtils.setAlphaComponent(textColor, NOTE_ALPHA))
            setPadding(dp(ROW_PADDING_DP), dp(SWATCH_GAP_DP), dp(ROW_PADDING_DP), dp(SWATCH_GAP_DP))
        })
    }

    private fun labelledRow(label: String, trailing: View?): View = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(ROW_PADDING_DP), dp(ITEM_GAP_DP), dp(ROW_PADDING_DP), 0)
        val title = TextView(activity).apply {
            text = label
            setTextColor(textColor)
            textSize = BODY_TEXT_SP
        }
        addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        trailing?.let { addView(it) }
    }

    private fun horizontalRow(horizontal: Int, top: Int, bottom: Int) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(horizontal, top, horizontal, bottom)
    }

    private fun scrollable(row: View) = HorizontalScrollView(activity).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    }

    private fun contrast(color: Int) = if (ColorUtils.calculateLuminance(color) > HALF) Color.BLACK else Color.WHITE

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val DISABLED_ALPHA = 0.35f
        private const val INACTIVE_TRACK_ALPHA = 0x40
        private const val OUTLINE_ALPHA = 0x60
        private const val NOTE_ALPHA = 0xB0
        private const val MAX_ALPHA = 255f
        private const val PERCENT = 100
        private const val HALF = 0.5
        private const val SMALL_TEXT_SP = 13f
        private const val BODY_TEXT_SP = 14f
        private const val TINY_DP = 2
        private const val ITEM_GAP_DP = 6
        private const val SWATCH_GAP_DP = 8
        private const val ROW_PADDING_DP = 16
        private const val SECTION_TOP_DP = 12
        private const val ROW_HEIGHT_DP = 48
        private const val ACTION_ROW_PADDING_DP = 8
        private const val ACTION_ROW_VERTICAL_DP = 4
        private const val ACTION_ICON_PADDING_DP = 10
        private const val ACTION_SIZE_DP = 44
        private const val SLIDER_MARGIN_DP = 4
        private const val CHIP_ROW_PADDING_DP = 12
        private const val CHIP_ROW_BOTTOM_DP = 6
        private const val CHIP_PADDING_H_DP = 14
        private const val CHIP_PADDING_V_DP = 8
        private const val CHIP_RADIUS_DP = 18
        private const val SELECTED_STROKE_DP = 3
        private const val SWATCH_DP = 30
        private const val SELECTED_SWATCH_DP = 36

        val QUICK_COLORS = listOf(
            0xFFFFFFFF, 0xFF000000, 0xFF2EBD59, 0xFFE5484D, 0xFF2196F3,
            0xFFFFC93C, 0xFF9C27B0, 0xFFFF7043, 0xFF00BFA5, 0xFF607D8B,
        ).map { it.toInt() }
    }
}
