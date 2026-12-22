package app.focusproject.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import app.focusproject.FocusApp
import app.focusproject.data.LifeKind
import app.focusproject.life.LifeLogic
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.launch

/** Asks which wallet a new balance widget shows. Long-pressing the widget and choosing its settings asks again. */
class WalletWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val widget = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val life = (application as FocusApp).life
        setContent { FocusTheme {
            val items by life.items.collectAsState(); val tx by life.tx.collectAsState()
            AlertDialog(onDismissRequest = { finish() }, title = { Text("Which wallet?") }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                val rows = listOf(Triple("", "All wallets", LifeLogic.total(items, tx))) + items.filter { it.kind == LifeKind.WALLET }.map { Triple(it.id, it.title, LifeLogic.balance(it, tx)) }
                rows.forEach { (id, name, b) -> Column(Modifier.fillMaxWidth().clickable { choose(widget, id) }.padding(vertical = 10.dp)) { Text(name, style = MaterialTheme.typography.titleMedium); Text(LifeLogic.money(b), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            } }, confirmButton = {}, dismissButton = { TextButton(onClick = { finish() }) { Text("Cancel") } })
        } }
    }

    private fun choose(widget: Int, wallet: String) {
        lifecycleScope.launch {
            runCatching {
                val id = GlanceAppWidgetManager(this@WalletWidgetConfigActivity).getGlanceIdBy(widget)
                updateAppWidgetState(this@WalletWidgetConfigActivity, id) { it[WALLET] = wallet }
                WalletWidget().update(this@WalletWidgetConfigActivity, id)
            }
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)); finish()
        }
    }
}
