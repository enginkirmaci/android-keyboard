package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePanelLayoutTest {
    private val s = VoicePanelSizes
    private val eps = 0.001f

    /** Measured text sizes (dp) at one font scale; roughly 15 sp labels, 20 sp status, 17 sp hint. */
    private data class Text(
        val labelWidth: Float,
        val labelHeight: Float,
        val statusHeight: Float,
        val hintHeight: Float,
        val hintWidth: Float
    ) {
        fun times(scale: Float) = Text(
            labelWidth * scale, labelHeight * scale, statusHeight * scale,
            hintHeight * scale, hintWidth * scale
        )
    }

    private val normal = Text(
        labelWidth = 70f, labelHeight = 20f, statusHeight = 27f, hintHeight = 22f, hintWidth = 120f
    )
    private val large = normal.times(1.3f)

    private fun layout(width: Float, height: Float, text: Text = normal) = voicePanelLayout(
        width = width,
        height = height,
        labelWidth = text.labelWidth,
        labelHeight = text.labelHeight,
        statusHeight = text.statusHeight,
        hintHeight = text.hintHeight,
        hintWidth = text.hintWidth
    )

    private fun VoicePanelLayout.cornerBlockHeight(text: Text) = when (labelPlacement) {
        CornerLabelPlacement.Under -> cornerKeySize + s.LabelGap + text.labelHeight
        CornerLabelPlacement.Beside -> maxOf(cornerKeySize, text.labelHeight)
    }

    private fun VoicePanelLayout.cornerBlockWidth() = when (labelPlacement) {
        CornerLabelPlacement.Under -> maxOf(cornerKeySize, labelWidth)
        CornerLabelPlacement.Beside -> cornerKeySize + s.LabelGap + labelWidth
    }

    @Test
    fun `a default phone panel keeps the design's sizes`() {
        val l = layout(width = 360f, height = 245f)
        assertEquals(245f * s.MicHeightFraction, l.micDiameter, eps)
        assertEquals(56f, l.cornerKeySize, eps)
        assertEquals(16f, l.cornerInset, eps)
        assertEquals(CornerLabelPlacement.Under, l.labelPlacement)
        assertTrue(l.showStatus)
        assertTrue(l.showHint)
        assertEquals(1, l.hintLines)
    }

    @Test
    fun `the mic stops growing on a tall panel`() {
        val l = layout(width = 800f, height = 600f)
        assertEquals(s.MicMax, l.micDiameter, eps)
    }

    @Test
    fun `a short panel moves the labels beside the keys and keeps the status line`() {
        val l = layout(width = 360f, height = 150f)
        assertEquals(48f, l.cornerKeySize, eps)
        assertEquals(CornerLabelPlacement.Beside, l.labelPlacement)
        assertTrue(l.showStatus)
        assertTrue(l.micDiameter >= s.MicMin - eps)
    }

    @Test
    fun `a very short panel drops the text and keeps the mic`() {
        val l = layout(width = 360f, height = 110f)
        assertFalse(l.showStatus)
        assertFalse(l.showHint)
        assertTrue(l.micDiameter >= s.MicMin - eps)
    }

    @Test
    fun `a hint wider than the middle column takes two lines`() {
        val l = layout(width = 360f, height = 245f, text = normal.copy(hintWidth = 400f))
        assertEquals(2, l.hintLines)
        assertTrue(l.showHint)
    }

    @Test
    fun `smaller insets are used when the wider middle column keeps the hint on one line`() {
        // Hint fits between 56 dp keys 8 dp from the edges but not 16 dp from them
        val text = normal.copy(hintWidth = 185f)
        val l = layout(width = 360f, height = 245f, text = text)
        assertEquals(56f, l.cornerKeySize, eps)
        assertEquals(8f, l.cornerInset, eps)
        assertEquals(1, l.hintLines)
        assertEquals(245f * s.MicHeightFraction, l.micDiameter, eps)
    }

    @Test
    fun `the mic shrinks before the hint is dropped`() {
        // Find where the hint goes; just above it the mic is already at its minimum
        val heights = (100..300).map { it.toFloat() }
        val firstWithHint = heights.first { layout(360f, it).showHint }
        val l = layout(360f, firstWithHint)
        assertTrue(l.micDiameter < firstWithHint * s.MicHeightFraction + eps)
        assertTrue(l.micDiameter >= s.MicMin - eps)
    }

    @Test
    fun `a long label is shortened so the mic keeps its minimum width`() {
        val l = layout(width = 320f, height = 245f, text = normal.copy(labelWidth = 200f))
        assertTrue(l.labelWidth < 200f)
        assertTrue(l.centerWidth >= s.MicMin - eps)
    }

    @Test
    fun `nothing overlaps from the shortest to the tallest panel`() {
        for (text in listOf(normal, large)) {
            for (width in listOf(320f, 360f, 411f, 800f)) {
                var previous: VoicePanelLayout? = null
                for (h in 96..600) {
                    val height = h.toFloat()
                    val l = layout(width, height, text)
                    val where = "width $width height $height text $text: $l"

                    assertTrue(where, l.cornerKeySize >= 48f)
                    assertTrue(where, l.micDiameter <= s.MicMax + eps)
                    assertTrue(where, l.micDiameter <= l.centerWidth + eps)
                    assertTrue(where, l.micDiameter <= height + eps)

                    // Corner keys and labels stay out of the middle column, where the mic is
                    val cornerReach = l.cornerInset + l.cornerBlockWidth() + s.SideGap
                    assertTrue(where, cornerReach <= width / 2 - l.micDiameter / 2 + eps)

                    // The top and bottom corner keys of a side do not overlap once there is room
                    // for the smallest arrangement
                    val minimalCorners = 2 * (s.InsetTight + s.KeySmall)
                    if (height >= minimalCorners) {
                        assertTrue(where, 2 * (l.cornerInset + l.cornerBlockHeight(text)) <= height + eps)
                    }

                    // The text above and below the mic stays inside the panel
                    val half = height / 2
                    val roomUsed = l.micDiameter / 2 + s.TextGap + s.EdgeMargin
                    if (l.showStatus) {
                        assertTrue(where, roomUsed + text.statusHeight <= half + eps)
                        assertTrue(where, l.textRoom >= text.statusHeight - eps)
                    }
                    if (l.showHint) {
                        assertTrue(where, l.showStatus)
                        assertTrue(where, roomUsed + text.hintHeight * l.hintLines <= half + eps)
                    }

                    // Growing the panel never takes anything away
                    previous?.let { p ->
                        assertTrue(where, l.cornerKeySize >= p.cornerKeySize)
                        assertTrue(where, l.cornerInset >= p.cornerInset)
                        if (p.labelPlacement == CornerLabelPlacement.Under) {
                            assertEquals(where, CornerLabelPlacement.Under, l.labelPlacement)
                        }
                        if (p.showStatus) assertTrue(where, l.showStatus)
                        if (p.showHint) assertTrue(where, l.showHint)
                        if (p.showStatus == l.showStatus && p.showHint == l.showHint &&
                            p.hintLines == l.hintLines && p.labelPlacement == l.labelPlacement
                        ) {
                            assertTrue(where, l.micDiameter >= p.micDiameter - eps)
                        }
                    }
                    previous = l
                }
            }
        }
    }
}
