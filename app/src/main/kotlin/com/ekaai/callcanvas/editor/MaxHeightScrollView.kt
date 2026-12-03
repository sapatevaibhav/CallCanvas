package com.ekaai.callcanvas.editor

import android.content.Context
import android.util.AttributeSet
import androidx.core.widget.NestedScrollView
import org.fossify.phone.R

/** Scroll view capped at a fraction of the screen so the canvas stays usable on small devices. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : NestedScrollView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cap = minOf(
            resources.getDimensionPixelSize(R.dimen.cc_panel_max_height),
            (resources.displayMetrics.heightPixels * MAX_SCREEN_FRACTION).toInt(),
        )
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
    }

    companion object {
        private const val MAX_SCREEN_FRACTION = 0.28f
    }
}
