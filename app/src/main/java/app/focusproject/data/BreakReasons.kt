package app.focusproject.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A break reason the user added in Settings. Its key ("C_<id>") is what breaks store, so renaming keeps the statistics. */
@Serializable
data class CustomBreakReason(
    val id: String = newId().take(8),
    val label: String,
    /** Counted with phone, distraction and interruption in the insights about focus. */
    val distraction: Boolean = false,
    /** Taken off the list; breaks that used it keep their name in the statistics. */
    val hidden: Boolean = false,
) { val key get() = BreakReasons.PREFIX + id }

/**
 * All break reasons: the built-in ones (some can be hidden) plus the user's own, from Settings. A break
 * stores the reason's key, so every reason, built-in or custom, is its own line in the statistics.
 */
object BreakReasons {
    const val PREFIX = "C_"
    private val json = Json { ignoreUnknownKeys = true }
    private var prefs: Prefs? = null
    private var cacheRaw: String? = null
    private var cache: List<CustomBreakReason> = emptyList()

    fun init(p: Prefs) { prefs = p }

    /** The user's reasons, hidden ones included (they still name old breaks). */
    val custom: List<CustomBreakReason>
        get() {
            val raw = prefs?.customBreakReasons.orEmpty()
            if (raw != cacheRaw) { cache = decode(raw); cacheRaw = raw }
            return cache
        }

    val hiddenBuiltIn: Set<String> get() = prefs?.hiddenBreakReasons.orEmpty()

    fun decode(raw: String): List<CustomBreakReason> =
        if (raw.isBlank()) emptyList() else runCatching { json.decodeFromString(ListSerializer(CustomBreakReason.serializer()), raw) }.getOrDefault(emptyList())

    fun encode(list: List<CustomBreakReason>): String = json.encodeToString(ListSerializer(CustomBreakReason.serializer()), list)

    fun saveCustom(list: List<CustomBreakReason>) { prefs?.customBreakReasons = encode(list) }

    /** Adds a reason (or shows a hidden one with the same name again); returns its key. */
    fun add(label: String): String {
        val name = label.trim()
        require(name.isNotEmpty()) { "Give the reason a name" }
        BreakReason.selectable.firstOrNull { it.label.equals(name, true) || it.name.equals(name, true) }?.let { b ->
            prefs?.hiddenBreakReasons = hiddenBuiltIn - b.name
            return b.name
        }
        val list = custom
        list.firstOrNull { it.label.equals(name, true) }?.let { c ->
            if (c.hidden) saveCustom(list.map { if (it.id == c.id) it.copy(hidden = false) else it })
            return c.key
        }
        val c = CustomBreakReason(label = name)
        saveCustom(list + c)
        return c.key
    }

    data class Option(val key: String, val label: String)

    /** The reasons to choose from when a break ends, in order: built-in first, then the user's own. */
    fun selectable(): List<Option> =
        BreakReason.selectable.filter { it == BreakReason.OTHER || it.name !in hiddenBuiltIn }.map { Option(it.name, it.label) }
            .let { built -> built.filter { it.key != BreakReason.OTHER.name } + custom.filter { !it.hidden }.map { Option(it.key, it.label) } + built.filter { it.key == BreakReason.OTHER.name } }

    /** The name to show for a stored key; null for an unknown key. */
    fun label(key: String?): String? = BreakReason.of(key)?.label ?: custom.firstOrNull { it.key == key }?.label

    /** True for reasons that mean focus was pulled away rather than a planned rest. */
    fun isDistraction(key: String?): Boolean =
        key in setOf(BreakReason.PHONE.name, BreakReason.DISTRACTION.name, BreakReason.INTERRUPTION.name) || custom.any { it.key == key && it.distraction }

    /** A key from what an outside caller sent: a key, a built-in name, or a reason's name. Null when none matches. */
    fun parse(s: String?): String? {
        val t = s?.trim().orEmpty()
        if (t.isEmpty()) return null
        BreakReason.of(t.uppercase())?.let { return it.name }
        BreakReason.entries.firstOrNull { it.label.equals(t, true) }?.let { return it.name }
        return custom.firstOrNull { it.key == t || it.label.equals(t, true) }?.key
    }
}
