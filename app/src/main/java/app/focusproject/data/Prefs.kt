package app.focusproject.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small settings store. Not user data: losing it only resets preferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    private fun bump() { _changes.value++ }

    var backupFolderUri: String?
        get() = sp.getString("backupFolderUri", null)
        set(v) { sp.edit { putString("backupFolderUri", v) }; bump() }

    var lastBackupAt: Long
        get() = sp.getLong("lastBackupAt", 0)
        set(v) { sp.edit { putLong("lastBackupAt", v) }; bump() }

    var lastBackupError: String?
        get() = sp.getString("lastBackupError", null)
        set(v) { sp.edit { putString("lastBackupError", v) }; bump() }

    var lastVersionCode: Int
        get() = sp.getInt("lastVersionCode", 0)
        set(v) = sp.edit { putInt("lastVersionCode", v) }

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboardingDone", false)
        set(v) { sp.edit { putBoolean("onboardingDone", v) }; bump() }

    var calendarId: Long
        get() = sp.getLong("calendarId", -1)
        set(v) { sp.edit { putLong("calendarId", v) }; bump() }

    var calendarName: String?
        get() = sp.getString("calendarName", null)
        set(v) { sp.edit { putString("calendarName", v) }; bump() }

    var calendarSingleFocusColor: Boolean
        get() = sp.getBoolean("calendarSingleFocusColor", false)
        set(v) { sp.edit { putBoolean("calendarSingleFocusColor", v) }; bump() }

    var ttsEnabled: Boolean
        get() = sp.getBoolean("ttsEnabled", true)
        set(v) { sp.edit { putBoolean("ttsEnabled", v) }; bump() }

    var ttsRate: Float
        get() = sp.getFloat("ttsRate", 1.0f)
        set(v) { sp.edit { putFloat("ttsRate", v) }; bump() }

    var ttsPitch: Float
        get() = sp.getFloat("ttsPitch", 1.0f)
        set(v) { sp.edit { putFloat("ttsPitch", v) }; bump() }

    var ttsVoice: String?
        get() = sp.getString("ttsVoice", null)
        set(v) { sp.edit { putString("ttsVoice", v) }; bump() }

    var ttsEngine: String?
        get() = sp.getString("ttsEngine", null)
        set(v) { sp.edit { putString("ttsEngine", v) }; bump() }

    var speakStart: Boolean
        get() = sp.getBoolean("speakStart", true)
        set(v) { sp.edit { putBoolean("speakStart", v) }; bump() }

    var speakTransitions: Boolean
        get() = sp.getBoolean("speakTransitions", true)
        set(v) { sp.edit { putBoolean("speakTransitions", v) }; bump() }

    var speakEnd: Boolean
        get() = sp.getBoolean("speakEnd", true)
        set(v) { sp.edit { putBoolean("speakEnd", v) }; bump() }

    var defaultFocusMinutes: Int
        get() = sp.getInt("defaultFocusMinutes", 25)
        set(v) { sp.edit { putInt("defaultFocusMinutes", v) }; bump() }

    var defaultBreakMinutes: Int
        get() = sp.getInt("defaultBreakMinutes", 5)
        set(v) { sp.edit { putInt("defaultBreakMinutes", v) }; bump() }

    var defaultMode: String
        get() = sp.getString("defaultMode", SessionMode.POMODORO) ?: SessionMode.POMODORO
        set(v) { sp.edit { putString("defaultMode", v) }; bump() }

    var forgottenTimerHours: Int
        get() = sp.getInt("forgottenTimerHours", 4)
        set(v) { sp.edit { putInt("forgottenTimerHours", v) }; bump() }

    var linkPreviews: Boolean
        get() = sp.getBoolean("linkPreviews", true)
        set(v) { sp.edit { putBoolean("linkPreviews", v) }; bump() }

    /** Colour the whole app with the active project's colour instead of the wallpaper's. */
    var useProjectColor: Boolean
        get() = sp.getBoolean("useProjectColor", true)
        set(v) { sp.edit { putBoolean("useProjectColor", v) }; bump() }

    /** Voice typing settings, as JSON (see voice.VoiceConfig). */
    var voiceJson: String?
        get() = sp.getString("voice", null)
        set(v) { sp.edit { putString("voice", v) }; bump() }

    // ---------- AI access (local API) ----------
    var apiEnabled: Boolean
        get() = sp.getBoolean("apiEnabled", false)
        set(v) { sp.edit { putBoolean("apiEnabled", v) }; bump() }

    /** Also accept connections from other devices on the same Wi-Fi (otherwise this phone only). */
    var apiLan: Boolean
        get() = sp.getBoolean("apiLan", false)
        set(v) { sp.edit { putBoolean("apiLan", v) }; bump() }

    /** Let the AI change data, not only read it. */
    var apiAllowWrites: Boolean
        get() = sp.getBoolean("apiAllowWrites", true)
        set(v) { sp.edit { putBoolean("apiAllowWrites", v) }; bump() }

    var apiPort: Int
        get() = sp.getInt("apiPort", 8765)
        set(v) { sp.edit { putInt("apiPort", v) }; bump() }

    /** Secret every API request must carry. Created on first use; can be renewed in Settings. */
    val apiToken: String
        get() = sp.getString("apiToken", null) ?: newApiToken()

    fun newApiToken(): String {
        val bytes = ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }
        val t = bytes.joinToString("") { "%02x".format(it) }
        sp.edit { putString("apiToken", t) }; bump()
        return t
    }
}
