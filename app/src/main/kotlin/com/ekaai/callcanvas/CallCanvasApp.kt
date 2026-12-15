package com.ekaai.callcanvas

import androidx.core.content.res.ResourcesCompat
import com.ekaai.callcanvas.ads.LibraryAdSlot
import org.fossify.commons.FossifyApp
import org.fossify.commons.helpers.FontHelper
import org.fossify.phone.R

class CallCanvasApp : FossifyApp() {
    override fun onCreate() {
        super.onCreate()
        // Commons applies this to inflated views and Compose. Resource fonts keep the system fallback
        // chain, so scripts Goeist lacks (Devanagari, Arabic, Urdu...) still render with system fonts.
        FontHelper.appDefaultFontLabel = "Goeist"
        FontHelper.appDefaultTypeface = { context -> ResourcesCompat.getFont(context, R.font.goeist)!! }
        LibraryAdSlot.initialize(this)
    }
}
