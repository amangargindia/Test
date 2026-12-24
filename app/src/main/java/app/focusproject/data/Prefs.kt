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

    // ----- Kindle sync through Supabase (the sync key itself is in the secrets file) -----
    var cloudEnabled: Boolean
        get() = sp.getBoolean("cloudEnabled", false)
        set(v) { sp.edit { putBoolean("cloudEnabled", v) }; bump() }
    var cloudLastOk: Long
        get() = sp.getLong("cloudLastOk", 0)
        set(v) { sp.edit { putLong("cloudLastOk", v) }; bump() }
    var cloudLastError: String?
        get() = sp.getString("cloudLastError", null)
        set(v) { sp.edit { putString("cloudLastError", v) }; bump() }
    var cloudEveryHours: Int
        get() = sp.getInt("cloudEveryHours", 1)
        set(v) { sp.edit { putInt("cloudEveryHours", v) }; bump() }
    /** Sync with the Kindle cloud each time the app is opened (at most every five minutes). */
    /** True once old flashcard review time has been moved to the project of the cards studied (1.11.2). */
    var reviewTimeRepaired: Boolean
        get() = sp.getBoolean("reviewTimeRepaired", false)
        set(v) { sp.edit { putBoolean("reviewTimeRepaired", v) } }

    var cloudOnOpen: Boolean
        get() = sp.getBoolean("cloudOnOpen", true)
        set(v) { sp.edit { putBoolean("cloudOnOpen", v) }; bump() }
    var cloudWifiOnly: Boolean
        get() = sp.getBoolean("cloudWifiOnly", false)
        set(v) { sp.edit { putBoolean("cloudWifiOnly", v) }; bump() }

    // ----- Google Drive backup -----
    var driveEnabled: Boolean
        get() = sp.getBoolean("driveEnabled", false)
        set(v) { sp.edit { putBoolean("driveEnabled", v) }; bump() }
    var driveFolderId: String?
        get() = sp.getString("driveFolderId", null)
        set(v) { sp.edit { putString("driveFolderId", v) }; bump() }
    var driveLastOk: Long
        get() = sp.getLong("driveLastOk", 0)
        set(v) { sp.edit { putLong("driveLastOk", v) }; bump() }
    var driveLastError: String?
        get() = sp.getString("driveLastError", null)
        set(v) { sp.edit { putString("driveLastError", v) }; bump() }
    /** Name of the app file last uploaded, so the same version is not sent twice. */
    var driveApkName: String?
        get() = sp.getString("driveApkName", null)
        set(v) { sp.edit { putString("driveApkName", v) }; bump() }
    var driveEveryHours: Int
        get() = sp.getInt("driveEveryHours", 6)
        set(v) { sp.edit { putInt("driveEveryHours", v) }; bump() }
    /** The user's own break reasons, as JSON (see [BreakReasons]). */
    /** Days marked off with a reason: JSON of date (yyyy-mm-dd) to reason. See [OffDays]. */
    var offDays: String
        get() = sp.getString("offDays", "") ?: ""
        set(v) { sp.edit { putString("offDays", v) }; bump() }

    /** The Life vault (passwords and documents): salt and an encrypted check word. Not secret; the passphrase itself is never stored. */
    var lifeVaultSalt: String
        get() = sp.getString("lifeVaultSalt", "") ?: ""
        set(v) { sp.edit { putString("lifeVaultSalt", v) } }
    var lifeVaultCheck: String
        get() = sp.getString("lifeVaultCheck", "") ?: ""
        set(v) { sp.edit { putString("lifeVaultCheck", v) } }

    /** Life reminders: birthdays and bills at this hour (0-23), or -1 for none. */
    var lifeReminderHour: Int
        get() = sp.getInt("lifeReminderHour", 8)
        set(v) { sp.edit { putInt("lifeReminderHour", v) }; bump() }

    /** Keep the sound of what is dictated into the journal, to listen to again. */
    var lifeKeepAudio: Boolean
        get() = sp.getBoolean("lifeKeepAudio", true)
        set(v) { sp.edit { putBoolean("lifeKeepAudio", v) }; bump() }

    /** The round Life button that stays over every app, and where it was dragged to. */
    var lifeBall: Boolean
        get() = sp.getBoolean("lifeBall", false)
        set(v) { sp.edit { putBoolean("lifeBall", v) }; bump() }
    var lifeBallX: Int
        get() = sp.getInt("lifeBallX", -1)
        set(v) { sp.edit { putInt("lifeBallX", v) } }
    var lifeBallY: Int
        get() = sp.getInt("lifeBallY", 700)
        set(v) { sp.edit { putInt("lifeBallY", v) } }

    // ---- settings written the short way: a named value that tells the screens when it changes ----
    private inner class Num(val key: String, val def: Int) { operator fun getValue(o: Any?, p: kotlin.reflect.KProperty<*>) = sp.getInt(key, def); operator fun setValue(o: Any?, p: kotlin.reflect.KProperty<*>, v: Int) { sp.edit { putInt(key, v) }; bump() } }
    private inner class Yes(val key: String, val def: Boolean) { operator fun getValue(o: Any?, p: kotlin.reflect.KProperty<*>) = sp.getBoolean(key, def); operator fun setValue(o: Any?, p: kotlin.reflect.KProperty<*>, v: Boolean) { sp.edit { putBoolean(key, v) }; bump() } }
    private inner class Str(val key: String, val def: String) { operator fun getValue(o: Any?, p: kotlin.reflect.KProperty<*>) = sp.getString(key, def) ?: def; operator fun setValue(o: Any?, p: kotlin.reflect.KProperty<*>, v: String) { sp.edit { putString(key, v) }; bump() } }

    /** First day of the week in every calendar: 1 Monday to 7 Sunday. */
    var weekStart by Num("weekStart", 1)
    /** The open ball's big icons at the left edge; they are at the right one unless asked for. */
    var ballLeft by Yes("ballLeft", false)
    /** The cards left out of the front page of Life, by their names in HomeCard, with commas. */
    var homeHidden by Str("lifeHomeHidden", "")
    /** Longest side of an attached photo in pixels, 0 to keep it as it is; and the JPEG quality. */
    var photoSide by Num("photoSide", 1600)
    var photoQuality by Num("photoQuality", 82)
    /** Shorter side of an attached video in pixels, 0 to keep it as it is. */
    var videoSide by Num("videoSide", 720)
    /** Kilobits a second for a kept recording, 0 to keep the full WAV file. */
    var audioRate by Num("audioRate", 32)
    /** Videos waiting to be made smaller; and recordings made after this moment are made smaller by themselves (older ones only when asked). */
    var shrinkQueue: String
        get() = sp.getString("shrinkQueue", "") ?: ""
        set(v) { sp.edit { putString("shrinkQueue", v) } }
    var shrinkFrom: Long
        get() = sp.getLong("shrinkFrom", 0L)
        set(v) { sp.edit { putLong("shrinkFrom", v) } }
    /** A new event: its length and its reminder, in minutes (-1 for none). */
    var eventMinutes by Num("eventMinutes", 60)
    var eventRemind by Num("eventRemind", 10)
    /** Which way the Life calendar opens: 0 day, 1 week, 2 month, 3 tasks. */
    var calendarView by Num("calendarView", 0)
    /** Calendar layers that are switched off, by name. */
    var calendarHidden by Str("calendarHidden", "")
    /** The wallet a new transaction starts with. */
    var moneyWallet by Str("moneyWallet", "")
    /** Written before every amount: "Rs ", a currency sign, or nothing. */
    var moneySign by Str("moneySign", "")
    /** Balances shown as dots until the eye is tapped. */
    var moneyHidden by Yes("moneyHidden", false)
    /** The balance kept in the notification shade: empty for off, "total", or a wallet's id. */
    var walletNotice by Str("walletNotice", "")
    /** Minutes the vault stays open once Focus is left; 0 locks it at once. */
    var vaultMinutes by Num("vaultMinutes", 5)
    /** The vault's key, wrapped for this phone's fingerprint sensor. Of no use on any other phone, so never backed up. */
    var vaultFinger by Str("vaultFinger", "")
    /** The offer to open the vault with a fingerprint was turned down. */
    var lifeFingerAsked by Yes("vaultFingerAsked", false)
    /** The report writes its review by itself when a finished week, month or year is opened. */
    var reportAuto by Yes("reportAuto", true)
    var reportPhotos by Yes("reportPhotos", true)
    var reportMoney by Yes("reportMoney", true)
    var reportJournal by Yes("reportJournal", true)
    /** The mood row and the day's facts above the journal text. */
    var journalMood by Yes("journalMood", true)
    var journalFacts by Yes("journalFacts", true)
    /** Notes: as cards or as a list, in which order, the order of the notebooks, where a new note goes (empty: in none, "LAST": the notebook used last), whether a tap opens it to read or to write, and whether dictation is kept as sound. */
    var notesView by Str("notesView", "CARDS")
    var notesSort by Str("notesSort", "CHANGED")
    var notebookOrder by Str("notebookOrder", "USED")
    var noteBook by Str("noteBook", "")
    var noteOpens by Str("noteOpens", "READ")
    var noteAudio by Yes("noteAudio", true)
    /** When event reminders were last looked at. */
    var planAlarmAt: Long
        get() = sp.getLong("planAlarmAt", 0L)
        set(v) { sp.edit { putLong("planAlarmAt", v) } }

    /** "Ask your life" also looks in the study notes. */
    var lifeAskNotes: Boolean
        get() = sp.getBoolean("lifeAskNotes", true)
        set(v) { sp.edit { putBoolean("lifeAskNotes", v) }; bump() }

    /** The evening check-in (journal and trackers not yet done), 0-23, or -1 for none. */
    var lifeEveningHour: Int
        get() = sp.getInt("lifeEveningHour", 21)
        set(v) { sp.edit { putInt("lifeEveningHour", v) }; bump() }

    var customBreakReasons: String
        get() = sp.getString("customBreakReasons", "") ?: ""
        set(v) { sp.edit { putString("customBreakReasons", v) }; bump() }
    /** Built-in break reasons taken off the list. */
    var hiddenBreakReasons: Set<String>
        get() = sp.getStringSet("hiddenBreakReasons", emptySet())?.toSet() ?: emptySet()
        set(v) { sp.edit { putStringSet("hiddenBreakReasons", v) }; bump() }

    var driveWifiOnly: Boolean
        get() = sp.getBoolean("driveWifiOnly", false)
        set(v) { sp.edit { putBoolean("driveWifiOnly", v) }; bump() }

    /** Every setting as JSON, with types, for a full backup. Keys tied to this phone are left out. */
    fun exportAll(): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        sp.all.toSortedMap().forEach { (k, v) ->
            if (k in deviceOnly || v == null) return@forEach
            put(k, kotlinx.serialization.json.buildJsonObject {
                when (v) {
                    is Boolean -> { put("t", kotlinx.serialization.json.JsonPrimitive("b")); put("v", kotlinx.serialization.json.JsonPrimitive(v)) }
                    is Int -> { put("t", kotlinx.serialization.json.JsonPrimitive("i")); put("v", kotlinx.serialization.json.JsonPrimitive(v)) }
                    is Long -> { put("t", kotlinx.serialization.json.JsonPrimitive("l")); put("v", kotlinx.serialization.json.JsonPrimitive(v)) }
                    is Float -> { put("t", kotlinx.serialization.json.JsonPrimitive("f")); put("v", kotlinx.serialization.json.JsonPrimitive(v)) }
                    is Set<*> -> { put("t", kotlinx.serialization.json.JsonPrimitive("set")); put("v", kotlinx.serialization.json.JsonArray(v.map { kotlinx.serialization.json.JsonPrimitive(it.toString()) })) }
                    else -> { put("t", kotlinx.serialization.json.JsonPrimitive("s")); put("v", kotlinx.serialization.json.JsonPrimitive(v.toString())) }
                }
            })
        }
    }

    /** Applies settings saved by [exportAll]. */
    fun importAll(o: kotlinx.serialization.json.JsonObject) {
        sp.edit {
            o.forEach { (k, e) ->
                if (k in deviceOnly) return@forEach
                val obj = e as? kotlinx.serialization.json.JsonObject ?: return@forEach
                val t = (obj["t"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@forEach
                val v = obj["v"] ?: return@forEach
                runCatching {
                    val p = v as? kotlinx.serialization.json.JsonPrimitive
                    when (t) {
                        "b" -> putBoolean(k, p!!.content.toBoolean())
                        "i" -> putInt(k, p!!.content.toInt())
                        "l" -> putLong(k, p!!.content.toLong())
                        "f" -> putFloat(k, p!!.content.toFloat())
                        "set" -> putStringSet(k, (v as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }.toSet())
                        else -> putString(k, p!!.content)
                    }
                }
            }
        }
        bump()
    }

    /** The heavy work in the background (backups, indexes, uploads) waits until the phone is charging. */
    var workCharging: Boolean
        get() = sp.getBoolean("workCharging", false)
        set(v) { sp.edit { putBoolean("workCharging", v) }; bump() }
    /** Which set of background jobs this phone has been given. */
    var jobsVersion: Int
        get() = sp.getInt("jobsVersion", 0)
        set(v) { sp.edit { putInt("jobsVersion", v) } }
    /** When the whole database file was last read through and found whole. */
    var checkedAt: Long
        get() = sp.getLong("checkedAt", 0)
        set(v) { sp.edit { putLong("checkedAt", v) } }
    /** How many syncs with the Kindle in a row found nothing new. */
    var cloudQuiet: Int
        get() = sp.getInt("cloudQuiet", 0)
        set(v) { sp.edit { putInt("cloudQuiet", v) } }
    /** The phone's restart count when the running session was last seen, to tell a restart from sleep. */
    var timerBoot: Int
        get() = sp.getInt("timerBoot", -1)
        set(v) { sp.edit { putInt("timerBoot", v) } }

    /** When the home screen widgets were last brought up to date. */
    var widgetsAt: Long
        get() = sp.getLong("widgetsAt", 0)
        set(v) { sp.edit { putLong("widgetsAt", v) } }

    private val deviceOnly = setOf("vaultFinger", "vaultFingerAsked", "widgetsAt", "jobsVersion", "checkedAt", "cloudQuiet", "timerBoot", "backupFolderUri", "calendarId", "lastVersionCode", "deviceId", "driveFolderId", "driveLastOk", "driveLastError", "driveApkName", "lastBackupAt", "lastBackupError", "cloudLastOk", "cloudLastError", "lifeBall", "lifeBallX", "lifeBallY", "walletNotice", "planAlarmAt")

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

    /** Which colour scheme the calendar events were last written with. */
    var calendarColorsVersion: Int
        get() = sp.getInt("calendarColorsVersion", 0)
        set(v) { sp.edit { putInt("calendarColorsVersion", v) } }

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

    /** Speak with a downloaded open-source voice instead of the phone's engine. */
    var ttsNatural: Boolean
        get() = sp.getBoolean("ttsNatural", true)
        set(v) { sp.edit { putBoolean("ttsNatural", v) }; bump() }
    var naturalVoice: String?
        get() = sp.getString("naturalVoice", null)
        set(v) { sp.edit { putString("naturalVoice", v) }; bump() }
    var naturalSpeaker: Int
        get() = sp.getInt("naturalSpeaker", 3)
        set(v) { sp.edit { putInt("naturalSpeaker", v) }; bump() }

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

    /** Keep a sound recording of every dictation in a note, so nothing said is lost. */
    var keepDictationAudio: Boolean
        get() = sp.getBoolean("keepDictationAudio", true)
        set(v) { sp.edit { putBoolean("keepDictationAudio", v) }; bump() }
    /** Speed of screen changes: 1 normal, smaller is faster, 0 none. */
    var bubble: Boolean
        get() = sp.getBoolean("bubble", false)
        set(v) { sp.edit { putBoolean("bubble", v) }; bump() }
    /** The bubble's timer shows seconds (else whole minutes: 25m, 1h18). */
    var bubbleSeconds: Boolean
        get() = sp.getBoolean("bubbleSeconds", true)
        set(v) { sp.edit { putBoolean("bubbleSeconds", v) }; bump() }
    var bubbleX: Int
        get() = sp.getInt("bubbleX", 0)
        set(v) { sp.edit { putInt("bubbleX", v) } }
    var bubbleY: Int
        get() = sp.getInt("bubbleY", 400)
        set(v) { sp.edit { putInt("bubbleY", v) } }
    var bubbleTaskId: String?
        get() = sp.getString("bubbleTaskId", null)
        set(v) { sp.edit { putString("bubbleTaskId", v) } }
    /** The bubble panel's last tab: "card" or "note". */
    var bubbleTab: String
        get() = sp.getString("bubbleTab", "card") ?: "card"
        set(v) { sp.edit { putString("bubbleTab", v) } }

    var animationScale: Float
        get() = sp.getFloat("animationScale", 0.5f)
        set(v) { sp.edit { putFloat("animationScale", v) }; bump() }

    var linkPreviews: Boolean
        get() = sp.getBoolean("linkPreviews", true)
        set(v) { sp.edit { putBoolean("linkPreviews", v) }; bump() }

    /** Colour the whole app with the active project's colour instead of the wallpaper's. */
    var useProjectColor: Boolean
        get() = sp.getBoolean("useProjectColor", true)
        set(v) { sp.edit { putBoolean("useProjectColor", v) }; bump() }

    // ---------- Flashcards (FSRS) ----------
    /** Wanted chance of remembering a card when it is due. Higher means more reviews. */
    var fsrsRetention: Float
        get() = sp.getFloat("fsrsRetention", 0.9f)
        set(v) { sp.edit { putFloat("fsrsRetention", v) }; bump() }
    var newCardsPerDay: Int
        get() = sp.getInt("newCardsPerDay", 20)
        set(v) { sp.edit { putInt("newCardsPerDay", v) }; bump() }
    /** Minutes, separated by spaces, for example "1 10". */
    var learningSteps: String
        get() = sp.getString("learningSteps", "1 10") ?: "1 10"
        set(v) { sp.edit { putString("learningSteps", v) }; bump() }
    var relearningSteps: String
        get() = sp.getString("relearningSteps", "10") ?: "10"
        set(v) { sp.edit { putString("relearningSteps", v) }; bump() }
    var maxIntervalDays: Int
        get() = sp.getInt("maxIntervalDays", 36500)
        set(v) { sp.edit { putInt("maxIntervalDays", v) }; bump() }

    fun fsrsParams() = app.focusproject.study.Fsrs.Params(
        retention = fsrsRetention.toDouble().coerceIn(0.7, 0.97),
        maxIntervalDays = maxIntervalDays.coerceIn(1, 36500),
        learningStepsMin = steps(learningSteps), relearningStepsMin = steps(relearningSteps),
    )
    private fun steps(s: String) = s.split(' ', ',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..1440 }

    /** This phone's id in synced data, made once. */
    val deviceId: String
        get() = sp.getString("deviceId", null) ?: ("phone-" + java.util.UUID.randomUUID().toString().take(8)).also { id -> sp.edit { putString("deviceId", id) } }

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
