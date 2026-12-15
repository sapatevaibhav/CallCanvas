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
    const val ORBIT = "preset_orbit"
    const val OLD = "preset_old"

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    val all: List<DesignDocument> by lazy {
        listOf(classic(), slide(), rise(), minimal(), stack(), orbit(), old())
    }

    fun isPreset(id: String) = id.startsWith(PREFIX)

    fun get(id: String) = all.firstOrNull { it.id == id }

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
        background = Background.Gradient(
            listOf(0xFF1B1464.toInt(), 0xFF3D1C5A.toInt(), 0xFF160C28.toInt()),
            angle = 135f,
        ),
        elements = listOf(
            el(
                "status",
                Frame(0.08f, 0.09f, 0.84f, 0.03f),
                ElementContent.Text("INCOMING CALL", text(0.036f, 0xA6FFFFFF.toInt(), 500, spacing = 0.12f)),
            ),
            el(
                "photo",
                square(0.5f, 0.27f, 0.42f),
                ElementContent.ContactPhoto(
                    PhotoShape.ROUNDED,
                    cornerRadius = 0.22f,
                    borderColor = 0x55FFFFFF,
                    borderWidth = 0.025f,
                    placeholderColor = 0xFF5B3CC4.toInt(),
                ),
            ),
            el(
                "name",
                Frame(0.08f, 0.41f, 0.84f, 0.065f),
                ElementContent.CallerName(text(0.082f, weight = 600)),
            ),
            el(
                "number",
                Frame(0.1f, 0.48f, 0.8f, 0.035f),
                ElementContent.PhoneNumber(text(0.044f, 0xCCFFFFFF.toInt())),
            ),
            el(
                "hint",
                Frame(0.08f, 0.77f, 0.84f, 0.03f),
                ElementContent.Text("Swipe right to answer \u2022 left to decline", text(0.035f, 0x99FFFFFF.toInt())),
            ),
            el(
                "swipe",
                Frame(0.08f, 0.815f, 0.84f, 0.082f),
                ElementContent.SwipeControl(SwipeOrientation.HORIZONTAL, trackColor = 0x2EFFFFFF),
            ),
        ),
    )

    private fun rise() = DesignDocument(
        id = RISE,
        name = "Rise",
        background = Background.Gradient(
            listOf(0xFF0D4F4B.toInt(), 0xFF07272B.toInt(), 0xFF020B10.toInt()),
            angle = 90f,
            radial = true,
        ),
        elements = listOf(
            el(
                "status",
                Frame(0.1f, 0.085f, 0.8f, 0.035f),
                ElementContent.Text("Incoming call", text(0.04f, 0xA6A7F3D0.toInt(), 500, spacing = 0.05f)),
            ),
            el(
                "ring",
                square(0.5f, 0.245f, 0.48f),
                ElementContent.Shape(
                    ShapeKind.OVAL,
                    fillColor = 0x00000000,
                    strokeColor = 0x4564FFDA,
                    strokeWidth = 0.018f,
                ),
            ),
            el(
                "photo",
                square(0.5f, 0.245f, 0.37f),
                ElementContent.ContactPhoto(
                    borderColor = 0x7064FFDA,
                    borderWidth = 0.022f,
                    placeholderColor = 0xFF136F63.toInt(),
                ),
            ),
            el("name", Frame(0.06f, 0.39f, 0.88f, 0.065f), ElementContent.CallerName(text(0.082f, weight = 600))),
            el(
                "number",
                Frame(0.1f, 0.46f, 0.8f, 0.035f),
                ElementContent.PhoneNumber(text(0.044f, 0xB8FFFFFF.toInt())),
            ),
            el(
                "swipe",
                Frame.centered(0.5f, 0.735f, 0.19f, 0.27f),
                ElementContent.SwipeControl(SwipeOrientation.VERTICAL, trackColor = 0x26FFFFFF),
            ),
            el(
                "hint",
                Frame(0.1f, 0.90f, 0.8f, 0.03f),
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
        background = Background.Gradient(
            listOf(0xFFC33764.toInt(), 0xFF7C2258.toInt(), 0xFF2B1B4D.toInt()),
            angle = 145f,
        ),
        elements = listOf(
            el(
                "card",
                Frame(0.06f, 0.12f, 0.88f, 0.46f),
                ElementContent.Shape(
                    ShapeKind.ROUNDED_RECT,
                    fillColor = 0x1AFFFFFF,
                    strokeColor = 0x33FFFFFF,
                    strokeWidth = 0.004f,
                    cornerRadius = 0.08f,
                ),
            ),
            el(
                "photo",
                square(0.5f, 0.255f, 0.34f),
                ElementContent.ContactPhoto(
                    PhotoShape.ROUNDED,
                    cornerRadius = 0.24f,
                    borderColor = 0xAAFFFFFF.toInt(),
                    borderWidth = 0.03f,
                    placeholderColor = 0xFF9C275B.toInt(),
                ),
            ),
            el(
                "label",
                Frame(0.1f, 0.375f, 0.8f, 0.03f),
                ElementContent.Text("CALLING YOU", text(0.035f, 0xCCFFFFFF.toInt(), 600, spacing = 0.14f)),
            ),
            el(
                "name",
                Frame(0.1f, 0.415f, 0.8f, 0.075f),
                ElementContent.CallerName(text(0.088f, weight = 700)),
            ),
            el(
                "number",
                Frame(0.1f, 0.495f, 0.8f, 0.035f),
                ElementContent.PhoneNumber(text(0.044f, 0xE6FFFFFF.toInt())),
            ),
            el(
                "reject", Frame(0.08f, 0.745f, 0.84f, 0.078f),
                ElementContent.CallButton(
                    CallAction.REJECT,
                    ButtonStyle(
                        ButtonShape.PILL,
                        backgroundColor = 0x2EFFFFFF,
                        icon = IconIds.CALL_END,
                        label = "Decline",
                        borderColor = 0x66FFFFFF,
                    ),
                ),
            ),
            el(
                "answer", Frame(0.08f, 0.84f, 0.84f, 0.078f),
                ElementContent.CallButton(
                    CallAction.ANSWER,
                    ButtonStyle(
                        ButtonShape.PILL,
                        backgroundColor = WHITE,
                        iconColor = 0xFF2EBD59.toInt(),
                        icon = IconIds.CALL,
                        label = "Answer",
                        labelColor = 0xFF1B1B1B.toInt(),
                        pulse = true,
                    ),
                ),
            ),
        ),
    )

    private fun orbit() = DesignDocument(
        id = ORBIT,
        name = "Orbit",
        background = Background.Solid(BLACK),
        elements = listOf(
            el(
                "photo",
                Frame(0f, 0f, 1f, 0.52f),
                ElementContent.ContactPhoto(PhotoShape.SQUARE, placeholderColor = 0xFF2B2B2B.toInt()),
            ),
            el(
                "fade",
                Frame(0f, 0.28f, 1f, 0.25f),
                ElementContent.Shape(ShapeKind.RECT, fillColor = 0x00000000, fillColor2 = BLACK),
            ),
            el(
                "name",
                Frame(0.06f, 0.355f, 0.88f, 0.115f),
                ElementContent.CallerName(
                    text(0.088f, WHITE, weight = 700, spacing = 0.08f).copy(
                        font = FontFamilyId.MONOSPACE,
                        allCaps = true,
                        lineHeight = 1.1f,
                    ),
                ),
            ),
            el(
                "status_pill",
                Frame.centered(0.5f, 0.505f, 0.28f, 0.036f),
                ElementContent.Shape(ShapeKind.ROUNDED_RECT, fillColor = 0xFFD71921.toInt(), cornerRadius = 0.5f),
            ),
            el(
                "status",
                Frame.centered(0.5f, 0.505f, 0.26f, 0.032f),
                ElementContent.Text("is calling...", text(0.034f, WHITE, weight = 500)),
            ),
            el(
                "number",
                Frame(0.1f, 0.54f, 0.8f, 0.03f),
                ElementContent.PhoneNumber(text(0.035f, 0x99FFFFFF.toInt())),
            ),
            el(
                "swipe",
                square(0.5f, 0.775f, 0.76f),
                ElementContent.SwipeControl(
                    SwipeOrientation.RADIAL,
                    trackColor = 0x18FFFFFF,
                    handleColor = WHITE,
                    handleIconColor = 0xFF141414.toInt(),
                    showHints = false,
                ),
            ),
        ),
    )

    private fun old() = DesignDocument(
        id = OLD,
        name = "Old",
        background = Background.Gradient(
            listOf(0xFF150E1E.toInt(), 0xFF0B0711.toInt(), BLACK),
            angle = 90f,
        ),
        elements = listOf(
            el(
                "photo",
                Frame(0f, 0.04f, 1f, 0.68f),
                ElementContent.ContactPhoto(PhotoShape.SQUARE, placeholderColor = 0xFF181122.toInt()),
            ),
            el(
                "fade",
                Frame(0f, 0.46f, 1f, 0.27f),
                ElementContent.Shape(ShapeKind.RECT, fillColor = 0x00000000, fillColor2 = BLACK),
            ),
            el(
                "name",
                Frame(0.055f, 0.675f, 0.89f, 0.06f),
                ElementContent.CallerName(text(0.075f, WHITE, weight = 600, align = TextAlign.START)),
            ),
            el(
                "status",
                Frame(0.055f, 0.74f, 0.6f, 0.035f),
                ElementContent.Text(
                    "Incoming Call",
                    text(0.042f, 0xE6FFFFFF.toInt(), weight = 400, align = TextAlign.START),
                ),
            ),
            el(
                "number",
                Frame(0.055f, 0.78f, 0.89f, 0.03f),
                ElementContent.PhoneNumber(text(0.036f, 0x99FFFFFF.toInt(), align = TextAlign.START)),
            ),
            el(
                "swipe",
                Frame(0.045f, 0.845f, 0.91f, 0.092f),
                ElementContent.SwipeControl(
                    SwipeOrientation.HORIZONTAL,
                    answerAtEnd = false,
                    trackColor = 0xFF141414.toInt(),
                    handleColor = 0xFF787878.toInt(),
                    handleIconColor = 0x00000000,
                    answerColor = 0xFF00C853.toInt(),
                    rejectColor = 0xFFE53935.toInt(),
                    showHints = true,
                    handleRingColor = 0xE6FFFFFF.toInt(),
                    endArcs = true,
                ),
            ),
        ),
    )
}

/** Frame that is square on the reference canvas. */
private fun square(cx: Float, cy: Float, width: Float) =
    Frame.centered(cx, cy, width, width * (9f / 19.5f))

private fun el(id: String, frame: Frame, content: ElementContent, opacity: Float = 1f) =
    DesignElement(id = id, frame = frame, content = content, opacity = opacity)

private fun text(
    size: Float,
    color: Int = 0xFFFFFFFF.toInt(),
    weight: Int = 400,
    align: TextAlign = TextAlign.CENTER,
    spacing: Float = 0f,
) = TextStyle(size = size, color = color, weight = weight, align = align, letterSpacing = spacing)
