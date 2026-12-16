package app.focusproject.voice

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Splits a live microphone stream into phrases. Background noise is tracked continuously; a frame
 * counts as speech when it is [sensitivityDb] above that noise. A phrase ends after [pauseMs] without
 * speech or after [maxMs]. A little audio before the first loud frame is kept so first syllables are not cut.
 */
class Endpointer(
    private val sampleRate: Int = 16_000,
    private val pauseMs: Int = 900,
    private val maxMs: Int = 20_000,
    private val sensitivityDb: Float = 9f,
    private val preRollMs: Int = 300,
    private val minSpeechMs: Int = 200,
) {
    private var noiseDb = -50f
    private val preRoll = ArrayDeque<FloatArray>()
    private var preRollSamples = 0
    private val phrase = ArrayList<FloatArray>()
    private var phraseSamples = 0
    private var speechMs = 0
    private var silenceMs = 0
    var inPhrase = false; private set
    /** Loudness of the latest frame, 0 to 1, for a level meter. */
    var level = 0f; private set

    /** Feeds one frame; returns a finished phrase or null. */
    fun feed(frame: FloatArray): FloatArray? {
        val ms = frame.size * 1000 / sampleRate
        val db = dbfs(frame)
        level = ((db + 60f) / 60f).coerceIn(0f, 1f)
        val speech = db > noiseDb + sensitivityDb && db > -58f
        // Noise follows quiet frames quickly and loud ones very slowly.
        noiseDb = if (db < noiseDb) noiseDb * 0.7f + db * 0.3f else if (!speech) noiseDb * 0.95f + db * 0.05f else noiseDb * 0.999f + db * 0.001f

        if (!inPhrase) {
            preRoll.addLast(frame); preRollSamples += frame.size
            while (preRollSamples - preRoll.first().size >= preRollMs * sampleRate / 1000) preRollSamples -= preRoll.removeFirst().size
            if (speech) {
                inPhrase = true
                phrase.addAll(preRoll); phraseSamples = preRollSamples
                preRoll.clear(); preRollSamples = 0
                speechMs = ms; silenceMs = 0
            }
            return null
        }
        phrase.add(frame); phraseSamples += frame.size
        if (speech) { speechMs += ms; silenceMs = 0 } else silenceMs += ms
        val length = phraseSamples * 1000L / sampleRate
        return if (silenceMs >= pauseMs || length >= maxMs) finish() else null
    }

    /** Forgets the phrase in progress (for example while the app itself is speaking). */
    fun reset() { phrase.clear(); phraseSamples = 0; speechMs = 0; silenceMs = 0; inPhrase = false; preRoll.clear(); preRollSamples = 0 }

    /** Ends the current phrase now (for example when the user stops). */
    fun flush(): FloatArray? = if (inPhrase) finish() else null

    private fun finish(): FloatArray? {
        val enough = speechMs >= minSpeechMs
        val out = if (enough) FloatArray(phraseSamples).also { var i = 0; phrase.forEach { f -> f.copyInto(it, i); i += f.size } } else null
        phrase.clear(); phraseSamples = 0; speechMs = 0; silenceMs = 0; inPhrase = false
        return out
    }

    companion object {
        fun dbfs(frame: FloatArray): Float {
            var sum = 0.0
            for (s in frame) sum += s * s
            val rms = sqrt(sum / max(1, frame.size))
            return (20 * log10(max(rms, 1e-6))).toFloat()
        }
    }
}
