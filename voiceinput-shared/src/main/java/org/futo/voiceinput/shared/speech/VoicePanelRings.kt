package org.futo.voiceinput.shared.speech

/**
 * The motion around the voice-only panel's mic, from the "Solo" design: while listening, rings
 * around the mic that breathe and swell with the voice; while processing, an arc that turns
 * around it. Pure numbers for the panel to draw; radii are ratios of the mic's radius.
 *
 * The design (1 px rings at alpha .22/.16/.09 on a dark panel) is too faint for low vision, so
 * the rings here are [RingStroke] dp wide and about twice the design's alpha. The outer ring
 * reaches towards the corner labels and the glow sits behind the timer and the hint, so both
 * stay faint; the middle ring carries most of the reaction to the voice. The innermost design
 * ring (the mic's own size) is the listening mic's border. Sizes in dp.
 */
object VoicePanelRings {
    /** The design's 196 px and 252 px rings around its 150 px mic. */
    const val MiddleRatio = 1.31f
    const val OuterRatio = 1.68f

    /** The middle ring's alpha before its breathing opacity; the outer ring's, which stays. */
    const val MiddleAlpha = 0.40f
    const val OuterAlpha = 0.18f

    /** Width of the listening rings. */
    const val RingStroke = 2.5f

    /** One breath (the design's breathe, micPulse and fadeSoft all share it). */
    const val BreathPeriodMs = 2800

    /** One turn of the processing arc. */
    const val SpinPeriodMs = 1200

    /**
     * The processing arc: its width, its gap from the mic (fixed, so it reads as its own ring
     * at any mic size and stays inside the gap before the text), its length, and the faint
     * track it runs on.
     */
    const val ProcessingStroke = 4f
    const val ProcessingGap = 3f
    const val ProcessingSweepDegrees = 100f
    const val ProcessingTrackAlpha = 0.25f

    /** The timer's opacity at the bottom of its fade; the design's .55 is too faint to read. */
    const val StatusFadeMin = 0.7f

    // breathe: scale 1 -> 1.16, opacity .75 -> .15
    private const val BreathScale = 0.16f
    private const val RestOpacity = 0.75f
    private const val PeakOpacity = 0.15f

    // How much a full voice level adds; capped so the middle ring stays inside the outer one
    private const val TalkScale = 0.08f
    private const val OuterTalkScale = 0.05f

    // micPulse: a glow around the mic, 0 -> 10 px on a 75 px radius; the voice widens it
    private const val GlowRest = 10f / 75f
    private const val GlowTalk = 0.06f
    private const val GlowAlpha = 0.08f
    private const val GlowTalkAlpha = 0.06f

    // The recognizer's magnitude (1 - 0.1^(24 rms)): room noise stays under the floor, normal
    // speech reaches the top
    private const val LevelFloor = 0.2f
    private const val LevelFull = 0.9f

    /**
     * The design's breathe curve over one cycle ([cycle] 0 to 1, wrapping): 0 at rest, 1 halfway,
     * each half eased with the design's cubic-bezier(.22,.61,.36,1).
     */
    fun breath(cycle: Float): Float {
        if (cycle.isNaN()) return 0f
        val c = cycle - kotlin.math.floor(cycle)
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
        val opacity = lerp(RestOpacity, PeakOpacity, breath)
        return MiddleAlpha * lerp(opacity, 1f, level)
    }

    fun outerScale(level: Float): Float = 1f + OuterTalkScale * level

    /** The glow's outer radius as a ratio of the mic's; 1 is no glow. */
    fun glowRatio(breath: Float, level: Float): Float = 1f + GlowRest * breath + GlowTalk * level

    fun glowAlpha(level: Float): Float = GlowAlpha + GlowTalkAlpha * level

    /** The processing arc's radius (the middle of its stroke) around a mic of [micRadius]. */
    fun processingArcRadius(micRadius: Float): Float = micRadius + ProcessingGap + ProcessingStroke / 2

    /** The timer's opacity while listening (the design's fadeSoft). */
    fun statusAlpha(breath: Float): Float = 1f - (1f - StatusFadeMin) * breath

    private fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

    // cubic-bezier(.22,.61,.36,1): solve x(t) = x for t, then return y(t)
    private const val X1 = 0.22f
    private const val Y1 = 0.61f
    private const val X2 = 0.36f
    private const val Y2 = 1f

    private fun bezier(t: Float, p1: Float, p2: Float): Float {
        val u = 1f - t
        return 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t
    }

    private fun ease(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        // x(t) rises monotonically for these control points; bisection is exact enough
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (bezier(mid, X1, X2) < x) lo = mid else hi = mid
        }
        return bezier((lo + hi) / 2f, Y1, Y2)
    }
}
