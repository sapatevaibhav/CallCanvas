package com.ekaai.callcanvas.render

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.FontFamilyId
import com.ekaai.callcanvas.design.IconIds
import com.ekaai.callcanvas.design.PresetLibrary
import org.fossify.phone.R
import java.io.File

/** False for fully transparent colours, which are used to mean "none". */
fun Int.isVisibleColor() = android.graphics.Color.alpha(this) != 0

enum class RenderMode(val interactive: Boolean, val animated: Boolean) {
    /** Editor canvas: everything visible, nothing reacts to touches. */
    EDITOR(interactive = false, animated = true),

    /** Full screen preview: controls work but only report the action. */
    PREVIEW(interactive = true, animated = true),

    /** Real incoming call. */
    LIVE(interactive = true, animated = true),

    /** Small static cards in the design library. */
    THUMBNAIL(interactive = false, animated = false),
}

/** Values substituted into dynamic elements. */
data class DynamicValues(
    val callerName: String,
    val phoneNumber: String,
    val numberLabel: String = "",
    val photoUri: String? = null,
) {
    val initials: String
        get() = callerName.trim().split(Regex("\\s+"))
            .filter { it.firstOrNull()?.isLetter() == true }
            .take(2)
            .joinToString("") { it.first().uppercase() }

    companion object {
        val SAMPLE = DynamicValues(callerName = "Aai 🫶", phoneNumber = "+1 555 0100", numberLabel = "Mobile")

        fun sampleForPreset(presetId: String?): DynamicValues = when (presetId) {
            PresetLibrary.SLIDE -> SAMPLE.copy(callerName = "Didi 🧟‍♀️🧙")
            PresetLibrary.RISE -> SAMPLE.copy(callerName = "My world (dad)")
            PresetLibrary.MINIMAL -> SAMPLE.copy(callerName = "Crush 💩🤡")
            PresetLibrary.STACK -> SAMPLE.copy(callerName = "Anju❤️")
            PresetLibrary.ORBIT -> SAMPLE.copy(callerName = "Mladen Hoyss")
            PresetLibrary.OLD -> SAMPLE.copy(callerName = "Home")
            else -> SAMPLE
        }
    }
}

/** Called by interactive controls. Implementations must tolerate repeated calls. */
interface CallActionHandler {
    fun onCallAction(action: CallAction)
}

data class RenderAsset(val file: File, val animated: Boolean)

/** Asset files resolved off the main thread before rendering. */
class RenderAssets(private val map: Map<String, RenderAsset> = emptyMap()) {
    operator fun get(id: String?) = id?.let { map[it] }

    fun with(id: String, asset: RenderAsset) = RenderAssets(map + (id to asset))

    companion object {
        val EMPTY = RenderAssets()

        /** Blocking. */
        fun resolve(document: DesignDocument, repository: AssetRepository): RenderAssets {
            val map = document.assetIds().mapNotNull { id ->
                val entity = repository.get(id) ?: return@mapNotNull null
                val file = repository.file(entity)
                if (file.exists()) id to RenderAsset(file, entity.animated) else null
            }.toMap()
            return RenderAssets(map)
        }
    }
}

object Icons {
    fun drawableRes(id: String) = when (id) {
        IconIds.CALL -> R.drawable.cc_ic_call
        IconIds.CALL_END -> R.drawable.cc_ic_call_end
        IconIds.MESSAGE -> R.drawable.cc_ic_message
        IconIds.CHECK -> R.drawable.cc_ic_check
        IconIds.CLOSE -> R.drawable.cc_ic_close
        IconIds.HEART -> R.drawable.cc_ic_heart
        IconIds.ARROW -> R.drawable.cc_ic_arrow_forward
        else -> R.drawable.cc_ic_call
    }
}

object Stickers {
    val builtIn = linkedMapOf(
        "heart" to R.drawable.cc_sticker_heart,
        "star" to R.drawable.cc_sticker_star,
        "sparkle" to R.drawable.cc_sticker_sparkle,
        "smile" to R.drawable.cc_sticker_smile,
        "music" to R.drawable.cc_sticker_music,
        "thumb" to R.drawable.cc_sticker_thumb,
        "crown" to R.drawable.cc_sticker_crown,
        "bolt" to R.drawable.cc_sticker_bolt,
        "flower" to R.drawable.cc_sticker_flower,
    )

    fun drawableRes(id: String?) = builtIn[id] ?: R.drawable.cc_sticker_star
}

/**
 * Typefaces for text elements. Goeist comes from a font resource, which keeps the system fallback chain so scripts
 * it does not cover (Devanagari, Urdu...) still render with system fonts.
 */
object Fonts {
    const val MEDIUM_WEIGHT = 500
    private const val BOLD_WEIGHT = 600

    private val cache = HashMap<String, Typeface>()

    fun typeface(context: Context, family: FontFamilyId, weight: Int, italic: Boolean): Typeface = synchronized(cache) {
        cache.getOrPut("$family-$weight-$italic") {
            val base = when (family) {
                FontFamilyId.GOEIST -> ResourcesCompat.getFont(context, R.font.goeist) ?: Typeface.DEFAULT
                FontFamilyId.SANS -> Typeface.SANS_SERIF
                FontFamilyId.SERIF -> Typeface.SERIF
                FontFamilyId.MONOSPACE -> Typeface.MONOSPACE
                FontFamilyId.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                FontFamilyId.CURSIVE -> Typeface.create("cursive", Typeface.NORMAL)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(base, weight, italic)
            } else {
                val style = when {
                    weight >= BOLD_WEIGHT && italic -> Typeface.BOLD_ITALIC
                    weight >= BOLD_WEIGHT -> Typeface.BOLD
                    italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                Typeface.create(base, style)
            }
        }
    }
}
