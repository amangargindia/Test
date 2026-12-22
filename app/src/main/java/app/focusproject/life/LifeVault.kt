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

    val unlocked get() = key != null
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
        key = k
        prefs.lifeVaultCheck = encryptText(CHECK)
    }

    /** True when the passphrase is right; the vault is then open. */
    fun unlock(prefs: Prefs, pass: String): Boolean {
        if (!isSetUp(prefs)) return false
        val k = derive(pass, Base64.decode(prefs.lifeVaultSalt, Base64.NO_WRAP))
        val ok = runCatching { decryptWith(k, Base64.decode(prefs.lifeVaultCheck, Base64.NO_WRAP)).decodeToString() == CHECK }.getOrDefault(false)
        if (ok) key = k
        return ok
    }

    private fun seal(k: SecretKeySpec, data: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
        return iv + c.doFinal(data)
    }

    private fun decryptWith(k: SecretKeySpec, blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        return c.doFinal(blob, 12, blob.size - 12)
    }

    private fun need() = key ?: throw IllegalStateException("The vault is locked")
    fun encrypt(data: ByteArray): ByteArray = seal(need(), data)
    fun decrypt(blob: ByteArray): ByteArray = decryptWith(need(), blob)
    fun encryptText(s: String): String = Base64.encodeToString(encrypt(s.toByteArray()), Base64.NO_WRAP)
    fun decryptText(s: String): String = decrypt(Base64.decode(s, Base64.NO_WRAP)).decodeToString()

    /** Reads [input] whole (documents are small enough for a phone) and writes it sealed to [dest]. */
    fun encryptTo(input: InputStream, dest: File) { dest.writeBytes(encrypt(input.readBytes())) }
    fun decryptFile(src: File): ByteArray = decrypt(src.readBytes())
}
