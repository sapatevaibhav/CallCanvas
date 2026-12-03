package com.ekaai.callcanvas.editor

import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.phone.R
import kotlin.math.roundToInt

/** One toolbar entry for everything call related: caller details and the answer and decline controls. */
class CallElementsSheet(private val activity: Activity) {
    data class Item(val icon: Int, val label: Int, val onClick: () -> Unit)

    fun show(callerItems: List<Item>, controlItems: List<Item>) {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(activity.getProperBackgroundColor())
            setPadding(0, 0, 0, dp(SECTION_TOP_DP))
        }
        root.addView(section(R.string.cc_caller_details))
        root.addView(grid(callerItems, dialog))
        root.addView(section(R.string.cc_call_controls))
        root.addView(grid(controlItems, dialog))
        dialog.setContentView(NestedScrollView(activity).apply { addView(root) })
        dialog.show()
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()

    private fun section(title: Int) = TextView(activity).apply {
        setText(title)
        textSize = SECTION_TEXT_SP
        setTextColor(activity.getProperPrimaryColor())
        setPadding(dp(SECTION_SIDE_DP), dp(SECTION_TOP_DP), dp(SECTION_SIDE_DP), dp(GRID_SIDE_DP))
    }

    private fun grid(items: List<Item>, dialog: BottomSheetDialog) = GridLayout(activity).apply {
        columnCount = COLUMNS
        setPadding(dp(GRID_SIDE_DP), 0, dp(GRID_SIDE_DP), 0)
        items.forEach { item ->
            val column = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            val params = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), column)
            addView(cell(item, dialog), params.apply { width = 0 })
        }
    }

    private fun cell(item: Item, dialog: BottomSheetDialog) = LinearLayout(activity).apply {
        val textColor = activity.getProperTextColor()
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(CELL_SIDE_DP), dp(CELL_VERTICAL_DP), dp(CELL_SIDE_DP), dp(CELL_VERTICAL_DP))
        background = activity.getDrawable(org.fossify.commons.R.drawable.ripple_all_corners)
        contentDescription = activity.getString(item.label)
        setOnClickListener {
            dialog.dismiss()
            item.onClick()
        }
        val icon = ImageView(activity).apply {
            setImageResource(item.icon)
            imageTintList = ColorStateList.valueOf(textColor)
        }
        addView(icon, LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val label = TextView(activity).apply {
            setText(item.label)
            setTextColor(textColor)
            textSize = LABEL_TEXT_SP
            gravity = Gravity.CENTER
            maxLines = LABEL_LINES
            setPadding(0, dp(LABEL_TOP_DP), 0, 0)
        }
        addView(label, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    companion object {
        private const val COLUMNS = 4
        private const val ICON_DP = 32
        private const val SECTION_TEXT_SP = 14f
        private const val LABEL_TEXT_SP = 12f
        private const val LABEL_LINES = 2
        private const val LABEL_TOP_DP = 6
        private const val SECTION_SIDE_DP = 20
        private const val SECTION_TOP_DP = 16
        private const val GRID_SIDE_DP = 8
        private const val CELL_SIDE_DP = 4
        private const val CELL_VERTICAL_DP = 10
    }
}
