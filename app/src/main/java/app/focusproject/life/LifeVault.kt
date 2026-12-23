package app.focusproject.life

import android.util.Base64
import app.focusproject.data.Prefs
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption for the Life vault (passwords and documents). A passphrase only the user knows is stretched with
 * PBKDF2 into an AES-256 key; everything is sealed with AES-GCM. The key lives in memory until the vault is locked
 * or the app is closed. The passphrase is never stored, and there is no way to recover it: forget it and the
 * passwords and documents are gone.
 */
object LifeVault {
    private const val ITERATIONS = 210_000
    private const val CHECK = "focus-life-vault"
    @Volatile private var key: SecretKeySpec? = null
    @Volatile private var usedAt = 0L
    /** How long the vault stays open after it was last touched, in ms; 0 locks it when its page is left. */
    @Volatile var openFor = 5 * 60_000L

    /** Whether it is open. An open vault that was not touched for [openFor] locks itself here. */
    val unlocked: Boolean get() { if (key != null && openFor > 0 && now() - usedAt > openFor) lock(); return key != null }
    /** Milliseconds until it locks itself, or null while it is locked or never does so by the clock. */
    val left: Long? get() = if (key == null || openFor <= 0) null else (usedAt + openFor - now()).coerceAtLeast(0)
    fun touch() { usedAt = now() }
    private fun now() = android.os.SystemClock.elapsedRealtime()
    fun isSetUp(prefs: Prefs) = prefs.lifeVaultSalt.isNotBlank() && prefs.lifeVaultCheck.isNotBlank()
    fun lock() { key = null }

    private fun derive(pass: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(f.generateSecret(PBEKeySpec(pass.toCharArray(), salt, ITERATIONS, 256)).encoded, "AES")
    }

    fun setUp(prefs: Prefs, pass: String) {
        require(pass.length >= 6) { "Use at least 6 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val k = derive(pass, salt)
        prefs.lifeVaultSalt = Base64.encodeToString(salt, Base64.NO_WRAP)
        key = k; touch()
        prefs.lifeVaultCheck = encryptText(CHECK)
    }

    /** True when the passphrase is right; the vault is then open. */
    fun unlock(prefs: Prefs, pass: String): Boolean {
        if (!isSetUp(prefs)) return false
        val k = derive(pass, Base64.decode(prefs.lifeVaultSalt, Base64.NO_WRAP))
        return open(prefs, k)
    }

    private fun open(prefs: Prefs, k: SecretKeySpec): Boolean {
        val ok = runCatching { decryptWith(k, Base64.decode(prefs.lifeVaultCheck, Base64.NO_WRAP)).decodeToString() == CHECK }.getOrDefault(false)
        if (ok) { key = k; touch() }
        return ok
    }

    /** The open vault's key, for [VaultFinger] to wrap; and a key it unwrapped, which must be the right one. */
    internal fun raw(): ByteArray = need().encoded
    internal fun openWith(prefs: Prefs, raw: ByteArray): Boolean = isSetUp(prefs) && open(prefs, SecretKeySpec(raw, "AES"))

    private fun seal(k: SecretKeySpec, data: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
        val out = ByteArray(12 + c.getOutputSize(data.size)); System.arraycopy(iv, 0, out, 0, 12)
        val n = c.doFinal(data, 0, data.size, out, 12)
        return if (12 + n == out.size) out else out.copyOf(12 + n)
    }

    private fun decryptWith(k: SecretKeySpec, blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        return c.doFinal(blob, 12, blob.size - 12)
    }

    private fun need(): SecretKeySpec = (if (unlocked) key else null) ?: throw IllegalStateException("The vault is locked")
    fun encrypt(data: ByteArray): ByteArray = seal(need(), data)
    fun decrypt(blob: ByteArray): ByteArray = decryptWith(need(), blob)
    fun encryptText(s: String): String = Base64.encodeToString(encrypt(s.toByteArray()), Base64.NO_WRAP)
    fun decryptText(s: String): String = decrypt(Base64.decode(s, Base64.NO_WRAP)).decodeToString()

    /** The largest document it takes: it is sealed and opened in one piece in memory. */
    const val LARGEST = 40L * 1024 * 1024

    /** Reads [input] whole and writes it sealed to [dest], which only appears when it is complete. Returns its size. */
    fun encryptTo(input: InputStream, dest: File): Long {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
        while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); require(out.size() <= LARGEST) { "Documents of up to 40 MB can be kept in the vault" } }
        val part = File(dest.parentFile, dest.name + ".part")
        try { part.writeBytes(encrypt(out.toByteArray())); check(part.renameTo(dest)) { "There is no room for it" } } finally { part.delete() }
        return out.size().toLong()
    }
    fun decryptFile(src: File): ByteArray = decrypt(src.readBytes())
}
