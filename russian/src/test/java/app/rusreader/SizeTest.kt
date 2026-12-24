package app.rusreader

import androidx.compose.ui.test.*
import app.rusreader.core.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** After years of use: the whole sheet, thousands of known words, hundreds of stories, a book as a text of your own. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class SizeTest : Walk() {
    private val times = LinkedHashMap<String, Long>()
    private fun <T> clock(what: String, max: Long, f: () -> T): T { val t = System.nanoTime(); val r = f(); val ms = (System.nanoTime() - t) / 1_000_000; times[what] = ms; assertTrue("$what took $ms ms", ms < max); return r }
    private fun invented(i: Int): String { val l = "бвгдклмнпрст"; val v = "аоуиея"; var n = i; val b = StringBuilder(); repeat(4) { b.append(l[n % l.length]); n /= l.length; b.append(v[(i + it * 7) % v.length]) }; return b.toString() + "ость" }

    @Test fun aHugeAccount() {
        val small = World.data(); val packed = small["packed"].obj!!; val rows = packed["rows"].arr!!; val known = rows.first { it.arr!![4].str == "known" }.arr!!
        val more = (rows.size until 10_000).map { i -> JsonArray(known.toMutableList().also { it[0] = prim("w$i"); it[1] = prim(invented(i)); it[2] = prim("meaning $i"); it[3] = prim(i); if (i > 4_400) { for (k in 5..10) it[k] = prim(if (k == 7) 2.5 else if (k == 9 || k == 10) "" else 0); it[4] = prim("new") } }) }
        cloud = World.cloud(); cloud.put("data", JsonObject(small + ("packed" to JsonObject(packed + ("rows" to JsonArray(rows + more))))))
        rus = World.rus(cloud); app.rusreader.data.Rus.put(rus); rus.look.autoSync = false; rule.runOnUiThread { rus.start() }; until { rus.ready.value }
        clock("first sync", 8_000) { rule.runOnUiThread { rus.syncByHand() }; until("sync") { rus.look.lastSync > 0 } }
        val s = World.reader()["stories"].arr!!
        cloud.past = JsonArray((0 until 400).map { i -> val st = s[i % 3].obj!!; jsonOf("client_id" to "p$i", "title" to "Рассказ $i", "created_at" to "2025-%02d-%02dT10:00:00Z".format(1 + i / 28 % 12, 1 + i % 28), "blocks" to st["s"].arr!!.toList()) })
        var n = -1; clock("400 stories from the cloud", 240_000) { rule.runOnUiThread { rus.scope.launchIt { n = rus.pastStories() } }; val end = System.currentTimeMillis() + 230_000; while (n < 0 && System.currentTimeMillis() < end) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) } }; assertTrue("$n", n == 400)
        val words = rus.core.words.words.filter { it.status == "known" }.take(1_500)
        clock("1500 answers", 30_000) { rule.runOnUiThread { words.forEach { w -> rus.change { review(w.key, Grade.GOOD) } } } }
        clock("one more answer", 150) { rule.runOnUiThread { rus.change { review("письмо", Grade.GOOD) } } }

        app.rusreader.data.Rus.put(null); rus = World.rus(cloud, clear = false); app.rusreader.data.Rus.put(rus); rus.look.autoSync = false
        clock("opening again", 6_000) { rule.runOnUiThread { rus.start() }; until { rus.ready.value } }
        rule.setContent { app.rusreader.ui.RussianApp(rus, app.rusreader.ui.Links(emptyList(), {}, {}, {}), 0f) {} }; see("Learning now")
        clock("Stories", 4_000) { tab("Stories") }; clock("Cards", 4_000) { tab("Cards") }; clock("Words", 4_000) { tab("Words") }; clock("Grammar", 4_000) { tab("Grammar") }
        clock("Progress", 4_000) { press("Progress") }; back()
        rule.runOnUiThread { rus.asked.value = "word/дом" }; clock("a word and its examples", 20_000) { until { rule.onAllNodesWithText("In your stories", true).fetchSemanticsNodes().isNotEmpty() } }; back()
        val chapter = ("Мой друг живёт в большом городе далеко от моря. Каждое лето он едет туда на поезде.\n").repeat(4_000)
        var id = ""; clock("a text of ${chapter.length} letters", 30_000) { rule.runOnUiThread { rus.scope.launchIt { id = rus.addText("Книга", chapter) } }; until { id.isNotEmpty() } }
        rule.runOnUiThread { rus.asked.value = "read/$id" }; clock("its first page", 60_000) { until { rule.onAllNodesWithText("1 of", true).fetchSemanticsNodes().isNotEmpty() } }
        clock("a page turn", 3_000) { turn(1) }; clock("a tap on a word", 3_000) { word("друг") }
        println("SIZE " + times)
    }
    private fun kotlinx.coroutines.CoroutineScope.launchIt(f: suspend () -> Unit) { launch { f() } }
}
