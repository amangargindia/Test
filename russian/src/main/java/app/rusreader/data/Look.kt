package app.rusreader.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Choices that belong to this phone only: how a page looks, how it reads aloud, when it syncs. */
class Look(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("russian", Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes
    private fun put(f: SharedPreferences.Editor.() -> Unit) { p.edit { f() }; _changes.value++ }

    enum class Page(val label: String) { PORCELAIN("Porcelain"), PAPER("Paper"), NIGHT("Night"), AUTO("Like the phone") }
    enum class Letters(val label: String) { SERIF("PT Serif"), SANS("PT Sans"), PHONE("The phone's") }
    enum class Side(val label: String) { RUSSIAN("Russian first"), ENGLISH("English first"), LISTEN("Listen first") }
    private inline fun <reified T : Enum<T>> pick(key: String, d: T): T = p.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: d

    var page: Page get() = pick("page", Page.AUTO); set(v) = put { putString("page", v.name) }
    var letters: Letters get() = pick("letters", Letters.SERIF); set(v) = put { putString("letters", v.name) }
    var size: Int get() = p.getInt("size", 21); set(v) = put { putInt("size", v.coerceIn(SIZES)) }
    /** Line height in tenths of the letter size. */
    var leading: Int get() = p.getInt("leading", 17); set(v) = put { putInt("leading", v.coerceIn(13, 24)) }
    var margin: Int get() = p.getInt("margin", 26); set(v) = put { putInt("margin", v.coerceIn(12, 48)) }
    /** Pages to turn, as on the Kindle, or one long text. */
    var paged: Boolean get() = p.getBoolean("paged", true); set(v) = put { putBoolean("paged", v) }
    var markNew: Boolean get() = p.getBoolean("markNew", true); set(v) = put { putBoolean("markNew", v) }
    var markLearning: Boolean get() = p.getBoolean("markLearning", true); set(v) = put { putBoolean("markLearning", v) }
    var sayOnTap: Boolean get() = p.getBoolean("sayOnTap", false); set(v) = put { putBoolean("sayOnTap", v) }
    var volumeKeys: Boolean get() = p.getBoolean("volumeKeys", false); set(v) = put { putBoolean("volumeKeys", v) }
    /** The word card opens with the sentence's translation. */
    var translate: Boolean get() = p.getBoolean("translate", false); set(v) = put { putBoolean("translate", v) }
    var awake: Boolean get() = p.getBoolean("awake", true); set(v) = put { putBoolean("awake", v) }

    var side: Side get() = pick("side", Side.RUSSIAN); set(v) = put { putString("side", v.name) }
    var sayCard: Boolean get() = p.getBoolean("sayCard", true); set(v) = put { putBoolean("sayCard", v) }
    var swipe: Boolean get() = p.getBoolean("swipe", true); set(v) = put { putBoolean("swipe", v) }
    /** Cards in one sitting, 0 for all. */
    var sitting: Int get() = p.getInt("sitting", 0); set(v) = put { putInt("sitting", v) }

    var rate: Float get() = p.getFloat("rate", 0.9f); set(v) = put { putFloat("rate", v.coerceIn(0.4f, 1.6f)) }
    var voice: String get() = p.getString("voice", "").orEmpty(); set(v) = put { putString("voice", v) }

    var autoSync: Boolean get() = p.getBoolean("autoSync", true); set(v) = put { putBoolean("autoSync", v) }
    var wifiOnly: Boolean get() = p.getBoolean("wifiOnly", false); set(v) = put { putBoolean("wifiOnly", v) }
    /** Ask for a new story by itself when fewer are ready than "Stories kept ready", as the Kindle does. */
    var askMore: Boolean get() = p.getBoolean("askMore", true); set(v) = put { putBoolean("askMore", v) }
    var tellReady: Boolean get() = p.getBoolean("tellReady", true); set(v) = put { putBoolean("tellReady", v) }
    /** Minutes after midnight of the daily reminder, -1 for none. */
    var remindAt: Int get() = p.getInt("remindAt", -1); set(v) = put { putInt("remindAt", v) }

    /** Russian is the project on screen: Focus opens on it again. */
    var showing: Boolean get() = p.getBoolean("showing", false); set(v) = put { putBoolean("showing", v) }
    /** The day of the last reminder. */
    var reminded: String get() = p.getString("reminded", "").orEmpty(); set(v) = put { putString("reminded", v) }
    var lastSync: Long get() = p.getLong("lastSync", 0); set(v) = put { putLong("lastSync", v) }
    var lastProblem: String get() = p.getString("lastProblem", "").orEmpty(); set(v) = put { putString("lastProblem", v) }
    var tipSeen: Boolean get() = p.getBoolean("tipSeen", false); set(v) = put { putBoolean("tipSeen", v) }
    val device: String get() = p.getString("device", null) ?: List(6) { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("").also { d -> p.edit { putString("device", d) } }

    companion object { val SIZES = 15..36 }
}

/** The sync key, in a place that neither Android's nor Focus's backups copy. */
class Key(ctx: Context) {
    private val f = java.io.File(ctx.noBackupFilesDir, "russian_key")
    private var held: String? = null
    var own: String
        get() = held ?: (if (f.isFile) runCatching { f.readText().trim() }.getOrDefault("") else "").also { held = it }
        set(v) { held = v.trim(); if (v.isBlank()) f.delete() else f.writeText(v.trim()) }
}
