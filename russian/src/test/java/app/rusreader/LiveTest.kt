package app.rusreader

import app.rusreader.core.*
import app.rusreader.data.HttpCloud
import app.rusreader.data.Rus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

/**
 * Weeks of use on three devices at once: this phone, the website in a real browser and the Kindle plugin's own Lua, with
 * the real sync function on a real Postgres in between. It needs those running here, so it only plays with
 * -PrussianLive=<seed>; tools/live/run.sh starts everything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveTest {
    private val seed = System.getProperty("russian.live").orEmpty()
    private val key = "test-token-0123456789abcdef"; private val base = "http://127.0.0.1:8791/"
    private var now = java.time.LocalDateTime.parse("2026-12-22T09:00:00").atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun rig(what: String, vararg p: Pair<String, Any?>): JsonObject {
        val c = URL("http://127.0.0.1:8790/$what").openConnection() as HttpURLConnection
        c.doOutput = true; c.outputStream.use { it.write(jsonOf(*p).toString().toByteArray()) }
        val t = (if (c.responseCode == 200) c.inputStream else c.errorStream).bufferedReader().readText()
        assertEquals(t.take(1500), 200, c.responseCode); return parseObject(t)!!
    }

    private val main = java.util.concurrent.Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    @Test fun weeksOnThreeDevices() = runBlocking(main) {
        assumeTrue(seed.isNotEmpty())
        val rnd = Random(seed.toInt()); val cloud = HttpCloud(key, base)
        fun put(doc: String, o: JsonObject) { val was = cloud.get(doc).updatedAt; assertTrue(cloud.put(doc, o, was) != null) }
        put("data", JsonObject(World.data(need = 3) + mapOf("schemaVersion" to prim(6), "vocabVersion" to prim("v-live-$seed-${System.nanoTime()}"), "bundledVocab" to prim("ru10k-2026-12-04"), "rulesUpdatedAt" to prim("2026-12-21T00:00:00.000Z"), "updatedAt" to prim("2026-12-21T00:00:00.000Z"))))
        put("reader", JsonObject(World.reader() + ("schema" to prim(1)))); put("kobox", jsonOf("v" to 1, "ev" to JsonArray(emptyList())))
        File(World.ctx.filesDir, "russian").deleteRecursively()
        fun open() = Rus(World.ctx, { key }, { HttpCloud(key, base) }, nowMs = { now }, main = main, back = Dispatchers.IO, net = { true }).also { it.look.autoSync = false; it.start() }
        var r = open(); r.awaitReady(); r.syncNow()
        rig("kindle", "fresh" to true, "epoch" to now / 1000, "day" to r.today())
        val pool = World.sheet.map { Ru.norm(it.word) }.distinct().take(520) + listOf("самовар", "кочерга", "пряник"); val mine = HashSet<String>(); val theirs = HashSet<String>()
        val keys = listOf("storyLengthWords" to 300, "learningCap" to 12, "readerAutoKnown" to true, "promptTopic" to "море", "llmEffort" to "high", "learningCap" to 10)
        fun some() = (r.core.learning() + r.core.deck(Core.Deck.DUE) + List(12) { pool.random(rnd) }).random(rnd)
        fun acts(n: Int) = JsonArray(List(n) { val l = some(); when (rnd.nextInt(10)) { in 0..5 -> jsonOf("do" to "review", "l" to l, "g" to Grade.entries.random(rnd).key); in 6..8 -> jsonOf("do" to "status", "l" to l, "to" to Status.entries.random(rnd).key); else -> keys.random(rnd).let { jsonOf("do" to "rule", "key" to it.first, "v" to it.second) } } })
        fun words(a: JsonArray) = a.mapNotNull { it.obj!!["l"].str }.toSet()
        var compared = 0; var base0 = mapOf<String, Card>()
        val touched = HashSet<String>(); val foreign = HashSet<String>(); var places = 0; var shifted = false
        for (day in 1..26) {
            repeat(rnd.nextInt(5, 40)) { now += 1000L * rnd.nextInt(1, 200); val before = r.core.events.size; val l = some()
                r.change { when (rnd.nextInt(16)) { in 0..7 -> review(l, Grade.entries.random(rnd))?.event; in 8..12 -> setStatus(l, Status.entries.random(rnd), meaning = if (row(l) == null) "mine" else null); 13 -> keys.random(rnd).let { set(it.first, it.second) }; 14 -> setTags("s-sea", listOf("tag${rnd.nextInt(4)}", "море")); else -> if (rnd.nextInt(6) == 0) markDone("s-letter") else setFix("стало", listOf("стать", "сталь").random(rnd)) } }
                if (r.core.events.size > before) { r.core.events.last().let { mine += it.id; if (it.s("key") == "learningCap") shifted = true; it.s("l").takeIf { x -> x.isNotEmpty() && it.kind != "f" }?.let { touched += it } } } }
            if (rnd.nextInt(3) == 0) { r.scope.coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.join() }; val had = r.core.events.map { it.id }; r = open(); r.awaitReady(); assertEquals("day $day: a restart keeps the outbox", had, r.core.events.map { it.id }) }
            now += 60_000
            if (rnd.nextInt(3) == 0) { val a = acts(rnd.nextInt(3, 15)); foreign += words(a); shifted = true; rig("kindle", "acts" to a, "epoch" to now / 1000, "day" to r.today()).let { theirs += it["made"].arr!!.map { it.str!! } }; now += 60_000 }
            if (rnd.nextInt(4) == 0) { val a = acts(rnd.nextInt(1, 8)); foreign += words(a); shifted = true; rig("site", "time" to now, "acts" to a); now += 60_000 }
            val want = (touched - foreign).associateWith { r.core.card(it) to r.core.status(it) }
            if (rnd.nextInt(5) > 0) r.syncNow()
            if (rnd.nextInt(4) > 0) { now += 60_000; r.syncNow()
                val s = rig("site", "time" to now, "page" to listOf("index.html", "settings.html").random(rnd)); assertEquals("the website has no errors", "[]", s["errors"].toString()); assertEquals(true, s["ok"].bool)
                r.syncNow(); assertEquals("day $day: all applied", 0, r.core.pending)
                for ((l, w) in want) { val (c, st) = w; val g = r.core.card(l)
                    // Whether a forgotten word loses its Known depends on the free learning places, and another device took or freed one that day.
                    if (shifted && maxOf(c.lapses, g.lapses) > 0 && c.lapses == g.lapses && (c.status != g.status || c.reps != g.reps)) { places++; continue }
                    assertEquals("day $day: $l is ${g}, here it was $c", st, r.core.status(l))
                    if (c.reviewable && c.status == g.status) { assertEquals("day $day, $l: $c / $g; shifted=$shifted\n" + r.core.events.filter { it.s("l") == l }.joinToString("\n") { it.json.toString() + (it.id in mine) } + "\nwas at the last comparison: ${base0[l]}", listOf(c.reps, c.interval, c.lapses, c.next), listOf(g.reps, g.interval, g.lapses, g.next)); assertEquals(l, c.ease, g.ease, 0.001); compared++ } }
                base0 = pool.associateWith { r.core.card(it) }; touched.clear(); foreign.clear(); shifted = false
            }
            now += 24 * 3_600_000L - rnd.nextInt(7_200_000)
        }
        r.syncNow(); val s = rig("site", "time" to now); r.syncNow()
        val applied = s["applied"].arr!!.map { it.str!! }.toSet(); val young = r.core.events.map { it.id }.toSet()
        val lost = mine.filter { it !in applied && it in young }; assertTrue("lost: " + r.core.events.filter { it.id in lost }.take(5) + " of ${lost.size}; " + s["ok"] + " pending ${r.core.pending}", mine.all { it in applied || it !in young }); assertEquals(0, r.core.pending)
        for (w in s["words"].arr!!) { val l = w.arr!![0].str!!; val c = r.core.card(l); if (r.core.row(l)?.card !== c && r.core.row(l) == null) error("$l is missing here"); assertEquals(l, w.arr!![1].str, r.core.raw(l)); if (c.reviewable) assertEquals(l, listOf(w.arr!![2].num!!.toInt(), w.arr!![3].num!!.toInt(), w.arr!![4].str), listOf(c.reps, c.interval, c.next)) }
        for (k in listOf("storyLengthWords", "learningCap", "readerAutoKnown", "promptTopic", "llmEffort", "gradReps")) assertEquals(k, r.core.setting(k).toString(), (s["rules"].obj!![k].let { it.str ?: it.bool ?: it.num?.toInt() }).toString())
        assertEquals(s["tags"].obj!!["s-sea"].obj?.get("t").arr.orEmpty().map { it.str }, r.core.tags("s-sea"))
        val k = rig("kindle", "epoch" to now / 1000, "day" to r.today(), "ask" to pool.take(400))
        for (w in k["words"].arr!!) assertEquals("Kindle: ${w.arr!![0].str}", w.arr!![1].str, r.core.status(w.arr!![0].str!!).key)
        assertEquals("the same number of cards due on the Kindle", k["due"].num!!.toInt(), r.core.deck(Core.Deck.DUE).size)
        println("LIVE seed $seed: ${mine.size} changes here, ${theirs.size} on the Kindle, $compared cards compared after the website had them, $places differed in a learning place")
    }
}
