package app.focusproject.voice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build

/**
 * Chooses the microphone for dictation. A Bluetooth headset's mic only carries sound while a
 * Bluetooth voice link is open, so for those the link is opened while recording and closed after.
 */
object Mics {
    const val AUTO = "auto"
    const val PHONE = "phone"
    const val HEADSET = "headset"
    const val BLUETOOTH = "bluetooth"

    val choices = listOf(AUTO to "Best available", BLUETOOTH to "Bluetooth headset", HEADSET to "Wired or USB headset", PHONE to "Phone microphone")

    private fun isBluetooth(t: Int) = t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || (Build.VERSION.SDK_INT >= 31 && t == AudioDeviceInfo.TYPE_BLE_HEADSET)
    private fun isHeadset(t: Int) = t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET || t == AudioDeviceInfo.TYPE_USB_DEVICE
    private fun isPhone(t: Int) = t == AudioDeviceInfo.TYPE_BUILTIN_MIC

    fun inputs(context: Context): List<AudioDeviceInfo> =
        context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS).toList()

    /** The device to record from for [pref], or null for the phone's default. */
    fun pick(context: Context, pref: String): AudioDeviceInfo? {
        val all = inputs(context)
        val bt = all.firstOrNull { isBluetooth(it.type) }
        val wired = all.firstOrNull { isHeadset(it.type) }
        val phone = all.firstOrNull { isPhone(it.type) }
        return when (pref) {
            BLUETOOTH -> bt ?: wired ?: phone
            HEADSET -> wired ?: bt ?: phone
            PHONE -> phone
            else -> bt ?: wired ?: phone
        }
    }

    fun label(d: AudioDeviceInfo?): String = when {
        d == null -> "Phone microphone"
        isBluetooth(d.type) -> "Bluetooth: ${d.productName}"
        isHeadset(d.type) -> "Headset: ${d.productName}"
        else -> "Phone microphone"
    }

    /** True when the app's own voice cannot reach the microphone (a headset is in use). */
    fun noEcho(d: AudioDeviceInfo?) = d != null && (isBluetooth(d.type) || isHeadset(d.type))

    /** An open microphone; [close] releases it and any Bluetooth link. */
    class Open(val record: AudioRecord, val device: AudioDeviceInfo?, private val onClose: () -> Unit) {
        fun close() { runCatching { record.stop() }; record.release(); runCatching(onClose) }
    }

    /**
     * Opens [pref]'s microphone at 16 kHz mono 16-bit, or returns null. Blocks briefly for Bluetooth.
     * 16-bit works on every phone; float capture is not supported by some phones' microphones.
     */
    @Suppress("DEPRECATION", "MissingPermission")
    fun open(context: Context, pref: String, rate: Int, bufferBytes: Int): Open? {
        val am = context.getSystemService(AudioManager::class.java)
        val device = pick(context, pref)
        var undo: () -> Unit = {}
        val bluetooth = device != null && isBluetooth(device.type)
        if (bluetooth) {
            val oldMode = am.mode
            if (Build.VERSION.SDK_INT >= 31) {
                val target = am.availableCommunicationDevices.firstOrNull { isBluetooth(it.type) }
                if (target != null) {
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    am.setCommunicationDevice(target)
                    undo = { am.clearCommunicationDevice(); am.mode = oldMode }
                }
            } else {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.startBluetoothSco(); am.isBluetoothScoOn = true
                undo = { am.isBluetoothScoOn = false; am.stopBluetoothSco(); am.mode = oldMode }
            }
            // The voice link takes a moment to come up; without it the first words are lost.
            val until = System.currentTimeMillis() + 2500
            while (System.currentTimeMillis() < until && !linkUp(am)) Thread.sleep(100)
        }
        // Bluetooth sound goes through the call path; other mics use the recogniser path (no processing that hurts accuracy).
        val source = if (bluetooth) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val rec = runCatching {
            AudioRecord(source, rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, bufferBytes)
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); runCatching(undo); return null }
        if (device != null) rec.preferredDevice = device
        return Open(rec, device, undo)
    }

    @Suppress("DEPRECATION")
    private fun linkUp(am: AudioManager): Boolean =
        if (Build.VERSION.SDK_INT >= 31) am.communicationDevice?.let { isBluetooth(it.type) } == true else am.isBluetoothScoOn
}

/** Cleans up a phrase before Whisper hears it. */
object PhraseAudio {
    /** Raises quiet speech so the peak is near full scale (at most 10 times louder). */
    fun normalise(audio: FloatArray): FloatArray {
        var peak = 0f
        for (s in audio) { val a = kotlin.math.abs(s); if (a > peak) peak = a }
        if (peak <= 0f || peak >= 0.5f) return audio
        val gain = (0.7f / peak).coerceAtMost(10f)
        return FloatArray(audio.size) { audio[it] * gain }
    }
}

/**
 * Whisper's habit of making up words for noise or silence. These come out when nobody said them,
 * so a phrase made only of them is dropped.
 */
object Hallucinations {
    private val phrases = setOf(
        "thank you", "thanks", "thank you very much", "thanks for watching", "thank you for watching", "thank you so much",
        "you", "bye", "bye bye", "okay", "oh", "uh", "um", "hmm", "so", "the", "i", "a", "and",
        "please subscribe", "subscribe", "like and subscribe", "see you next time", "see you in the next video",
        "subtitles by the amara org community", "transcription by castingwords", "music", "applause", "silence",
    )

    fun isJunk(text: String, audioMs: Long, prompt: String = ""): Boolean {
        val n = text.lowercase().replace(Regex("[^a-z' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (n.isEmpty()) return true
        if (n in phrases) return true
        if (n.startsWith("subtitles by") || n.startsWith("translated by") || n.contains("amara org")) return true
        val words = n.split(' ')
        // Far more words than could be said in the time: made up.
        if (audioMs > 0 && words.size > 3 && words.size * 1000.0 / audioMs > 7.0) return true
        // The same word over and over.
        if (words.size >= 6 && words.toSet().size <= 2) return true
        // The prompt read back instead of what was said.
        val p = prompt.lowercase().replace(Regex("[^a-z' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (p.isNotEmpty() && words.size >= 8 && p.contains(n)) return true
        return false
    }
}
