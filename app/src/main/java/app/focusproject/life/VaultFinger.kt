package app.focusproject.life

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import app.focusproject.data.Prefs
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Opens the vault with a fingerprint. The vault's key is wrapped with a second key that never leaves the phone's secure
 * hardware and can only be used right after a fingerprint was recognised. The passphrase stays the way in when the
 * fingerprints of the phone change, on a new phone and after a restore: what is saved here is of no use anywhere else.
 */
object VaultFinger {
    private const val NAME = "focus.vault"
    private const val STORE = "AndroidKeyStore"
    private const val MODE = "AES/GCM/NoPadding"

    fun possible(context: Context): Boolean = runCatching {
        when {
            Build.VERSION.SDK_INT >= 30 -> context.getSystemService(BiometricManager::class.java)?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
            @Suppress("DEPRECATION") (Build.VERSION.SDK_INT == 29) -> @Suppress("DEPRECATION") (context.getSystemService(BiometricManager::class.java)?.canAuthenticate()) == BiometricManager.BIOMETRIC_SUCCESS
            Build.VERSION.SDK_INT == 28 -> context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
            else -> false
        }
    }.getOrDefault(false)

    fun on(prefs: Prefs) = prefs.vaultFinger.isNotBlank()
    fun turnOff(prefs: Prefs) { prefs.vaultFinger = ""; runCatching { store().deleteEntry(NAME) } }

    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }
    private fun newKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
            .apply { if (Build.VERSION.SDK_INT >= 30) setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG) }.build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    /** Asks for a fingerprint and keeps the open vault's key for it. [done] gets null when it worked, an empty text when it was turned down, or what went wrong. */
    fun turnOn(context: Context, prefs: Prefs, done: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 28) return done("This phone cannot do it")
        val c = runCatching { Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, newKey()) } }.getOrElse { return done("This phone cannot keep a key for it. Is a fingerprint set up in its settings?") }
        ask(context, c, "Open the vault with a fingerprint", "The passphrase keeps working", "Not now") { ok, why ->
            done(if (ok == null) why else runCatching { val box = ok.doFinal(LifeVault.raw()); prefs.vaultFinger = Base64.encodeToString(ok.iv + box, Base64.NO_WRAP) }.exceptionOrNull()?.let { "It could not be saved. Open the vault and try once more." })
        }
    }

    /** Asks for a fingerprint and opens the vault. [done] as in [turnOn]. */
    fun open(context: Context, prefs: Prefs, done: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 28) return done("")
        val changed = "The fingerprints of this phone have changed. Open the vault with the passphrase; you can turn this on again inside."
        val blob = runCatching { Base64.decode(prefs.vaultFinger, Base64.NO_WRAP) }.getOrNull()?.takeIf { it.size > 28 } ?: run { turnOff(prefs); return done(changed) }
        val c = runCatching { Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, store().getKey(NAME, null)!!, GCMParameterSpec(128, blob.copyOfRange(0, 12))) } }.getOrElse { turnOff(prefs); return done(changed) }
        ask(context, c, "Open the vault", "", "Use the passphrase") { ok, why ->
            if (ok == null) done(why)
            else if (runCatching { LifeVault.openWith(prefs, ok.doFinal(blob, 12, blob.size - 12)) }.getOrDefault(false)) done(null)
            else { turnOff(prefs); done("The passphrase has changed since. Open the vault with it once.") }
        }
    }

    @RequiresApi(28)
    private fun ask(context: Context, cipher: Cipher, title: String, sub: String, no: String, done: (Cipher?, String) -> Unit) {
        val main = context.mainExecutor
        val prompt = BiometricPrompt.Builder(context).setTitle(title).setNegativeButton(no, main) { _, _ -> done(null, "") }.apply {
            if (sub.isNotBlank()) setSubtitle(sub); if (Build.VERSION.SDK_INT >= 29) setConfirmationRequired(false)
            if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }.build()
        prompt.authenticate(BiometricPrompt.CryptoObject(cipher), CancellationSignal(), main, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { result.cryptoObject?.cipher.let { done(it, if (it == null) "The phone gave no key back" else "") } }
            override fun onAuthenticationError(code: Int, text: CharSequence) { done(null, if (code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) "" else text.toString()) }
        })
    }
}
