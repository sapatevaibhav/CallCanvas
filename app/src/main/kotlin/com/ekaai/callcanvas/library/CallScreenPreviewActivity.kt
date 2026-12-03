package com.ekaai.callcanvas.library

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.render.CallScreenView
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import com.ekaai.callcanvas.render.RenderMode
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity

/**
 * Full screen preview through the same validator and renderer as a real call. Controls work but only report the
 * action, nothing is sent to Telecom.
 */
class CallScreenPreviewActivity : SimpleActivity() {
    private lateinit var screen: CallScreenView
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val document = pending ?: run {
            finish()
            return
        }
        val values = pendingValues
        screen = CallScreenView(this)
        setContentView(screen)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, screen).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        screen.actionHandler = CallScreenView.actionHandler { action ->
            toast(if (action == CallAction.ANSWER) R.string.cc_preview_answered else R.string.cc_preview_declined)
            handler.postDelayed({ finish() }, CLOSE_DELAY_MS)
        }
        val assetRepository = AssetRepository.get(this)
        ensureBackgroundThread {
            val validated = DesignValidator(assetRepository::exists).validate(document).document
            val assets = RenderAssets.resolve(validated, assetRepository)
            runOnUiThread {
                if (!isDestroyed) screen.render(validated, values, assets, RenderMode.PREVIEW)
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val CLOSE_DELAY_MS = 700L

        // Held in memory instead of the intent: drawings can exceed the binder transaction limit.
        @Volatile
        private var pending: DesignDocument? = null
        private var pendingValues = DynamicValues.SAMPLE

        fun start(context: Context, document: DesignDocument, values: DynamicValues) {
            pending = document
            pendingValues = values
            context.startActivity(Intent(context, CallScreenPreviewActivity::class.java))
        }
    }
}
