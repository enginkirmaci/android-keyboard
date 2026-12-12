package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelHitTargetTest {
    // Not square, so a swapped x and y would fail. The mic is 42% of the height: radius 126.
    private val w = 1080f
    private val h = 600f
    private val cx = w / 2 // 540
    private val cy = h / 2 // 300
    private val r = 126f

    private fun hit(x: Float, y: Float) = panelHitTarget(x, y, w, h, r)

    @Test
    fun `the four corners go to their own keys`() {
        assertEquals(PanelHitTarget.TopLeft, hit(0f, 0f))
        assertEquals(PanelHitTarget.TopRight, hit(w, 0f))
        assertEquals(PanelHitTarget.BottomLeft, hit(0f, h))
        assertEquals(PanelHitTarget.BottomRight, hit(w, h))
    }

    @Test
    fun `the middle of each quarter goes to its corner key`() {
        assertEquals(PanelHitTarget.TopLeft, hit(w / 4, h / 4))
        assertEquals(PanelHitTarget.TopRight, hit(w * 3 / 4, h / 4))
        assertEquals(PanelHitTarget.BottomLeft, hit(w / 4, h * 3 / 4))
        assertEquals(PanelHitTarget.BottomRight, hit(w * 3 / 4, h * 3 / 4))
    }

    @Test
    fun `the centre goes to the mic`() {
        assertEquals(PanelHitTarget.Mic, hit(cx, cy))
    }

    @Test
    fun `the vertical middle line belongs to the left keys`() {
        assertEquals(PanelHitTarget.TopLeft, hit(cx, 0f))
        assertEquals(PanelHitTarget.TopLeft, hit(cx, cy - r - 1f))
        assertEquals(PanelHitTarget.BottomLeft, hit(cx, cy + r + 1f))
        assertEquals(PanelHitTarget.BottomLeft, hit(cx, h))
    }

    @Test
    fun `the horizontal middle line belongs to the top keys`() {
        assertEquals(PanelHitTarget.TopLeft, hit(0f, cy))
        assertEquals(PanelHitTarget.TopLeft, hit(cx - r - 1f, cy))
        assertEquals(PanelHitTarget.TopRight, hit(cx + r + 1f, cy))
        assertEquals(PanelHitTarget.TopRight, hit(w, cy))
    }

    @Test
    fun `just right of and just below the middle lines go to the right and bottom keys`() {
        assertEquals(PanelHitTarget.TopRight, hit(cx + 0.01f, 0f))
        assertEquals(PanelHitTarget.BottomRight, hit(cx + 0.01f, h))
        assertEquals(PanelHitTarget.BottomLeft, hit(0f, cy + 0.01f))
        assertEquals(PanelHitTarget.BottomRight, hit(w, cy + 0.01f))
    }

    @Test
    fun `the mic edge itself goes to the mic`() {
        assertEquals(PanelHitTarget.Mic, hit(cx + r, cy))
        assertEquals(PanelHitTarget.Mic, hit(cx - r, cy))
        assertEquals(PanelHitTarget.Mic, hit(cx, cy - r))
        assertEquals(PanelHitTarget.Mic, hit(cx, cy + r))
    }

    @Test
    fun `just inside the mic edge goes to the mic`() {
        assertEquals(PanelHitTarget.Mic, hit(cx + r - 1f, cy + 1f))
        assertEquals(PanelHitTarget.Mic, hit(cx - r + 1f, cy - 1f))
        // On the diagonal, towards each corner
        val d = (r - 1f) / Math.sqrt(2.0).toFloat()
        assertEquals(PanelHitTarget.Mic, hit(cx - d, cy - d))
        assertEquals(PanelHitTarget.Mic, hit(cx + d, cy - d))
        assertEquals(PanelHitTarget.Mic, hit(cx - d, cy + d))
        assertEquals(PanelHitTarget.Mic, hit(cx + d, cy + d))
    }

    @Test
    fun `just outside the mic edge goes to the quarter`() {
        assertEquals(PanelHitTarget.TopRight, hit(cx + r + 1f, cy - 1f))
        assertEquals(PanelHitTarget.BottomLeft, hit(cx - r - 1f, cy + 1f))
        assertEquals(PanelHitTarget.TopLeft, hit(cx - 1f, cy - r - 1f))
        assertEquals(PanelHitTarget.BottomRight, hit(cx + 1f, cy + r + 1f))
        // On the diagonal, towards each corner
        val d = (r + 1f) / Math.sqrt(2.0).toFloat()
        assertEquals(PanelHitTarget.TopLeft, hit(cx - d, cy - d))
        assertEquals(PanelHitTarget.TopRight, hit(cx + d, cy - d))
        assertEquals(PanelHitTarget.BottomLeft, hit(cx - d, cy + d))
        assertEquals(PanelHitTarget.BottomRight, hit(cx + d, cy + d))
    }

    @Test
    fun `points inside the mic near the middle lines go to the mic, not a quarter`() {
        assertEquals(PanelHitTarget.Mic, hit(cx + 0.01f, cy - r + 2f))
        assertEquals(PanelHitTarget.Mic, hit(cx - 0.01f, cy + r - 2f))
        assertEquals(PanelHitTarget.Mic, hit(cx - r + 2f, cy + 0.01f))
        assertEquals(PanelHitTarget.Mic, hit(cx + r - 2f, cy - 0.01f))
        assertEquals(PanelHitTarget.Mic, hit(cx + 0.01f, cy + 0.01f))
    }

    @Test
    fun `points outside the panel go to the nearest quarter`() {
        assertEquals(PanelHitTarget.TopLeft, hit(-5f, -5f))
        assertEquals(PanelHitTarget.BottomRight, hit(w + 5f, h + 5f))
    }

    @Test
    fun `with no mic every point goes to a quarter`() {
        assertEquals(PanelHitTarget.TopLeft, panelHitTarget(cx, cy, w, h, 0f))
        assertEquals(PanelHitTarget.BottomRight, panelHitTarget(cx + 1f, cy + 1f, w, h, 0f))
    }
}
