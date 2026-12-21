package app.focusproject.bubble

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * An invisible screen the bubble opens when its microphone is tapped. A service over other apps
 * cannot ask for the microphone itself, and Android only lets a background service record if it is
 * started while one of the app's screens is showing. So this asks for the permission when needed,
 * tells the bubble to start recording while it is on screen, and closes straight away.
 */
class BubbleMicActivity : ComponentActivity() {
    private var handled = false

    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> finishWith(ok) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!granted()) ask.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun onResume() {
        super.onResume()
        if (granted()) finishWith(true)
    }

    private fun granted() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun finishWith(ok: Boolean) {
        if (handled) return
        handled = true
        val i = Intent(this, BubbleService::class.java).setAction(if (ok) BubbleService.ACTION_MIC else BubbleService.ACTION_MIC_DENIED)
        runCatching { if (ok) startForegroundService(i) else startService(i) }
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
