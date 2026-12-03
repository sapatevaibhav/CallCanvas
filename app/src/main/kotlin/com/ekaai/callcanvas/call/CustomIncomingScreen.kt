package com.ekaai.callcanvas.call

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.Call
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.render.CallScreenView
import com.ekaai.callcanvas.render.RenderMode

/**
 * Shows the contact's custom design over the conventional incoming call UI of `CallActivity`. The conventional UI
 * stays underneath and comes back whenever the design is missing, broken, slow to load or the call stops ringing.
 * Controls are mapped to the activity's existing answer and reject handlers, so Telecom handling is unchanged.
 */
class CustomIncomingScreen(
    private val activity: Activity,
    private val container: FrameLayout,
    /** Conventional views hidden while the design loads, to avoid a flash of the default screen. */
    private val conventionalViews: List<View>,
    private val onAnswer: () -> Unit,
    private val onReject: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var currentCall: Call? = null
    private var pending = false
    private var actionTaken = false
    private var screen: CallScreenView? = null

    val isShowing get() = container.visibility == View.VISIBLE

    /** Call this whenever a single call is ringing. Safe to call repeatedly. */
    fun onRinging(call: Call) {
        if (call == currentCall) return
        hide()
        currentCall = call
        actionTaken = false
        pending = true
        setConventionalVisible(false)
        val started = SystemClock.elapsedRealtime()
        val timeout = Runnable { fallBack("timeout") }
        handler.postDelayed(timeout, LOAD_BUDGET_MS)

        IncomingDesignLoader.load(activity, call) { design ->
            handler.post {
                handler.removeCallbacks(timeout)
                if (!pending || isStale(call)) return@post
                pending = false
                if (design != null) show(design, started)
                setConventionalVisible(true)
            }
        }
    }

    private fun isStale(call: Call) = call != currentCall || activity.isFinishing || activity.isDestroyed

    // Any rendering failure must fall back to the conventional screen instead of crashing the call UI.
    @Suppress("TooGenericExceptionCaught")
    private fun show(design: IncomingDesign, started: Long) {
        try {
            val view = screen ?: CallScreenView(activity).also {
                screen = it
                val fill = FrameLayout.LayoutParams.MATCH_PARENT
                container.addView(it, FrameLayout.LayoutParams(fill, fill))
            }
            view.actionHandler = CallScreenView.actionHandler(::onAction)
            view.render(design.document, design.values, design.assets, RenderMode.LIVE)
            container.visibility = View.VISIBLE
            setConventionalAccessible(false)
            Log.d(TAG, "Custom incoming screen shown after ${SystemClock.elapsedRealtime() - started} ms")
        } catch (e: Exception) {
            Log.w(TAG, "Rendering failed, using default", e)
            hide()
        }
    }

    private fun fallBack(reason: String) {
        if (!pending) return
        Log.d(TAG, "Custom incoming screen skipped: $reason")
        pending = false
        setConventionalVisible(true)
    }

    private fun onAction(action: CallAction) {
        if (actionTaken) return
        actionTaken = true
        when (action) {
            CallAction.ANSWER -> onAnswer()
            CallAction.REJECT -> onReject()
        }
    }

    /** Back to the conventional UI, e.g. when the call is answered, ends or a second call arrives. */
    fun hide() {
        pending = false
        handler.removeCallbacksAndMessages(null)
        container.visibility = View.GONE
        screen?.let { container.removeView(it) }
        screen = null
        currentCall = null
        setConventionalVisible(true)
        setConventionalAccessible(true)
    }

    /** The conventional UI stays underneath; keep screen readers on the custom screen while it is shown. */
    private fun setConventionalAccessible(accessible: Boolean) {
        val mode = if (accessible) {
            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else {
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        conventionalViews.forEach { it.importantForAccessibility = mode }
    }

    private fun setConventionalVisible(visible: Boolean) {
        conventionalViews.forEach { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
    }

    companion object {
        private const val TAG = "CallCanvas"

        /** Maximum wait before the conventional screen is shown instead. */
        const val LOAD_BUDGET_MS = 600L
    }
}
