package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePanelRingsTest {
    private val r = VoicePanelRings
    private val eps = 0.001f

    // 0, 0.05, ..., 1
    private val grid = (0..20).map { it / 20f }

    @Test
    fun `breath rests at the start and end of the cycle and peaks halfway`() {
        assertEquals(0f, r.breath(0f), eps)
        assertEquals(1f, r.breath(0.5f), eps)
        assertEquals(0f, r.breath(1f), eps)
    }

    @Test
    fun `breath rises in the first half and falls in the second`() {
        val cycle = (0..100).map { it / 100f }
        val values = cycle.map { r.breath(it) }
        values.forEach { assertTrue("breath $it", it in 0f..1f) }
        for (i in 1..50) assertTrue("rising at ${cycle[i]}", values[i] >= values[i - 1])
        for (i in 51..100) assertTrue("falling at ${cycle[i]}", values[i] <= values[i - 1])
    }

    @Test
    fun `breath eases out like the design's curve, quick to start and slow to arrive`() {
        // A quarter of the way into the rise it is already well past a quarter
        assertTrue(r.breath(0.125f) > 0.4f)
        // And the last stretch before the peak is slow
        assertTrue(r.breath(0.45f) > 0.95f)
    }

    @Test
    fun `cycles outside 0 to 1 wrap around`() {
        assertEquals(r.breath(0.25f), r.breath(1.25f), eps)
        assertEquals(r.breath(0.75f), r.breath(-0.25f), eps)
    }

    @Test
    fun `quiet input is no level and speech reaches full level`() {
        assertEquals(0f, r.voiceLevel(0f), eps)
        // Room noise: the recognizer's magnitude for an rms of about 0.003
        assertEquals(0f, r.voiceLevel(0.15f), eps)
        assertEquals(1f, r.voiceLevel(0.95f), eps)
        assertEquals(1f, r.voiceLevel(1.5f), eps)
        assertEquals(0f, r.voiceLevel(-1f), eps)
        assertEquals(0f, r.voiceLevel(Float.NaN), eps)
    }

    @Test
    fun `level grows with the magnitude`() {
        val levels = grid.map { r.voiceLevel(it) }
        for (i in 1 until levels.size) assertTrue(levels[i] >= levels[i - 1])
        assertTrue(r.voiceLevel(0.5f) in 0.2f..0.8f)
    }

    @Test
    fun `with no level the middle ring breathes as in the design`() {
        assertEquals(1f, r.middleScale(breath = 0f, level = 0f), eps)
        assertEquals(1.16f, r.middleScale(breath = 1f, level = 0f), eps)
        // Opacity .75 at rest, .15 at the peak, of the ring's own alpha
        assertEquals(0.75f * r.MiddleAlpha, r.middleAlpha(breath = 0f, level = 0f), eps)
        assertEquals(0.15f * r.MiddleAlpha, r.middleAlpha(breath = 1f, level = 0f), eps)
        assertEquals(1f, r.outerScale(level = 0f), eps)
    }

    @Test
    fun `speaking makes the rings larger and stronger`() {
        grid.forEach { b ->
            assertTrue(r.middleScale(b, 1f) > r.middleScale(b, 0f))
            assertTrue(r.middleAlpha(b, 1f) > r.middleAlpha(b, 0f))
            assertTrue(r.glowRatio(b, 1f) > r.glowRatio(b, 0f))
        }
        assertTrue(r.outerScale(1f) > r.outerScale(0f))
        assertTrue(r.glowAlpha(1f) > r.glowAlpha(0f))
    }

    @Test
    fun `the outer ring stays faint, as it reaches towards the corner labels`() {
        // One alpha whatever the voice level; only its size follows the voice
        assertTrue(r.OuterAlpha <= 0.2f)
    }

    @Test
    fun `the glow stays faint behind the timer and the hint`() {
        grid.forEach { l -> assertTrue(r.glowAlpha(l) <= 0.15f) }
        // At the largest mic, no more than the design's 10 px glow and a little more for the voice
        val micRadius = VoicePanelSizes.MicMax / 2
        assertTrue(micRadius * (r.glowRatio(1f, 1f) - 1f) <= 16f)
    }

    @Test
    fun `rings and arc are drawn at least 2 dp wide`() {
        assertTrue(r.RingStroke >= 2f)
        assertTrue(r.ProcessingStroke >= 2f)
    }

    @Test
    fun `the middle ring never reaches the outer ring`() {
        grid.forEach { b ->
            grid.forEach { l ->
                val middle = r.MiddleRatio * r.middleScale(b, l)
                // Against the outer ring at its smallest, with room for both strokes
                assertTrue("breath $b level $l", middle < r.OuterRatio * r.outerScale(0f) * 0.98f)
            }
        }
    }

    @Test
    fun `the glow stays between the mic and the middle ring`() {
        assertEquals(1f, r.glowRatio(breath = 0f, level = 0f), eps)
        grid.forEach { b ->
            grid.forEach { l ->
                val glow = r.glowRatio(b, l)
                assertTrue(glow >= 1f)
                assertTrue("breath $b level $l", glow < r.MiddleRatio * r.middleScale(0f, 0f))
            }
        }
    }

    @Test
    fun `all alphas are valid`() {
        grid.forEach { b ->
            grid.forEach { l ->
                assertTrue(r.middleAlpha(b, l) in 0f..1f)
                assertTrue(r.glowAlpha(l) in 0f..1f)
            }
            assertTrue(r.statusAlpha(b) in 0f..1f)
        }
    }

    @Test
    fun `the timer fades softly but stays readable`() {
        assertEquals(1f, r.statusAlpha(0f), eps)
        assertEquals(r.StatusFadeMin, r.statusAlpha(1f), eps)
        assertTrue(r.StatusFadeMin >= 0.7f)
    }

    @Test
    fun `the processing arc keeps a visible gap from the mic and stays clear of the text`() {
        listOf(VoicePanelSizes.MicMin, 100f, VoicePanelSizes.MicMax).forEach { mic ->
            val micRadius = mic / 2
            val radius = r.processingArcRadius(micRadius)
            val inner = radius - r.ProcessingStroke / 2
            val outer = radius + r.ProcessingStroke / 2
            assertTrue("mic $mic gap ${inner - micRadius}", inner - micRadius >= 3f)
            // The status line and the hint start TextGap from the mic
            assertTrue("mic $mic reach ${outer - micRadius}", outer - micRadius <= VoicePanelSizes.TextGap)
        }
        assertTrue(r.ProcessingSweepDegrees in 30f..180f)
    }
}
