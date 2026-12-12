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
        // CSS eases each keyframe segment forwards, so the way back down also starts quickly
        // (a reversed tween would start slowly here instead)
        assertTrue(r.breath(0.625f) < 0.6f)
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
    fun `rings are the design's hairlines at the design's alphas`() {
        // The design's 1 px borders (the earlier 2.5 dp rings looked crude next to it)
        assertEquals(1f, r.RingStroke, eps)
        assertEquals(0.16f, r.MiddleAlpha, eps)
        assertEquals(0.09f, r.OuterAlpha, eps)
        // 196 px and 252 px around a 150 px mic
        assertEquals(196f / 150f, r.MiddleRatio, 0.01f)
        assertEquals(252f / 150f, r.OuterRatio, 0.01f)
    }

    @Test
    fun `with no level the middle ring breathes exactly as the design's keyframes`() {
        assertEquals(1f, r.middleScale(breath = 0f, level = 0f), eps)
        assertEquals(1.16f, r.middleScale(breath = 1f, level = 0f), eps)
        // Opacity .75 at rest, .15 at the peak, of the ring's own alpha
        assertEquals(0.75f * r.MiddleAlpha, r.middleAlpha(breath = 0f, level = 0f), eps)
        assertEquals(0.15f * r.MiddleAlpha, r.middleAlpha(breath = 1f, level = 0f), eps)
        assertEquals(1f, r.outerScale(level = 0f), eps)
    }

    @Test
    fun `speaking makes the rings a little larger and stronger`() {
        grid.forEach { b ->
            assertTrue(r.middleScale(b, 1f) > r.middleScale(b, 0f))
            assertTrue(r.middleAlpha(b, 1f) > r.middleAlpha(b, 0f))
            assertTrue(r.pulseSpread(b, 1f) > r.pulseSpread(b, 0f))
        }
        assertTrue(r.outerScale(1f) > r.outerScale(0f))
    }

    @Test
    fun `the voice reaction is subtle next to the breath`() {
        grid.forEach { b ->
            // A full voice adds less than a third of the breath's own swing
            assertTrue(r.middleScale(b, 1f) - r.middleScale(b, 0f) <= 0.16f / 3f)
            // And never makes the ring stronger than the design's own alpha
            assertTrue(r.middleAlpha(b, 1f) <= r.MiddleAlpha + eps)
        }
        assertTrue(r.outerScale(1f) - 1f <= 0.03f)
    }

    @Test
    fun `the outer ring stays faint, as it reaches towards the corner labels`() {
        // One alpha whatever the voice level; only its size follows the voice
        assertTrue(r.OuterAlpha <= 0.1f)
    }

    @Test
    fun `the mic pulse grows from 1 to 10 px of a 75 px radius and fades as in micPulse`() {
        assertEquals(1f / 75f, r.pulseSpread(breath = 0f, level = 0f), eps)
        assertEquals(10f / 75f, r.pulseSpread(breath = 1f, level = 0f), eps)
        assertEquals(0.06f, r.pulseAlpha(0f), eps)
        assertEquals(0.035f, r.pulseAlpha(1f), eps)
        grid.forEach { b -> assertTrue(r.pulseAlpha(b) <= 0.1f) }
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
    fun `the mic pulse stays between the mic and the middle ring`() {
        grid.forEach { b ->
            grid.forEach { l ->
                val pulse = 1f + r.pulseSpread(b, l)
                assertTrue(pulse > 1f)
                assertTrue("breath $b level $l", pulse < r.MiddleRatio * r.middleScale(0f, 0f))
            }
        }
    }

    @Test
    fun `all alphas are valid`() {
        grid.forEach { b ->
            grid.forEach { l -> assertTrue(r.middleAlpha(b, l) in 0f..1f) }
            assertTrue(r.pulseAlpha(b) in 0f..1f)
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
    fun `a blurred disc is solid inside, half at its edge and gone past its blur`() {
        // CSS box-shadow: the blur radius is twice the Gaussian's deviation
        assertEquals(0.5f, r.blurredDiscAlpha(distance = 1f, blur = 0.8f), eps)
        assertTrue(r.blurredDiscAlpha(distance = 0f, blur = 0.2f) > 0.99f)
        assertTrue(r.blurredDiscAlpha(distance = 1f + 0.8f * 1.5f, blur = 0.8f) < 0.01f)
        // No blur: a hard edge
        assertEquals(1f, r.blurredDiscAlpha(distance = 0.99f, blur = 0f), eps)
        assertEquals(0f, r.blurredDiscAlpha(distance = 1.01f, blur = 0f), eps)
    }

    @Test
    fun `a blurred disc fades steadily outwards`() {
        val values = (0..60).map { r.blurredDiscAlpha(distance = it / 20f, blur = 0.85f) }
        values.forEach { assertTrue(it in 0f..1f) }
        for (i in 1 until values.size) assertTrue("at $i", values[i] <= values[i - 1])
    }

    @Test
    fun `shadow stops run from the centre to the shadow's extent and fade to nothing`() {
        listOf(r.ReadyShadow, r.ListeningShadow, r.ReadyHalo).forEach { s ->
            val stops = r.shadowStops(s.blur)
            assertEquals(0f, stops.first().first, eps)
            assertEquals(1f, stops.last().first, eps)
            for (i in 1 until stops.size) {
                assertTrue(stops[i].first > stops[i - 1].first)
                assertTrue(stops[i].second <= stops[i - 1].second)
            }
            assertTrue(stops.last().second < 0.01f)
            // The stops are fractions of the extent; at the disc's edge the shadow is half
            val extent = r.shadowExtent(s.blur)
            assertEquals(0.5f, r.blurredDiscAlpha(1f, s.blur), eps)
            assertTrue(extent > 1f + s.blur)
        }
    }

    @Test
    fun `the design's shadows, in mic radii of its 75 px mic`() {
        assertEquals(26f / 75f, r.ReadyShadow.offsetY, eps)
        assertEquals(64f / 75f, r.ReadyShadow.blur, eps)
        assertEquals(0.34f, r.ReadyShadow.alpha, eps)
        assertEquals(20f / 75f, r.ListeningShadow.offsetY, eps)
        assertEquals(60f / 75f, r.ListeningShadow.blur, eps)
        assertEquals(0.42f, r.ListeningShadow.alpha, eps)
        assertEquals(0f, r.ReadyHalo.offsetY, eps)
        assertEquals(44f / 75f, r.ReadyHalo.blur, eps)
        assertEquals(0.10f, r.ReadyHalo.alpha, eps)
    }

    @Test
    fun `the processing comet starts at the top and turns twice in one breath cycle`() {
        assertEquals(-90f, r.cometAngle(0f), eps)
        assertEquals(90f, r.cometAngle(0.25f), eps)
        assertEquals(-90f, r.cometAngle(0.5f), eps)
        assertEquals(r.cometAngle(0.1f), r.cometAngle(1.1f), eps)
        assertEquals(r.BreathPeriodMs / r.CometTurnsPerCycle, r.CometTurnMs)
        // Calm: slower than the old 1.2 s arc
        assertTrue(r.CometTurnMs >= 1200)
        assertTrue(r.CometTailDegrees in 60f..240f)
        assertTrue(r.CometTrackAlpha <= 0.16f)
    }

    @Test
    fun `the processing comet keeps a visible gap from the mic and stays clear of the text`() {
        listOf(VoicePanelSizes.MicMin, 100f, VoicePanelSizes.MicMax).forEach { mic ->
            val micRadius = mic / 2
            val radius = r.processingArcRadius(micRadius)
            val inner = radius - r.ProcessingStroke / 2
            val outer = radius + r.ProcessingStroke / 2
            assertTrue("mic $mic gap ${inner - micRadius}", inner - micRadius >= 3f)
            // The status line and the hint start TextGap from the mic
            assertTrue("mic $mic reach ${outer - micRadius}", outer - micRadius <= VoicePanelSizes.TextGap)
        }
        // A fine line, not the old 4 dp band
        assertTrue(r.ProcessingStroke in r.RingStroke..2f)
    }

    @Test
    fun `state changes take about a third of a second`() {
        assertTrue(r.StateChangeMs in 250..350)
    }

    @Test
    fun `the accent tints keep the design's light top and slightly darker foot`() {
        // accent-hi #B9D3FB is accent #AAC8F9 about a fifth of the way to white; accent-lo
        // #9BBCF2 a few percent towards black
        assertTrue(r.AccentHiTint in 0.1f..0.3f)
        assertTrue(r.AccentLoShade in 0.02f..0.12f)
        assertEquals(0.58f, r.AccentMidStop, eps)
    }
}
