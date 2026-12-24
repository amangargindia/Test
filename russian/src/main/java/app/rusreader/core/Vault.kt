package app.rusreader.core

import java.security.MessageDigest

/** Opens Rus Reader's key vault with the PIN. Only the sync key is ever taken out of it. */
object Vault {
    private fun hex(s: String): ByteArray? = if (s.length % 2 != 0 || s.any { Character.digit(it, 16) < 0 }) null else ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun sha(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    /** The vault's text, or null when it is not one or (for "v2") the PIN is wrong. */
    fun open(vault: String, pin: String): String? {
        val p = pin.toByteArray()
        if (vault.isEmpty() || p.isEmpty()) return null
        if (!vault.startsWith("v2:")) return hex(vault)?.let { d -> String(ByteArray(d.size) { (d[it].toInt() xor p[it % p.size].toInt()).toByte() }) }
        val parts = vault.split(':'); if (parts.size != 4) return null
        val salt = hex(parts[1]) ?: return null; val data = hex(parts[3]) ?: return null
        var key = sha(salt + p)
        repeat(2500) { key = sha(key + salt + p) }
        if (sha(key + "check".toByteArray()).hex().take(16) != parts[2]) return null
        var block = ByteArray(0)
        return String(ByteArray(data.size) { i -> if (i % 32 == 0) block = sha(key + "s${i / 32}".toByteArray()); (data[i].toInt() xor block[i % 32].toInt()).toByte() })
    }

    /** The sync key from the plugin's vault file ([file]: `return "..."`). Throws [RrError] for a wrong PIN. */
    fun syncKey(file: String, pin: String): String {
        val vault = Regex("\"([^\"]+)\"").find(file)?.groupValues?.get(1) ?: throw RrError("RR-PIN-03", "no vault in the file")
        val keys = open(vault, pin.trim())?.let { parseObject(it) } ?: throw RrError("RR-PIN-01")
        return keys["g"].str?.takeIf { it.length >= 20 } ?: throw RrError("RR-PIN-02")
    }
}
