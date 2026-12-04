package com.ekaai.callcanvas.design

import com.ekaai.callcanvas.editor.ElementFactory
import com.ekaai.callcanvas.render.DynamicValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetLibraryTest {
    @Test
    fun fivePresetsWithUniqueIds() {
        assertEquals(5, PresetLibrary.all.size)
        assertEquals(5, PresetLibrary.all.map { it.id }.toSet().size)
        assertTrue(PresetLibrary.all.all { PresetLibrary.isPreset(it.id) })
    }

    @Test
    fun everyPresetPassesValidationUnchanged() {
        PresetLibrary.all.forEach { preset ->
            val result = DesignValidator().validate(preset)
            assertTrue("${preset.name}: ${result.issues}", result.isClean)
        }
    }

    @Test
    fun interactionStylesAreCovered() {
        fun controls(id: String) = PresetLibrary.get(id)!!.elements.map { it.content }
        val classicButtons = controls(PresetLibrary.CLASSIC).filterIsInstance<ElementContent.CallButton>()
        assertTrue(classicButtons.all { it.style.shape == ButtonShape.CIRCLE })
        assertEquals(
            SwipeOrientation.HORIZONTAL,
            controls(PresetLibrary.SLIDE).filterIsInstance<ElementContent.SwipeControl>().single().orientation,
        )
        assertEquals(
            SwipeOrientation.VERTICAL,
            controls(PresetLibrary.RISE).filterIsInstance<ElementContent.SwipeControl>().single().orientation,
        )
        assertEquals(2, controls(PresetLibrary.MINIMAL).filterIsInstance<ElementContent.CallButton>().size)
        val stackButtons = controls(PresetLibrary.STACK).filterIsInstance<ElementContent.CallButton>()
        assertTrue(stackButtons.all { it.style.shape == ButtonShape.PILL })
    }

    @Test
    fun presetsSurviveSerialization() {
        PresetLibrary.all.forEach { assertEquals(it, DesignJson.default.decode(DesignJson.default.encode(it))) }
    }

    @Test
    fun blankDocumentHasMandatoryControls() {
        val blank = ElementFactory.blankDocument("b", "Blank", 9f / 20f)
        assertTrue(DesignValidator().validate(blank).isClean)
    }

    @Test
    fun presetSampleCallerNamesMatchTemplates() {
        assertEquals("Anju❤️", DynamicValues.sampleForPreset(PresetLibrary.STACK).callerName)
        assertEquals("Didi 🧟‍♀️🧙", DynamicValues.sampleForPreset(PresetLibrary.SLIDE).callerName)
        assertEquals("My world (dad)", DynamicValues.sampleForPreset(PresetLibrary.RISE).callerName)
        assertEquals("Crush 💩🤡", DynamicValues.sampleForPreset(PresetLibrary.MINIMAL).callerName)
        assertEquals("Aai 🫶", DynamicValues.sampleForPreset(PresetLibrary.CLASSIC).callerName)
    }
}
