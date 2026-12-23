package app.focusproject.life

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import app.focusproject.FocusApp
import app.focusproject.power.Awake
import app.focusproject.MainActivity
import app.focusproject.R
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A wallet's balance (or the total) kept in the notification shade, brought up to date whenever money moves. Off until chosen in Money settings. */
object WalletNotice {
    private const val CHANNEL = "wallet"; private const val ID = 4430

    data class Text(val title: String, val body: String)

    /** What it says, or null when it is off or its wallet is gone. */
    fun text(choice: String, items: List<LifeItem>, tx: List<MoneyTx>, today: Long = LifeLogic.today()): Text? {
        if (choice.isBlank()) return null
        val wallet = if (choice == "total") null else items.firstOrNull { it.id == choice && it.kind == LifeKind.WALLET } ?: return null
        val own = if (wallet == null) tx else tx.filter { it.walletId == wallet.id }
        val (a, b) = LifeLogic.period("MONTH", LocalDate.ofEpochDay(today))
        return Text((wallet?.title ?: "All wallets") + "  " + LifeLogic.cash(wallet?.let { LifeLogic.balance(it, tx) } ?: LifeLogic.total(items, tx)),
            "Today ${LifeLogic.cash(LifeLogic.spent(own, null, today, today))} spent, this month ${LifeLogic.cash(LifeLogic.spent(own, null, a, b))}")
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun start(app: FocusApp) {
        app.appScope.launch {
            // Looked at again when the screen comes on in a new day, as "today" starts from nothing then.
            val day = Awake.screen.map { LifeLogic.today() }.distinctUntilChanged()
            // Nothing is read, now or later, while it is switched off.
            app.prefs.changes.map { app.prefs.walletNotice }.distinctUntilChanged().flatMapLatest { choice ->
                if (choice.isBlank()) flowOf(null) else combine(app.tables("life_items", "money_tx").debounce(400), app.prefs.changes, day) { _, _, _ -> val dao = app.db.life(); text(choice, dao.ofKind(LifeKind.WALLET), dao.liveTx()) }
            }.distinctUntilChanged().collect { t -> runCatching { show(app, t) } }
        }
    }

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun show(app: FocusApp, t: Text?) {
        val nm = app.getSystemService(NotificationManager::class.java)
        if (t == null) return nm.cancel(ID)
        if (!allowed(app)) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Wallet balance", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        fun go(route: String, code: Int) = PendingIntent.getActivity(app, code, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(ID, NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_w_wallet).setContentTitle(t.title).setContentText(t.body).setOngoing(true).setSilent(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(go("life/money", 4431)).addAction(0, "Add transaction", go("life/money?add=1", 4432)).build())
    }
}
