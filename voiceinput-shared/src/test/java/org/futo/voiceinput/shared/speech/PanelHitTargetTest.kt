package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PanelHitTargetTest {
    private val s = VoicePanelSizes
    private val eps = 0.001f

    /** Measured text sizes (dp), as in VoicePanelLayoutTest: roughly 15 sp labels, 17 sp hint. */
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

    /** One panel as the voice-only panel lays it out and routes its touches, in dp. */
    private inner class Panel(val w: Float, val h: Float, val text: Text = normal) {
        val layout = voicePanelLayout(
            width = w,
            height = h,
            labelWidth = text.labelWidth,
            labelHeight = text.labelHeight,
            statusHeight = text.statusHeight,
            hintHeight = text.hintHeight,
            hintWidth = text.hintWidth
        )
        val box = bottomKeyBox(layout, text.labelHeight, text.hintWidth)
        val cx = w / 2
        val cy = h / 2
        val r = layout.micDiameter / 2
        val g = box.deadGap
        val boxTop = h - box.height

        fun hit(x: Float, y: Float) = panelHitTarget(x, y, w, h, r, box)

        // The corner key and its label as CornerKey draws them (left side; mirror for the right)
        private val key = layout.cornerKeySize
        private val inset = layout.cornerInset
        private val blockWidth = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> maxOf(key, layout.labelWidth)
            CornerLabelPlacement.Beside -> key + s.LabelGap + layout.labelWidth
        }
        private val blockHeight = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> key + s.LabelGap + text.labelHeight
            CornerLabelPlacement.Beside -> maxOf(key, text.labelHeight)
        }
        val keyCenterX = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> inset + blockWidth / 2
            CornerLabelPlacement.Beside -> inset + key / 2
        }
        val keyCenterY = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> h - inset - blockHeight + key / 2
            CornerLabelPlacement.Beside -> h - inset - blockHeight / 2
        }
        val labelCenterX = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> inset + blockWidth / 2
            CornerLabelPlacement.Beside -> inset + key + s.LabelGap + layout.labelWidth / 2
        }
        val labelCenterY = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> h - inset - text.labelHeight / 2
            CornerLabelPlacement.Beside -> keyCenterY
        }

        /** The label's far end from the key: its inner end beside the key, its bottom-right under. */
        val labelEndX = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> inset + blockWidth / 2 + layout.labelWidth / 2
            CornerLabelPlacement.Beside -> inset + key + s.LabelGap + layout.labelWidth
        }
        val labelEndY = when (layout.labelPlacement) {
            CornerLabelPlacement.Under -> h - inset
            CornerLabelPlacement.Beside -> keyCenterY + text.labelHeight / 2
        }

        /**
         * Where the hint text can sit: centred at the top of its slot under the mic, as wide as
         * the widest hint or, wrapped onto two lines, the middle column.
         */
        val hintTop = h - s.EdgeMargin - layout.textRoom
        val hintBottom = hintTop + text.hintHeight * layout.hintLines
        val hintLeft = cx - minOf(text.hintWidth, layout.centerWidth) / 2
        val hintRight = cx + minOf(text.hintWidth, layout.centerWidth) / 2

        override fun toString() = "${w}x$h ${if (text == normal) "normal" else "large"} text"
    }

    // Phone sizes: the usual panel, a narrower phone, a short panel where labels go beside keys
    private val typical = Panel(411f, 245f)
    private val narrow = Panel(360f, 245f)
    private val short = Panel(360f, 150f)
    private val shortWide = Panel(411f, 150f)
    private val tall = Panel(360f, 400f)

    // ---- Box sizes ----

    @Test
    fun `the pad and the gap start at 16 dp`() {
        assertEquals(16f, s.BottomKeyPad, eps)
        assertEquals(16f, s.BottomKeyDeadGap, eps)
        assertEquals(s.BottomKeyDeadGap, typical.box.deadGap, eps)
    }

    @Test
    fun `a bottom box covers the inset, the key, the label under it and the pad`() {
        for (p in listOf(typical, narrow)) {
            assertEquals(CornerLabelPlacement.Under, p.layout.labelPlacement)
            // 16 inset + 70 label (wider than the 56 key) + 16 pad
            assertEquals(16f + 70f + 16f, p.box.width, eps)
            // 16 inset + 56 key + 4 gap + 20 label + 16 pad
            assertEquals(16f + 56f + 4f + 20f + 16f, p.box.height, eps)
        }
    }

    @Test
    fun `a bottom box covers the key and the label beside it on a short panel`() {
        for (p in listOf(short, shortWide)) {
            assertEquals(CornerLabelPlacement.Beside, p.layout.labelPlacement)
            // 8 inset + 48 key (taller than the label) + 16 pad
            assertEquals(8f + 48f + 16f, p.box.height, eps)
        }
        // No hint on the narrow one: 8 inset + 48 key + 4 gap + 70 label + 16 pad
        assertFalse(short.layout.showHint)
        assertEquals(8f + 48f + 4f + 70f + 16f, short.box.width, eps)
    }

    @Test
    fun `a bottom box stops where the hint starts`() {
        // 411 x 150: the hint (120 wide, centred) starts at 145.5, half a dp before the pad ends
        val p = shortWide
        assertTrue(p.layout.showHint)
        assertEquals(145.5f, p.hintLeft, eps)
        assertEquals(p.hintLeft, p.box.width, eps)
        // The label still ends 15.5 dp before it
        assertEquals(p.hintLeft - 15.5f, p.labelEndX, eps)
    }

    @Test
    fun `a bottom box stops at the middle column for a hint on two lines`() {
        // Large text at 360 x 245: the hint wraps in the 130 dp column, which starts at 115
        val p = Panel(360f, 245f, large)
        assertEquals(2, p.layout.hintLines)
        assertEquals(115f, p.hintLeft, eps)
        assertEquals(115f, p.box.width, eps)
    }

    @Test
    fun `the pad is whole when the hint is far`() {
        assertEquals(16f + 70f + 16f, typical.box.width, eps)
        assertTrue(typical.hintLeft > typical.box.width + typical.g)
    }

    @Test
    fun `a bottom box is a lot smaller than the old quarter`() {
        for (p in listOf(typical, narrow)) {
            assertTrue(p.box.width * p.box.height < 0.6f * (p.w / 2) * (p.h / 2))
        }
    }

    // ---- Top half ----

    @Test
    fun `the top corners still answer to their whole quarter`() {
        for (p in listOf(typical, narrow, short, tall)) {
            assertEquals(PanelHitTarget.TopLeft, p.hit(0f, 0f))
            assertEquals(PanelHitTarget.TopLeft, p.hit(p.w / 4, p.h / 4))
            assertEquals(PanelHitTarget.TopLeft, p.hit(p.cx, 0f))
            assertEquals(PanelHitTarget.TopLeft, p.hit(p.cx - p.r - 1f, p.cy))
            assertEquals(PanelHitTarget.TopRight, p.hit(p.w, 0f))
            assertEquals(PanelHitTarget.TopRight, p.hit(p.w * 3 / 4, p.h / 4))
            assertEquals(PanelHitTarget.TopRight, p.hit(p.cx + 0.01f, 0f))
            assertEquals(PanelHitTarget.TopRight, p.hit(p.cx + p.r + 1f, p.cy))
        }
    }

    @Test
    fun `the horizontal middle line belongs to the top keys`() {
        val p = typical
        assertEquals(PanelHitTarget.TopLeft, p.hit(0f, p.cy))
        assertEquals(PanelHitTarget.TopRight, p.hit(p.w, p.cy))
        // Just below it is the bottom half: here the gap above the bottom box
        assertEquals(PanelHitTarget.None, p.hit(0f, p.cy + 0.01f))
        assertEquals(PanelHitTarget.None, p.hit(p.w, p.cy + 0.01f))
    }

    @Test
    fun `the vertical middle line belongs to the left`() {
        val p = typical
        assertEquals(PanelHitTarget.TopLeft, p.hit(p.cx, 0f))
        assertEquals(PanelHitTarget.TopRight, p.hit(p.cx + 0.01f, 0f))
    }

    // ---- Mic circle ----

    @Test
    fun `the mic circle goes to the mic`() {
        for (p in listOf(typical, narrow, short, shortWide, tall)) {
            val e = p.r - 0.01f
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.cy))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx + e, p.cy))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx - e, p.cy))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.cy - e))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.cy + e))
            val d = (p.r - 0.5f) / sqrt(2f)
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx - d, p.cy - d))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx + d, p.cy - d))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx - d, p.cy + d))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx + d, p.cy + d))
        }
    }

    @Test
    fun `just outside the mic at the top goes to the top quarters`() {
        val p = typical
        val d = (p.r + 1f) / sqrt(2f)
        assertEquals(PanelHitTarget.TopLeft, p.hit(p.cx - d, p.cy - d))
        assertEquals(PanelHitTarget.TopRight, p.hit(p.cx + d, p.cy - d))
    }

    // ---- Bottom keys ----

    @Test
    fun `each bottom key answers inside its box`() {
        for (p in listOf(typical, narrow, short, shortWide, tall)) {
            // The panel corners
            assertEquals(PanelHitTarget.BottomLeft, p.hit(0f, p.h))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w, p.h))
            // The key and the label
            assertEquals(PanelHitTarget.BottomLeft, p.hit(p.keyCenterX, p.keyCenterY))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.keyCenterX, p.keyCenterY))
            assertEquals(PanelHitTarget.BottomLeft, p.hit(p.labelCenterX, p.labelCenterY))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.labelCenterX, p.labelCenterY))
            assertEquals(PanelHitTarget.BottomLeft, p.hit(p.labelEndX, p.labelEndY))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.labelEndX, p.labelEndY))
            // The box edge belongs to the box
            assertEquals(PanelHitTarget.BottomLeft, p.hit(p.box.width, p.h))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.box.width, p.h))
        }
    }

    @Test
    fun `the inner corner of the box goes to the key when the mic is far`() {
        for (p in listOf(typical, narrow, tall, shortWide)) {
            assertEquals(PanelHitTarget.BottomLeft, p.hit(p.box.width, p.boxTop.coerceAtLeast(p.cy + 0.01f)))
            assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.box.width, p.boxTop.coerceAtLeast(p.cy + 0.01f)))
        }
    }

    // ---- Dead gap ----

    @Test
    fun `the gap beside each bottom box does nothing`() {
        for (p in listOf(typical, narrow, short, shortWide, tall)) {
            val y = p.h - 1f
            assertEquals(PanelHitTarget.None, p.hit(p.box.width + 0.01f, y))
            assertEquals(PanelHitTarget.None, p.hit(p.box.width + p.g / 2, y))
            // Its outer edge is still the gap
            assertEquals(PanelHitTarget.None, p.hit(p.box.width + p.g, y))
            assertEquals(PanelHitTarget.Mic, p.hit(p.box.width + p.g + 0.01f, y))

            assertEquals(PanelHitTarget.None, p.hit(p.w - p.box.width - 0.01f, y))
            assertEquals(PanelHitTarget.None, p.hit(p.w - p.box.width - p.g / 2, y))
            assertEquals(PanelHitTarget.None, p.hit(p.w - p.box.width - p.g, y))
            assertEquals(PanelHitTarget.Mic, p.hit(p.w - p.box.width - p.g - 0.01f, y))
        }
    }

    @Test
    fun `the gap above each bottom box does nothing, up to the middle line`() {
        // Typical: the box top is at 133, the gap would reach 117, the middle line is at 122.5
        val p = typical
        assertEquals(133f, p.boxTop, eps)
        assertEquals(PanelHitTarget.None, p.hit(1f, p.boxTop - 0.01f))
        assertEquals(PanelHitTarget.None, p.hit(1f, p.cy + 0.01f))
        assertEquals(PanelHitTarget.TopLeft, p.hit(1f, p.cy))
        assertEquals(PanelHitTarget.None, p.hit(p.w - 1f, p.boxTop - 0.01f))
        assertEquals(PanelHitTarget.TopRight, p.hit(p.w - 1f, p.cy))
        // The gap's corner, diagonally from the box's inner corner
        assertEquals(PanelHitTarget.None, p.hit(p.box.width + p.g, p.boxTop - 1f))
        assertEquals(PanelHitTarget.Mic, p.hit(p.box.width + p.g + 0.01f, p.boxTop - 1f))
    }

    @Test
    fun `the side above a bottom box goes to the mic on a tall panel`() {
        val p = tall
        val gapTop = p.boxTop - p.g
        assertTrue("room between the middle line and the gap", gapTop > p.cy + 10f)
        assertEquals(PanelHitTarget.Mic, p.hit(1f, (p.cy + gapTop) / 2))
        assertEquals(PanelHitTarget.Mic, p.hit(p.w - 1f, (p.cy + gapTop) / 2))
        assertEquals(PanelHitTarget.Mic, p.hit(1f, gapTop - 0.01f))
        assertEquals(PanelHitTarget.None, p.hit(1f, gapTop))
        assertEquals(PanelHitTarget.None, p.hit(p.w - 1f, gapTop))
    }

    @Test
    fun `box points too near the mic do nothing`() {
        // Short and narrow: the box's inner top corner is about 34 dp from the mic centre, so
        // within the mic radius (31.5) plus the gap
        val p = short
        val dx = p.box.width - p.cx
        val dy = p.boxTop - p.cy
        assertTrue(sqrt(dx * dx + dy * dy) < p.r + p.g)
        assertEquals(PanelHitTarget.None, p.hit(p.box.width, p.boxTop))
        assertEquals(PanelHitTarget.None, p.hit(p.w - p.box.width, p.boxTop))
        // Further from the mic, the same box is the key
        assertEquals(PanelHitTarget.BottomLeft, p.hit(p.box.width - 30f, p.h - 1f))
        assertEquals(PanelHitTarget.BottomRight, p.hit(p.w - p.box.width + 30f, p.h - 1f))
    }

    @Test
    fun `boxes reaching past the middle split at the middle line and keep their gap`() {
        // Not from a layout (it keeps the boxes clear of the middle): a 200 x 100 panel, no mic,
        // boxes 110 wide and 30 tall with a 10 gap
        val box = BottomKeyBox(width = 110f, height = 30f, deadGap = 10f)
        fun hit(x: Float, y: Float) = panelHitTarget(x, y, 200f, 100f, 0f, box)
        assertEquals(PanelHitTarget.BottomLeft, hit(100f, 90f))
        assertEquals(PanelHitTarget.BottomRight, hit(100.01f, 90f))
        // Above the boxes, the gap of either one reaches across the middle
        assertEquals(PanelHitTarget.None, hit(100f, 65f))
        assertEquals(PanelHitTarget.None, hit(115f, 65f))
        assertEquals(PanelHitTarget.Mic, hit(100f, 59f))
    }

    // ---- The rest of the bottom half ----

    @Test
    fun `the hint under the mic dictates`() {
        for (p in listOf(typical, narrow, tall)) {
            assertTrue(p.layout.showHint)
            assertEquals(1, p.layout.hintLines)
            for (x in listOf(p.hintLeft, p.cx, p.hintRight)) {
                for (y in listOf(p.hintTop, (p.hintTop + p.hintBottom) / 2, p.hintBottom)) {
                    assertEquals("hint at $x,$y on $p", PanelHitTarget.Mic, p.hit(x, y))
                }
            }
        }
    }

    @Test
    fun `the hint is never undo or send, at any size`() {
        for (p in sweep) {
            if (!p.layout.showHint) continue
            // Inside the hint's edges: a box may end exactly on one (the panel measures the hint
            // with 1 dp to spare, so no text is drawn there)
            var x = p.hintLeft + 0.01f
            while (x < p.hintRight) {
                var y = p.hintTop
                while (y <= p.hintBottom) {
                    val target = p.hit(x, y)
                    assertNotEquals("hint at $x,$y on $p", PanelHitTarget.BottomLeft, target)
                    assertNotEquals("hint at $x,$y on $p", PanelHitTarget.BottomRight, target)
                    y += 1f
                }
                x += 0.5f
            }
        }
    }

    @Test
    fun `the bottom middle goes to the mic`() {
        for (p in listOf(typical, narrow, short, shortWide, tall)) {
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.h))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx + 0.01f, p.h))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.cy + p.r + 1f))
        }
        // Beside the mic, just below the middle line, where the gap does not reach that far in
        for (p in listOf(typical, narrow, tall)) {
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx - p.r - 1f, p.cy + 0.01f))
            assertEquals(PanelHitTarget.Mic, p.hit(p.cx + p.r + 1f, p.cy + 0.01f))
        }
    }

    @Test
    fun `the mic edge itself goes to the mic`() {
        // Exact in floating point: a 100 x 100 panel with a radius of 25
        val box = BottomKeyBox(width = 20f, height = 20f, deadGap = 5f)
        assertEquals(PanelHitTarget.Mic, panelHitTarget(75f, 50f, 100f, 100f, 25f, box))
        assertEquals(PanelHitTarget.Mic, panelHitTarget(25f, 50f, 100f, 100f, 25f, box))
        assertEquals(PanelHitTarget.Mic, panelHitTarget(50f, 25f, 100f, 100f, 25f, box))
        assertEquals(PanelHitTarget.Mic, panelHitTarget(50f, 75f, 100f, 100f, 25f, box))
        assertEquals(PanelHitTarget.TopRight, panelHitTarget(75.01f, 50f, 100f, 100f, 25f, box))
    }

    @Test
    fun `points outside the panel go to what is on their side`() {
        val p = typical
        assertEquals(PanelHitTarget.TopLeft, p.hit(-5f, -5f))
        assertEquals(PanelHitTarget.TopRight, p.hit(p.w + 5f, -5f))
        assertEquals(PanelHitTarget.BottomLeft, p.hit(-5f, p.h + 5f))
        assertEquals(PanelHitTarget.BottomRight, p.hit(p.w + 5f, p.h + 5f))
        assertEquals(PanelHitTarget.Mic, p.hit(p.cx, p.h + 5f))
    }

    @Test
    fun `with no mic the top and the bottom keys still work`() {
        val p = typical
        assertEquals(PanelHitTarget.TopLeft, panelHitTarget(p.cx, p.cy, p.w, p.h, 0f, p.box))
        assertEquals(PanelHitTarget.BottomRight, panelHitTarget(p.w, p.h, p.w, p.h, 0f, p.box))
    }

    // ---- Every size ----

    private val sweep: List<Panel> by lazy {
        val sizes = mutableListOf<Panel>()
        for (text in listOf(normal, large)) {
            for (w in listOf(300f, 320f, 360f, 411f, 480f, 600f, 800f)) {
                for (h in listOf(110f, 120f, 150f, 180f, 200f, 245f, 300f, 400f)) {
                    sizes.add(Panel(w, h, text))
                }
            }
        }
        sizes
    }

    @Test
    fun `the visible bottom keys and their labels answer to their own key at every size`() {
        for (p in sweep) {
            val half = p.layout.cornerKeySize / 2 - 0.5f
            val keyPoints = (0 until 16).map {
                val a = it * Math.PI / 8
                (p.keyCenterX + half * cos(a).toFloat()) to (p.keyCenterY + half * sin(a).toFloat())
            } + listOf(
                (p.keyCenterX to p.keyCenterY),
                (p.labelCenterX to p.labelCenterY),
                (p.labelEndX to p.labelEndY)
            )
            for ((x, y) in keyPoints) {
                assertTrue("key below the middle line on $p", y > p.cy)
                assertEquals("Undo at $x,$y on $p", PanelHitTarget.BottomLeft, p.hit(x, y))
                assertEquals("Send at ${p.w - x},$y on $p", PanelHitTarget.BottomRight, p.hit(p.w - x, y))
            }
        }
    }

    @Test
    fun `undo and send are never within the gap of the mic area, at any size`() {
        val step = 2f
        val radii = listOf(0.25f, 0.5f, 0.75f, 0.999f)
        val angles = (0 until 24).map { it * Math.PI / 12 }
        for (p in sweep) {
            var x = -step
            while (x <= p.w + step) {
                var y = p.cy
                while (y <= p.h + step) {
                    val target = p.hit(x, y)
                    if (target == PanelHitTarget.BottomLeft || target == PanelHitTarget.BottomRight) {
                        for (f in radii) for (a in angles) {
                            val nx = x + f * p.g * cos(a).toFloat()
                            val ny = y + f * p.g * sin(a).toFloat()
                            assertNotEquals(
                                "$target at $x,$y has the mic at $nx,$ny on $p",
                                PanelHitTarget.Mic, p.hit(nx, ny)
                            )
                        }
                    }
                    y += step
                }
                x += step
            }
        }
    }

    @Test
    fun `the bottom boxes do not overlap the mic at phone sizes`() {
        for (p in listOf(typical, narrow, short, shortWide, tall)) {
            // The point of the left box nearest the mic centre (the right box mirrors it)
            val dx = minOf(p.cx, p.box.width) - p.cx
            val dy = maxOf(p.cy, p.boxTop) - p.cy
            assertTrue("left box reaches the mic on $p", sqrt(dx * dx + dy * dy) > p.r)
        }
    }
}
