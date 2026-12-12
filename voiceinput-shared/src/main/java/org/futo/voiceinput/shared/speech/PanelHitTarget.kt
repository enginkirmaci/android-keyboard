package org.futo.voiceinput.shared.speech

/** What a touch on the voice-only panel goes to, from [panelHitTarget]. */
enum class PanelHitTarget {
    Mic,
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,

    /** The dead gap around a bottom key: the touch does nothing. */
    None
}

/**
 * Where the bottom corner keys (Undo, Send) answer to touches, from [bottomKeyBox]: each a box
 * anchored at its bottom corner of the panel, [width] wide and [height] tall, with a band
 * [deadGap] wide along its inner sides where touches do nothing. Same unit as the other values of
 * [panelHitTarget].
 */
data class BottomKeyBox(val width: Float, val height: Float, val deadGap: Float) {
    fun scaled(factor: Float) = BottomKeyBox(width * factor, height * factor, deadGap * factor)
}

/**
 * The touch box of the bottom corner keys at [layout] (dp): the corner inset, the key with its
 * label (under or beside it, as the layout places it; [labelHeight] as measured for the layout)
 * and [cornerPad] on the inner sides. Both bottom keys get the same box, mirrored.
 *
 * While the hint is shown, the pad towards the middle stops where the hint text starts (the
 * widest hint, [hintWidth] as measured for the layout, centred in the middle column, or the
 * whole column when it wraps), so a tap on the hint is never Undo or Send. The layout keeps at
 * least [VoicePanelSizes.SideGap] between a label and the middle column, so the pad never goes
 * below that.
 */
fun bottomKeyBox(
    layout: VoicePanelLayout,
    labelHeight: Float,
    hintWidth: Float,
    cornerPad: Float = VoicePanelSizes.BottomKeyPad,
    deadGap: Float = VoicePanelSizes.BottomKeyDeadGap
): BottomKeyBox {
    val key = layout.cornerKeySize
    val blockWidth = when (layout.labelPlacement) {
        CornerLabelPlacement.Under -> maxOf(key, layout.labelWidth)
        CornerLabelPlacement.Beside -> key + VoicePanelSizes.LabelGap + layout.labelWidth
    }
    val blockHeight = when (layout.labelPlacement) {
        CornerLabelPlacement.Under -> key + VoicePanelSizes.LabelGap + labelHeight
        CornerLabelPlacement.Beside -> maxOf(key, labelHeight)
    }
    val sidePad = if (layout.showHint) {
        val hintMargin = (layout.centerWidth - minOf(hintWidth, layout.centerWidth)) / 2
        minOf(cornerPad, VoicePanelSizes.SideGap + hintMargin)
    } else {
        cornerPad
    }
    return BottomKeyBox(
        width = layout.cornerInset + blockWidth + sidePad,
        height = layout.cornerInset + blockHeight + cornerPad,
        deadGap = deadGap
    )
}

/**
 * Which key of the voice-only panel a touch at ([x], [y]) belongs to. The top keys (Keyboard,
 * Emoji) answer to their whole quarter, so a partial-sight user does not have to land on the key
 * itself. The bottom keys change the text (Undo) or cannot be taken back (Send), so they answer
 * only to their [bottomKeys] box, kept apart from the mic by a dead gap; the rest of the bottom
 * half, the hint under the mic included, dictates. The mic circle (radius [micRadius], centred in
 * the panel, as the panel lays it out) wins everywhere. All values are in the same unit (pixels),
 * with the origin at the panel's top-left.
 *
 * Every point maps to exactly one target, checked in this order:
 * 1. Inside the mic circle, its edge included: [PanelHitTarget.Mic].
 * 2. The top half, the horizontal middle line included: [PanelHitTarget.TopLeft] or
 *    [PanelHitTarget.TopRight]. The top keys only switch views, so they take the tie.
 * 3. Inside a bottom box, its edges included: [PanelHitTarget.BottomLeft] or
 *    [PanelHitTarget.BottomRight], but [PanelHitTarget.None] within the dead gap of the mic
 *    circle (on a short, narrow panel the box can come that close).
 * 4. Within the dead gap of a bottom box (the box grown by it on its inner sides, its outer edge
 *    included; cut off by the middle line above): [PanelHitTarget.None].
 * 5. Everything else in the bottom half, also beside the mic and above a bottom box's gap on a
 *    tall panel: [PanelHitTarget.Mic].
 *
 * So no Undo or Send point has a mic point nearer than the dead gap. A point exactly on the
 * vertical middle line belongs to the left side (as the left box, where the two boxes overlap on
 * a narrow panel): leaning left keeps Send from winning a tie. Points outside the panel go to what
 * is on their side: past a bottom corner is that key, below the middle is the mic.
 */
fun panelHitTarget(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    micRadius: Float,
    bottomKeys: BottomKeyBox
): PanelHitTarget {
    val centerX = width / 2
    val centerY = height / 2

    val dx = x - centerX
    val dy = y - centerY
    val micDistanceSquared = dx * dx + dy * dy
    if (micRadius > 0f && micDistanceSquared <= micRadius * micRadius) return PanelHitTarget.Mic

    val left = x <= centerX
    if (y <= centerY) return if (left) PanelHitTarget.TopLeft else PanelHitTarget.TopRight

    val gap = bottomKeys.deadGap
    val boxTop = height - bottomKeys.height
    val leftBoxRight = bottomKeys.width
    val rightBoxLeft = width - bottomKeys.width

    val key = when {
        left && y >= boxTop && x <= leftBoxRight -> PanelHitTarget.BottomLeft
        !left && y >= boxTop && x >= rightBoxLeft -> PanelHitTarget.BottomRight
        else -> null
    }
    if (key != null) {
        val clearance = micRadius + gap
        val nearMic = micRadius > 0f && micDistanceSquared <= clearance * clearance
        return if (nearMic) PanelHitTarget.None else key
    }

    val inGap = y >= boxTop - gap && (x <= leftBoxRight + gap || x >= rightBoxLeft - gap)
    return if (inGap) PanelHitTarget.None else PanelHitTarget.Mic
}
