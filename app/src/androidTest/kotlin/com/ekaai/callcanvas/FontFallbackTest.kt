package com.ekaai.callcanvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.fossify.commons.helpers.FontHelper
import org.fossify.phone.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.BreakIterator

// Verifies on a real device that Goeist is used for Latin text while scripts it lacks
// fall back to the same system fonts the platform default uses.
@RunWith(AndroidJUnit4::class)
class FontFallbackTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val goeist = ResourcesCompat.getFont(context, R.font.goeist)!!

    @Test
    fun appDefaultFontIsGoeist() {
        FontHelper.clearCache()
        val typeface = FontHelper.getTypeface(context)
        assertNotEquals(Typeface.DEFAULT, typeface)
        assertTrue(render(LATIN, goeist).sameAs(render(LATIN, typeface)))
    }

    @Test
    fun latinUsesGoeist() {
        assertFalse(render(LATIN, goeist).sameAs(render(LATIN, Typeface.DEFAULT)))
    }

    @Test
    fun devanagariFallsBackToSystemFont() = assertSameAsSystem(DEVANAGARI)

    @Test
    fun urduFallsBackToSystemFont() = assertSameAsSystem(URDU)

    @Test
    fun boldDevanagariAndUrduFallBackToSystemFont() {
        assertSameAsSystem(DEVANAGARI, weight = 700)
        assertSameAsSystem(URDU, weight = 700)
    }

    @Test
    fun mixedTextHasSameGlyphCoverageAsSystem() {
        // hasGlyph() takes one grapheme cluster. Conjuncts like "स्ते" are reported as unsupported
        // even by the system font, so compare against the system instead of expecting true.
        val goeistPaint = Paint().apply { typeface = goeist }
        val systemPaint = Paint().apply { typeface = Typeface.DEFAULT }
        val clusters = BreakIterator.getCharacterInstance()
        for (text in listOf(MIXED, DEVANAGARI, URDU)) {
            text.codePoints().forEach {
                val char = String(Character.toChars(it))
                if (char.isNotBlank()) assertTrue("No glyph for '$char'", goeistPaint.hasGlyph(char))
            }
            clusters.setText(text)
            var start = clusters.first()
            var end = clusters.next()
            while (end != BreakIterator.DONE) {
                val cluster = text.substring(start, end)
                assertEquals("Coverage differs for '$cluster'", systemPaint.hasGlyph(cluster), goeistPaint.hasGlyph(cluster))
                start = end
                end = clusters.next()
            }
        }
    }

    @Test
    fun mixedTextIsNotClippedInTextView() {
        for (text in listOf(MIXED, DEVANAGARI, URDU)) {
            val textView = TextView(context).apply {
                typeface = goeist
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                this.text = text
                measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                layout(0, 0, measuredWidth, measuredHeight)
            }
            val layout = textView.layout
            val baseline = layout.getLineBaseline(0)
            val ink = Rect()
            textView.paint.getTextBounds(text, 0, text.length, ink)
            assertTrue("$text clipped above", baseline + ink.top >= layout.getLineTop(0))
            assertTrue("$text clipped below", baseline + ink.bottom <= layout.getLineBottom(0))
        }
    }

    @Test
    fun saveVisualSample() {
        val rows = listOf(
            "System: $MIXED" to Typeface.DEFAULT,
            "Goeist: $MIXED" to goeist,
            "Goeist 500: $MIXED" to Typeface.create(goeist, 500, false),
            "Goeist 700: $MIXED" to Typeface.create(goeist, 700, false)
        )
        val bitmap = Bitmap.createBitmap(1400, 110 * rows.size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        rows.forEachIndexed { index, (text, typeface) ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = 52f }
            canvas.drawText(text, 20f, 75f + index * 110, paint)
        }
        save(bitmap, "font_fallback_sample.png")
    }

    private fun save(bitmap: Bitmap, name: String) {
        File(context.getExternalFilesDir(null), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Compared word by word: the space between words comes from Goeist, so whole lines differ by its advance.
    private fun assertSameAsSystem(text: String, weight: Int = 400) = text.split(" ").forEach { word ->
        val withGoeist = render(word, Typeface.create(goeist, weight, false))
        val withSystem = render(word, Typeface.create(Typeface.DEFAULT, weight, false))
        if (!withGoeist.sameAs(withSystem)) {
            save(withGoeist, "diff_goeist_$weight.png")
            save(withSystem, "diff_system_$weight.png")
        }
        assertTrue("$word (weight $weight) differs from system rendering", withGoeist.sameAs(withSystem))
    }

    private fun render(text: String, typeface: Typeface): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = 48f; color = Color.BLACK }
        return Bitmap.createBitmap(900, 120, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawText(text, 10f, 80f, paint) }
        }
    }

    companion object {
        private const val LATIN = "Incoming call from Anika"
        private const val DEVANAGARI = "नमस्ते दुनिया"
        private const val URDU = "سلام دنیا"
        private const val MIXED = "Call नमस्ते سلام"
    }
}
