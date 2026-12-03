package org.fossify.commons.helpers

import android.content.Context

// CallCanvas patch: Commons gates first-party behaviour on org.fossify package names.
// CallCanvas is a GPL fork of Fossify Phone and must pass the same checks.
const val CALLCANVAS_PACKAGE = "com.ekaai.callcanvas"

val Context.isCallCanvasApp: Boolean
    get() = packageName.startsWith(CALLCANVAS_PACKAGE)

val Context.isFossifyOrCallCanvasApp: Boolean
    get() = packageName.startsWith("org.fossify.", true) || isCallCanvasApp
