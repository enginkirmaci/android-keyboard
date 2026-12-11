package org.futo.voiceinput.shared.soniox

/** Converts the floating point samples used by the voice pipeline to little-endian PCM16. */
object PcmFormat {
    fun floatToPcm16Le(samples: FloatArray, count: Int = samples.size): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            val value = (clamped * Short.MAX_VALUE).toInt().toShort()
            out[i * 2] = (value.toInt() and 0xFF).toByte()
            out[i * 2 + 1] = ((value.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun silencePcm16Le(durationMs: Int, sampleRate: Int = 16000): ByteArray =
        ByteArray(sampleRate * durationMs / 1000 * 2)
}
