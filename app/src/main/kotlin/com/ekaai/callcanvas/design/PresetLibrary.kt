// Design data: colours and positions are the content itself.
@file:Suppress("MagicNumber")

package com.ekaai.callcanvas.design

/**
 * Built-in starting templates. They are ordinary design documents, but read-only: editing one creates a user copy
 * through the repository. Original designs inspired by common Android call screen patterns.
 */
object PresetLibrary {
    const val PREFIX = "preset_"
    const val CLASSIC = "preset_classic"
    const val SLIDE = "preset_slide"
    const val RISE = "preset_rise"
    const val MINIMAL = "preset_minimal"
    const val STACK = "preset_stack"

    private const val REF_ASPECT = 9f / 19.5f
    private const val WHITE = 0xFFFFFFFF.toInt()

    val all: List<DesignDocument> by lazy { listOf(classic(), slide(), rise(), minimal(), stack()) }

    fun isPreset(id: String) = id.startsWith(PREFIX)

    fun get(id: String) = all.firstOrNull { it.id == id }

    /** Frame that is square on the reference canvas. */
    private fun square(cx: Float, cy: Float, width: Float) = Frame.centered(cx, cy, width, width * REF_ASPECT)

    private fun el(id: String, frame: Frame, content: ElementContent, opacity: Float = 1f) =
        DesignElement(id = id, frame = frame, content = content, opacity = opacity)

    private fun text(
        size: Float,
        color: Int = WHITE,
        weight: Int = 400,
        align: TextAlign = TextAlign.CENTER,
        spacing: Float = 0f,
    ) =
        TextStyle(size = size, color = color, weight = weight, align = align, letterSpacing = spacing)

    private fun classic() = DesignDocument(
        id = CLASSIC,
        name = "Classic",
        background = Background.Gradient(
            listOf(0xFF0F2027.toInt(), 0xFF203A43.toInt(), 0xFF2C5364.toInt()),
            angle = 90f,
        ),
        elements = listOf(
            el(
                "status",
                Frame(0.1f, 0.1f, 0.8f, 0.04f),
                ElementContent.Text("Incoming call", text(0.042f, 0xB3FFFFFF.toInt(), 500, spacing = 0.05f)),
            ),
            el(
                "photo",
                square(0.5f, 0.27f, 0.38f),
                ElementContent.ContactPhoto(borderColor = 0x55FFFFFF, borderWidth = 0.03f),
            ),
            el("name", Frame(0.06f, 0.4f, 0.88f, 0.06f), ElementContent.CallerName(text(0.08f, weight = 600))),
            el(
                "number",
                Frame(0.1f, 0.465f, 0.8f, 0.035f),
                ElementContent.PhoneNumber(text(0.045f, 0xCCFFFFFF.toInt())),
            ),
            el(
                "reject", Frame.centered(0.25f, 0.85f, 0.24f, 0.15f),
                ElementContent.CallButton(
                    CallAction.REJECT,
                    ButtonStyle.forAction(CallAction.REJECT).copy(label = "Decline"),
                ),
            ),
            el(
                "answer", Frame.centered(0.75f, 0.85f, 0.24f, 0.15f),
                ElementContent.CallButton(
                    CallAction.ANSWER,
                    ButtonStyle.forAction(CallAction.ANSWER).copy(label = "Answer", pulse = true),
                ),
            ),
        ),
    )

    private fun slide() = DesignDocument(
        id = SLIDE,
        name = "Slide",
        background = Background.Gradient(listOf(0xFF41295A.toInt(), 0xFF2F0743.toInt()), angle = 120f),
        elements = listOf(
            el(
                "glow",
                square(0.85f, 0.12f, 0.7f),
                ElementContent.Shape(ShapeKind.OVAL, fillColor = 0x33E040FB),
                opacity = 0.9f,
            ),
            el(
                "photo",
                Frame(0.08f, 0.12f, 0.84f, 0.36f),
                ElementContent.ContactPhoto(PhotoShape.ROUNDED, cornerRadius = 0.12f),
            ),
            el(
                "name",
                Frame(0.08f, 0.52f, 0.84f, 0.07f),
                ElementContent.CallerName(text(0.09f, weight = 700, align = TextAlign.START)),
            ),
            el(
                "number",
                Frame(0.08f, 0.595f, 0.84f, 0.035f),
                ElementContent.PhoneNumber(text(0.045f, 0xCCFFFFFF.toInt(), align = TextAlign.START)),
            ),
            el(
                "sparkle",
                square(0.86f, 0.55f, 0.1f),
                ElementContent.Sticker(builtInId = "sparkle", tint = 0xFFFFD54F.toInt()),
            ),
            el(
                "hint", Frame(0.08f, 0.76f, 0.84f, 0.03f),
                ElementContent.Text("Swipe right to answer, left to decline", text(0.036f, 0xAAFFFFFF.toInt())),
            ),
            el(
                "swipe",
                Frame(0.08f, 0.81f, 0.84f, 0.08f),
                ElementContent.SwipeControl(SwipeOrientation.HORIZONTAL, trackColor = 0x29FFFFFF),
            ),
        ),
    )

    private fun rise() = DesignDocument(
        id = RISE,
        name = "Rise",
        background = Background.Gradient(listOf(0xFF0B3D3A.toInt(), 0xFF02111B.toInt()), angle = 90f, radial = true),
        elements = listOf(
            el(
                "ring",
                square(0.5f, 0.24f, 0.62f),
                ElementContent.Shape(
                    ShapeKind.OVAL,
                    fillColor = 0x00000000,
                    strokeColor = 0x4D64FFDA,
                    strokeWidth = 0.02f,
                ),
            ),
            el("photo", square(0.5f, 0.24f, 0.48f), ElementContent.ContactPhoto()),
            el("name", Frame(0.06f, 0.4f, 0.88f, 0.065f), ElementContent.CallerName(text(0.085f, weight = 600))),
            el(
                "number",
                Frame(0.1f, 0.47f, 0.8f, 0.035f),
                ElementContent.PhoneNumber(text(0.045f, 0xB3FFFFFF.toInt())),
            ),
            el(
                "swipe",
                Frame.centered(0.5f, 0.76f, 0.24f, 0.3f),
                ElementContent.SwipeControl(SwipeOrientation.VERTICAL, trackColor = 0x1FFFFFFF),
            ),
            el(
                "hint", Frame(0.1f, 0.93f, 0.8f, 0.028f),
                ElementContent.Text("Swipe up to answer, down to decline", text(0.034f, 0x99FFFFFF.toInt())),
            ),
        ),
    )

    private fun minimal() = DesignDocument(
        id = MINIMAL,
        name = "Minimal",
        background = Background.Solid(0xFFF4F5F7.toInt()),
        elements = listOf(
            el(
                "name",
                Frame(0.08f, 0.12f, 0.84f, 0.06f),
                ElementContent.CallerName(text(0.08f, 0xFF1A1C1E.toInt(), 400)),
            ),
            el(
                "number",
                Frame(0.1f, 0.185f, 0.8f, 0.032f),
                ElementContent.PhoneNumber(text(0.042f, 0xFF5F6368.toInt())),
            ),
            el(
                "status",
                Frame(0.1f, 0.225f, 0.8f, 0.03f),
                ElementContent.Text("Incoming call", text(0.038f, 0xFF5F6368.toInt())),
            ),
            el("photo", square(0.5f, 0.42f, 0.34f), ElementContent.ContactPhoto(placeholderColor = 0xFF8AB4F8.toInt())),
            el(
                "reject", Frame.centered(0.22f, 0.84f, 0.2f, 0.13f),
                ElementContent.CallButton(
                    CallAction.REJECT,
                    ButtonStyle.forAction(CallAction.REJECT).copy(
                        backgroundColor = 0xFFD93025.toInt(),
                        label = "Decline",
                        labelColor = 0xFF3C4043.toInt(),
                    ),
                ),
            ),
            el(
                "answer", Frame.centered(0.78f, 0.84f, 0.2f, 0.13f),
                ElementContent.CallButton(
                    CallAction.ANSWER,
                    ButtonStyle.forAction(CallAction.ANSWER).copy(
                        backgroundColor = 0xFF1E8E3E.toInt(),
                        label = "Answer",
                        labelColor = 0xFF3C4043.toInt(),
                    ),
                ),
            ),
        ),
    )

    private fun stack() = DesignDocument(
        id = STACK,
        name = "Stack",
        background = Background.Gradient(listOf(0xFFFF5F6D.toInt(), 0xFFFFC371.toInt()), angle = 135f),
        elements = listOf(
            el("blob1", square(0.95f, 0.3f, 0.8f), ElementContent.Shape(ShapeKind.OVAL, fillColor = 0x26FFFFFF)),
            el("blob2", square(0.05f, 0.55f, 0.5f), ElementContent.Shape(ShapeKind.OVAL, fillColor = 0x1AFFFFFF)),
            el(
                "photo",
                square(0.24f, 0.17f, 0.32f),
                ElementContent.ContactPhoto(
                    PhotoShape.ROUNDED,
                    cornerRadius = 0.25f,
                    borderColor = WHITE,
                    borderWidth = 0.04f,
                ),
            ),
            el("heart", square(0.4f, 0.11f, 0.09f), ElementContent.Sticker(builtInId = "heart")),
            el(
                "label",
                Frame(0.08f, 0.5f, 0.84f, 0.03f),
                ElementContent.Text("CALLING YOU", text(0.036f, 0xCCFFFFFF.toInt(), 600, TextAlign.START, 0.15f)),
            ),
            el(
                "name",
                Frame(0.08f, 0.535f, 0.84f, 0.09f),
                ElementContent.CallerName(text(0.11f, weight = 700, align = TextAlign.START)),
            ),
            el(
                "number",
                Frame(0.08f, 0.63f, 0.84f, 0.035f),
                ElementContent.PhoneNumber(text(0.045f, 0xE6FFFFFF.toInt(), align = TextAlign.START)),
            ),
            el(
                "reject", Frame(0.08f, 0.76f, 0.84f, 0.075f),
                ElementContent.CallButton(
                    CallAction.REJECT,
                    ButtonStyle(
                        ButtonShape.PILL,
                        backgroundColor = 0x33000000,
                        icon = IconIds.CALL_END,
                        label = "Decline",
                        borderColor = 0x80FFFFFF.toInt(),
                    ),
                ),
            ),
            el(
                "answer", Frame(0.08f, 0.85f, 0.84f, 0.075f),
                ElementContent.CallButton(
                    CallAction.ANSWER,
                    ButtonStyle(
                        ButtonShape.PILL,
                        backgroundColor = WHITE,
                        iconColor = 0xFF2EBD59.toInt(),
                        icon = IconIds.CALL,
                        label = "Answer",
                        labelColor = 0xFF1B1B1B.toInt(),
                    ),
                ),
            ),
        ),
    )
}
