package org.futo.voiceinput.shared.speech

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The motion and depth around the voice-only panel's mic, from the "Solo" design
 * (docs/design/voice-keyboard-concepts/01-solo.html): the mic's drop shadow and accent halo, the
 * rings around it while listening (the middle one breathing, a soft pulse just outside the mic),
 * and a comet turning around it while processing. Pure numbers for the panel to draw; radii and
 * shadow sizes are ratios of the mic's radius (the design's mic is 150 px, so 75 px is 1).
 *
 * The rings are the design's: [RingStroke] dp hairlines at its alphas. (They were 2.5 dp at about
 * twice the alpha before; next to the design that looked crude.) The innermost design ring is the
 * mic's own size and is hidden by it, so it is not drawn. The voice level makes the rings breathe a
 * little deeper; the breath itself stays the design's. Sizes in dp.
 */
object VoicePanelRings {
    /** The design's 196 px and 252 px rings around its 150 px mic. */
    const val MiddleRatio = 196f / 150f
    const val OuterRatio = 252f / 150f

    /** The design's ring alphas; the middle ring's before its breathing opacity. */
    const val MiddleAlpha = 0.16f
    const val OuterAlpha = 0.09f

    /** Width of the rings: the design's 1 px border. */
    const val RingStroke = 1f

    /** One breath (the design's breathe, micPulse and fadeSoft all share it). */
    const val BreathPeriodMs = 2800

    /** How long the mic and the rings take to change from one state's look to the next. */
    const val StateChangeMs = 300

    /** The design's --ease, cubic-bezier(.22,.61,.36,1), for the panel's own easing. */
    const val EaseX1 = 0.22f
    const val EaseY1 = 0.61f
    const val EaseX2 = 0.36f
    const val EaseY2 = 1f

    /**
     * The ready mic's fill: accent-hi at the top (the accent [AccentHiTint] of the way to white),
     * the accent at [AccentMidStop], accent-lo at the foot ([AccentLoShade] of the way to black).
     */
    const val AccentHiTint = 0.18f
    const val AccentMidStop = 0.58f
    const val AccentLoShade = 0.06f

    /**
     * The processing comet: [CometTurnsPerCycle] turns in one breath cycle (so one infinite
     * transition drives both), a fading tail [CometTailDegrees] long on a faint track, a fine
     * line at a fixed gap from the mic (so it stays inside the gap before the text at any mic
     * size).
     */
    const val CometTurnsPerCycle = 2
    const val CometTurnMs = BreathPeriodMs / CometTurnsPerCycle
    const val CometTailDegrees = 150f
    const val CometTrackAlpha = 0.10f
    const val ProcessingStroke = 1.5f
    const val ProcessingGap = 4f

    /** The timer's opacity at the bottom of its fade; the design's .55 is too faint to read. */
    const val StatusFadeMin = 0.7f

    // breathe: scale 1 -> 1.16, opacity .75 -> .15
    private const val BreathScale = 0.16f
    private const val RestOpacity = 0.75f
    private const val PeakOpacity = 0.15f

    // What a full voice level adds: a slightly deeper breath, kept well under the breath itself
    private const val TalkScale = 0.04f
    private const val TalkOpacity = 0.25f
    private const val OuterTalkScale = 0.02f

    // micPulse: a ring of 1 -> 10 px around the 75 px mic at alpha .06 -> .035; the voice adds a
    // little width
    private const val DesignMicRadius = 75f
    private const val PulseRest = 1f / DesignMicRadius
    private const val PulsePeak = 10f / DesignMicRadius
    private const val PulseTalk = 3f / DesignMicRadius
    private const val PulseRestAlpha = 0.06f
    private const val PulsePeakAlpha = 0.035f

    // The recognizer's magnitude (1 - 0.1^(24 rms)): room noise stays under the floor, normal
    // speech reaches the top
    private const val LevelFloor = 0.2f
    private const val LevelFull = 0.9f

    /** A CSS box-shadow with no spread, in mic radii; [alpha] is its colour's alpha. */
    data class Shadow(val offsetY: Float, val blur: Float, val alpha: Float)

    /** Ready: 0 26px 64px rgba(0,0,0,.34). */
    val ReadyShadow = Shadow(26f / DesignMicRadius, 64f / DesignMicRadius, 0.34f)

    /** Listening: 0 20px 60px rgba(0,0,0,.42); the panel uses it while processing too. */
    val ListeningShadow = Shadow(20f / DesignMicRadius, 60f / DesignMicRadius, 0.42f)

    /** Ready: 0 0 44px rgba(accent,.10), a faint halo in the accent colour. */
    val ReadyHalo = Shadow(0f, 44f / DesignMicRadius, 0.10f)

    /**
     * The design's breathe curve over one cycle ([cycle] 0 to 1, wrapping): 0 at rest, 1 halfway,
     * each half eased with the design's cubic-bezier(.22,.61,.36,1), as CSS eases each keyframe
     * segment forwards.
     */
    fun breath(cycle: Float): Float {
        if (cycle.isNaN()) return 0f
        val c = cycle - floor(cycle)
        return if (c < 0.5f) ease(c * 2f) else 1f - ease(c * 2f - 1f)
    }

    /** The recognizer's magnitude (0 to 1) as a voice level for the rings, 0 for silence. */
    fun voiceLevel(magnitude: Float): Float {
        if (magnitude.isNaN()) return 0f
        return ((magnitude - LevelFloor) / (LevelFull - LevelFloor)).coerceIn(0f, 1f)
    }

    fun middleScale(breath: Float, level: Float): Float =
        1f + BreathScale * breath + TalkScale * level

    fun middleAlpha(breath: Float, level: Float): Float {
        val opacity = lerp(RestOpacity, PeakOpacity, breath) + TalkOpacity * level
        return MiddleAlpha * opacity.coerceIn(0f, 1f)
    }

    fun outerScale(level: Float): Float = 1f + OuterTalkScale * level

    /** The width of the pulse ring just outside the mic (micPulse's spread), in mic radii. */
    fun pulseSpread(breath: Float, level: Float): Float =
        lerp(PulseRest, PulsePeak, breath) + PulseTalk * level

    fun pulseAlpha(breath: Float): Float = lerp(PulseRestAlpha, PulsePeakAlpha, breath)

    /**
     * The comet's head over one breath cycle, in degrees clockwise from 3 o'clock: it starts at
     * the top and turns at a steady pace.
     */
    fun cometAngle(cycle: Float): Float {
        if (cycle.isNaN()) return -90f
        val turns = cycle * CometTurnsPerCycle
        return -90f + 360f * (turns - floor(turns))
    }

    /** The processing comet's radius (the middle of its stroke) around a mic of [micRadius]. */
    fun processingArcRadius(micRadius: Float): Float = micRadius + ProcessingGap + ProcessingStroke / 2

    /** The timer's opacity while listening (the design's fadeSoft). */
    fun statusAlpha(breath: Float): Float = 1f - (1f - StatusFadeMin) * breath

    /**
     * How strong a CSS box-shadow of a circle (radius 1, no spread) is at [distance] from its
     * centre, 0 to 1: the disc blurred by a Gaussian of deviation [blur] / 2, as the CSS spec
     * draws it. Half at the edge, gone at about 1.5 [blur] past it.
     */
    fun blurredDiscAlpha(distance: Float, blur: Float): Float {
        if (blur <= 0f) return if (distance <= 1f) 1f else 0f
        val sigma = blur / 2f
        return normalCdf((1f - distance) / sigma).coerceIn(0f, 1f)
    }

    /** How far a shadow of [blur] reaches from its centre, in mic radii. */
    fun shadowExtent(blur: Float): Float = 1f + 1.6f * blur

    /**
     * Stops for a radial gradient drawing a shadow of [blur] at full strength: (fraction of
     * [shadowExtent], alpha 0 to 1), from the centre out. The panel multiplies the alpha by the
     * shadow's own.
     */
    fun shadowStops(blur: Float, count: Int = 14): List<Pair<Float, Float>> {
        val extent = shadowExtent(blur)
        return (0 until count).map { i ->
            val fraction = i / (count - 1f)
            fraction to blurredDiscAlpha(fraction * extent, blur)
        }
    }

    private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    // The standard normal distribution: erf by Abramowitz and Stegun 7.1.26 (error under 1.5e-7)
    private fun normalCdf(x: Float): Float {
        val z = abs(x) / sqrt(2f)
        val t = 1f / (1f + 0.3275911f * z)
        val poly = t * (0.25482959f + t * (-0.28449672f + t * (1.4214138f +
            t * (-1.4531521f + t * 1.0614054f))))
        val erf = 1f - poly * exp(-z * z)
        return if (x >= 0f) 0.5f * (1f + erf) else 0.5f * (1f - erf)
    }

    private fun bezier(t: Float, p1: Float, p2: Float): Float {
        val u = 1f - t
        return 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t
    }

    // cubic-bezier(.22,.61,.36,1): solve x(t) = x for t, then return y(t)
    private fun ease(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        // x(t) rises monotonically for these control points; bisection is exact enough
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (bezier(mid, EaseX1, EaseX2) < x) lo = mid else hi = mid
        }
        return bezier((lo + hi) / 2f, EaseY1, EaseY2)
    }
}
