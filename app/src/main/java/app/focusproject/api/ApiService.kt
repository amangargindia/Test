package app.focusproject.api

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.focusproject.FocusApp
import app.focusproject.MainActivity
import app.focusproject.R
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Keeps the local AI API running while AI access is on, with a quiet notification saying so,
 * so Android does not stop it in the background.
 */
class ApiService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as FocusApp
        if (!app.prefs.apiEnabled) { stopSelf(); return START_NOT_STICKY }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(app),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        val error = runCatching { app.api.start(app.prefs.apiPort, app.prefs.apiLan) }.exceptionOrNull()
        app.apiError = error?.let { "Could not open port ${app.prefs.apiPort}: ${it.message}" }
        if (error != null) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        (application as FocusApp).api.stop()
        super.onDestroy()
    }

    private fun notification(app: FocusApp): Notification {
        val open = PendingIntent.getActivity(this, 20, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "settings?area=API"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, FocusApp.CH_API)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("AI access is on")
            .setContentText(address(this, app.prefs.apiPort, app.prefs.apiLan) + if (app.prefs.apiAllowWrites) "  ·  read and change" else "  ·  read only")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 7

        fun sync(context: Context) {
            val app = context.applicationContext as FocusApp
            val i = Intent(context, ApiService::class.java)
            if (app.prefs.apiEnabled) runCatching { ContextCompat.startForegroundService(context, i) }
                .onFailure { app.apiError = "Android did not allow starting AI access in the background. Open the app once." }
            else { context.stopService(i); app.api.stop() }
        }

        /** The address other devices should use, or 127.0.0.1 when only this phone may connect. */
        fun address(context: Context, port: Int, lan: Boolean): String {
            if (!lan) return "http://127.0.0.1:$port"
            val ip = runCatching {
                NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
            }.getOrNull()
            return "http://${ip ?: "phone-ip"}:$port"
        }
    }
}
