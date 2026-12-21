package app.focusproject.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R

/**
 * While a note is read aloud, a media notification (also on the lock screen) with a Stop button,
 * so reading that goes on in the background can be stopped without opening the app.
 */
class ReadAloudNotice(private val context: Context) {
    private val nm = context.getSystemService(NotificationManager::class.java)
    private var session: MediaSession? = null
    @Volatile var shown = false; private set

    @Synchronized
    fun show(text: String) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reading aloud", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while a note is read aloud, with a Stop button"
            setShowBadge(false)
        })
        val s = session ?: MediaSession(context, "Focus reading").also { session = it }
        s.setCallback(object : MediaSession.Callback() {
            override fun onStop() { stopReading(context) }
            override fun onPause() { stopReading(context) }
        })
        val title = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(80)
        s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Focus, reading aloud").build())
        s.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE)
            .setState(PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build())
        s.isActive = true

        val stop = PendingIntent.getBroadcast(context, 41, Intent(context, StopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(context, 42, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title.ifBlank { "Reading aloud" })
            .setContentText("Reading aloud")
            .setContentIntent(open)
            .setOngoing(true)
            .setDeleteIntent(stop)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_w_stop), "Stop", stop).build())
            .setStyle(Notification.MediaStyle().setMediaSession(s.sessionToken).setShowActionsInCompactView(0))
            .build()
        runCatching { nm.notify(ID, n) }
        shown = true
    }

    @Synchronized
    fun hide() {
        if (!shown) return
        shown = false
        nm.cancel(ID)
        session?.let { it.isActive = false; it.release() }
        session = null
    }

    class StopReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stopReading(context)
    }

    companion object {
        const val CHANNEL = "reading"
        private const val ID = 4107
        fun stopReading(context: Context) { (context.applicationContext as FocusApp).speaker.stop() }
    }
}
