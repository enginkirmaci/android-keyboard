package org.futo.voiceinput.shared.speech

/** Where a corner key's label goes: under the key, or beside it (towards the middle). */
enum class CornerLabelPlacement {
    Under,
    Beside
}

/**
 * Sizes for the voice-only panel at one panel size, from [voicePanelLayout]. All values are in
 * dp. The mic is always centred in the panel (as [panelHitTarget] assumes).
 */
data class VoicePanelLayout(
    val micDiameter: Float,
    val cornerKeySize: Float,
    /** Space between a corner key (with its label) and the panel edges. */
    val cornerInset: Float,
    val labelPlacement: CornerLabelPlacement,
    /** Width each corner label is given; less than its measured width means it is shortened. */
    val labelWidth: Float,
    val showStatus: Boolean,
    val showHint: Boolean,
    /** Lines the hint may take: 2 when it is wider than the middle column. */
    val hintLines: Int,
    /**
     * Height of the text slot above the mic (status line, error message) and of the one below it
     * (hint): from the panel edge margin to the gap next to the mic. Both are the same height.
     */
    val textRoom: Float,
    /** Width of the middle column between the corner keys and their labels; text stays in it. */
    val centerWidth: Float
)

/** The fixed sizes [voicePanelLayout] works from, in dp. */
object VoicePanelSizes {
    /** Mic diameter as a fraction of the panel height, before the limits below. */
    const val MicHeightFraction = 0.42f

    /** The mic never grows beyond this on a tall panel (the design's mic is 150 px). */
    const val MicMax = 160f

    /** Smaller than this, the text around the mic goes first (as big as a corner key). */
    const val MicMin = 56f

    const val KeyLarge = 56f
    const val KeySmall = 48f
    const val InsetLarge = 16f
    const val InsetSmall = 8f
    const val InsetTight = 4f

    /** Between a corner key and its label. */
    const val LabelGap = 4f

    /** Space left free between the top and the bottom corner keys of one side. */
    const val CornerGap = 8f

    /** Between the corner keys (with labels) and the middle column. */
    const val SideGap = 8f

    /** Between the mic and the status line or hint. */
    const val TextGap = 8f

    /** Between the status line or hint and the top or bottom of the panel. */
    const val EdgeMargin = 4f

    /**
     * Touch room added on the inner sides of a bottom corner key and its label (see
     * [bottomKeyBox]). Tunable: only touches change, not what is drawn.
     */
    const val BottomKeyPad = 16f

    /** Band around a bottom key's touch box where touches do nothing (see [panelHitTarget]). */
    const val BottomKeyDeadGap = 16f
}

private data class CornerTier(val key: Float, val inset: Float, val placement: CornerLabelPlacement)

// From the design's arrangement to the tightest one
private val CornerTiers = listOf(
    CornerTier(VoicePanelSizes.KeyLarge, VoicePanelSizes.InsetLarge, CornerLabelPlacement.Under),
    CornerTier(VoicePanelSizes.KeyLarge, VoicePanelSizes.InsetSmall, CornerLabelPlacement.Under),
    CornerTier(VoicePanelSizes.KeySmall, VoicePanelSizes.InsetSmall, CornerLabelPlacement.Under),
    CornerTier(VoicePanelSizes.KeySmall, VoicePanelSizes.InsetSmall, CornerLabelPlacement.Beside),
    CornerTier(VoicePanelSizes.KeySmall, VoicePanelSizes.InsetTight, CornerLabelPlacement.Beside)
)

private fun CornerTier.blockHeight(labelHeight: Float): Float = when (placement) {
    CornerLabelPlacement.Under -> key + VoicePanelSizes.LabelGap + labelHeight
    CornerLabelPlacement.Beside -> maxOf(key, labelHeight)
}

/**
 * Lays out the voice-only panel for a panel of [width] x [height] dp. The text sizes come in as
 * measured (dp, so the font scale is already applied): [labelWidth] and [labelHeight] for the
 * widest corner label, [statusHeight] for one status line (timer, word count), [hintHeight] and
 * [hintWidth] for the widest hint.
 *
 * The corner keys sit in their own columns at the sides, and everything else (mic, status, hint)
 * in the middle column between them, so the two never overlap sideways. Up and down:
 * - Corner keys: one of 56 dp keys 16 dp from the edges, 56 dp at 8 dp, 48 dp at 8 dp (labels
 *   under the keys), 48 dp at 8 dp and 48 dp at 4 dp (labels beside them), among those whose top
 *   and bottom key leave [VoicePanelSizes.CornerGap] between them (the last one when none does).
 *   The largest is used unless a smaller one, with its wider middle column, keeps more text: the
 *   hint at all, or on one line.
 * - Mic: [VoicePanelSizes.MicHeightFraction] of the height, at least [VoicePanelSizes.MicMin] and
 *   at most [VoicePanelSizes.MicMax] and the middle column's width. It shrinks to fit the status
 *   line above it and the hint below it (equal slots, so it stays centred). When even
 *   [VoicePanelSizes.MicMin] does not fit, the hint is dropped, then the status line; the mic then
 *   takes what is left. A hint wider than the middle column gets two lines.
 * - Corner labels are shortened (ellipsis) where they would leave the middle column narrower
 *   than [VoicePanelSizes.MicMin].
 */
fun voicePanelLayout(
    width: Float,
    height: Float,
    labelWidth: Float,
    labelHeight: Float,
    statusHeight: Float,
    hintHeight: Float,
    hintWidth: Float
): VoicePanelLayout {
    val fitting = CornerTiers
        .filter { 2 * (it.inset + it.blockHeight(labelHeight)) + VoicePanelSizes.CornerGap <= height }
        .ifEmpty { listOf(CornerTiers.last()) }

    // The first (largest) of those that keep the most text
    val layouts = fitting.map {
        layoutWithCorners(it, width, height, labelWidth, statusHeight, hintHeight, hintWidth)
    }
    val bestText = layouts.maxOf { it.textScore() }
    return layouts.first { it.textScore() == bestText }
}

/** Higher keeps more text: the status line, then the hint, then the hint on one line. */
private fun VoicePanelLayout.textScore(): Int = when {
    showHint && hintLines == 1 -> 3
    showHint -> 2
    showStatus -> 1
    else -> 0
}

private fun layoutWithCorners(
    tier: CornerTier,
    width: Float,
    height: Float,
    labelWidth: Float,
    statusHeight: Float,
    hintHeight: Float,
    hintWidth: Float
): VoicePanelLayout {
    val s = VoicePanelSizes

    // A long label (large font, long translation) is shortened so the middle column keeps the
    // mic's minimum width
    val labelRoom = width / 2 - s.MicMin / 2 - s.SideGap - tier.inset - when (tier.placement) {
        CornerLabelPlacement.Under -> 0f
        CornerLabelPlacement.Beside -> tier.key + s.LabelGap
    }
    val shownLabelWidth = labelWidth.coerceAtMost(labelRoom).coerceAtLeast(0f)
    val blockWidth = when (tier.placement) {
        CornerLabelPlacement.Under -> maxOf(tier.key, shownLabelWidth)
        CornerLabelPlacement.Beside -> tier.key + s.LabelGap + shownLabelWidth
    }
    val centerWidth = (width - 2 * (tier.inset + blockWidth + s.SideGap)).coerceAtLeast(0f)

    val micTarget = (height * s.MicHeightFraction).coerceIn(s.MicMin, s.MicMax)
    val micLimit = minOf(micTarget, centerWidth)

    // Vertical room left for the mic when a text slot of [slot] sits above and below it
    fun micRoom(slot: Float): Float =
        height - 2 * (s.EdgeMargin + if (slot > 0f) s.TextGap + slot else 0f)

    // A hint wider than the middle column wraps onto a second line
    val hintLines = if (hintWidth <= centerWidth) 1 else 2
    val bothSlot = maxOf(statusHeight, hintHeight * hintLines)
    val micFloor = minOf(micLimit, s.MicMin)

    val (showStatus, showHint) = when {
        micRoom(bothSlot) >= micFloor -> true to true
        micRoom(statusHeight) >= micFloor -> true to false
        else -> false to false
    }
    val slot = when {
        showHint -> bothSlot
        showStatus -> statusHeight
        else -> 0f
    }
    val mic = minOf(micLimit, micRoom(slot)).coerceAtLeast(0f)
    val textRoom = ((height - mic) / 2 - s.TextGap - s.EdgeMargin).coerceAtLeast(0f)

    return VoicePanelLayout(
        micDiameter = mic,
        cornerKeySize = tier.key,
        cornerInset = tier.inset,
        labelPlacement = tier.placement,
        labelWidth = shownLabelWidth,
        showStatus = showStatus,
        showHint = showHint,
        hintLines = hintLines,
        textRoom = textRoom,
        centerWidth = centerWidth
    )
}
