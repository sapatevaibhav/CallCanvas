// Clamp ranges are written next to the property they limit, which reads better than one constant per bound.
@file:Suppress("MagicNumber")

package com.ekaai.callcanvas.design

import java.util.UUID

enum class IssueType {
    INVALID_VALUE,
    OUT_OF_BOUNDS,
    DUPLICATE_ID,
    TOO_MANY_ELEMENTS,
    MISSING_ASSET,
    MISSING_ANSWER_CONTROL,
    MISSING_REJECT_CONTROL,
    HIDDEN_CALL_CONTROL,
    CONTROL_TOO_SMALL,
}

data class ValidationIssue(val type: IssueType, val elementId: String? = null)

data class ValidationResult(val document: DesignDocument, val issues: List<ValidationIssue>) {
    val isClean get() = issues.isEmpty()
    val hasMissingAssets get() = issues.any { it.type == IssueType.MISSING_ASSET }
}

/**
 * Turns any decoded document into one that is safe to render: values are clamped, broken references removed and
 * both call actions guaranteed to be reachable. It never throws, so a bad design cannot crash the call screen.
 */
@Suppress("TooManyFunctions")
class DesignValidator(private val assetExists: (String) -> Boolean = { true }) {

    fun validate(input: DesignDocument): ValidationResult {
        val issues = mutableListOf<ValidationIssue>()
        val seenIds = HashSet<String>()
        var elements = input.elements.mapNotNull { element ->
            sanitizeElement(element, seenIds, issues)
        }

        if (elements.size > MAX_ELEMENTS) {
            issues += ValidationIssue(IssueType.TOO_MANY_ELEMENTS)
            val controls = elements.filter { it.isCallControl }
            val decorations = elements.filterNot { it.isCallControl }
                .take((MAX_ELEMENTS - controls.size).coerceAtLeast(0))
            val keep = (controls + decorations).map { it.id }.toSet()
            elements = elements.filter { it.id in keep }
        }

        elements = ensureCallActions(elements, issues)

        val document = input.copy(
            name = input.name.take(MAX_NAME_LENGTH).ifBlank { "Untitled" },
            schemaVersion = DesignDocument.CURRENT_SCHEMA_VERSION,
            canvas = sanitizeCanvas(input.canvas),
            background = sanitizeBackground(input.background, issues),
            elements = elements,
        )
        return ValidationResult(document, issues)
    }

    private fun sanitizeElement(
        element: DesignElement,
        seenIds: MutableSet<String>,
        issues: MutableList<ValidationIssue>,
    ): DesignElement? {
        var id = element.id
        if (id.isBlank() || !seenIds.add(id)) {
            issues += ValidationIssue(IssueType.DUPLICATE_ID, element.id)
            id = UUID.randomUUID().toString()
            seenIds.add(id)
        }

        val content = sanitizeContent(element.content, id, issues) ?: return null
        var frame = sanitizeFrame(element.frame, id, issues)
        var hidden = element.hidden
        var opacity = element.opacity.finiteOr(1f).coerceIn(0f, 1f)
        if (content.isCallControl) {
            // Call controls must stay visible and on screen.
            if (hidden || opacity < MIN_CONTROL_OPACITY) {
                issues += ValidationIssue(IssueType.HIDDEN_CALL_CONTROL, id)
                hidden = false
                opacity = opacity.coerceAtLeast(MIN_CONTROL_OPACITY)
            }
            frame = keepCenterInside(enforceMinControlSize(frame, content, id, issues))
        }
        return element.copy(id = id, frame = frame, content = content, hidden = hidden, opacity = opacity)
    }

    private fun sanitizeFrame(frame: Frame, id: String, issues: MutableList<ValidationIssue>): Frame {
        val width = frame.width.finiteOr(0.2f).coerceIn(MIN_SIZE, MAX_SIZE)
        val height = frame.height.finiteOr(0.1f).coerceIn(MIN_SIZE, MAX_SIZE)
        val x = frame.x.finiteOr(0f).coerceIn(-width + MIN_VISIBLE, 1f - MIN_VISIBLE)
        val y = frame.y.finiteOr(0f).coerceIn(-height + MIN_VISIBLE, 1f - MIN_VISIBLE)
        val rotation = normalizeRotation(frame.rotation.finiteOr(0f))
        val result = Frame(x, y, width, height, rotation)
        if (result != frame) {
            issues += ValidationIssue(IssueType.OUT_OF_BOUNDS, id)
        }
        return result
    }

    private fun enforceMinControlSize(
        frame: Frame,
        content: ElementContent,
        id: String,
        issues: MutableList<ValidationIssue>,
    ): Frame {
        val (minW, minH) = minControlSize(content) ?: return frame
        if (frame.width >= minW && frame.height >= minH) return frame
        issues += ValidationIssue(IssueType.CONTROL_TOO_SMALL, id)
        val width = maxOf(frame.width, minW)
        val height = maxOf(frame.height, minH)
        return Frame.centered(frame.centerX, frame.centerY, width, height, frame.rotation)
    }

    private fun keepCenterInside(frame: Frame): Frame {
        val cx = frame.centerX.coerceIn(0f, 1f)
        val cy = frame.centerY.coerceIn(0f, 1f)
        return Frame.centered(cx, cy, frame.width, frame.height, frame.rotation)
    }

    private fun sanitizeContent(
        content: ElementContent,
        id: String,
        issues: MutableList<ValidationIssue>,
    ): ElementContent? = when (content) {
        is ElementContent.Text -> content.copy(
            text = content.text.take(MAX_TEXT_LENGTH),
            style = sanitizeText(content.style),
        )
        is ElementContent.CallerName -> content.copy(style = sanitizeText(content.style))
        is ElementContent.PhoneNumber -> content.copy(style = sanitizeText(content.style))
        is ElementContent.ContactPhoto -> content.copy(
            cornerRadius = content.cornerRadius.finiteOr(0f).coerceIn(0f, 0.5f),
            borderWidth = content.borderWidth.finiteOr(0f).coerceIn(0f, 0.3f),
        )

        is ElementContent.Image -> sanitizeImage(content, id, issues)
        is ElementContent.Sticker -> sanitizeSticker(content, id, issues)
        is ElementContent.Drawing -> content.copy(strokes = sanitizeStrokes(content.strokes))
        is ElementContent.Shape -> content.copy(
            strokeWidth = content.strokeWidth.finiteOr(0f).coerceIn(0f, 0.5f),
            cornerRadius = content.cornerRadius.finiteOr(0f).coerceIn(0f, 0.5f),
        )

        is ElementContent.CallButton -> sanitizeButton(content)
        is ElementContent.SwipeControl -> sanitizeSwipe(content)
    }

    private fun sanitizeImage(
        content: ElementContent.Image,
        id: String,
        issues: MutableList<ValidationIssue>,
    ): ElementContent? {
        if (!assetExists(content.assetId)) {
            issues += ValidationIssue(IssueType.MISSING_ASSET, id)
            return null
        }
        return content.copy(
            crop = sanitizeCrop(content.crop),
            cornerRadius = content.cornerRadius.finiteOr(0f).coerceIn(0f, 0.5f),
        )
    }

    private fun sanitizeSticker(
        content: ElementContent.Sticker,
        id: String,
        issues: MutableList<ValidationIssue>,
    ): ElementContent? = when {
        content.assetId != null && !assetExists(content.assetId) -> {
            issues += ValidationIssue(IssueType.MISSING_ASSET, id)
            null
        }

        content.assetId == null && content.builtInId == null -> {
            issues += ValidationIssue(IssueType.INVALID_VALUE, id)
            null
        }

        else -> content
    }

    private fun sanitizeButton(content: ElementContent.CallButton) = content.copy(
        style = content.style.copy(
            icon = content.style.icon.takeIf { it in IconIds.all } ?: ButtonStyle.forAction(content.action).icon,
            label = content.style.label.take(MAX_LABEL_LENGTH),
        )
    )

    private fun sanitizeSwipe(content: ElementContent.SwipeControl) = content.copy(
        threshold = content.threshold.finiteOr(0.75f).coerceIn(MIN_SWIPE_THRESHOLD, MAX_SWIPE_THRESHOLD),
        answerIcon = content.answerIcon.takeIf { it in IconIds.all } ?: IconIds.CALL,
        rejectIcon = content.rejectIcon.takeIf { it in IconIds.all } ?: IconIds.CALL_END,
    )

    private fun sanitizeText(style: TextStyle) = style.copy(
        size = style.size.finiteOr(0.06f).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE),
        weight = ((style.weight.coerceIn(100, 900) + 50) / 100) * 100,
        letterSpacing = style.letterSpacing.finiteOr(0f).coerceIn(-0.2f, 1f),
        lineHeight = style.lineHeight.finiteOr(1.15f).coerceIn(0.6f, 3f),
        shadowRadius = style.shadowRadius.finiteOr(0f).coerceIn(0f, 1f),
        shadowDx = style.shadowDx.finiteOr(0f).coerceIn(-1f, 1f),
        shadowDy = style.shadowDy.finiteOr(0f).coerceIn(-1f, 1f),
        strokeWidth = style.strokeWidth.finiteOr(0f).coerceIn(0f, 0.3f),
    )

    private fun sanitizeCrop(crop: CropRect): CropRect {
        val left = crop.left.finiteOr(0f).coerceIn(0f, 1f - MIN_CROP)
        val top = crop.top.finiteOr(0f).coerceIn(0f, 1f - MIN_CROP)
        val right = crop.right.finiteOr(1f).coerceIn(left + MIN_CROP, 1f)
        val bottom = crop.bottom.finiteOr(1f).coerceIn(top + MIN_CROP, 1f)
        return CropRect(left, top, right, bottom)
    }

    private fun sanitizeStrokes(strokes: List<Stroke>): List<Stroke> {
        var budget = MAX_DRAWING_POINTS
        return strokes.asSequence()
            .map { stroke ->
                val points = stroke.points.let { if (it.size % 2 == 1) it.dropLast(1) else it }
                    .map { it.finiteOr(0f).coerceIn(-1f, 2f) }
                stroke.copy(points = points, width = stroke.width.finiteOr(0.01f).coerceIn(0.001f, 0.2f))
            }
            .filter { it.points.size >= 2 }
            .takeWhile { stroke ->
                budget -= stroke.points.size / 2
                budget >= 0
            }
            .toList()
    }

    private fun sanitizeCanvas(canvas: CanvasConfig): CanvasConfig {
        val ratio = canvas.aspectRatio
        return if (ratio.isFinite() && ratio in 0.3f..1f) canvas else CanvasConfig()
    }

    private fun sanitizeBackground(background: Background, issues: MutableList<ValidationIssue>): Background =
        when (background) {
            is Background.Solid -> background
            is Background.Gradient -> sanitizeGradient(background)
            is Background.Image -> if (assetExists(background.assetId)) {
                background
            } else {
                issues += ValidationIssue(IssueType.MISSING_ASSET)
                Background.Solid(background.fallbackColor)
            }
        }

    private fun sanitizeGradient(background: Background.Gradient): Background = when {
        background.colors.isEmpty() -> Background.Solid()
        background.colors.size == 1 -> Background.Solid(background.colors.first())
        else -> background.copy(
            colors = background.colors.take(MAX_GRADIENT_COLORS),
            angle = background.angle.finiteOr(90f),
        )
    }

    /** Adds default buttons when a design cannot answer or reject, so the call can always be handled. */
    private fun ensureCallActions(
        elements: List<DesignElement>,
        issues: MutableList<ValidationIssue>,
    ): List<DesignElement> {
        var result = elements
        if (!canAnswer(result)) {
            issues += ValidationIssue(IssueType.MISSING_ANSWER_CONTROL)
            result = result + defaultButton(CallAction.ANSWER)
        }
        if (!canReject(result)) {
            issues += ValidationIssue(IssueType.MISSING_REJECT_CONTROL)
            result = result + defaultButton(CallAction.REJECT)
        }
        return result
    }

    companion object {
        const val MAX_ELEMENTS = 200
        const val MAX_TEXT_LENGTH = 500
        const val MAX_NAME_LENGTH = 60
        const val MAX_LABEL_LENGTH = 30
        const val MAX_DRAWING_POINTS = 20_000
        const val MAX_GRADIENT_COLORS = 4
        const val MIN_SIZE = 0.01f
        const val MAX_SIZE = 2f
        const val MIN_VISIBLE = 0.02f
        const val MIN_TEXT_SIZE = 0.01f
        const val MAX_TEXT_SIZE = 0.5f
        const val MIN_CROP = 0.05f
        const val MIN_CONTROL_OPACITY = 0.3f
        const val MIN_SWIPE_THRESHOLD = 0.4f
        const val MAX_SWIPE_THRESHOLD = 0.95f

        /**
         * Minimum control size as canvas fractions, about 56dp on a typical phone. Swipe tracks also need length
         * along the swipe direction to be usable.
         */
        const val MIN_CONTROL_WIDTH = 0.16f
        const val MIN_CONTROL_HEIGHT = 0.075f
        const val MIN_SWIPE_LENGTH_H = 0.5f
        const val MIN_SWIPE_LENGTH_V = 0.22f
        const val MIN_SWIPE_SIZE_RADIAL_W = 0.32f
        const val MIN_SWIPE_SIZE_RADIAL_H = 0.15f

        /** Width and height minimum for a call control, or null for decorative content. */
        fun minControlSize(content: ElementContent): Pair<Float, Float>? = when (content) {
            is ElementContent.CallButton -> MIN_CONTROL_WIDTH to MIN_CONTROL_HEIGHT
            is ElementContent.SwipeControl -> when (content.orientation) {
                SwipeOrientation.HORIZONTAL -> MIN_SWIPE_LENGTH_H to MIN_CONTROL_HEIGHT
                SwipeOrientation.VERTICAL -> MIN_CONTROL_WIDTH to MIN_SWIPE_LENGTH_V
                SwipeOrientation.RADIAL -> MIN_SWIPE_SIZE_RADIAL_W to MIN_SWIPE_SIZE_RADIAL_H
            }
            else -> null
        }

        fun canAnswer(elements: List<DesignElement>) = elements.any { it.providesAction(CallAction.ANSWER) }
        fun canReject(elements: List<DesignElement>) = elements.any { it.providesAction(CallAction.REJECT) }

        fun DesignElement.providesAction(action: CallAction) = when (val c = content) {
            is ElementContent.CallButton -> c.action == action
            is ElementContent.SwipeControl -> true
            else -> false
        }

        fun defaultButton(action: CallAction): DesignElement {
            val cx = if (action == CallAction.ANSWER) 0.75f else 0.25f
            return DesignElement(
                id = UUID.randomUUID().toString(),
                frame = Frame.centered(cx, 0.86f, 0.2f, 0.2f * 9f / 19.5f),
                content = ElementContent.CallButton(action),
            )
        }

        fun normalizeRotation(degrees: Float): Float {
            var r = degrees % 360f
            if (r > 180f) r -= 360f
            if (r <= -180f) r += 360f
            return r
        }

        private fun Float.finiteOr(fallback: Float) = if (isFinite()) this else fallback
    }
}
