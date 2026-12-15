package com.ekaai.callcanvas.ads

import android.content.Context
import android.widget.FrameLayout

/** No-op ad slot for the FOSS build flavour (zero proprietary Play Services dependencies). */
object LibraryAdSlot {
    const val isEnabled = false

    fun initialize(context: Context) = Unit

    fun bindAdCard(frame: FrameLayout, textColor: Int, accentColor: Int) = Unit
}
