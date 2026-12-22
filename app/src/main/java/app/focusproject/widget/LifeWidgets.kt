package app.focusproject.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontFamily
import androidx.glance.text.FontStyle
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.focusproject.R
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.ui.life.LifeTheme
import app.focusproject.ui.life.Line
import app.focusproject.ui.life.Sec
import app.focusproject.ui.life.Toggle
import app.focusproject.ui.life.walletIcon
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.launch
import java.time.LocalDate

private val WALLET = stringPreferencesKey("wallet")
private val HIDE = booleanPreferencesKey("hide")
private val OPEN = booleanPreferencesKey("shown_amount")
private val TURN = longPreferencesKey("turn")

/** What the wallet widget says. [wallet] empty means all wallets together. */
data class WalletFigures(val name: String, val balance: String, val today: String, val month: String, val currency: String)

suspend fun walletFigures(a: app.focusproject.FocusApp, wallet: String): WalletFigures? {
    val items = a.db.life().liveItems(); val tx = a.db.life().liveTx(); val w = items.firstOrNull { it.id == wallet && it.kind == LifeKind.WALLET }
    if (wallet.isNotBlank() && w == null) return null
    val mine = tx.filter { it.kind == Tx.EXPENSE && !it.excluded && (w == null || it.walletId == w.id) }; val day = LifeLogic.today(); val first = LocalDate.now().withDayOfMonth(1).toEpochDay()
    return WalletFigures(w?.title ?: "All wallets", LifeLogic.money(if (w != null) LifeLogic.balance(w, tx) else LifeLogic.total(items, tx)), LifeLogic.money(mine.filter { it.day == day }.sumOf { it.amount }), LifeLogic.money(mine.filter { it.day in first..day }.sumOf { it.amount }), w?.extra.orEmpty())
}

/** The balance of one wallet on the home screen. */
class WalletWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val wallet = currentState(WALLET) ?: ""; val hidden = currentState(HIDE) == true && currentState(OPEN) != true
            val f = rememberWidgetData { walletFigures(app(context), wallet) ?: WalletFigures("Wallet removed", "\u2013", "", "", "") }
            val size = LocalSize.current; val small = size.height < 100.dp
            if (f == null) Loading() else Panel(GlanceModifier.clickable(if (currentState(HIDE) == true) actionRunCallback<ShowAmount>() else openApp(context, "life/money?tab=wallets"))) {
                Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(R.drawable.ic_w_wallet, GlanceTheme.colors.primary, 18); Label("  ${f.name}", 13.sp, modifier = GlanceModifier.defaultWeight())
                        Box(GlanceModifier.size(32.dp).cornerRadius(16.dp).background(GlanceTheme.colors.primary).clickable(openApp(context, "life/tx" + if (wallet.isNotBlank()) "?wallet=$wallet" else "")), contentAlignment = Alignment.Center) { Icon(R.drawable.ic_w_add, GlanceTheme.colors.onPrimary, 20, "Add a transaction") }
                    }
                    Title(if (hidden) "\u2022\u2022\u2022\u2022\u2022" else f.balance + if (f.currency.isNotBlank() && size.width > 170.dp) " ${f.currency}" else "", if (size.width < 150.dp || size.height < 130.dp || f.balance.length > 9) 22.sp else 28.sp)
                    if (!small && f.today.isNotBlank()) Label(if (hidden) "Tap to show" else "Spent ${f.today} today" + if (size.width > 200.dp) ", ${f.month} this month" else "", 12.sp)
                    if (!small && !hidden && size.width <= 200.dp && size.height > 125.dp) Label("${f.month} this month", 12.sp)
                }
            }
        } }
    }
}

class WalletWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = WalletWidget() }

/** Shows or hides the amount of a widget that keeps it private. */
class ShowAmount : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) { updateAppWidgetState(context, glanceId) { it[OPEN] = it[OPEN] != true }; WidgetUpdater.refresh(context, WalletWidget(), glanceId) }
}

/** Which wallet a new widget shows. */
class WalletWidgetSetup : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val a = app(this)
        fun choose(wallet: String, hide: Boolean) = a.appScope.launch {
            runCatching { val g = GlanceAppWidgetManager(this@WalletWidgetSetup).getGlanceIdBy(id); updateAppWidgetState(this@WalletWidgetSetup, g) { it[WALLET] = wallet; it[HIDE] = hide; it[OPEN] = false }; WidgetUpdater.refresh(this@WalletWidgetSetup, WalletWidget(), g) }
            runOnUiThread { setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish() }
        }
        setContent { FocusTheme { LifeTheme(Sec.MONEY) { androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            val w by a.life.world.collectAsState(); var hide by remember { mutableStateOf(false) }
            LazyColumn(androidx.compose.ui.Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 72.dp)) {
                item { androidx.compose.material3.Text("Which wallet?", style = MaterialTheme.typography.headlineMedium) }
                item { Toggle("Keep the amount private", "It shows when you tap the widget", Icons.Outlined.VisibilityOff, hide) { hide = it } }
                item { Line("All wallets", "Everything together", Icons.Outlined.Savings, trailing = LifeLogic.money(LifeLogic.total(w.items, w.tx))) { choose("", hide) } }
                items(w.wallets, key = { it.id }) { x -> Line(x.title, x.extra, walletIcon(x.title), trailing = LifeLogic.money(LifeLogic.balance(x, w.tx))) { choose(x.id, hide) } }
            }
        } } } }
    }
}

/** The quote for this [turn] of a day: changes with the day and with every tap, and never repeats the one before. */
fun quoteFor(quotes: List<LifeItem>, day: Long, turn: Long): LifeItem? { if (quotes.isEmpty()) return null; val l = quotes.sortedBy { it.id }.shuffled(kotlin.random.Random(41)); return l[Math.floorMod(day + turn, l.size.toLong()).toInt()] }

/** A quote from the user's own list. */
class QuoteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = colors(context)
        provideContent { Themed(colors) {
            val turn = currentState(TURN) ?: 0L; val all = rememberWidgetData { app(context).db.life().ofKind(LifeKind.QUOTE).filter { it.body.isNotBlank() } }
            if (all == null) Loading() else {
                val q = quoteFor(all, LifeLogic.today(), turn); val size = LocalSize.current; val lines = ((size.height.value - 58) / 20).toInt().coerceIn(1, 9)
                Panel(GlanceModifier.clickable(if (q == null) openApp(context, "life/edit?kind=quote") else actionRunCallback<NextQuote>())) {
                    if (q == null) Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) { Title("No quotes yet"); Label("Tap to add the first one", 13.sp) }
                    else Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Text(q.body, GlanceModifier.fillMaxWidth(), maxLines = lines, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (q.body.length > 160 || size.height < 100.dp) 14.sp else 16.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic))
                        Row(GlanceModifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label(q.title.ifBlank { "Unknown" }, 12.sp, GlanceTheme.colors.primary, true, modifier = GlanceModifier.defaultWeight())
                            Box(GlanceModifier.padding(4.dp).clickable(openApp(context, "life/edit?id=${q.id}"))) { Icon(R.drawable.ic_w_quote, GlanceTheme.colors.primary, 20, "Open this quote") }
                        }
                    }
                }
            }
        } }
    }
}

class QuoteWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuoteWidget() }

class NextQuote : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) { updateAppWidgetState(context, glanceId) { it[TURN] = (it[TURN] ?: 0L) + 1 }; WidgetUpdater.refresh(context, QuoteWidget(), glanceId) }
}
