package app.focusproject.voice

/** The native whisper.cpp functions; see src/main/cpp/focus_whisper.cpp. */
object WhisperNative {
    @JvmStatic external fun init(path: String, flashAttn: Boolean): Long
    @JvmStatic external fun free(ptr: Long)
    @JvmStatic external fun abort(ptr: Long)
    @JvmStatic external fun multilingual(ptr: Long): Boolean
    @JvmStatic external fun transcribe(
        ptr: Long, audio: FloatArray, threads: Int, language: String, translate: Boolean, beamSize: Int, bestOf: Int,
        temperature: Float, temperatureInc: Float, prompt: String?, suppressNonSpeech: Boolean, noSpeechThreshold: Float,
        vadModel: String?, vadThreshold: Float, audioCtx: Int,
    ): String?
    @JvmStatic external fun systemInfo(): String
}
