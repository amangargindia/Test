package app.focusproject.life

import app.focusproject.data.LifeItem
import java.security.SecureRandom
import kotlin.math.ln
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * What is inside the sealed box of a password, a card, a Wi-Fi network or a secret note. All of them are kept the same
 * way; which of these lines a page shows depends on the kind. [old] are the passwords it had before, newest first.
 */
data class Secret(val user: String = "", val pass: String = "", val note: String = "", val until: String = "", val code: String = "", val pin: String = "", val since: Long = 0, val old: List<Old> = emptyList()) {
    data class Old(val pass: String, val until: Long)

    fun json(): String = buildJsonObject {
        put("u", user); put("p", pass); put("n", note)
        if (until.isNotBlank()) put("e", until); if (code.isNotBlank()) put("c", code); if (pin.isNotBlank()) put("i", pin); if (since > 0) put("d", since)
        if (old.isNotEmpty()) putJsonArray("h") { old.take(KEPT).forEach { addJsonObject { put("p", it.pass); put("d", it.until) } } }
    }.toString()

    /** The same box with a new password: the one it had is kept among the old ones. */
    fun withPass(new: String, today: Long): Secret = if (new == pass) this else copy(pass = new, since = today, old = (if (pass.isBlank()) old else listOf(Old(pass, today)) + old).take(KEPT))

    companion object {
        private const val KEPT = 5
        const val LOGIN = "LOGIN"; const val CARD = "CARD"; const val WIFI = "WIFI"; const val NOTE = "NOTE"
        val kinds = listOf(LOGIN, CARD, WIFI, NOTE)
        fun kind(p: LifeItem) = p.tag.takeIf { it in kinds } ?: LOGIN

        fun of(text: String): Secret {
            val o: JsonObject = Json.parseToJsonElement(text).jsonObject
            fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
            return Secret(s("u"), s("p"), s("n"), s("e"), s("c"), s("i"), (o["d"] as? JsonPrimitive)?.longOrNull ?: 0,
                (o["h"] as? JsonArray)?.jsonArray?.mapNotNull { x -> (x as? JsonObject)?.let { Old(it["p"]?.jsonPrimitive?.contentOrNull ?: return@let null, it["d"]?.jsonPrimitive?.longOrNull ?: 0) } }.orEmpty())
        }

        /** Null when it cannot be read: the vault is locked, or the box is damaged. */
        fun open(p: LifeItem): Secret? = if (p.extra.isBlank()) Secret() else runCatching { of(LifeVault.decryptText(p.extra)) }.getOrNull()
        fun sealed(p: LifeItem, s: Secret): LifeItem = p.copy(extra = LifeVault.encryptText(s.json()))

        /** A card number in groups, as it is printed on the card. */
        fun grouped(number: String): String { val d = number.filter { it.isDigit() }; return if (d.length < 12) number else if (d.length == 15) listOf(d.take(4), d.substring(4, 10), d.drop(10)).joinToString(" ") else d.chunked(4).joinToString(" ") }
        fun brand(number: String): String { val d = number.filter { it.isDigit() }; val two = d.take(2).toIntOrNull() ?: 0; val four = d.take(4).toIntOrNull() ?: 0
            return when { d.startsWith("4") -> "Visa"; two in 51..55 || four in 2221..2720 -> "Mastercard"; two == 34 || two == 37 -> "Amex"; four in 2200..2204 -> "Mir"; two in listOf(60, 65, 81, 82) || four == 5085 || four == 3536 -> "RuPay"; else -> "" } }
    }
}

/** How good passwords are, and new ones. Everything here happens on the phone. */
object PasswordCheck {
    enum class Grade(val label: String) { BAD("Very easy to guess"), WEAK("Weak"), FAIR("Fair"), GOOD("Strong"), BEST("Very strong") }

    private val common = setOf("password", "passwort", "qwerty", "qwertyuiop", "asdfgh", "zxcvbn", "iloveyou", "admin", "welcome", "letmein", "monkey", "dragon", "football", "cricket", "india", "sunshine", "princess", "master", "secret", "abc", "login", "pass", "user", "test", "hello", "krishna", "ganesh", "omsairam")
    private val rows = listOf("abcdefghijklmnopqrstuvwxyz", "01234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm")

    /** Roughly how many bits a guesser has to go through. Runs, repeats and well-known words count for almost nothing. */
    fun bits(pass: String): Double {
        if (pass.isEmpty()) return 0.0
        var left = pass; var worth = 0.0
        val plain = pass.lowercase().replace('@', 'a').replace('0', 'o').replace('$', 's').replace('3', 'e').replace('1', 'i')
        common.filter { it.length > 3 && it in plain }.maxByOrNull { it.length }?.let { w -> val i = plain.indexOf(w); left = pass.removeRange(i, i + w.length); worth += 6.0 }
        var pool = 0
        if (pass.any { it.isLowerCase() }) pool += 26; if (pass.any { it.isUpperCase() }) pool += 26; if (pass.any { it.isDigit() }) pool += 10; if (pass.any { !it.isLetterOrDigit() }) pool += 30
        val per = ln(pool.coerceAtLeast(2).toDouble()) / ln(2.0); val low = left.lowercase()
        for (i in left.indices) {
            val near = i > 0 && (low[i] == low[i - 1] || rows.any { r -> (low.substring(i - 1, i + 1)).let { it in r || it.reversed() in r } })
            val year = i >= 3 && left.substring(i - 3, i + 1).toIntOrNull() in 1930..2039
            worth += when { near || year -> per * 0.25; low[i] in low.substring(0, i) -> per * 0.75; else -> per }
        }
        return worth
    }
    fun grade(pass: String): Grade = when (bits(pass)) { in 0.0..<28.0 -> Grade.BAD; in 28.0..<42.0 -> Grade.WEAK; in 42.0..<58.0 -> Grade.FAIR; in 58.0..<78.0 -> Grade.GOOD; else -> Grade.BEST }

    private val random = SecureRandom()
    private fun String.any1() = this[random.nextInt(length)]
    private const val LOW = "abcdefghijkmnpqrstuvwxyz"; private const val UP = "ABCDEFGHJKLMNPQRSTUVWXYZ"; private const val DIGIT = "23456789"; private const val SIGN = "!@#$%^&*-_=+?"

    /** A new password, without letters and digits that look alike. [say] makes one of syllables, for typing on a television or telling someone. */
    fun make(length: Int = 18, digits: Boolean = true, signs: Boolean = true, say: Boolean = false): String {
        if (say) {
            val groups = (length / 5).coerceAtLeast(3)
            return (1..groups).joinToString("-") { (1..2).joinToString("") { "" + "bdfghjklmnprstvz".any1() + "aeiou".any1() } } + if (digits) "-" + DIGIT.any1() + DIGIT.any1() else ""
        }
        val sets = listOfNotNull(LOW, UP, DIGIT.takeIf { digits }, SIGN.takeIf { signs }); val all = sets.joinToString("")
        // One of each kind at least, the rest from all of them, in an order nobody can know.
        val out = (sets.map { it.any1() } + (sets.size until length.coerceAtLeast(sets.size)).map { all.any1() }).toMutableList()
        for (i in out.lastIndex downTo 1) { val j = random.nextInt(i + 1); val t = out[i]; out[i] = out[j]; out[j] = t }
        return out.joinToString("")
    }

    /** What is worth changing: the weak ones, and the ones used in more than one place. */
    class Health(val weak: Set<String> = emptySet(), val twice: Map<String, List<String>> = emptyMap(), val of: Int = 0) {
        val todo get() = weak + twice.keys
        val score get() = if (of == 0) 100 else ((of - todo.size) * 100 / of).coerceIn(0, 100)
    }
    /** [all] is each login's id and name with its password. */
    fun health(all: List<Triple<String, String, String>>): Health {
        val real = all.filter { it.third.isNotBlank() }
        val same = real.groupBy { it.third }.values.filter { it.size > 1 }
        return Health(real.filter { grade(it.third) <= Grade.WEAK }.map { it.first }.toSet(), same.flatMap { g -> g.map { x -> x.first to g.filter { it.first != x.first }.map { it.second } } }.toMap(), real.size)
    }
}
