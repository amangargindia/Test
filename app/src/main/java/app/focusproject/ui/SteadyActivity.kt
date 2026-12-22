package app.focusproject.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity

/**
 * What every window of Focus is made from. A phone can lack the app a button asks for: some come without a file app, and
 * a work profile hides the camera. Android's own answer is to close the app that asked. Here it is as if the person had
 * looked and gone back, with a line that says why.
 */
abstract class SteadyActivity : ComponentActivity() {
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        try { super.startActivityForResult(intent, requestCode, options) } catch (e: ActivityNotFoundException) {
            // Without a number nobody waits for an answer: that is startActivity, whose callers try another way themselves.
            if (requestCode < 0 || intent.hasExtra(OWN_WAY)) throw e
            android.util.Log.w("Focus", "No app for ${intent.action}")
            Toast.makeText(this, when (intent.action) {
                MediaStore.ACTION_IMAGE_CAPTURE, MediaStore.ACTION_VIDEO_CAPTURE -> "No camera app was found on this phone."
                Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT_TREE -> "No app for files was found on this phone, so no place to save can be chosen."
                else -> "No app for choosing files was found on this phone."
            }, Toast.LENGTH_LONG).show()
            window.decorView.post { activityResultRegistry.dispatchResult(requestCode, RESULT_CANCELED, null) }
        }
    }

    companion object {
        /** On an intent whose caller has another way when no app answers it: the error reaches the caller. */
        const val OWN_WAY = "app.focusproject.OWN_WAY"
    }
}

/** Opens the first of these pages that this phone has. Settings pages differ from maker to maker. */
fun Context.openFirst(vararg intents: Intent): Boolean {
    for (i in intents) if (runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
    Toast.makeText(this, "This phone does not have that page in its settings.", Toast.LENGTH_LONG).show(); return false
}
