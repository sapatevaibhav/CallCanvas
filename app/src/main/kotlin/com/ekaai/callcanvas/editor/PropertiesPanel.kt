// Slider ranges are written next to the property they edit.
@file:Suppress("MagicNumber")

package com.ekaai.callcanvas.editor

import android.content.Context
import android.graphics.Color
import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.ButtonShape
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.FontFamilyId
import com.ekaai.callcanvas.design.IconIds
import com.ekaai.callcanvas.design.PhotoShape
import com.ekaai.callcanvas.design.ScaleMode
import com.ekaai.callcanvas.design.ShapeKind
import com.ekaai.callcanvas.design.SwipeOrientation
import com.ekaai.callcanvas.design.TextAlign
import com.ekaai.callcanvas.design.TextStyle
import com.ekaai.callcanvas.render.isVisibleColor
import org.fossify.phone.R
import kotlin.math.roundToInt

/** Actions the panel needs from the editor screen. */
@Suppress("TooManyFunctions")
interface EditorHost {
    val state: EditorState
    fun refresh(rebuildPanel: Boolean)
    fun editText(id: String)
    fun editButtonLabel(id: String)
    fun cropImage(id: String)
    fun replaceImage(id: String)
    fun pickSticker(replaceId: String?)
    fun startDrawing(id: String?)
    fun stopDrawing()
    fun pickBackgroundImage()
    fun showLayers()
    fun showMessage(text: Int)
}

@Suppress("TooManyFunctions")
class PropertiesPanel(private val context: Context, private val host: EditorHost, private val ui: PanelBuilder) {
    private val state get() = host.state
    private fun str(id: Int) = context.getString(id)
    private val percent: (Float) -> String = { "${(it * 100).roundToInt()}%" }
    private val degrees: (Float) -> String = { "${it.roundToInt()}°" }

    /** Discrete change: one undo step, panel rebuilt. */
    private fun edit(id: String, transform: (DesignElement) -> DesignElement) {
        state.update(id, transform)
        host.refresh(rebuildPanel = true)
    }

    /** Continuous change from a slider: wrapped in a transaction by the panel builder. */
    private fun live(id: String, transform: (DesignElement) -> DesignElement) {
        state.update(id, transform)
        host.refresh(rebuildPanel = false)
    }

    private inline fun <reified T : ElementContent> content(
        crossinline f: (T) -> T,
    ): (DesignElement) -> DesignElement = { el ->
        val c = el.content
        if (c is T) el.copy(content = f(c)) else el
    }

    fun showElement(element: DesignElement) {
        ui.clear()
        commonActions(element)
        when (val c = element.content) {
            is ElementContent.Text -> {
                ui.button(str(R.string.cc_edit_text), R.drawable.cc_ic_text) { host.editText(element.id) }
                textStyle(element.id, c.style) { el, s ->
                    el.copy(content = (el.content as ElementContent.Text).copy(style = s))
                }
            }

            is ElementContent.CallerName -> {
                ui.note(str(R.string.cc_dynamic_name_note))
                textStyle(element.id, c.style) { el, s ->
                    el.copy(content = (el.content as ElementContent.CallerName).copy(style = s))
                }
            }

            is ElementContent.PhoneNumber -> {
                ui.note(str(R.string.cc_dynamic_number_note))
                ui.toggle(str(R.string.cc_show_number_label), c.showLabel) { v ->
                    edit(element.id, content<ElementContent.PhoneNumber> { it.copy(showLabel = v) })
                }
                textStyle(element.id, c.style) { el, s ->
                    el.copy(content = (el.content as ElementContent.PhoneNumber).copy(style = s))
                }
            }

            is ElementContent.ContactPhoto -> photo(element.id, c)
            is ElementContent.Image -> image(element.id, c)
            is ElementContent.Sticker -> sticker(element.id, c)
            is ElementContent.Shape -> shape(element.id, c)
            is ElementContent.Drawing -> {
                ui.button(str(R.string.cc_draw_on_layer), R.drawable.cc_ic_brush) { host.startDrawing(element.id) }
                ui.note(context.resources.getQuantityString(R.plurals.cc_stroke_count, c.strokes.size, c.strokes.size))
            }

            is ElementContent.CallButton -> callButton(element.id, c)
            is ElementContent.SwipeControl -> swipe(element.id, c)
        }
        transform(element)
    }

    private fun commonActions(element: DesignElement) {
        val id = element.id
        ui.actions(
            listOf(
                PanelBuilder.Action(R.drawable.cc_ic_duplicate, str(R.string.cc_duplicate)) {
                    state.duplicate(id)
                    host.refresh(true)
                },
                PanelBuilder.Action(
                    R.drawable.ic_delete_vector,
                    str(R.string.cc_delete),
                    enabled = state.canDelete(id),
                ) {
                    if (!state.delete(id)) host.showMessage(R.string.cc_cannot_delete_control)
                    host.refresh(true)
                },
                PanelBuilder.Action(
                    if (element.locked) R.drawable.ic_lock_vector else R.drawable.cc_ic_lock_open,
                    str(R.string.cc_lock),
                    active = element.locked,
                ) {
                    state.toggleLock(id); host.refresh(true)
                },
                PanelBuilder.Action(
                    R.drawable.cc_ic_visibility_off,
                    str(R.string.cc_hide),
                    enabled = !element.isCallControl,
                ) {
                    if (!state.toggleHidden(id)) host.showMessage(R.string.cc_cannot_hide_control)
                    host.refresh(true)
                },
                PanelBuilder.Action(R.drawable.cc_ic_arrow_up, str(R.string.cc_bring_forward)) {
                    state.bringForward(id)
                    host.refresh(true)
                },
                PanelBuilder.Action(R.drawable.cc_ic_arrow_down, str(R.string.cc_send_backward)) {
                    state.sendBackward(id)
                    host.refresh(true)
                },
                PanelBuilder.Action(R.drawable.cc_ic_layers, str(R.string.cc_layers)) { host.showLayers() },
            )
        )
        if (element.isCallControl) ui.note(str(R.string.cc_call_control_note))
        if (element.locked) ui.note(str(R.string.cc_locked_note))
    }

    private fun transform(element: DesignElement) {
        if (element.locked) return
        ui.section(str(R.string.cc_arrange))
        ui.slider(
            str(R.string.cc_opacity),
            element.opacity,
            if (element.isCallControl) 0.3f else 0f,
            1f,
            format = percent,
        ) { v ->
            live(element.id) { it.copy(opacity = v) }
        }
        ui.slider(str(R.string.cc_rotation), element.frame.rotation, -180f, 180f, 1f, degrees) { v ->
            live(element.id) { it.copy(frame = it.frame.copy(rotation = v)) }
        }
        ui.chips(
            str(R.string.cc_align_on_canvas),
            listOf(
                str(R.string.cc_align_left) to 0,
                str(R.string.cc_align_center_h) to 1,
                str(R.string.cc_align_right) to 2,
                str(R.string.cc_align_middle_v) to 3,
            ),
            null,
        ) { option ->
            edit(element.id) {
                val f = it.frame
                it.copy(
                    frame = when (option) {
                        0 -> f.copy(x = 0f)
                        1 -> f.copy(x = 0.5f - f.width / 2f)
                        2 -> f.copy(x = 1f - f.width)
                        else -> f.copy(y = 0.5f - f.height / 2f)
                    }
                )
            }
        }
    }

    private fun textStyle(id: String, style: TextStyle, apply: (DesignElement, TextStyle) -> DesignElement) {
        fun d(f: (TextStyle) -> TextStyle) = edit(id) { apply(it, f((currentStyle(it)))) }
        fun l(f: (TextStyle) -> TextStyle) = live(id) { apply(it, f((currentStyle(it)))) }
        ui.section(str(R.string.cc_typography))
        ui.chips(
            str(R.string.cc_font),
            listOf(
                "Goeist" to FontFamilyId.GOEIST,
                "Sans" to FontFamilyId.SANS,
                "Serif" to FontFamilyId.SERIF,
                "Mono" to FontFamilyId.MONOSPACE,
                "Condensed" to FontFamilyId.CONDENSED,
                "Script" to FontFamilyId.CURSIVE,
            ),
            style.font,
        ) { v -> d { it.copy(font = v) } }
        ui.slider(str(R.string.cc_size), style.size, 0.02f, 0.25f, format = { "%.0f".format(it * 1000) }) { v ->
            l { it.copy(size = v) }
        }
        ui.slider(
            str(R.string.cc_weight),
            style.weight.toFloat(),
            100f,
            900f,
            100f,
            { it.roundToInt().toString() },
        ) { v -> l { it.copy(weight = v.roundToInt()) } }
        ui.color(str(R.string.cc_color), style.color, withAlpha = true) { v -> d { it.copy(color = v) } }
        ui.chips(
            str(R.string.cc_text_align),
            listOf(
                str(R.string.cc_align_start) to TextAlign.START,
                str(R.string.cc_align_center_h) to TextAlign.CENTER,
                str(R.string.cc_align_end) to TextAlign.END,
            ),
            style.align,
        ) { v -> d { it.copy(align = v) } }
        ui.toggle(str(R.string.cc_italic), style.italic) { v -> d { it.copy(italic = v) } }
        ui.toggle(str(R.string.cc_all_caps), style.allCaps) { v -> d { it.copy(allCaps = v) } }
        ui.slider(
            str(R.string.cc_letter_spacing),
            style.letterSpacing,
            -0.1f,
            0.5f,
            format = { "%.2f".format(it) },
        ) { v -> l { it.copy(letterSpacing = v) } }
        ui.slider(str(R.string.cc_line_height), style.lineHeight, 0.8f, 2f, format = { "%.2f".format(it) }) { v ->
            l { it.copy(lineHeight = v) }
        }
        ui.section(str(R.string.cc_shadow))
        ui.color(
            str(R.string.cc_shadow_color),
            style.shadowColor.let { if (it == 0) 0x80000000.toInt() else it },
            withAlpha = true,
        ) { v -> d { it.copy(shadowColor = v) } }
        ui.slider(str(R.string.cc_shadow_blur), style.shadowRadius, 0f, 0.5f, format = percent) { v ->
            l { it.copy(shadowRadius = v, shadowDy = v / 3f, shadowColor = orDefault(it.shadowColor, DEFAULT_SHADOW)) }
        }
        ui.section(str(R.string.cc_outline))
        ui.color(
            str(R.string.cc_outline_color),
            style.strokeColor.let { if (it == 0) 0xFF000000.toInt() else it },
        ) { v -> d { it.copy(strokeColor = v) } }
        ui.slider(str(R.string.cc_outline_width), style.strokeWidth, 0f, 0.2f, format = percent) { v ->
            l { it.copy(strokeWidth = v, strokeColor = orDefault(it.strokeColor, Color.BLACK)) }
        }
    }

    private fun currentStyle(el: DesignElement): TextStyle = when (val c = el.content) {
        is ElementContent.Text -> c.style
        is ElementContent.CallerName -> c.style
        is ElementContent.PhoneNumber -> c.style
        else -> TextStyle()
    }

    private fun photo(id: String, c: ElementContent.ContactPhoto) {
        fun d(f: (ElementContent.ContactPhoto) -> ElementContent.ContactPhoto) = edit(id, content(f))
        fun l(f: (ElementContent.ContactPhoto) -> ElementContent.ContactPhoto) = live(id, content(f))
        ui.note(str(R.string.cc_dynamic_photo_note))
        ui.chips(
            str(R.string.cc_shape),
            listOf(
                str(R.string.cc_circle) to PhotoShape.CIRCLE,
                str(R.string.cc_rounded) to PhotoShape.ROUNDED,
                str(R.string.cc_square) to PhotoShape.SQUARE,
            ),
            c.shape,
        ) { v -> d { it.copy(shape = v) } }
        if (c.shape == PhotoShape.ROUNDED) ui.slider(
            str(R.string.cc_corner_radius),
            c.cornerRadius,
            0f,
            0.5f,
            format = percent,
        ) { v -> l { it.copy(cornerRadius = v) } }
        ui.color(str(R.string.cc_placeholder_color), c.placeholderColor) { v -> d { it.copy(placeholderColor = v) } }
        ui.color(
            str(R.string.cc_border_color),
            c.borderColor.let { if (it == 0) 0xFFFFFFFF.toInt() else it },
            withAlpha = true,
        ) { v -> d { it.copy(borderColor = v) } }
        ui.slider(str(R.string.cc_border_width), c.borderWidth, 0f, 0.15f, format = percent) { v ->
            l { it.copy(borderWidth = v, borderColor = orDefault(it.borderColor, Color.WHITE)) }
        }
    }

    private fun image(id: String, c: ElementContent.Image) {
        fun d(f: (ElementContent.Image) -> ElementContent.Image) = edit(id, content(f))
        ui.button(str(R.string.cc_crop), R.drawable.cc_ic_crop) { host.cropImage(id) }
        ui.button(str(R.string.cc_replace_image), R.drawable.cc_ic_image) { host.replaceImage(id) }
        ui.chips(
            str(R.string.cc_scale),
            listOf(str(R.string.cc_fit) to ScaleMode.FIT, str(R.string.cc_fill) to ScaleMode.FILL),
            c.scaleMode,
        ) { v -> d { it.copy(scaleMode = v) } }
        ui.toggle(str(R.string.cc_flip_horizontal), c.flipHorizontal) { v -> d { it.copy(flipHorizontal = v) } }
        ui.toggle(str(R.string.cc_flip_vertical), c.flipVertical) { v -> d { it.copy(flipVertical = v) } }
        ui.slider(str(R.string.cc_corner_radius), c.cornerRadius, 0f, 0.5f, format = percent) { v ->
            live(id, content<ElementContent.Image> { it.copy(cornerRadius = v) })
        }
    }

    private fun sticker(id: String, c: ElementContent.Sticker) {
        fun d(f: (ElementContent.Sticker) -> ElementContent.Sticker) = edit(id, content(f))
        ui.button(str(R.string.cc_replace_sticker), R.drawable.cc_ic_sticker) { host.pickSticker(id) }
        ui.toggle(str(R.string.cc_tint), c.tint != null) { v ->
            d { it.copy(tint = if (v) 0xFFFFFFFF.toInt() else null) }
        }
        c.tint?.let { tint -> ui.color(str(R.string.cc_tint_color), tint) { v -> d { it.copy(tint = v) } } }
        ui.toggle(str(R.string.cc_flip_horizontal), c.flipHorizontal) { v -> d { it.copy(flipHorizontal = v) } }
    }

    private fun shape(id: String, c: ElementContent.Shape) {
        fun d(f: (ElementContent.Shape) -> ElementContent.Shape) = edit(id, content(f))
        fun l(f: (ElementContent.Shape) -> ElementContent.Shape) = live(id, content(f))
        ui.chips(
            str(R.string.cc_shape),
            listOf(
                str(R.string.cc_rectangle) to ShapeKind.RECT,
                str(R.string.cc_rounded) to ShapeKind.ROUNDED_RECT,
                str(R.string.cc_oval) to ShapeKind.OVAL,
                str(R.string.cc_triangle) to ShapeKind.TRIANGLE,
                str(R.string.cc_star) to ShapeKind.STAR,
                str(R.string.cc_line) to ShapeKind.LINE,
            ),
            c.kind,
        ) { v -> d { it.copy(kind = v) } }
        ui.color(str(R.string.cc_fill), c.fillColor, withAlpha = true) { v -> d { it.copy(fillColor = v) } }
        ui.toggle(str(R.string.cc_gradient_fill), c.fillColor2 != null) { v ->
            d { it.copy(fillColor2 = if (v) 0x00FFFFFF else null) }
        }
        c.fillColor2?.let { second ->
            ui.color(str(R.string.cc_second_color), second, withAlpha = true) { v -> d { it.copy(fillColor2 = v) } }
        }
        if (c.kind == ShapeKind.ROUNDED_RECT) ui.slider(
            str(R.string.cc_corner_radius),
            c.cornerRadius,
            0f,
            0.5f,
            format = percent,
        ) { v -> l { it.copy(cornerRadius = v) } }
        ui.color(
            str(R.string.cc_outline_color),
            c.strokeColor.let { if (it == 0) 0xFFFFFFFF.toInt() else it },
            withAlpha = true,
        ) { v -> d { it.copy(strokeColor = v) } }
        ui.slider(str(R.string.cc_outline_width), c.strokeWidth, 0f, 0.2f, format = percent) { v ->
            l { it.copy(strokeWidth = v, strokeColor = orDefault(it.strokeColor, Color.WHITE)) }
        }
    }

    private fun iconOptions() = listOf(
        str(R.string.cc_icon_call) to IconIds.CALL,
        str(R.string.cc_icon_hang_up) to IconIds.CALL_END,
        str(R.string.cc_icon_check) to IconIds.CHECK,
        str(R.string.cc_icon_close) to IconIds.CLOSE,
        str(R.string.cc_icon_heart) to IconIds.HEART,
        str(R.string.cc_icon_message) to IconIds.MESSAGE,
        str(R.string.cc_icon_arrow) to IconIds.ARROW,
    )

    private fun callButton(id: String, c: ElementContent.CallButton) {
        fun d(f: (com.ekaai.callcanvas.design.ButtonStyle) -> com.ekaai.callcanvas.design.ButtonStyle) =
            edit(id, content<ElementContent.CallButton> { it.copy(style = f(it.style)) })
        ui.section(str(R.string.cc_button))
        ui.chips(
            str(R.string.cc_shape),
            listOf(
                str(R.string.cc_circle) to ButtonShape.CIRCLE,
                str(R.string.cc_rounded) to ButtonShape.ROUNDED,
                str(R.string.cc_pill) to ButtonShape.PILL,
            ),
            c.style.shape,
        ) { v -> d { it.copy(shape = v) } }
        ui.color(str(R.string.cc_background_color), c.style.backgroundColor, withAlpha = true) { v ->
            d { it.copy(backgroundColor = v) }
        }
        ui.chips(str(R.string.cc_icon), iconOptions(), c.style.icon) { v -> d { it.copy(icon = v) } }
        ui.color(str(R.string.cc_icon_color), c.style.iconColor) { v -> d { it.copy(iconColor = v) } }
        ui.button(str(R.string.cc_edit_label), R.drawable.cc_ic_text) { host.editButtonLabel(id) }
        ui.color(str(R.string.cc_label_color), c.style.labelColor) { v -> d { it.copy(labelColor = v) } }
        ui.color(
            str(R.string.cc_border_color),
            c.style.borderColor.let { if (it == 0) 0xFFFFFFFF.toInt() else it },
            withAlpha = true,
        ) { v -> d { it.copy(borderColor = v) } }
        ui.toggle(str(R.string.cc_border), c.style.borderColor.isVisibleColor()) { v ->
            d { it.copy(borderColor = if (v) 0xFFFFFFFF.toInt() else 0) }
        }
        ui.toggle(str(R.string.cc_pulse), c.style.pulse) { v -> d { it.copy(pulse = v) } }
    }

    private fun swipe(id: String, c: ElementContent.SwipeControl) {
        fun d(f: (ElementContent.SwipeControl) -> ElementContent.SwipeControl) = edit(id, content(f))
        ui.section(str(R.string.cc_swipe_control))
        ui.chips(
            str(R.string.cc_direction),
            listOf(
                str(R.string.cc_horizontal) to SwipeOrientation.HORIZONTAL,
                str(R.string.cc_vertical) to SwipeOrientation.VERTICAL,
                str(R.string.cc_radial_360) to SwipeOrientation.RADIAL,
            ),
            c.orientation,
        ) { v ->
            edit(id) { el ->
                val sc = el.content as ElementContent.SwipeControl
                if (sc.orientation == v) return@edit el
                val f = el.frame
                val aspect = state.document.canvas.aspectRatio
                el.copy(
                    content = sc.copy(orientation = v),
                    frame = swappedSwipeFrame(f, aspect, v),
                )
            }
        }
        val (endLabel, startLabel) = when (c.orientation) {
            SwipeOrientation.HORIZONTAL -> R.string.cc_answer_right to R.string.cc_answer_left
            SwipeOrientation.VERTICAL -> R.string.cc_answer_up to R.string.cc_answer_down
            SwipeOrientation.RADIAL -> R.string.cc_answer_top_right to R.string.cc_answer_down_left
        }
        ui.chips(
            str(R.string.cc_answer_direction),
            listOf(str(endLabel) to true, str(startLabel) to false),
            c.answerAtEnd,
        ) { v -> d { it.copy(answerAtEnd = v) } }
        ui.slider(str(R.string.cc_swipe_distance), c.threshold, 0.4f, 0.95f, format = percent) { v ->
            live(id, content<ElementContent.SwipeControl> { it.copy(threshold = v) })
        }
        ui.color(str(R.string.cc_track_color), c.trackColor, withAlpha = true) { v -> d { it.copy(trackColor = v) } }
        ui.color(str(R.string.cc_handle_color), c.handleColor) { v -> d { it.copy(handleColor = v) } }
        ui.color(str(R.string.cc_handle_icon_color), c.handleIconColor) { v -> d { it.copy(handleIconColor = v) } }
        ui.color(str(R.string.cc_answer_color), c.answerColor) { v -> d { it.copy(answerColor = v) } }
        ui.color(str(R.string.cc_decline_color), c.rejectColor) { v -> d { it.copy(rejectColor = v) } }
        ui.toggle(str(R.string.cc_show_hints), c.showHints) { v -> d { it.copy(showHints = v) } }
        ui.chips(str(R.string.cc_answer_icon), iconOptions(), c.answerIcon) { v -> d { it.copy(answerIcon = v) } }
        ui.chips(str(R.string.cc_decline_icon), iconOptions(), c.rejectIcon) { v -> d { it.copy(rejectIcon = v) } }
    }

    private fun setBackground(background: Background) {
        state.setBackground(background)
        host.refresh(true)
    }

    private fun liveBackground(background: Background) {
        state.setBackground(background)
        host.refresh(false)
    }

    fun showBackground() {
        ui.clear()
        val bg = state.document.background
        val type = when (bg) {
            is Background.Solid -> BG_SOLID
            is Background.Gradient -> BG_GRADIENT
            is Background.Image -> BG_IMAGE
        }
        ui.chips(
            str(R.string.cc_background_type),
            listOf(
                str(R.string.cc_solid) to BG_SOLID,
                str(R.string.cc_gradient) to BG_GRADIENT,
                str(R.string.cc_image) to BG_IMAGE,
            ),
            type,
        ) { selected ->
            when (selected) {
                BG_SOLID -> {
                    val color = (bg as? Background.Gradient)?.colors?.first() ?: Background.Solid().color
                    setBackground(Background.Solid(color))
                }
                BG_GRADIENT -> setBackground(Background.Gradient())
                else -> host.pickBackgroundImage()
            }
        }
        when (bg) {
            is Background.Solid -> ui.color(str(R.string.cc_color), bg.color) { setBackground(Background.Solid(it)) }
            is Background.Gradient -> gradientControls(bg)
            is Background.Image -> imageBackgroundControls(bg)
        }
    }

    private fun gradientControls(bg: Background.Gradient) {
        bg.colors.forEachIndexed { index, color ->
            ui.color(context.getString(R.string.cc_gradient_color, index + 1), color) { picked ->
                setBackground(bg.copy(colors = bg.colors.toMutableList().also { it[index] = picked }))
            }
        }
        if (bg.colors.size < 3) {
            ui.button(str(R.string.cc_add_color), R.drawable.ic_plus_vector) {
                setBackground(bg.copy(colors = bg.colors + 0xFFFFFFFF.toInt()))
            }
        }
        if (bg.colors.size > 2) {
            ui.button(str(R.string.cc_remove_color), R.drawable.ic_delete_vector) {
                setBackground(bg.copy(colors = bg.colors.dropLast(1)))
            }
        }
        ui.toggle(str(R.string.cc_radial), bg.radial) { setBackground(bg.copy(radial = it)) }
        if (!bg.radial) {
            ui.slider(str(R.string.cc_angle), bg.angle, 0f, 360f, 1f, degrees) { liveBackground(bg.copy(angle = it)) }
        }
    }

    private fun imageBackgroundControls(bg: Background.Image) {
        ui.button(str(R.string.cc_replace_image), R.drawable.cc_ic_image) { host.pickBackgroundImage() }
        ui.color(str(R.string.cc_overlay_color), bg.overlayColor, withAlpha = true) {
            setBackground(bg.copy(overlayColor = it))
        }
        ui.toggle(str(R.string.cc_blur), bg.blur) { setBackground(bg.copy(blur = it)) }
        ui.color(str(R.string.cc_fallback_color), bg.fallbackColor) { setBackground(bg.copy(fallbackColor = it)) }
    }

    fun showBrush(canvas: EditorCanvasView, onChanged: () -> Unit) {
        ui.clear()
        ui.chips(null, listOf(str(R.string.cc_brush) to false, str(R.string.cc_eraser) to true), canvas.eraser) {
            canvas.eraser = it
            onChanged()
        }
        if (!canvas.eraser) {
            ui.color(str(R.string.cc_color), canvas.brushColor, withAlpha = true) {
                canvas.brushColor = it
                onChanged()
            }
        }
        ui.slider(
            str(R.string.cc_brush_size),
            canvas.brushWidth,
            0.002f,
            0.08f,
            format = { "%.0f".format(it * 1000) },
        ) { canvas.brushWidth = it }
        ui.note(str(R.string.cc_drawing_note))
        ui.button(str(R.string.cc_done_drawing), R.drawable.cc_ic_check) { host.stopDrawing() }
    }

    private fun orDefault(color: Int, default: Int) = if (color == 0) default else color

    companion object {
        private const val BG_SOLID = 0
        private const val BG_GRADIENT = 1
        private const val BG_IMAGE = 2
        private const val DEFAULT_SHADOW = 0x80000000.toInt()
    }

    /** Turns or resizes the control around its centre, keeping the minimum control size for the new orientation. */
    private fun swappedSwipeFrame(f: Frame, aspect: Float, orientation: SwipeOrientation): Frame {
        val (minW, minH) = DesignValidator.minControlSize(ElementContent.SwipeControl(orientation)) ?: (0f to 0f)
        return when (orientation) {
            SwipeOrientation.RADIAL -> {
                val side = maxOf(f.width, f.height / aspect, minW).coerceAtMost(0.9f)
                Frame.centered(f.centerX, f.centerY, side, maxOf(side * aspect, minH), f.rotation)
            }
            SwipeOrientation.HORIZONTAL -> {
                val width = maxOf(f.height / aspect, minW)
                val height = maxOf(minOf(f.width * aspect, 0.14f), minH)
                Frame.centered(f.centerX, f.centerY, width, height, f.rotation)
            }
            SwipeOrientation.VERTICAL -> {
                val width = maxOf(minOf(f.height / aspect, 0.28f), minW)
                val height = maxOf(f.width * aspect, minH)
                Frame.centered(f.centerX, f.centerY, width, height, f.rotation)
            }
        }
    }
}
