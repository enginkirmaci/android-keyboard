package org.futo.voiceinput.shared.speech

/** What a touch on the voice-only panel goes to, from [panelHitTarget]. */
enum class PanelHitTarget {
    Mic,
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight
}

/**
 * Which key of the voice-only panel a touch at ([x], [y]) belongs to. Each corner key answers to
 * the whole quarter of the panel it sits in, so a partial-sight user does not have to land on the
 * key itself; the mic circle (radius [micRadius], centred in the panel, as the panel lays it out)
 * is taken out of the quarters and goes to the mic. All values are in the same unit (pixels),
 * with the origin at the panel's top-left.
 *
 * Every point maps to exactly one target:
 * - Inside the mic circle, its edge included, is [PanelHitTarget.Mic].
 * - Otherwise the middle lines split the panel. A point exactly on a middle line belongs to the
 *   top or the left side: the top keys only switch views (Keyboard, Emoji), while the bottom keys
 *   change the text (Undo, Send), and leaning left keeps Send from winning a tie.
 * - Points outside the panel go to the quarter on their side of the middle lines.
 */
fun panelHitTarget(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    micRadius: Float
): PanelHitTarget {
    val centerX = width / 2
    val centerY = height / 2

    val dx = x - centerX
    val dy = y - centerY
    if (micRadius > 0f && dx * dx + dy * dy <= micRadius * micRadius) return PanelHitTarget.Mic

    val left = x <= centerX
    val top = y <= centerY
    return when {
        top && left -> PanelHitTarget.TopLeft
        top -> PanelHitTarget.TopRight
        left -> PanelHitTarget.BottomLeft
        else -> PanelHitTarget.BottomRight
    }
}
