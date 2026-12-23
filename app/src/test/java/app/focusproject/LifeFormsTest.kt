package app.focusproject

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeVault
import app.focusproject.life.Secret
import app.focusproject.ui.AppViewModel
import app.focusproject.ui.LocalMotion
import app.focusproject.ui.LocalOverlay
import app.focusproject.ui.OverlayHost
import app.focusproject.ui.OverlayPages
import app.focusproject.ui.life.*
import app.focusproject.ui.theme.FocusTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every page and sheet of Life that is written in opens, new and filled in, in light, in dark and on a small phone, with nothing past the edges. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class LifeFormsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FocusApp>()
    private lateinit var vm: AppViewModel
    private var page by mutableStateOf<Pair<Int, @Composable () -> Unit>?>(null)
    private var step = 0

    private fun put(i: LifeItem) = runBlocking { app.life.put(i) }

    private fun begin() {
        vm = AppViewModel(app); app.prefs.linkPreviews = false; runBlocking { app.life.seedMoney() }
        rule.setContent { FocusTheme {
            val host = remember { OverlayHost() }; val snack = remember { SnackbarHostState() }
            CompositionLocalProvider(LocalMotion provides 0f, LocalOverlay provides host) { Surface(Modifier.fillMaxSize()) {
                Box { page?.let { (n, content) -> key(n) { content() } }; OverlayPages(host, snack) }
            } }
        } }
    }

    private fun seen(text: String) = try { rule.waitUntil(15_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { shot("FAILED"); throw AssertionError("\"$text\" is not on the screen", e) }

    /** With -PlifeShots=<folder>: a picture of what is on the screen. */
    private fun shot(name: String) {
        val dir = System.getProperty("life.shots").orEmpty().ifBlank { return }
        rule.waitForIdle(); rule.runOnUiThread {
            val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); val c = v.resources.configuration
            File(dir).mkdirs(); File(dir, "l%s%02d-%s.png".format(if (c.isNightModeActive) "y" else if (c.screenWidthDp < 380) "s" else "", step++, name)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    /** What can be tapped or typed in starts and ends on the screen, unless it is in a row that slides sideways. */
    private fun nothingPastTheEdges(name: String) {
        val wide = rule.activity.window.decorView.width.toFloat()
        val touchable = SemanticsMatcher("can be tapped or typed in") { it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsActions.SetText) }
        rule.onAllNodes(touchable).fetchSemanticsNodes().forEach { n ->
            var up = n.parent; var slides = false
            while (up != null) { if (up.config.contains(SemanticsProperties.HorizontalScrollAxisRange)) slides = true; up = up.parent }
            val left = n.positionInRoot.x; val right = left + n.size.width
            if (!slides) assertTrue("$name: \"${n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()}\" is at $left to $right of $wide", left >= -1f && right <= wide + 1f)
        }
    }

    @Test fun everyFormOpens() = everyForm()
    @Test @Config(qualifiers = "w400dp-h840dp-night-mdpi") fun everyFormOpensInTheDark() = everyForm()
    @Test @Config(qualifiers = "w340dp-h600dp-mdpi") fun everyFormOpensOnASmallPhone() = everyForm()

    private fun everyForm() {
        begin()
        val d = LifeLogic.today(); fun at(day: Long, hour: Int) = LifeLogic.startOf(day) + hour * 3_600_000L
        val asha = put(LifeItem(kind = LifeKind.PERSON, title = "Asha Rao", tag = "Friend", extra = "14-02-1995", amount = 14.0, body = "Met at the library.")); put(LifeItem(kind = LifeKind.PERSON, title = "Ben Tan", tag = "Family"))
        val dune = put(LifeItem(kind = LifeKind.BOOK, title = "Dune", extra = "Frank Herbert", tag = "READING", amount = 4.0, amount2 = 40.0, body = "Slow at first."))
        val quote = put(LifeItem(kind = LifeKind.QUOTE, title = "Frank Herbert", body = "Fear is the mind-killer.", ref = dune.id)); val find = put(LifeItem(kind = LifeKind.FIND, title = "A good read", tag = "Article", url = "https://example.com/sleep", body = "Why sleep matters."))
        rule.waitUntil(15_000) { rule.waitForIdle(); app.life.items.value.let { all -> listOf(LifeKind.WALLET, LifeKind.CATEGORY, LifeKind.FIND).all { k -> all.any { it.kind == k } } } }
        val wallet = app.life.items.value.first { it.kind == LifeKind.WALLET }; val food = app.life.items.value.first { it.kind == LifeKind.CATEGORY && it.tag == Tx.EXPENSE && it.ref == null }
        val tx = runBlocking { app.life.putTx(MoneyTx(kind = Tx.EXPENSE, walletId = wallet.id, categoryId = food.id, amount = 450.0, day = d, note = "Dinner with @Asha Rao", person = "Asha Rao")) }
        fun look(name: String, vararg words: String, content: @Composable () -> Unit) {
            rule.runOnUiThread { page = (page?.first ?: 0) + 1 to content }; rule.waitForIdle(); words.forEach { seen(it) }; shot(name); nothingPastTheEdges(name)
        }
        @Composable fun items() = rememberMoney(vm).items
        @Composable fun Money(i: LifeItem, new: Boolean = false) = MoneyItemDialog(vm, i, rememberMoney(vm), new, {}) {}

        look("payment-new", "New transaction", "Wallet", "Date") { val m = rememberMoney(vm); TxDialog(vm, null, m.wallets, m.cats) {} }
        look("payment-edit", "450", food.title) { val m = rememberMoney(vm); TxDialog(vm, tx, m.wallets, m.cats) {} }
        look("wallet-new", "New wallet") { Money(LifeItem(kind = LifeKind.WALLET), true) }
        look("wallet-edit", "Edit wallet") { Money(wallet) }
        look("budget-new", "New budget") { Money(LifeItem(kind = LifeKind.BUDGET, tag = "MONTH"), true) }
        look("bill-new", "New bill") { Money(LifeItem(kind = LifeKind.BILL, tag = "MONTHLY", day = d + 3), true) }
        look("bill-edit", "Edit bill", "9000") { Money(LifeItem(kind = LifeKind.BILL, title = "Rent", amount = 9000.0, tag = "MONTHLY", day = d + 5)) }
        look("subscription-edit", "Edit subscription", "119") { Money(LifeItem(kind = LifeKind.SUBSCRIPTION, title = "Music", amount = 119.0, tag = "MONTHLY", day = d + 3, url = "https://example.com")) }
        look("debt-new", "New debt or loan") { Money(LifeItem(kind = LifeKind.DEBT, tag = "OWE"), true) }
        look("category-new", "New category") { Money(LifeItem(kind = LifeKind.CATEGORY, tag = Tx.EXPENSE), true) }
        look("category-edit", food.title) { Money(food) }

        look("event-new", "Event", "All day") { PlanDialog(vm, LifeItem(kind = LifeKind.EVENT, day = d, at = at(d, 17), amount = 60.0), items()) {} }
        look("event-edit", "Dentist") { PlanDialog(vm, LifeItem(kind = LifeKind.EVENT, title = "Dentist with @Asha Rao", day = d + 1, at = at(d + 1, 11), amount = 45.0, tag = "2"), items()) {} }
        look("task-new") { PlanDialog(vm, LifeItem(kind = LifeKind.TASK, day = d, tag = "NONE"), items()) {} }

        look("person-new", "New person") { PersonEditor(vm, LifeItem(kind = LifeKind.PERSON), items()) {} }
        look("person-edit", "Asha Rao", "Met at the library") { PersonEditor(vm, asha, items()) {} }
        look("book-new", "New book") { BookEditor(vm, LifeItem(kind = LifeKind.BOOK, tag = "TO_READ"), items()) {} }
        look("book-edit", "Dune", "Frank Herbert") { BookEditor(vm, dune, items()) {} }
        look("quote-new") { QuoteEditor(vm, LifeItem(kind = LifeKind.QUOTE), items()) {} }
        look("quote-edit", "Fear is the mind-killer") { QuoteEditor(vm, quote, items()) {} }
        look("saved-edit", "A good read") { SavedEditor(vm, find, items()) {} }
        for (type in listOf("COUNT", "AMOUNT", "YESNO", "SCALE", "DURATION", "TIME")) look("tracker-$type") { TrackerEditor(vm, LifeItem(kind = LifeKind.TRACKER, title = "Water", tag = type, extra = "glasses", amount = 8.0, amount2 = 1.0), items()) {} }
        look("fight-new") { TrackerEditor(vm, LifeItem(kind = LifeKind.BADHABIT, tag = "ACTIVE", day = d), items()) {} }
        look("goal-new") { TrackerEditor(vm, LifeItem(kind = LifeKind.GOAL), items()) {} }

        LifeVault.setUp(app.prefs, "a long passphrase")
        for ((kind, s) in listOf(Secret.LOGIN to Secret("asha@example.com", "sunrise-Lake-42-paper", since = d - 40), Secret.CARD to Secret("ASHA RAO", "4111111111111111", until = "08/29", code = "123", pin = "0000"), Secret.WIFI to Secret("Lakeside", "tall-Green-7-boats"), Secret.NOTE to Secret(note = "The spare key is with Ben.")))
            look("secret-$kind") { val draft = remember { SecretDraft(LifeItem(kind = LifeKind.PASSWORD, title = "Example", tag = kind), s) }; SecretEditor(vm, draft) {} }
        look("document") { DocEditor(vm, LifeItem(kind = LifeKind.DOC, title = "Passport", tag = "application/pdf", day = d + 400, url = "Identity", amount = 240_000.0)) {} }
    }
}
