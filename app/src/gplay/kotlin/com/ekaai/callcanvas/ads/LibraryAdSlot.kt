package com.ekaai.callcanvas.ads

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.VideoOptions
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Google Mobile Ads native ad slot displayed in the 9th grid cell of the Screens library (gplay flavour only). */
object LibraryAdSlot {
    const val isEnabled = true

    private val initialized = AtomicBoolean(false)
    private var cachedAd: NativeAd? = null
    private var loading = false
    private var pendingTarget: PendingTarget? = null

    private class PendingTarget(
        frame: FrameLayout,
        val textColor: Int,
        val accentColor: Int,
    ) {
        val ref = WeakReference(frame)
    }

    fun initialize(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            val appContext = context.applicationContext
            ensureBackgroundThread {
                MobileAds.initialize(appContext) {}
            }
        }
    }

    fun bindAdCard(frame: FrameLayout, textColor: Int, accentColor: Int) {
        val context = frame.context
        initialize(context)
        frame.removeAllViews()
        frame.setTag(R.id.cc_load_key, AD_SLOT_TAG)

        val existing = cachedAd
        if (existing != null) {
            renderNativeAd(frame, existing, textColor, accentColor)
            return
        }

        showPlaceholder(frame, textColor)
        pendingTarget = PendingTarget(frame, textColor, accentColor)
        if (loading) return
        loading = true

        val appContext = context.applicationContext
        val adUnitId = context.getString(R.string.admob_native_ad_unit_id)
        val options = NativeAdOptions.Builder()
            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
            .setMediaAspectRatio(NativeAdOptions.NATIVE_MEDIA_ASPECT_RATIO_PORTRAIT)
            .setVideoOptions(VideoOptions.Builder().setStartMuted(true).build())
            .build()

        AdLoader.Builder(appContext, adUnitId)
            .forNativeAd { nativeAd ->
                loading = false
                val previous = cachedAd
                cachedAd = nativeAd
                if (previous != null && previous !== nativeAd) previous.destroy()

                val target = pendingTarget
                val targetFrame = target?.ref?.get()
                val destroyed = (targetFrame?.context as? Activity)?.isDestroyed == true
                if (
                    targetFrame != null &&
                    !destroyed &&
                    targetFrame.getTag(R.id.cc_load_key) == AD_SLOT_TAG
                ) {
                    renderNativeAd(targetFrame, nativeAd, target.textColor, target.accentColor)
                }
            }
            .withAdListener(
                object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        loading = false
                    }
                },
            )
            .withNativeAdOptions(options)
            .build()
            .loadAd(AdRequest.Builder().build())
    }

    private fun showPlaceholder(frame: FrameLayout, textColor: Int) {
        val context = frame.context
        val label = TextView(context).apply {
            setText(R.string.cc_ad)
            setTextColor(ColorUtils.setAlphaComponent(textColor, PLACEHOLDER_ALPHA))
            textSize = PLACEHOLDER_SP
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        frame.addView(label, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun renderNativeAd(
        frame: FrameLayout,
        ad: NativeAd,
        textColor: Int,
        accentColor: Int,
    ) {
        val context = frame.context
        frame.removeAllViews()
        val nativeView = NativeAdView(context)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(context, CONTENT_PAD_DP)
            setPadding(pad, pad, pad, pad)
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = TextView(context).apply {
            setText(R.string.cc_ad)
            textSize = BADGE_SP
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            val hPad = dp(context, BADGE_PAD_H_DP)
            val vPad = dp(context, BADGE_PAD_V_DP)
            setPadding(hPad, vPad, hPad, vPad)
            background = GradientDrawable().apply {
                cornerRadius = dp(context, BADGE_RADIUS_DP).toFloat()
                setColor(ColorUtils.setAlphaComponent(textColor, BADGE_BG_ALPHA))
            }
        }
        topRow.addView(badge, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        topRow.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        val adChoices = AdChoicesView(context)
        topRow.addView(adChoices, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        nativeView.adChoicesView = adChoices
        column.addView(topRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        if (ad.mediaContent != null) {
            val media = MediaView(context)
            nativeView.mediaView = media
            val params = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                val gap = dp(context, ELEMENT_GAP_DP)
                setMargins(0, gap, 0, gap)
            }
            column.addView(media, params)
        } else {
            val iconDrawable = ad.icon?.drawable
            if (iconDrawable != null) {
                val iconView = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(iconDrawable)
                }
                nativeView.iconView = iconView
                val params = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                    val gap = dp(context, ELEMENT_GAP_DP)
                    setMargins(0, gap, 0, gap)
                }
                column.addView(iconView, params)
            } else {
                column.addView(View(context), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            }
        }

        val headline = TextView(context).apply {
            text = ad.headline
            setTextColor(textColor)
            textSize = HEADLINE_SP
            setTypeface(typeface, Typeface.BOLD)
            maxLines = HEADLINE_LINES
            ellipsize = TextUtils.TruncateAt.END
        }
        nativeView.headlineView = headline
        column.addView(headline, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val bodyText = ad.body
        if (!bodyText.isNullOrBlank()) {
            val body = TextView(context).apply {
                text = bodyText
                setTextColor(ColorUtils.setAlphaComponent(textColor, SECONDARY_ALPHA))
                textSize = BODY_SP
                maxLines = BODY_LINES
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(context, TINY_GAP_DP), 0, 0)
            }
            nativeView.bodyView = body
            column.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        val ctaText = ad.callToAction
        if (!ctaText.isNullOrBlank()) {
            val cta = TextView(context).apply {
                text = ctaText
                textSize = CTA_SP
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accentColor.getContrastColor())
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                val hPad = dp(context, CTA_PAD_H_DP)
                val vPad = dp(context, CTA_PAD_V_DP)
                setPadding(hPad, vPad, hPad, vPad)
                background = GradientDrawable().apply {
                    cornerRadius = dp(context, CTA_RADIUS_DP).toFloat()
                    setColor(accentColor)
                }
            }
            nativeView.callToActionView = cta
            val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(0, dp(context, ELEMENT_GAP_DP), 0, 0)
            }
            column.addView(cta, params)
        }

        nativeView.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        nativeView.setNativeAd(ad)
        frame.addView(nativeView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private const val AD_SLOT_TAG = "cc_native_ad_slot"
    private const val CONTENT_PAD_DP = 6
    private const val ELEMENT_GAP_DP = 4
    private const val TINY_GAP_DP = 2
    private const val BADGE_PAD_H_DP = 5
    private const val BADGE_PAD_V_DP = 1
    private const val BADGE_RADIUS_DP = 4
    private const val CTA_PAD_H_DP = 6
    private const val CTA_PAD_V_DP = 5
    private const val CTA_RADIUS_DP = 8
    private const val PLACEHOLDER_SP = 14f
    private const val BADGE_SP = 9f
    private const val HEADLINE_SP = 12f
    private const val BODY_SP = 10f
    private const val CTA_SP = 11f
    private const val HEADLINE_LINES = 2
    private const val BODY_LINES = 2
    private const val PLACEHOLDER_ALPHA = 0x70
    private const val BADGE_BG_ALPHA = 0x22
    private const val SECONDARY_ALPHA = 0xB8
}
